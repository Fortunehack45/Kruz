import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import net from 'node:net';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const backendDir = path.resolve(__dirname, '..');

function getFreePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.unref();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const { port } = srv.address();
      srv.close((err) => (err ? reject(err) : resolve(port)));
    });
  });
}

describe('Backend HTTP route forwarding & push dispatch', () => {
  let mockSupabase;
  let mockPort;
  let serverProc;
  let apiBase;
  const rpcCalls = [];

  before(async () => {
    mockSupabase = http.createServer(async (req, res) => {
      const url = new URL(req.url || '/', 'http://127.0.0.1');
      let bodyText = '';
      for await (const chunk of req) bodyText += chunk;
      const parsedBody = bodyText ? JSON.parse(bodyText) : {};

      if (url.pathname === '/auth/v1/user') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ id: '11111111-1111-4111-8111-111111111111', email: 'test@kruz.app' }));
        return;
      }

      if (url.pathname.startsWith('/rest/v1/rpc/')) {
        const rpcName = url.pathname.slice('/rest/v1/rpc/'.length);
        rpcCalls.push({ rpcName, body: parsedBody });
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ ok: true, rpc: rpcName, echoed: parsedBody }));
        return;
      }

      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end('[]');
    });

    await new Promise((resolve) => mockSupabase.listen(0, '127.0.0.1', resolve));
    mockPort = mockSupabase.address().port;
    const apiPort = await getFreePort();
    apiBase = `http://127.0.0.1:${apiPort}`;

    serverProc = spawn(process.execPath, ['src/server.mjs'], {
      cwd: backendDir,
      env: {
        ...process.env,
        PORT: String(apiPort),
        SUPABASE_URL: `http://127.0.0.1:${mockPort}`,
        SUPABASE_ANON_KEY: 'test-anon-key',
        SUPABASE_SERVICE_ROLE_KEY: 'test-service-key',
        KRUZ_PUSH_WEBHOOK_SECRET: 'test-webhook-secret',
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    });

    await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => reject(new Error('Backend startup timed out')), 10000);
      let stdout = '';
      let stderr = '';
      serverProc.stdout.on('data', (chunk) => {
        stdout += chunk.toString();
        if (stdout.includes('kruz-backend listening')) {
          clearTimeout(timeout);
          resolve();
        }
      });
      serverProc.stderr.on('data', (chunk) => {
        stderr += chunk.toString();
      });
      serverProc.once('exit', (code) => {
        clearTimeout(timeout);
        reject(new Error(`Backend exited early (${code}): ${stderr}`));
      });
    });
  });

  after(async () => {
    if (serverProc && !serverProc.killed) {
      serverProc.kill('SIGTERM');
      await new Promise((resolve) => {
        serverProc.once('exit', resolve);
        setTimeout(resolve, 1500);
      });
    }
    if (mockSupabase) {
      await new Promise((resolve) => mockSupabase.close(resolve));
    }
  });

  it('POST /v1/calls forwards p_conversation_id to create_call RPC', async () => {
    rpcCalls.length = 0;
    const convId = '22222222-2222-4222-8222-222222222222';
    const res = await fetch(`${apiBase}/v1/calls`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer test-user-jwt',
      },
      body: JSON.stringify({
        callType: 'video',
        title: 'Squad Sync',
        inviteeIds: [],
        conversationId: convId,
      }),
    });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.equal(json.ok, true);
    const callRpc = rpcCalls.find((c) => c.rpcName === 'create_call');
    assert.ok(callRpc, 'create_call RPC should be invoked');
    assert.equal(callRpc.body.p_call_type, 'video');
    assert.equal(callRpc.body.p_title, 'Squad Sync');
    assert.equal(callRpc.body.p_conversation_id, convId);
    assert.deepEqual(callRpc.body.p_invitee_ids, []);
  });

  it('POST /v1/engagements/toggle forwards p_note (both present and null) to toggle_post_engagement RPC', async () => {
    rpcCalls.length = 0;
    const postId = '33333333-3333-4333-8333-333333333333';

    const withNoteRes = await fetch(`${apiBase}/v1/engagements/toggle`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer test-user-jwt',
      },
      body: JSON.stringify({
        postId,
        kind: 'repost',
        note: 'Must watch this!',
      }),
    });
    assert.equal(withNoteRes.status, 200);

    const noNoteRes = await fetch(`${apiBase}/v1/engagements/toggle`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer test-user-jwt',
      },
      body: JSON.stringify({
        postId,
        kind: 'repost',
      }),
    });
    assert.equal(noNoteRes.status, 200);

    const engCalls = rpcCalls.filter((c) => c.rpcName === 'toggle_post_engagement');
    assert.equal(engCalls.length, 2);
    assert.equal(engCalls[0].body.p_post_id, postId);
    assert.equal(engCalls[0].body.p_kind, 'repost');
    assert.equal(engCalls[0].body.p_note, 'Must watch this!');
    assert.equal(engCalls[1].body.p_note, null);
  });

  it('GET /v1/push/health and POST /v1/internal/push-dispatch enforce webhook secret', async () => {
    const healthRes = await fetch(`${apiBase}/v1/push/health`);
    assert.equal(healthRes.status, 200);
    const health = await healthRes.json();
    assert.equal(health.ok, true);
    assert.equal(typeof health.fcmConfigured, 'boolean');
    assert.equal(health.supabaseConfigured, true);
    assert.equal(health.webhookSecretConfigured, true);

    const unauthRes = await fetch(`${apiBase}/v1/internal/push-dispatch`, {
      method: 'POST',
      headers: { 'x-kruz-webhook-secret': 'wrong-secret' },
    });
    assert.equal(unauthRes.status, 401);

    const authRes = await fetch(`${apiBase}/v1/internal/push-dispatch`, {
      method: 'POST',
      headers: { 'x-kruz-webhook-secret': 'test-webhook-secret' },
    });
    assert.equal(authRes.status, 200);
    const authJson = await authRes.json();
    assert.equal(authJson.dispatched, true);
  });
});
