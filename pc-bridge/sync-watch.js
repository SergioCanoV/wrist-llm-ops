#!/usr/bin/env node
/**
 * Centro de Comandos — Cross-Platform ADB Watch Configurator (Windows / macOS / Linux)
 *
 * Automatically detects `adb`, reads `WATCH_AUTH_TOKEN` from `pc-bridge/.env`,
 * detects the host's primary LAN IPv4 address, reads `pc-bridge/.tunnel_url` (if active),
 * and pushes configuration to any connected Wear OS watch via `com.antigravity.wear.SET_CONFIG`.
 *
 * Usage:
 *   node sync-watch.js
 *   node sync-watch.js --url="https://example.trycloudflare.com"
 *   node sync-watch.js --serial="192.168.1.50:42135"
 */

const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { execFileSync } = require('child_process');

const ENV_FILE = path.join(__dirname, '.env');
const TUNNEL_FILE = path.join(__dirname, '.tunnel_url');
const REPO_ROOT = path.resolve(__dirname, '..');

function loadOrCreateToken() {
  let envMap = {};
  let rawContent = '';

  if (fs.existsSync(ENV_FILE)) {
    rawContent = fs.readFileSync(ENV_FILE, 'utf8');
    for (const line of rawContent.split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith('#')) continue;
      const m = trimmed.match(/^([\w.-]+)\s*=\s*(.*)?$/);
      if (m) {
        let val = (m[2] || '').trim();
        if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
          val = val.slice(1, -1);
        }
        envMap[m[1]] = val;
      }
    }
  }

  let token = (process.env.WATCH_AUTH_TOKEN || envMap.WATCH_AUTH_TOKEN || '').trim();
  if (token.length < 16) {
    token = crypto.randomBytes(16).toString('hex');
    const sep = rawContent && !rawContent.endsWith('\n') ? '\n' : '';
    fs.writeFileSync(ENV_FILE, `${rawContent}${sep}WATCH_AUTH_TOKEN=${token}\n`, 'utf8');
    console.log('[Security] Generated new WATCH_AUTH_TOKEN in pc-bridge/.env');
  }
  return token;
}

function getPrimaryLanIp() {
  const interfaces = os.networkInterfaces();
  const candidates = [];
  for (const name of Object.keys(interfaces)) {
    for (const iface of interfaces[name] || []) {
      if (iface.family === 'IPv4' && !iface.internal && !iface.address.startsWith('169.254.')) {
        candidates.push(iface.address);
      }
    }
  }
  return (
    candidates.find((ip) => ip.startsWith('192.168.') || ip.startsWith('10.') || /^172\.(1[6-9]|2\d|3[01])\./.test(ip)) ||
    candidates[0] ||
    ''
  );
}

function findAdbExecutable() {
  const isWin = process.platform === 'win32';
  const exe = isWin ? 'adb.exe' : 'adb';
  const home = os.homedir();

  const candidates = [
    process.env.ADB_PATH,
    process.env.ANDROID_HOME ? path.join(process.env.ANDROID_HOME, 'platform-tools', exe) : null,
    process.env.ANDROID_SDK_ROOT ? path.join(process.env.ANDROID_SDK_ROOT, 'platform-tools', exe) : null,
  ];

  // Search system PATH
  const pathDirs = (process.env.PATH || '').split(path.delimiter).filter(Boolean);
  for (const dir of pathDirs) {
    candidates.push(path.join(dir, exe));
  }

  // Standard OS SDK locations + repo-local .tools
  if (isWin) {
    if (process.env.LOCALAPPDATA) {
      candidates.push(path.join(process.env.LOCALAPPDATA, 'Android', 'Sdk', 'platform-tools', 'adb.exe'));
    }
    candidates.push('C:\\Android\\Sdk\\platform-tools\\adb.exe');
    candidates.push('C:\\Program Files (x86)\\Android\\android-sdk\\platform-tools\\adb.exe');
  } else if (process.platform === 'darwin') {
    candidates.push(path.join(home, 'Library', 'Android', 'sdk', 'platform-tools', 'adb'));
    candidates.push('/opt/homebrew/bin/adb');
    candidates.push('/usr/local/bin/adb');
  } else {
    candidates.push(path.join(home, 'Android', 'Sdk', 'platform-tools', 'adb'));
    candidates.push('/usr/lib/android-sdk/platform-tools/adb');
    candidates.push('/usr/bin/adb');
  }
  candidates.push(path.join(REPO_ROOT, '.tools', 'platform-tools', exe));

  for (const candidate of candidates) {
    if (candidate && fs.existsSync(candidate)) {
      return candidate;
    }
  }
  return null;
}

function parseArgs(argv) {
  const opts = { url: null, ip: null, serial: null };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a.startsWith('--url=')) opts.url = a.slice(6).trim();
    else if (a === '--url' && argv[i + 1]) opts.url = argv[++i].trim();
    else if (a.startsWith('--ip=')) opts.ip = a.slice(5).trim();
    else if (a === '--ip' && argv[i + 1]) opts.ip = argv[++i].trim();
    else if (a.startsWith('--serial=')) opts.serial = a.slice(9).trim();
    else if ((a === '--serial' || a === '-s') && argv[i + 1]) opts.serial = argv[++i].trim();
  }
  return opts;
}

function main() {
  const cli = parseArgs(process.argv.slice(2));
  const token = loadOrCreateToken();
  const lanIp = cli.ip || getPrimaryLanIp();

  let tunnelUrl = cli.url || '';
  if (!tunnelUrl && fs.existsSync(TUNNEL_FILE)) {
    const saved = fs.readFileSync(TUNNEL_FILE, 'utf8').trim();
    if (saved.startsWith('https://')) {
      tunnelUrl = saved;
    }
  }

  const adb = findAdbExecutable();
  if (!adb) {
    console.warn('[sync-watch] ADB executable not found in PATH or Android SDK.');
    console.warn('             Install Android Platform-Tools or set ADB_PATH.');
    process.exit(1);
  }

  let devicesOut = '';
  try {
    devicesOut = execFileSync(adb, ['devices'], { encoding: 'utf8' });
  } catch (err) {
    console.error(`[sync-watch] Failed running adb devices: ${err.message}`);
    process.exit(1);
  }

  const onlineSerials = devicesOut
    .split(/\r?\n/)
    .slice(1)
    .map((l) => l.trim())
    .filter((l) => /^(\S+)\s+device$/.test(l))
    .map((l) => l.split(/\s+/)[0]);

  if (onlineSerials.length === 0) {
    console.log('[sync-watch] No active ADB device attached right now.');
    console.log('             Connect your watch first: adb connect <WATCH_IP>:<PORT>');
    process.exit(0);
  }

  const targetSerials = cli.serial ? [cli.serial] : onlineSerials;

  for (const serial of targetSerials) {
    const baseArgs = ['-s', serial, 'shell', 'am', 'broadcast', '-a', 'com.antigravity.wear.SET_CONFIG', '--es', 'token', token];
    if (lanIp) {
      baseArgs.push('--es', 'ip', lanIp);
    }
    if (tunnelUrl) {
      baseArgs.push('--es', 'url', tunnelUrl);
    }

    for (const pkg of ['com.antigravity.wear.debug', 'com.antigravity.wear', null]) {
      const cmdArgs = pkg ? [...baseArgs, '-p', pkg] : baseArgs;
      try {
        execFileSync(adb, cmdArgs, { stdio: 'ignore' });
      } catch (e) {}
    }

    console.log(`[sync-watch] Synced configuration to ${serial}:`);
    console.log(`             - LAN IP:     ${lanIp || '(none detected)'}`);
    console.log(`             - Tunnel URL: ${tunnelUrl || '(not active — using LAN Wi-Fi)'}`);
    console.log(`             - Token:      ${token.slice(0, 8)}... (32 chars)`);
  }
}

main();
