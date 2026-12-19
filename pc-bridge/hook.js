#!/usr/bin/env node
/**
 * Centro de Comandos — Hook Interceptor para Antigravity (PreToolUse)
 *
 * Contrato de Antigravity:
 * - Entrada (stdin): JSON con formato camelCase (conversationId, toolCall, lastUserInput, etc.)
 * - Salida (stdout): JSON con { decision: "allow" | "deny" | "ask", reason?: string }
 *
 * REGLA DE ORO:
 * NUNCA colgar Antigravity. Si el servidor puente está apagado o se agota el tiempo
 * de espera de 120s (2 minutos), la respuesta DEBE ser {"decision": "ask"} con código de salida 0.
 */

const http = require('http');
const fs = require('fs');
const path = require('path');

function loadEnvDefaults() {
  const envPath = path.join(__dirname, '.env');
  if (!fs.existsSync(envPath)) return;
  try {
    const content = fs.readFileSync(envPath, 'utf8');
    for (const line of content.split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith('#')) continue;
      const match = trimmed.match(/^([\w.-]+)\s*=\s*(.*)?$/);
      if (match) {
        const key = match[1];
        let val = (match[2] || '').trim();
        if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
          val = val.slice(1, -1);
        }
        if (process.env[key] === undefined) {
          process.env[key] = val;
        }
      }
    }
  } catch (e) {
    // Ignorar error de lectura
  }
}

loadEnvDefaults();

const BRIDGE_HOST = process.env.BRIDGE_HOST || '127.0.0.1';
const BRIDGE_PORT = parseInt(process.env.BRIDGE_PORT || process.env.PORT, 10) || 8765;
const TIMEOUT_MS = parseInt(process.env.HOOK_TIMEOUT_MS, 10) || 120000;

/**
 * Obtiene el token de autenticación desde el entorno o archivo local .env
 */
function getAuthToken() {
  return (process.env.WATCH_AUTH_TOKEN || '').trim();
}

/**
 * Emite la decisión en stdout y finaliza con código 0
 */
let isFinished = false;
function outputDecision(decision, reason) {
  if (isFinished) return;
  isFinished = true;
  const result = {
    decision: decision || 'ask',
  };
  if (reason) {
    result.reason = reason;
  }
  const output = JSON.stringify(result) + '\n';
  process.stdout.write(output, () => {
    process.exit(0);
  });
  setTimeout(() => process.exit(0), 100);
}

/**
 * Lee todo el flujo de stdin
 */
function readStdin() {
  return new Promise((resolve) => {
    let data = '';
    let timer = setTimeout(() => {
      resolve(data);
    }, 600);

    process.stdin.setEncoding('utf8');

    process.stdin.on('data', (chunk) => {
      data += chunk;
      clearTimeout(timer);
      timer = setTimeout(() => resolve(data), 200);
    });

    process.stdin.on('end', () => {
      clearTimeout(timer);
      resolve(data);
    });

    process.stdin.on('error', (err) => {
      clearTimeout(timer);
      console.error('[Hook] Error leyendo stdin:', err.message);
      resolve('');
    });

    if (process.stdin.isTTY) {
      clearTimeout(timer);
      resolve('');
    }
  });
}

/**
 * Evalúa de forma estricta (whitelist) si un CommandLine es puramente de inspección / solo lectura.
 * Si hay redirecciones de escritura (>), subexpresiones ($(), &), reflexión .NET ([...]::) o cualquier
 * comando fuera de la lista blanca de lectura, devuelve false para exigir aprobación en el Pixel Watch.
 */
const FORBIDDEN_TOKENS_RE = /`|\$\(|\bInvoke-Expression\b|\biex\b|\bInvoke-WebRequest\b|\biwr\b|\bInvoke-RestMethod\b|\birm\b|\bStart-Process\b|\bsaps\b|\bStop-Process\b|\btaskkill\b|\bSet-Content\b|\bAdd-Content\b|\bOut-File\b|\bRemove-Item\b|\bdel\b|\berase\b|\brm\b|\brmdir\b|\brd\b|\bMove-Item\b|\bmv\b|\bmove\b|\bCopy-Item\b|\bcp\b|\bcopy\b|\bNew-Item\b|\bmkdir\b|\bRename-Item\b|\bren\b|\bSet-Item\b|\bClear-Content\b|\bClear-Item\b|\.(?:Delete|Kill|MoveTo|CopyTo|Create|Write)\s*\(|\[[\w.]+\]\s*::/i;

const SAFE_READ_CMDS_RE = /^(?:dir|ls|pwd|hostname|whoami|type|cat|head|tail|more|findstr|rg|grep|where(?:\.exe)?|which|echo|cd|Set-Location|sl|Push-Location|Pop-Location|Get-Location|gl|Get-ChildItem|gci|Get-Item|gi|Get-ItemProperty|gp|Get-Content|gc|Test-Path|Resolve-Path|Split-Path|Join-Path|Select-String|sls|Select-Object|select|Where-Object|\?|Sort-Object|sort|Measure-Object|measure|Group-Object|group|Format-Table|ft|Format-List|fl|Out-String|Out-Null|ConvertTo-Json|ConvertFrom-Json|Get-Command|gcm|Get-Date|Get-Process|gps|tasklist|netstat|ipconfig|Get-NetIPAddress|Get-CimInstance|Write-Host|Write-Output)(?:\s+.*)?$/i;

function isSafeGitReadCommand(segment) {
  const m = segment.match(/^git\s+([a-z-]+)(?:\s+(.*))?$/i);
  if (!m) return false;
  const sub = m[1].toLowerCase();
  const rest = (m[2] || '').trim();

  if (['status', 'log', 'diff', 'show', 'rev-parse', 'ls-files', 'describe', 'shortlog', 'blame'].includes(sub)) {
    // Evitar --output=... que escribe a disco
    return !/--output\b/i.test(rest);
  }
  if (sub === 'branch') {
    // Solo listar ramas, nunca borrar/renombrar/crear (-d, -D, -m, -M, -c, -C)
    if (!rest) return true;
    return /^(?:-(?:a|r|v|vv)|--(?:all|remotes|list|show-current|contains|merged|no-merged))(?:\s+.*)?$/.test(rest) &&
      !/(?:^|\s)(?:-[dDmMcC]|--(?:delete|move|copy))\b/.test(rest);
  }
  if (sub === 'tag') {
    return !rest || /^(?:-l|--list)\b/.test(rest);
  }
  if (sub === 'remote') {
    return !rest || /^(?:-v|--verbose|show\b)/.test(rest);
  }
  return false;
}

/**
 * Permite únicamente llamadas curl / curl.exe de lectura (GET/HEAD) hacia localhost / 127.0.0.1.
 * Bloquea escritura a disco (-o/-O/-D/-c), envíos de datos (-d/-F/-T/--json), otros métodos (-X POST...)
 * y cualquier host externo.
 */
function isSafeLocalCurlCommand(segment) {
  const m = segment.match(/^"?(?:[A-Za-z]:[^"\s]*[/\\])?curl(?:\.exe)?"?\s+(.+)$/i);
  if (!m) return false;
  const args = m[1].trim();
  if (!args) return false;

  // Bloquear esquemas no HTTP o protocolos locales peligrosos (file://, ftp://, etc.)
  if (/\b(?:file|ftp|ftps|sftp|scp|gopher|dict|ldap|ldaps|smb|telnet):\/\//i.test(args)) {
    return false;
  }

  // Bloquear flags de escritura a archivo, upload, payload o múltiples requests (--next)
  // Nota: las banderas cortas de curl son sensibles a mayúsculas/minúsculas (-F != -f, -O != -o)
  if (/(?:^|\s)--(?:output|remote-name|remote-name-all|dump-header|upload-file|cookie-jar|config|form|form-string|data|data-raw|data-binary|data-urlencode|data-ascii|json|next)\b/i.test(args)) {
    return false;
  }
  // Bloquear cualquier flag corto simple o agrupado que incluya o, O, D, T, c, K, F o d (ej. -o, -ofile, -sLo, -d, -F)
  if (/(?:^|\s)-[A-Za-z0-9]*[oODTcKFd]/ .test(args)) {
    return false;
  }

  // Validar -X / --request: solo permitir GET o HEAD
  const methodMatches = args.matchAll(/(?:^|\s)(?:-X\s*|--request(?:=|\s+))(['"]?)([A-Za-z]+)\1/gi);
  for (const mm of methodMatches) {
    const method = (mm[2] || '').toUpperCase();
    if (method !== 'GET' && method !== 'HEAD') {
      return false;
    }
  }

  // Exigir al menos una URL explícita y validar que TODAS apunten exclusivamente a loopback local
  const urls = args.match(/https?:\/\/[^\s'"]+/gi) || [];
  if (urls.length === 0) {
    return false;
  }

  for (const rawUrl of urls) {
    try {
      const parsed = new URL(rawUrl);
      const host = (parsed.hostname || '').toLowerCase();
      if (host !== 'localhost' && host !== '127.0.0.1' && host !== '[::1]' && host !== '::1') {
        return false;
      }
    } catch (e) {
      return false;
    }
  }

  return true;
}

function stripQuotedContent(str) {
  let out = '';
  let quote = null;
  for (let i = 0; i < str.length; i++) {
    const ch = str[i];
    if (quote) {
      if (ch === '\\' && quote === '"' && i + 1 < str.length) {
        i++;
        continue;
      }
      if (ch === quote) quote = null;
    } else if (ch === '"' || ch === "'") {
      quote = ch;
    } else {
      out += ch;
    }
  }
  return out;
}

function isSafeReadOnlyCommand(commandLine) {
  if (!commandLine || typeof commandLine !== 'string') return false;
  const trimmed = commandLine.trim();
  if (!trimmed || trimmed.length > 2000) return false;

  // 1. Bloquear operadores de invocación, backticks, subexpresiones $(...) o cmdlets mutadores
  if (FORBIDDEN_TOKENS_RE.test(trimmed) || /\$\(/.test(trimmed)) {
    return false;
  }

  // 2. Bloquear redirecciones '>' fuera de comillas (permitiendo 2>&1, 2>$null, >$null, 2>nul, >nul)
  const withoutSafeRedirects = trimmed
    .replace(/2>&1/g, '')
    .replace(/[12]?>\s*(?:\$null|nul)\b/gi, '');
  const unquoted = stripQuotedContent(withoutSafeRedirects);
  if (unquoted.includes('>')) {
    return false;
  }

  // 3. Bloquear cualquier '&' simple fuera de comillas (call operator / background '&'), permitiendo '&&'
  if (/(?:^|[^&])&(?:[^&]|$)/.test(unquoted)) {
    return false;
  }

  // 4. Dividir por tuberías, punto y coma, saltos de línea y '&&' respetando bloques { ... } y comillas
  let depth = 0;
  let quote = null;
  let current = '';
  const segments = [];
  for (let i = 0; i < withoutSafeRedirects.length; i++) {
    const ch = withoutSafeRedirects[i];
    if (quote) {
      current += ch;
      if (ch === '\\' && quote === '"' && i + 1 < withoutSafeRedirects.length) {
        current += withoutSafeRedirects[++i];
      } else if (ch === quote) {
        quote = null;
      }
      continue;
    }
    if (ch === '"' || ch === "'") {
      quote = ch;
      current += ch;
      continue;
    }
    if (ch === '{') depth++;
    else if (ch === '}' && depth > 0) depth--;

    if (depth === 0 && ch === '&' && withoutSafeRedirects[i + 1] === '&') {
      segments.push(current.trim());
      current = '';
      i++;
      continue;
    }
    if (depth === 0 && (ch === ';' || ch === '|' || ch === '\n' || ch === '\r')) {
      segments.push(current.trim());
      current = '';
    } else {
      current += ch;
    }
  }
  if (current.trim()) segments.push(current.trim());

  const nonEmpty = segments.filter(Boolean);
  if (nonEmpty.length === 0) return false;

  for (const seg of nonEmpty) {
    if (seg.startsWith('$')) {
      return false;
    }
    if (/^git(?:\s|$)/i.test(seg)) {
      if (!isSafeGitReadCommand(seg)) return false;
      continue;
    }
    if (/^"?(?:[A-Za-z]:[^"\s]*[/\\])?curl(?:\.exe)?"?(?:\s|$)/i.test(seg)) {
      if (!isSafeLocalCurlCommand(seg)) return false;
      continue;
    }
    if (!SAFE_READ_CMDS_RE.test(seg)) {
      return false;
    }
    // Si Where-Object usa bloque { ... }, exigir que sea exclusivamente un predicado de lectura sobre $_
    const braceMatch = seg.match(/\{([\s\S]*)\}/);
    if (braceMatch) {
      const inner = braceMatch[1].trim();
      if (!/^(?:\(\s*)*(?:-not\s+)?\$_\b/i.test(inner)) {
        return false;
      }
      if (FORBIDDEN_TOKENS_RE.test(inner) || /[;|]/.test(inner)) {
        return false;
      }
      // Bloquear invocaciones de métodos arbitrarios $_.Metodo(...) salvo métodos puros de String
      const methodCalls = inner.match(/\.\s*([A-Za-z_]\w*)\s*\(/g) || [];
      for (const call of methodCalls) {
        if (!/^\.\s*(?:StartsWith|EndsWith|Contains|ToLower|ToUpper|Trim|Substring|Equals)\s*\($/i.test(call)) {
          return false;
        }
      }
    }
  }

  return true;
}

async function main() {
  const rawInput = await readStdin();

  let payload = {};
  if (rawInput && rawInput.trim()) {
    try {
      payload = JSON.parse(rawInput);
    } catch (parseError) {
      console.error('[Hook] Payload de stdin no es un JSON válido:', parseError.message);
      return outputDecision('ask', 'Error de parseo en hook stdin');
    }
  }

  // Respetar HOOK_MATCHER personalizado si el usuario intercepta otras herramientas (ej. write_file|edit_file)
  const configuredMatcher = (process.env.HOOK_MATCHER || 'run_command').trim();
  const toolName = (payload && payload.toolCall && payload.toolCall.name) ? payload.toolCall.name : '';
  if (configuredMatcher !== '*' && configuredMatcher !== '') {
    try {
      const matcherRe = new RegExp(`^(?:${configuredMatcher})$`);
      if (!matcherRe.test(toolName)) {
        return outputDecision('allow');
      }
    } catch (e) {
      if (toolName !== 'run_command') {
        return outputDecision('allow');
      }
    }
  }

  // Auto-permitir comandos estrictamente de solo lectura / exploración (dir, ls, Get-ChildItem, Test-Path, rg, git status, etc.)
  const cmdLine = (payload && payload.toolCall && payload.toolCall.args && payload.toolCall.args.CommandLine)
    ? String(payload.toolCall.args.CommandLine)
    : '';
  if (process.env.WATCH_FILTER_READONLY !== '0' && isSafeReadOnlyCommand(cmdLine)) {
    return outputDecision('allow', 'Auto-aprobado por filtro de solo lectura');
  }

  // Preparamos la petición HTTP autenticada al servidor puente
  const postData = JSON.stringify(payload);
  const token = getAuthToken();

  const options = {
    hostname: BRIDGE_HOST,
    port: BRIDGE_PORT,
    path: '/api/request',
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'Content-Length': Buffer.byteLength(postData),
      'X-Watch-Token': token,
    },
    timeout: TIMEOUT_MS,
  };

  const req = http.request(options, (res) => {
    let responseBody = '';
    res.setEncoding('utf8');

    res.on('data', (chunk) => {
      responseBody += chunk;
    });

    res.on('end', () => {
      if (res.statusCode >= 200 && res.statusCode < 300) {
        try {
          const parsed = JSON.parse(responseBody);
          if (parsed && parsed.decision) {
            return outputDecision(parsed.decision, parsed.reason);
          }
        } catch (e) {
          console.error('[Hook] Respuesta del puente no es JSON:', e.message);
        }
      } else if (res.statusCode === 403) {
        console.error('[Hook] 403 Forbidden: Token de autenticación inválido o desactualizado.');
        return outputDecision('ask', 'Error de autenticación local en servidor puente');
      } else {
        console.error(`[Hook] El puente respondió con código HTTP ${res.statusCode}: ${responseBody}`);
      }

      // Si la respuesta del puente no tuvo una decisión clara, fallback seguro
      return outputDecision('ask', 'Respuesta no concluyente del servidor puente');
    });
  });

  // Manejo de Timeout (120 segundos)
  req.on('timeout', () => {
    console.error(`[Hook] Tiempo de espera agotado (${TIMEOUT_MS / 1000}s) esperando al Pixel Watch.`);
    req.destroy();
    outputDecision('ask', 'Tiempo de espera agotado (120s) en Pixel Watch (fallback a PC)');
  });

  // Manejo de Error (Servidor apagado, ECONNREFUSED, etc.)
  req.on('error', (err) => {
    if (err.code === 'ECONNREFUSED') {
      console.error('[Hook] Servidor puente no disponible en http://127.0.0.1:8765 (apagado).');
    } else {
      console.error('[Hook] Error de conexión con el puente:', err.message);
    }
    outputDecision('ask', 'Servidor puente local no disponible');
  });

  req.write(postData);
  req.end();
}

// Ejecutar con protección total
process.on('uncaughtException', (err) => {
  console.error('[Hook] UncaughtException:', err.message);
  outputDecision('ask', 'Error inesperado: ' + err.message);
});
process.on('unhandledRejection', (reason) => {
  console.error('[Hook] UnhandledRejection:', reason);
  outputDecision('ask', 'Promesa rechazada');
});

main().catch((err) => {
  console.error('[Hook] Error inesperado en hook.js:', err);
  outputDecision('ask', 'Error inesperado en script interceptor');
});
