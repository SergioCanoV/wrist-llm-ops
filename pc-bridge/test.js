/**
 * Automated Test Suite for pc-bridge (server.js, hook.js, UDP discovery & install-global-hook.js)
 * Zero external dependencies — spawns an isolated server instance on an ephemeral test port.
 */

const { spawn, execFileSync } = require('child_process');
const http = require('http');
const dgram = require('dgram');
const fs = require('fs');
const os = require('os');
const path = require('path');
const assert = require('assert');

const TEST_PORT = 18799;
const TEST_TOKEN = '0123456789abcdef0123456789abcdef';

function logTest(name, passed, detail = '') {
  const icon = passed ? '[PASS]' : '[FAIL]';
  console.log(`${icon} ${name}${detail ? ` (${detail})` : ''}`);
}

function runHookWithStdin(payload, env = {}) {
  return new Promise((resolve) => {
    const hookPath = path.join(__dirname, 'hook.js');
    const child = spawn(process.execPath, [hookPath], {
      env: {
        ...process.env,
        WATCH_AUTH_TOKEN: TEST_TOKEN,
        HOOK_MATCHER: 'run_command',
        WATCH_FILTER_READONLY: '1',
        ...env,
      },
      stdio: ['pipe', 'pipe', 'pipe'],
    });

    let stdout = '';
    let stderr = '';

    child.stdout.on('data', (d) => { stdout += d.toString(); });
    child.stderr.on('data', (d) => { stderr += d.toString(); });

    child.on('close', (code) => {
      let parsed = null;
      try {
        parsed = JSON.parse(stdout.trim());
      } catch (e) {}
      resolve({ code, stdout: stdout.trim(), stderr: stderr.trim(), parsed });
    });

    child.stdin.write(JSON.stringify(payload));
    child.stdin.end();
  });
}

function requestHttp(method, urlPath, body = null, headers = {}, port = TEST_PORT) {
  return new Promise((resolve, reject) => {
    const postData = body ? JSON.stringify(body) : '';
    const reqHeaders = {
      'Content-Type': 'application/json',
      'Content-Length': Buffer.byteLength(postData),
      ...headers,
    };

    const req = http.request({
      hostname: '127.0.0.1',
      port,
      path: urlPath,
      method,
      headers: reqHeaders,
      timeout: 5000,
    }, (res) => {
      let data = '';
      res.on('data', (c) => { data += c; });
      res.on('end', () => {
        try {
          resolve({ status: res.statusCode, body: JSON.parse(data), raw: data });
        } catch (e) {
          resolve({ status: res.statusCode, body: null, raw: data });
        }
      });
    });

    req.on('error', reject);
    req.on('timeout', () => { req.destroy(); reject(new Error('HTTP timeout')); });
    if (postData) req.write(postData);
    req.end();
  });
}

function probeUdpDiscovery(udpPort) {
  return new Promise((resolve, reject) => {
    const client = dgram.createSocket('udp4');
    const timer = setTimeout(() => {
      client.close();
      reject(new Error('UDP discovery timeout'));
    }, 2500);

    client.on('message', (msg) => {
      clearTimeout(timer);
      client.close();
      resolve(JSON.parse(msg.toString('utf8')));
    });

    const payload = Buffer.from('ANTIGRAVITY_DISCOVER', 'utf8');
    client.send(payload, 0, payload.length, udpPort, '127.0.0.1', (err) => {
      if (err) {
        clearTimeout(timer);
        client.close();
        reject(err);
      }
    });
  });
}

async function runTests() {
  console.log('==========================================================');
  console.log(' CENTRO DE COMANDOS — AUTOMATED TEST SUITE');
  console.log('==========================================================\n');

  // 1. Golden Rule: Offline bridge must never freeze Antigravity -> returns {"decision":"ask"} with exit 0
  const fallbackResult = await runHookWithStdin(
    {
      toolCall: { name: 'run_command', args: { CommandLine: 'npm run deploy' } },
      lastUserInput: 'Deploy app',
    },
    { BRIDGE_PORT: '59998' }
  );
  const fallbackOk = fallbackResult.code === 0 && fallbackResult.parsed?.decision === 'ask';
  logTest('Golden Rule: Offline server returns {"decision":"ask"} (exit 0)', fallbackOk, fallbackResult.stdout);
  assert.strictEqual(fallbackOk, true);

  // 2. Smart Hook Filtering: non-matched tools & read-only commands auto-allow immediately
  const writeAutoAllow = await runHookWithStdin(
    { toolCall: { name: 'write_file', args: { Path: 'foo.txt' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(writeAutoAllow.parsed?.decision, 'allow');
  logTest('Tool Filter: Non-matched tool (write_file) auto-allows cleanly', true);

  const readOnlyAutoAllow = await runHookWithStdin(
    { toolCall: { name: 'run_command', args: { CommandLine: 'Get-ChildItem -Path src | Select-Object Name; git status' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(readOnlyAutoAllow.parsed?.decision, 'allow');
  logTest('Read-Only Filter: Safe inspection pipeline auto-allows without watch prompt', true);

  const unsafeRedirectCheck = await runHookWithStdin(
    { toolCall: { name: 'run_command', args: { CommandLine: 'echo pwned > evil.txt' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(unsafeRedirectCheck.parsed?.decision, 'ask');
  logTest('Read-Only Filter: Blocks file redirection (>) from auto-allow', true);

  const safeLocalCurl1 = await runHookWithStdin(
    { toolCall: { name: 'run_command', args: { CommandLine: 'curl.exe -s http://localhost:3000/docs/projects.md' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(safeLocalCurl1.parsed?.decision, 'allow');

  const safeLocalCurl2 = await runHookWithStdin(
    { toolCall: { name: 'run_command', args: { CommandLine: 'curl.exe -sS "http://127.0.0.1:4321/api/learning-index.json?a=1&b=2"' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(safeLocalCurl2.parsed?.decision, 'allow');
  logTest('Read-Only Filter: Local loopback GET curl (docs/api & quoted query) auto-allows cleanly', true);

  const unsafeCurlPost = await runHookWithStdin(
    { toolCall: { name: 'run_command', args: { CommandLine: 'curl.exe -X POST http://127.0.0.1:8765/api/respond -d "{}"' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(unsafeCurlPost.parsed?.decision, 'ask');

  const unsafeCurlOutput = await runHookWithStdin(
    { toolCall: { name: 'run_command', args: { CommandLine: 'curl.exe -o dump.json http://localhost:3000/api/learning-index.json' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(unsafeCurlOutput.parsed?.decision, 'ask');

  const unsafeCurlExternal = await runHookWithStdin(
    { toolCall: { name: 'run_command', args: { CommandLine: 'curl.exe https://example.com/secret' } } },
    { BRIDGE_PORT: '59998' }
  );
  assert.strictEqual(unsafeCurlExternal.parsed?.decision, 'ask');
  logTest('Read-Only Filter: Blocks mutating, file-writing & external curl commands', true);

  // 3. Start isolated bridge server instance
  const serverPath = path.join(__dirname, 'server.js');
  const serverProcess = spawn(process.execPath, [serverPath], {
    env: {
      ...process.env,
      PORT: String(TEST_PORT),
      HOST: '127.0.0.1',
      WATCH_AUTH_TOKEN: TEST_TOKEN,
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  });

  await new Promise((r) => setTimeout(r, 900));

  const authHeader = { 'X-Watch-Token': TEST_TOKEN };

  try {
    // 4. Zero-Trust Auth Tests (403 without token / wrong token, 200 with valid header or query param)
    const unauthRes = await requestHttp('GET', '/api/pending');
    assert.strictEqual(unauthRes.status, 403);
    logTest('Zero-Trust: Rejects unauthenticated /api/pending with 403 Forbidden', true);

    const badTokenRes = await requestHttp('GET', '/api/status', null, { 'X-Watch-Token': 'wrong_token' });
    assert.strictEqual(badTokenRes.status, 403);
    logTest('Zero-Trust: Rejects invalid X-Watch-Token with 403 Forbidden', true);

    const statusRes = await requestHttp('GET', '/api/status', null, authHeader);
    assert.strictEqual(statusRes.status, 200);
    assert.strictEqual(statusRes.body?.status, 'online');
    logTest('Zero-Trust: Accepts valid X-Watch-Token on /api/status (200 OK)', true);

    const queryAuthRes = await requestHttp('GET', `/api/status?token=${TEST_TOKEN}`);
    assert.strictEqual(queryAuthRes.status, 200);
    logTest('Zero-Trust: Accepts ?token= query parameter for SSE compatibility', true);

    const webSimRes = await requestHttp('GET', '/');
    assert.strictEqual(webSimRes.status, 200);
    logTest('Web Simulator: Serves static UI on GET / (200 OK)', true);

    // 5. UDP LAN Auto-Discovery
    const udpReply = await probeUdpDiscovery(TEST_PORT + 1);
    assert.strictEqual(udpReply.port, TEST_PORT);
    logTest('UDP Auto-Discovery: Responds to ANTIGRAVITY_DISCOVER on port + 1', true);

    // 6. Simulate + Deny with Voice Reason
    const simRes = await requestHttp('POST', '/api/simulate', { command: 'docker compose up -d' }, authHeader);
    assert.strictEqual(simRes.status, 200);
    const simId = simRes.body.request.id;

    const pendingRes = await requestHttp('GET', '/api/pending', null, authHeader);
    assert.strictEqual(pendingRes.status, 200);
    assert.ok(pendingRes.body.count >= 1);

    const denyRes = await requestHttp('POST', '/api/respond', {
      id: simId,
      decision: 'deny',
      reason: 'Use staging environment first',
    }, authHeader);
    assert.strictEqual(denyRes.status, 200);
    assert.strictEqual(denyRes.body.decision, 'deny');
    logTest('API Lifecycle: /api/simulate -> /api/pending -> /api/respond (deny)', true);

    // 7. Full E2E Hook -> Bridge -> Watch Approval -> Hook stdout
    const hookPromise = runHookWithStdin(
      {
        conversationId: 'conv-e2e-test',
        workspacePaths: ['/workspace/demo'],
        toolCall: { name: 'run_command', args: { CommandLine: 'npm run migrate:prod' } },
        lastUserInput: 'Run production migration',
      },
      { BRIDGE_PORT: String(TEST_PORT) }
    );

    await new Promise((r) => setTimeout(r, 350));

    const currentPending = await requestHttp('GET', '/api/pending', null, authHeader);
    assert.strictEqual(currentPending.body.count, 1);
    const activeReqId = currentPending.body.pending[0].id;

    await requestHttp('POST', '/api/respond', {
      id: activeReqId,
      decision: 'allow',
      reason: 'Approved from Wear OS',
    }, authHeader);

    const hookEnd = await hookPromise;
    assert.strictEqual(hookEnd.code, 0);
    assert.strictEqual(hookEnd.parsed?.decision, 'allow');
    logTest('Full E2E Lifecycle: hook.js -> server.js -> watch allow -> stdout allow', true);

    // 8. Global Hook Installer CLI (--matcher & --uninstall) in isolated temp directory
    const tempHome = fs.mkdtempSync(path.join(os.tmpdir(), 'agy-hook-test-'));
    const installerPath = path.join(__dirname, 'install-global-hook.js');
    try {
      execFileSync(process.execPath, [installerPath, '--matcher=run_command|write_file', '--timeout=95'], {
        env: { ...process.env, AGY_HOME_OVERRIDE: tempHome },
        stdio: 'ignore',
      });
      const hooksJsonPath = path.join(tempHome, '.gemini', 'config', 'hooks.json');
      const installedJson = JSON.parse(fs.readFileSync(hooksJsonPath, 'utf8'));
      const entry = installedJson['pixel-watch-global-command-center'];
      assert.strictEqual(entry.enabled, true);
      assert.strictEqual(entry.PreToolUse[0].matcher, 'run_command|write_file');
      assert.strictEqual(entry.PreToolUse[0].hooks[0].timeout, 95);

      execFileSync(process.execPath, [installerPath, '--uninstall'], {
        env: { ...process.env, AGY_HOME_OVERRIDE: tempHome },
        stdio: 'ignore',
      });
      const afterUninstall = JSON.parse(fs.readFileSync(hooksJsonPath, 'utf8'));
      assert.strictEqual(afterUninstall['pixel-watch-global-command-center'], undefined);
      logTest('Global Hook CLI: --matcher, --timeout, and --uninstall verified', true);
    } finally {
      fs.rmSync(tempHome, { recursive: true, force: true });
    }

    console.log('\n==========================================================');
    console.log(' ALL TESTS PASSED (100%)');
    console.log('==========================================================');
  } finally {
    serverProcess.kill('SIGINT');
  }
}

runTests().catch((err) => {
  console.error('\n[FATAL] Test suite failed:', err);
  process.exit(1);
});
