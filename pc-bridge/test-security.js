/**
 * Standalone Zero-Trust Security Smoke Test
 * Spawns an isolated bridge server if none is listening on TEST_PORT and verifies 403/200 enforcement.
 */

const { spawn } = require('child_process');
const http = require('http');
const path = require('path');
const assert = require('assert');

const PORT = 18798;
const TOKEN = 'fedcba9876543210fedcba9876543210';

function makeRequest(urlPath, headers = {}) {
  return new Promise((resolve, reject) => {
    const req = http.request({
      hostname: '127.0.0.1',
      port: PORT,
      path: urlPath,
      method: 'GET',
      headers,
      timeout: 3000,
    }, (res) => {
      let data = '';
      res.on('data', (c) => { data += c; });
      res.on('end', () => resolve({ status: res.statusCode, data }));
    });
    req.on('error', reject);
    req.on('timeout', () => { req.destroy(); reject(new Error('timeout')); });
    req.end();
  });
}

async function main() {
  const srv = spawn(process.execPath, [path.join(__dirname, 'server.js')], {
    env: { ...process.env, PORT: String(PORT), HOST: '127.0.0.1', WATCH_AUTH_TOKEN: TOKEN },
    stdio: 'ignore',
  });

  await new Promise((r) => setTimeout(r, 800));

  try {
    const r1 = await makeRequest('/api/pending');
    assert.strictEqual(r1.status, 403, 'Missing token must return 403');
    console.log('[PASS] Missing token -> 403 Forbidden');

    const r2 = await makeRequest('/api/status', { 'X-Watch-Token': 'invalid' });
    assert.strictEqual(r2.status, 403, 'Invalid token must return 403');
    console.log('[PASS] Invalid token -> 403 Forbidden');

    const r3 = await makeRequest('/api/status', { 'X-Watch-Token': TOKEN });
    assert.strictEqual(r3.status, 200, 'Valid X-Watch-Token must return 200');
    console.log('[PASS] Valid X-Watch-Token -> 200 OK');

    const r4 = await makeRequest(`/api/status?token=${TOKEN}`);
    assert.strictEqual(r4.status, 200, 'Valid ?token= query must return 200');
    console.log('[PASS] Valid ?token= query -> 200 OK');
  } finally {
    srv.kill('SIGINT');
  }
}

main().catch((err) => {
  console.error('[FAIL]', err);
  process.exit(1);
});
