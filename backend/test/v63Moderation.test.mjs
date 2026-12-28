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

describe('v63 Account moderation & appeals routes', () => {
  let mockSupabase;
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
        res.end(JSON.stringify({ id: '11111111-1111-4111-8111-111111111111', email: 'modtest@kruz.app' }));
        return;
      }

      if (url.pathname.startsWith('/rest/v1/rpc/')) {
        const rpcName = url.pathname.slice('/rest/v1/rpc/'.length);
        rpcCalls.push({ rpcName, body: parsedBody });
        if (rpcName === 'am_i_kruz_admin') {
          res.writeHead(200, { 'Content-Type': 'application/json' });
          res.end('true');
          return;
        }
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ ok: true, rpc: rpcName, echoed: parsedBody }));
        return;
      }

      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end('[]');
    });

    await new Promise((resolve) => mockSupabase.listen(0, '127.0.0.1', resolve));
    const mockPort = mockSupabase.address().port;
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
    await new Promise((resolve) => mockSupabase.close(resolve));
  });

  it('forwards GET /v1/account/moderation-status and POST /v1/account/appeal', async () => {
    const statusRes = await fetch(`${apiBase}/v1/account/moderation-status`, {
      headers: { Authorization: 'Bearer user-token' },
    });
    assert.equal(statusRes.status, 200);
    const statusJson = await statusRes.json();
    assert.equal(statusJson.data.rpc, 'get_my_account_moderation_status');

    const appealRes = await fetch(`${apiBase}/v1/account/appeal`, {
      method: 'POST',
      headers: { Authorization: 'Bearer user-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({ message: '  Please review my account suspension carefully.  ' }),
    });
    assert.equal(appealRes.status, 200);
    const appealJson = await appealRes.json();
    assert.equal(appealJson.data.rpc, 'submit_account_appeal');
    assert.equal(appealJson.data.echoed.p_message, 'Please review my account suspension carefully.');
  });

  it('forwards admin appeals list/review and PATCH /v1/admin/users moderation fields', async () => {
    const listRes = await fetch(`${apiBase}/v1/admin/appeals?status=pending`, {
      headers: { Authorization: 'Bearer admin-token' },
    });
    assert.equal(listRes.status, 200);
    const listJson = await listRes.json();
    assert.equal(listJson.data.rpc, 'admin_list_appeals');
    assert.equal(listJson.data.echoed.p_status, 'pending');

    const reviewRes = await fetch(`${apiBase}/v1/admin/appeals/review`, {
      method: 'POST',
      headers: { Authorization: 'Bearer admin-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        appealId: '22222222-2222-4222-8222-222222222222',
        decision: 'approved',
        reviewerNote: 'Restored after review',
      }),
    });
    assert.equal(reviewRes.status, 200);
    const reviewJson = await reviewRes.json();
    assert.equal(reviewJson.data.rpc, 'admin_review_appeal');
    assert.equal(reviewJson.data.echoed.p_decision, 'approved');
    assert.equal(reviewJson.data.echoed.p_reviewer_note, 'Restored after review');

    const patchRes = await fetch(`${apiBase}/v1/admin/users`, {
      method: 'PATCH',
      headers: { Authorization: 'Bearer admin-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({
        userId: '33333333-3333-4333-8333-333333333333',
        accountStatus: 'restricted',
        restrictedUntil: '2027-01-10T00:00:00.000Z',
        restrictionReason: 'Spam warning',
        restrictedFeatures: ['Posting', 'Messaging'],
      }),
    });
    assert.equal(patchRes.status, 200);
    const patchJson = await patchRes.json();
    assert.equal(patchJson.data.rpc, 'admin_update_user');
    assert.equal(patchJson.data.echoed.p_account_status, 'restricted');
    assert.equal(patchJson.data.echoed.p_is_banned, false);
    assert.equal(patchJson.data.echoed.p_restriction_reason, 'Spam warning');
    assert.deepEqual(patchJson.data.echoed.p_restricted_features, ['posting', 'messaging']);
    assert.equal(patchJson.data.echoed.p_restricted_until, '2027-01-10T00:00:00.000Z');
  });
});
