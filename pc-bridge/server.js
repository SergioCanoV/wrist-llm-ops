/**
 * Centro de Comandos — Servidor Puente PC (Pixel Watch + Antigravity)
 * Servidor HTTP nativo en Node.js (cero dependencias externas requeridas)
 *
 * Mejoras de Ciberseguridad & Control Remoto:
 * - Autenticación estricta con Token Secreto de 32 caracteres (X-Watch-Token)
 * - Protección contra acceso no autorizado en túneles públicos (Cloudflare Tunnel)
 * - Tiempo de espera extendido a 120 segundos (120,000 ms) con fallback seguro a PC
 */

const http = require('http');
const dgram = require('dgram');
const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { URL } = require('url');

const ENV_FILE = path.join(__dirname, '.env');

function loadEnvFile() {
  if (fs.existsSync(ENV_FILE)) {
    try {
      const content = fs.readFileSync(ENV_FILE, 'utf8');
      const lines = content.split(/\r?\n/);
      for (const line of lines) {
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
      console.error('[Seguridad] Error leyendo .env:', e.message);
    }
  }
}

loadEnvFile();

const PORT = parseInt(process.env.PORT, 10) || 8765;
const HOST = process.env.HOST || '0.0.0.0';
const TIMEOUT_MS = parseInt(process.env.HOOK_TIMEOUT_MS, 10) || 120000;

function getOrGenerateAuthToken() {
  loadEnvFile();
  if (process.env.WATCH_AUTH_TOKEN && process.env.WATCH_AUTH_TOKEN.trim().length >= 16) {
    return process.env.WATCH_AUTH_TOKEN.trim();
  }

  // Genera un token criptográfico seguro de 32 caracteres hexadecimales (16 bytes)
  const generatedToken = crypto.randomBytes(16).toString('hex');
  let envContent = '';
  if (fs.existsSync(ENV_FILE)) {
    try {
      envContent = fs.readFileSync(ENV_FILE, 'utf8');
    } catch (e) {}
  }

  const newLine = (envContent.endsWith('\n') || envContent === '') ? '' : '\n';
  const updatedContent = envContent + newLine + `WATCH_AUTH_TOKEN=${generatedToken}\n`;
  try {
    fs.writeFileSync(ENV_FILE, updatedContent, 'utf8');
    console.log(`[Seguridad] Generado nuevo WATCH_AUTH_TOKEN (32 caracteres) guardado en .env`);
  } catch (e) {
    console.error('[Seguridad] No se pudo guardar el token en .env:', e.message);
  }

  process.env.WATCH_AUTH_TOKEN = generatedToken;
  return generatedToken;
}

const AUTH_TOKEN = getOrGenerateAuthToken();

// Gestión del Túnel Cloudflare Activo (.tunnel_url)
const TUNNEL_FILE = path.join(__dirname, '.tunnel_url');
function getTunnelUrl() {
  if (fs.existsSync(TUNNEL_FILE)) {
    try {
      const url = fs.readFileSync(TUNNEL_FILE, 'utf8').trim();
      if (url.startsWith('https://')) {
        return url;
      }
    } catch (e) {}
  }
  return null;
}

// Cola en memoria de solicitudes pendientes de aprobación
// Clave: id de solicitud, Valor: { id, timestamp, toolCall, lastUserInput, conversationId, workspacePaths, stepIdx, resolve, timeoutId }
const pendingRequests = new Map();

// Clientes suscritos a Server-Sent Events (SSE)
const sseClients = new Set();

/**
 * Obtiene las direcciones IPv4 locales de la máquina (LAN)
 */
function getLocalIps() {
  const interfaces = os.networkInterfaces();
  const ips = [];
  for (const name of Object.keys(interfaces)) {
    for (const iface of interfaces[name]) {
      if (iface.family === 'IPv4' && !iface.internal && !iface.address.startsWith('169.254.')) {
        ips.push({ interface: name, address: iface.address });
      }
    }
  }
  return ips;
}

/**
 * Sanitiza una solicitud para enviarla al cliente/reloj (omitiendo funciones internas)
 */
function sanitizeRequest(req) {
  return {
    id: req.id,
    timestamp: req.timestamp,
    conversationId: req.conversationId,
    workspacePaths: req.workspacePaths,
    toolCall: req.toolCall,
    lastUserInput: req.lastUserInput,
    stepIdx: req.stepIdx,
    expiresInMs: TIMEOUT_MS,
  };
}

/**
 * Emite un evento a todos los clientes conectados por SSE
 */
function broadcastSSE(eventType, data) {
  const payload = `event: ${eventType}\ndata: ${JSON.stringify(data)}\n\n`;
  for (const client of sseClients) {
    try {
      client.write(payload);
    } catch (err) {
      sseClients.delete(client);
    }
  }
}

/**
 * Extrae el cuerpo JSON de una petición HTTP
 */
function parseJsonBody(req) {
  return new Promise((resolve, reject) => {
    let body = '';
    req.on('data', chunk => {
      body += chunk;
      if (body.length > 2 * 1024 * 1024) { // Límite de 2MB
        reject(new Error('Payload too large'));
      }
    });
    req.on('end', () => {
      if (!body.trim()) {
        resolve({});
        return;
      }
      try {
        resolve(JSON.parse(body));
      } catch (err) {
        reject(new Error('Invalid JSON: ' + err.message));
      }
    });
    req.on('error', reject);
  });
}

/**
 * Envía una respuesta JSON estándar con cabeceras CORS
 */
function sendJson(res, statusCode, data) {
  const jsonStr = JSON.stringify(data);
  res.writeHead(statusCode, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(jsonStr),
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization, X-Watch-Token',
  });
  res.end(jsonStr);
}

/**
 * Validador de Seguridad de Cero Confianza para Endpoints Sensibles
 */
function isAuthorized(req, parsedUrl) {
  if (req.method === 'OPTIONS') return true;

  // 1. Cabecera HTTP X-Watch-Token o Authorization: Bearer
  const headerToken = req.headers['x-watch-token'] ||
    (req.headers['authorization']?.startsWith('Bearer ') ? req.headers['authorization'].slice(7).trim() : null);

  if (headerToken && headerToken === AUTH_TOKEN) {
    return true;
  }

  // 2. Parámetro de consulta ?token= (útil para SSE EventSource en navegador)
  const queryToken = parsedUrl.searchParams.get('token');
  if (queryToken && queryToken === AUTH_TOKEN) {
    return true;
  }

  return false;
}

/**
 * Manejador principal de peticiones HTTP
 */
const server = http.createServer(async (req, res) => {
  // Manejo de Preflight CORS
  if (req.method === 'OPTIONS') {
    res.writeHead(204, {
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'GET, POST, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, Authorization, X-Watch-Token',
    });
    res.end();
    return;
  }

  const parsedUrl = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
  const pathname = parsedUrl.pathname;

  try {
    // Endpoint público de descubrimiento de sprites personalizados locales (evita 404 en simulador web)
    if (req.method === 'GET' && pathname === '/api/custom-sprites') {
      const customDir = path.join(__dirname, 'public', 'assets', 'custom');
      let files = [];
      if (fs.existsSync(customDir)) {
        try {
          files = fs.readdirSync(customDir).filter((f) => f.toLowerCase().endsWith('.png'));
        } catch (e) {}
      }
      return sendJson(res, 200, { files });
    }

    // Control de Acceso Criptográfico para todos los endpoints de la API
    const isApiRoute = pathname.startsWith('/api/');
    if (isApiRoute) {
      if (!isAuthorized(req, parsedUrl)) {
        console.warn(`[Seguridad 403] Rechazado intento no autorizado en ${req.method} ${pathname} desde IP: ${req.socket.remoteAddress}`);
        return sendJson(res, 403, {
          error: 'Forbidden: Acceso no autorizado. Se requiere cabecera X-Watch-Token válida.',
          code: 'AUTH_REQUIRED',
        });
      }
    }

    // 1. POST /api/request — Entrada desde pc-bridge/hook.js (PreToolUse de Antigravity)
    if (req.method === 'POST' && pathname === '/api/request') {
      const body = await parseJsonBody(req);
      const requestId = 'req_' + Date.now() + '_' + Math.random().toString(36).substring(2, 7);

      const requestItem = {
        id: requestId,
        timestamp: Date.now(),
        conversationId: body.conversationId || '',
        workspacePaths: body.workspacePaths || [],
        toolCall: body.toolCall || {},
        lastUserInput: body.lastUserInput || '',
        stepIdx: body.stepIdx ?? 0,
      };

      console.log(`[Puente] Nueva solicitud de herramienta: ${requestItem.toolCall.name || 'desconocida'} (ID: ${requestId})`);

      // Promesa de espera para respuesta del usuario (con timeout de 120 segundos)
      const decisionPromise = new Promise((resolve) => {
        const timeoutId = setTimeout(() => {
          if (pendingRequests.has(requestId)) {
            console.log(`[Puente] Timeout de 120s alcanzado para ${requestId}. Fallback seguro a PC ("ask").`);
            pendingRequests.delete(requestId);
            broadcastSSE('request_timeout', { id: requestId });
            resolve({
              decision: 'ask',
              reason: 'Tiempo de espera de 120s agotado en Pixel Watch (fallback a PC)',
            });
          }
        }, TIMEOUT_MS);

        requestItem.resolve = resolve;
        requestItem.timeoutId = timeoutId;
      });

      pendingRequests.set(requestId, requestItem);

      // Notificar a todos los escuchas (App Wear OS / Simulador Web)
      broadcastSSE('new_request', sanitizeRequest(requestItem));

      // Esperar a que el usuario decida o a que ocurra el timeout
      const result = await decisionPromise;
      return sendJson(res, 200, result);
    }

    // 2. GET /api/pending — Consulta las solicitudes pendientes (Polling para Wear OS / Web)
    if (req.method === 'GET' && pathname === '/api/pending') {
      const items = Array.from(pendingRequests.values()).map(sanitizeRequest);
      return sendJson(res, 200, {
        success: true,
        count: items.length,
        tunnelUrl: getTunnelUrl(),
        localIps: getLocalIps(),
        pending: items,
      });
    }

    // 3. POST /api/respond — Envío de decisión desde Pixel Watch o Simulador Web
    if (req.method === 'POST' && pathname === '/api/respond') {
      const body = await parseJsonBody(req);
      const { id, decision, reason } = body;

      if (!id || !decision) {
        return sendJson(res, 400, { error: 'Faltan parámetros id y decision' });
      }

      if (!['allow', 'deny', 'ask', 'force_ask'].includes(decision)) {
        return sendJson(res, 400, { error: `Decisión inválida: ${decision}. Debe ser allow, deny o ask.` });
      }

      const pending = pendingRequests.get(id);
      if (!pending) {
        return sendJson(res, 404, { error: 'Solicitud no encontrada o ya resuelta' });
      }

      // Limpiar timeout y resolver la petición original
      clearTimeout(pending.timeoutId);
      pendingRequests.delete(id);

      const responsePayload = {
        decision,
        reason: reason || (decision === 'allow' ? 'Aprobado desde Pixel Watch' : 'Rechazado desde Pixel Watch'),
      };

      console.log(`[Puente] Solicitud ${id} resuelta con decisión: "${decision}" (Motivo: "${responsePayload.reason}")`);

      // Notificar al script del hook
      pending.resolve(responsePayload);

      // Notificar a la UI web y a otros clientes
      broadcastSSE('request_resolved', { id, decision, reason: responsePayload.reason });

      return sendJson(res, 200, { success: true, id, decision, tunnelUrl: getTunnelUrl(), localIps: getLocalIps() });
    }

    // 4. GET /api/status — Estado general y direcciones IP locales para conectar el reloj
    if (req.method === 'GET' && pathname === '/api/status') {
      return sendJson(res, 200, {
        status: 'online',
        uptime: Math.floor(process.uptime()),
        port: PORT,
        pendingCount: pendingRequests.size,
        localIps: getLocalIps(),
        tunnelUrl: getTunnelUrl(),
        timeoutSeconds: TIMEOUT_MS / 1000,
        authRequired: true,
      });
    }

    // 4.1 POST /api/tunnel — Registrar o actualizar URL del túnel activa
    if (req.method === 'POST' && pathname === '/api/tunnel') {
      const body = await parseJsonBody(req);
      if (body && body.url) {
        fs.writeFileSync(TUNNEL_FILE, body.url.trim(), 'utf8');
        return sendJson(res, 200, { success: true, tunnelUrl: body.url.trim() });
      }
      return sendJson(res, 400, { error: 'Se requiere el parámetro url' });
    }

    // 5. POST /api/simulate — Generar una petición simulada para pruebas
    if (req.method === 'POST' && pathname === '/api/simulate') {
      const body = await parseJsonBody(req);
      const fakeId = 'sim_' + Date.now();

      const fakeItem = {
        id: fakeId,
        timestamp: Date.now(),
        conversationId: 'simulated-conv-' + Math.floor(Math.random() * 1000),
        workspacePaths: [process.cwd()],
        toolCall: body.toolCall || {
          name: 'run_command',
          args: {
            CommandLine: body.command || 'npm test -- --coverage',
            toolSummary: 'Ejecución de pruebas unitarias',
            BypassSandbox: false,
          },
        },
        lastUserInput: body.lastUserInput || 'Ejecuta los tests del proyecto antes de desplegar',
        stepIdx: 1,
      };

      // 120 segundos para la simulación
      const timeoutId = setTimeout(() => {
        if (pendingRequests.has(fakeId)) {
          pendingRequests.delete(fakeId);
          broadcastSSE('request_timeout', { id: fakeId });
          console.log(`[Simulación] Petición simulada ${fakeId} expirada.`);
        }
      }, TIMEOUT_MS);

      fakeItem.timeoutId = timeoutId;
      fakeItem.resolve = (resData) => {
        console.log(`[Simulación] Petición simulada ${fakeId} resuelta:`, resData);
      };

      pendingRequests.set(fakeId, fakeItem);
      broadcastSSE('new_request', sanitizeRequest(fakeItem));

      return sendJson(res, 200, {
        message: 'Solicitud simulada creada con éxito',
        request: sanitizeRequest(fakeItem),
      });
    }

    // 6. GET /api/events — Canal Server-Sent Events (SSE)
    if (req.method === 'GET' && pathname === '/api/events') {
      res.writeHead(200, {
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-cache',
        'Connection': 'keep-alive',
        'Access-Control-Allow-Origin': '*',
      });

      sseClients.add(res);

      // Enviar saludo inicial y lista de pendientes actuales
      const initialPayload = `event: connected\ndata: ${JSON.stringify({
        message: 'Conectado a Centro de Comandos SSE',
        pending: Array.from(pendingRequests.values()).map(sanitizeRequest),
      })}\n\n`;
      res.write(initialPayload);

      // Latido cada 15 segundos para mantener la conexión viva
      const heartbeat = setInterval(() => {
        try {
          res.write(': heartbeat\n\n');
        } catch (e) {
          clearInterval(heartbeat);
          sseClients.delete(res);
        }
      }, 15000);

      req.on('close', () => {
        clearInterval(heartbeat);
        sseClients.delete(res);
      });
      return;
    }

    // 7. Servir archivos estáticos de la carpeta public/
    if (req.method === 'GET') {
      let relativePath = pathname === '/' ? 'index.html' : pathname.replace(/^\//, '');
      const filePath = path.join(__dirname, 'public', relativePath);

      // Seguridad para evitar path traversal
      if (!filePath.startsWith(path.join(__dirname, 'public'))) {
        res.writeHead(403);
        res.end('Acceso denegado');
        return;
      }

      fs.stat(filePath, (err, stats) => {
        if (err || !stats.isFile()) {
          res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
          res.end('Recurso no encontrado');
          return;
        }

        const ext = path.extname(filePath).toLowerCase();
        const contentTypes = {
          '.html': 'text/html; charset=utf-8',
          '.css': 'text/css; charset=utf-8',
          '.js': 'application/javascript; charset=utf-8',
          '.json': 'application/json; charset=utf-8',
          '.png': 'image/png',
          '.svg': 'image/svg+xml',
          '.ico': 'image/x-icon',
        };

        res.writeHead(200, {
          'Content-Type': contentTypes[ext] || 'application/octet-stream',
          'Content-Length': stats.size,
          'Access-Control-Allow-Origin': '*',
          'Cache-Control': 'no-cache, no-store, must-revalidate',
          'Pragma': 'no-cache',
          'Expires': '0',
        });

        fs.createReadStream(filePath).pipe(res);
      });
      return;
    }

    // Ruta no reconocida
    return sendJson(res, 404, { error: 'Ruta no encontrada' });
  } catch (error) {
    console.error('[Puente] Error interno:', error);
    return sendJson(res, 500, { error: 'Error interno en servidor puente: ' + error.message });
  }
});

server.listen(PORT, HOST, () => {
  console.log('====================================================');
  console.log(` ⌚ Centro de Comandos — Servidor Puente PC Activo `);
  console.log(` Escuchando en: http://127.0.0.1:${PORT}`);
  console.log(` 🔑 TOKEN DE SEGURIDAD (X-Watch-Token):`);
  console.log(`    ${AUTH_TOKEN}`);
  console.log(` ⏱️  Tiempo de espera (Timeout): ${TIMEOUT_MS / 1000} segundos`);
  console.log(' Direcciones IP locales para el Pixel Watch:');
  const ips = getLocalIps();
  if (ips.length === 0) {
    console.log('   (No se detectaron adaptadores de red activos)');
  } else {
    for (const ip of ips) {
      console.log(`   - http://${ip.address}:${PORT} (${ip.interface})`);
    }
  }
  console.log(` Simulador Web: http://127.0.0.1:${PORT}/?token=${AUTH_TOKEN}`);
  console.log('====================================================');
});

// ==========================================
// AUTODESCUBRIMIENTO LAN VIA UDP (Puerto 8766)
// ==========================================
const DISCOVERY_PORT = PORT + 1;
const udpServer = dgram.createSocket('udp4');

udpServer.on('message', (msg, rinfo) => {
  const text = msg.toString('utf8').trim();
  if (text === 'ANTIGRAVITY_DISCOVER') {
    const reply = JSON.stringify({
      port: PORT,
      localIps: getLocalIps(),
      tunnelUrl: getTunnelUrl(),
    });
    const buf = Buffer.from(reply, 'utf8');
    udpServer.send(buf, 0, buf.length, rinfo.port, rinfo.address, () => {});
  }
});

udpServer.on('error', (err) => {
  console.warn('[UDP Discovery] Aviso:', err.message);
});

udpServer.bind(DISCOVERY_PORT, '0.0.0.0', () => {
  console.log(`[UDP Discovery] Escuchando autodescubrimiento LAN en UDP :${DISCOVERY_PORT}`);
});

// Manejo de apagado ordenado
function shutdown() {
  console.log('\n[Puente] Apagando servidor puente...');
  for (const [id, req] of pendingRequests.entries()) {
    try {
      req.resolve({ decision: 'ask', reason: 'Servidor puente apagado' });
    } catch (e) {}
  }
  pendingRequests.clear();
  try {
    udpServer.close();
  } catch (e) {}
  server.close(() => {
    process.exit(0);
  });
}

process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);
