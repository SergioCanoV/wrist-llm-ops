#!/usr/bin/env node
/**
 * Centro de Comandos — Antigravity Global Hook Installer / Uninstaller
 *
 * Registers (or removes with `--uninstall`) the PreToolUse hook inside
 * the user's global Antigravity config (`~/.gemini/config/hooks.json`).
 *
 * Usage:
 *   node install-global-hook.js
 *   node install-global-hook.js --matcher="run_command|write_file|edit_file"
 *   node install-global-hook.js --timeout=130
 *   node install-global-hook.js --uninstall
 */

const fs = require('fs');
const path = require('path');
const os = require('os');

const HOOK_KEY = 'pixel-watch-global-command-center';
const ENV_FILE = path.join(__dirname, '.env');

function loadEnvDefaults() {
  if (!fs.existsSync(ENV_FILE)) return;
  try {
    const content = fs.readFileSync(ENV_FILE, 'utf8');
    for (const line of content.split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith('#')) continue;
      const match = trimmed.match(/^([\w.-]+)\s*=\s*(.*)?$/);
      if (match && process.env[match[1]] === undefined) {
        let val = (match[2] || '').trim();
        if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
          val = val.slice(1, -1);
        }
        process.env[match[1]] = val;
      }
    }
  } catch (e) {}
}

function parseCliArgs(argv) {
  const opts = {
    uninstall: false,
    matcher: null,
    timeoutSec: null,
  };

  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--uninstall' || arg === '-u') {
      opts.uninstall = true;
    } else if (arg.startsWith('--matcher=')) {
      opts.matcher = arg.slice('--matcher='.length).trim();
    } else if (arg === '--matcher' && argv[i + 1]) {
      opts.matcher = argv[++i].trim();
    } else if (arg.startsWith('--timeout=')) {
      opts.timeoutSec = parseInt(arg.slice('--timeout='.length), 10);
    } else if (arg === '--timeout' && argv[i + 1]) {
      opts.timeoutSec = parseInt(argv[++i], 10);
    }
  }
  return opts;
}

function main() {
  loadEnvDefaults();
  const cli = parseCliArgs(process.argv.slice(2));

  const homeDir = process.env.AGY_HOME_OVERRIDE || os.homedir();
  const globalConfigDir = path.join(homeDir, '.gemini', 'config');
  const globalHooksFile = path.join(globalConfigDir, 'hooks.json');
  const hookScript = path.resolve(__dirname, 'hook.js').replace(/\\/g, '/');

  console.log('==========================================================');
  console.log(' Antigravity Global Hook Manager (Wear OS Command Center)');
  console.log('==========================================================');
  console.log(`Target config: ${globalHooksFile}`);

  if (cli.uninstall) {
    if (!fs.existsSync(globalHooksFile)) {
      console.log('[OK] No global hooks.json found. Nothing to uninstall.');
      return;
    }
    try {
      const existing = JSON.parse(fs.readFileSync(globalHooksFile, 'utf8') || '{}');
      if (existing[HOOK_KEY]) {
        delete existing[HOOK_KEY];
        fs.writeFileSync(globalHooksFile, JSON.stringify(existing, null, 2) + '\n', 'utf8');
        console.log(`[OK] Removed "${HOOK_KEY}" from global hooks.json.`);
      } else {
        console.log(`[OK] "${HOOK_KEY}" was not present in global hooks.json.`);
      }
    } catch (err) {
      console.error(`[Error] Could not update ${globalHooksFile}: ${err.message}`);
      process.exit(1);
    }
    return;
  }

  if (!fs.existsSync(hookScript)) {
    console.error(`[Error] Hook script not found at ${hookScript}`);
    process.exit(1);
  }

  if (!fs.existsSync(globalConfigDir)) {
    fs.mkdirSync(globalConfigDir, { recursive: true });
  }

  let hooksData = {};
  if (fs.existsSync(globalHooksFile)) {
    try {
      const raw = fs.readFileSync(globalHooksFile, 'utf8');
      if (raw.trim()) {
        hooksData = JSON.parse(raw);
      }
    } catch (err) {
      console.warn(`[Warn] Existing hooks.json could not be parsed (${err.message}). Rebuilding object.`);
      hooksData = {};
    }
  }

  const matcher = cli.matcher || (process.env.HOOK_MATCHER || 'run_command').trim();
  const defaultTimeoutSec = Math.ceil((parseInt(process.env.HOOK_TIMEOUT_MS, 10) || 120000) / 1000) + 10;
  const timeoutSec = Number.isFinite(cli.timeoutSec) && cli.timeoutSec > 0 ? cli.timeoutSec : defaultTimeoutSec;
  const hookCommand = hookScript.includes(' ') ? `node "${hookScript}"` : `node ${hookScript}`;

  hooksData[HOOK_KEY] = {
    enabled: true,
    PreToolUse: [
      {
        matcher,
        hooks: [
          {
            type: 'command',
            command: hookCommand,
            timeout: timeoutSec,
          },
        ],
      },
    ],
  };

  fs.writeFileSync(globalHooksFile, JSON.stringify(hooksData, null, 2) + '\n', 'utf8');

  console.log('[OK] Global hook installed and enabled:');
  console.log(`     - Key:      ${HOOK_KEY}`);
  console.log(`     - Matcher:  ${matcher}`);
  console.log(`     - Timeout:  ${timeoutSec}s`);
  console.log(`     - Command:  ${hookCommand}`);
  console.log('==========================================================');
}

main();
