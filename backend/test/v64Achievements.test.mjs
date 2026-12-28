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

describe('v64 Achievements routes', () => {
  let mockSupabase;
  let serverProc;
  let apiBase;
  const calls = [];

  before(async () => {
    mockSupabase = http.createServer(async (req, res) => {
      const url = new URL(req.url || '/', 'http://127.0.0.1');
      let bodyText = '';
      for await (const chunk of req) bodyText += chunk;
      const parsedBody = bodyText ? JSON.parse(bodyText) : {};
      calls.push({ path: url.pathname, body: parsedBody, auth: req.headers.authorization || '' });

      if (url.pathname === '/auth/v1/user') {
        if ((req.headers.authorization || '').includes('bad')) {
          res.writeHead(401, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ error: 'unauthorized' }));
          return;
        }
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ id: '22222222-2222-4222-8222-222222222222', email: 'ach@kruz.app' }));
        return;
      }

      if (url.pathname === '/rest/v1/achievements') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify([{ slug: 'freshman', difficulty: 'starter', difficulty_rank: 1 }]));
        return;
      }

      if (url.pathname.startsWith('/rest/v1/rpc/')) {
        const rpcName = url.pathname.slice('/rest/v1/rpc/'.length);
        if (rpcName === 'am_i_kruz_admin') {
          const isAdmin = (req.headers.authorization || '').includes('admin-token');
          res.writeHead(200, { 'Content-Type': 'application/json' });
          res.end(isAdmin ? 'true' : 'false');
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
      serverProc.stderr.on('data', (chunk) => { stderr += chunk.toString(); });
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

  it('serves catalog, summary, and profile endpoints', async () => {
    const cat = await fetch(`${apiBase}/v1/achievements/catalog`);
    assert.equal(cat.status, 200);
    const catJson = await cat.json();
    assert.equal(catJson.ok, true);
    assert.equal(catJson.items[0].slug, 'freshman');

    const sum = await fetch(`${apiBase}/v1/achievements/summary?handle=@fortune`);
    assert.equal(sum.status, 200);
    const sumJson = await sum.json();
    assert.equal(sumJson.data.echoed.p_handle, 'fortune');

    const prof = await fetch(`${apiBase}/v1/achievements/profile?handle=fortune`, {
      headers: { Authorization: 'Bearer user-token' },
    });
    assert.equal(prof.status, 200);
    const profJson = await prof.json();
    assert.equal(profJson.data.rpc, 'list_profile_achievements');
  });

  it('guards pin, recompute, and admin grant endpoints', async () => {
    const unauth = await fetch(`${apiBase}/v1/achievements/pin`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ slug: 'og_member' }),
    });
    assert.equal(unauth.status, 401);

    const pin = await fetch(`${apiBase}/v1/achievements/pin`, {
      method: 'POST',
      headers: { Authorization: 'Bearer user-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({ slug: 'og_member' }),
    });
    assert.equal(pin.status, 200);
    const pinJson = await pin.json();
    assert.equal(pinJson.data.echoed.p_slug, 'og_member');

    const nonAdmin = await fetch(`${apiBase}/v1/admin/achievements/grant`, {
      method: 'POST',
      headers: { Authorization: 'Bearer user-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({ userId: 'u1', slug: 'og_member' }),
    });
    assert.equal(nonAdmin.status, 403);

    const admin = await fetch(`${apiBase}/v1/admin/achievements/grant`, {
      method: 'POST',
      headers: { Authorization: 'Bearer admin-token', 'Content-Type': 'application/json' },
      body: JSON.stringify({ userId: 'u1', slug: 'og_member', reason: 'Launch cohort' }),
    });
    assert.equal(admin.status, 200);
    const adminJson = await admin.json();
    assert.equal(adminJson.data.rpc, 'admin_grant_achievement');
  });
});
