import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import net from 'node:net';
import crypto from 'node:crypto';
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import {
  computeAffinityV16,
  getEngineVersion,
  initWasmEngine,
  rankForYou,
  rankReels,
  rankSquads,
  rankStories,
} from '../src/wasmEngine.mjs';
import { verifyBearerUser, clearBearerCache } from '../src/supabaseClient.mjs';
import { drainPushOutboxNow } from '../src/fcmPush.mjs';
import { runDraftRemindersTick, runScheduledPublishTick } from '../src/schedulerWorker.mjs';
import { fetchWithSafeRedirects, isSafePublicHostname } from '../src/ogRenderer.mjs';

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

function b64u(buf) {
  return Buffer.from(buf).toString('base64').replace(/=/g, '').replace(/\+/g, '-').replace(/\//g, '_');
}

function signEs256Jwt(payloadObj, privateKey, kid = 'k1') {
  const header = b64u(JSON.stringify({ alg: 'ES256', typ: 'JWT', kid }));
  const payload = b64u(JSON.stringify(payloadObj));
  const input = `${header}.${payload}`;
  const sig = crypto.sign('sha256', Buffer.from(input), { key: privateKey, dsaEncoding: 'ieee-p1363' });
  return `${input}.${b64u(sig)}`;
}

describe('v1.6 Feed Ranking Cases 1-3 (WASM Engine)', () => {
  before(async () => {
    await initWasmEngine();
  });

  it('Case 1: Dwell vs fast-skip & smooth 1.5s boundary continuity', () => {
    assert.ok(getEngineVersion() >= 160);
    const base = { likes: 5, replies: 1, reposts: 1, views: 100, ageHours: 2, affinity: 1.0, negSignals: 0 };

    const [resA, res16, res15, res14] = [
      rankForYou([{ ...base, id: 'A', dwellSecs: 12.0, skips: 0 }])[0],
      rankForYou([{ ...base, id: '16', dwellSecs: 1.6, skips: 0 }])[0],
      rankForYou([{ ...base, id: '15', dwellSecs: 1.5, skips: 0 }])[0],
      rankForYou([{ ...base, id: '14', dwellSecs: 1.4, skips: 3 }])[0],
    ];
    assert.ok(resA.score > res16.score, `expected A(${resA.score}) > 1.6s(${res16.score})`);
    assert.ok(res16.score >= res15.score, `expected 1.6s(${res16.score}) >= 1.5s(${res15.score})`);
    assert.ok(res15.score > res14.score, `expected 1.5s(${res15.score}) > 1.4s(${res14.score})`);

    // Zero discontinuity jump across 1.49 -> 1.50 -> 1.60 with skips=1
    const s149 = rankForYou([{ ...base, id: 'c1', dwellSecs: 1.49, skips: 1 }])[0].score;
    const s150 = rankForYou([{ ...base, id: 'c2', dwellSecs: 1.50, skips: 1 }])[0].score;
    const s160 = rankForYou([{ ...base, id: 'c3', dwellSecs: 1.60, skips: 1 }])[0].score;
    assert.ok(s160 > s150 && s150 > s149, `expected strict monotonic continuity: ${s149} < ${s150} < ${s160}`);
    assert.ok(Math.abs(s150 - s149) < 0.05, `discontinuity jump at 1.5s: ${s149} -> ${s150}`);
  });

  it('Case 2: Author diversity decay 0.62^c interleaves authorB ahead of authorA 3rd-5th posts', () => {
    const items = [
      { id: 'a1', authorKey: 'authorA', likes: 90, replies: 5, views: 200, ageHours: 1, dwellSecs: 6 },
      { id: 'a2', authorKey: 'authorA', likes: 85, replies: 5, views: 200, ageHours: 1, dwellSecs: 6 },
      { id: 'a3', authorKey: 'authorA', likes: 80, replies: 5, views: 200, ageHours: 1, dwellSecs: 6 },
      { id: 'a4', authorKey: 'authorA', likes: 75, replies: 5, views: 200, ageHours: 1, dwellSecs: 6 },
      { id: 'a5', authorKey: 'authorA', likes: 70, replies: 5, views: 200, ageHours: 1, dwellSecs: 6 },
      { id: 'b1', authorKey: 'authorB', likes: 62, replies: 5, views: 200, ageHours: 1, dwellSecs: 6 },
      { id: 'b2', authorKey: 'authorB', likes: 58, replies: 5, views: 200, ageHours: 1, dwellSecs: 6 },
    ];
    const ranked = rankForYou(items);
    const ids = ranked.map((r) => r.item.id);
    assert.equal(ids[0], 'a1');
    const b1Idx = ids.indexOf('b1');
    const a3Idx = ids.indexOf('a3');
    assert.ok(b1Idx < a3Idx, `expected b1 (${b1Idx}) ahead of a3 (${a3Idx}): ${ids.join(',')}`);
  });

  it('Case 3: Affinity v1.6, Reels v1.6, Squads v1.6, and Stories > 200 batch', () => {
    const hi = computeAffinityV16({
      isFollowing: 1,
      campusMatch: 1,
      interestOverlap: 1.5,
      authorDwellSecs: 25,
      authorSkips: 0,
      authorEngagements: 4,
      topicWeight: 1.2,
    });
    const lo = computeAffinityV16({
      isFollowing: 0,
      campusMatch: 0,
      interestOverlap: 0,
      authorDwellSecs: 0.5,
      authorSkips: 5,
      authorEngagements: 0,
      topicWeight: -0.8,
    });
    assert.ok(hi > lo && hi <= 2.20 && lo >= 0.15);

    const reels = rankReels([
      { id: 'r-lo', watchRatio: 0.2, rewatches: 0, avgWatchSecs: 1.5, likes: 35, skips: 6, affinity: lo, ageHours: 2 },
      { id: 'r-hi', watchRatio: 1.4, rewatches: 2, avgWatchSecs: 22, likes: 20, comments: 4, shares: 6, saves: 5, skips: 0, affinity: hi, ageHours: 2 },
    ]);
    assert.equal(reels[0].item.id, 'r-hi');

    const squads = rankSquads([
      { id: 'sq-lo', upvotes: 10, downvotes: 8, comments: 1, dwellSecs: 1, interestMatch: -0.5, ageHours: 12 },
      { id: 'sq-hi', upvotes: 80, downvotes: 4, comments: 20, dwellSecs: 20, interestMatch: 1.4, ageHours: 1 },
    ]);
    assert.equal(squads[0].item.id, 'sq-hi');

    const stories = Array.from({ length: 260 }, (_, i) => ({
      id: `st-${i}`,
      dmRecencyHours: i * 0.5,
      mutualInteractions: 10,
      closeFriends: i === 0,
      unseen: i < 15,
      ageHours: 1,
    }));
    const rankedStories = rankStories(stories);
    assert.equal(rankedStories.length, 260);
    assert.equal(rankedStories[0].item.id, 'st-0');
  });
});

describe('Case 4 & Backend Hardening: Feed exclusion, JWKS ES256, SSRF, Webhook 500, Crash safety', () => {
  let mockSupabase;
  let serverProc;
  let apiBase;
  let mockPort;
  let ecKeys;
  let lastPostsQuery = '';
  let userAuthCalls = 0;
  let paystackRpcFail = false;

  before(async () => {
    ecKeys = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
    const pubJwk = ecKeys.publicKey.export({ format: 'jwk' });
    pubJwk.kid = 'k1';
    pubJwk.use = 'sig';
    pubJwk.alg = 'ES256';

    mockSupabase = http.createServer(async (req, res) => {
      const url = new URL(req.url || '/', 'http://127.0.0.1');
      let bodyText = '';
      for await (const chunk of req) bodyText += chunk;
      const parsedBody = bodyText ? JSON.parse(bodyText) : {};

      if (url.pathname === '/auth/v1/.well-known/jwks.json') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ keys: [pubJwk] }));
        return;
      }

      if (url.pathname === '/auth/v1/user') {
        userAuthCalls += 1;
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ id: '11111111-1111-4111-8111-111111111111', email: 'feed@kruz.app' }));
        return;
      }

      if (url.pathname === '/rest/v1/posts') {
        lastPostsQuery = url.search;
        const futureIso = new Date(Date.now() + 3_600_000).toISOString();
        const pastIso = new Date(Date.now() - 3_600_000).toISOString();
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify([
          {
            id: 'pub-1',
            author_id: 'author-ok',
            author: { handle: 'author_ok' },
            market: [{ volume_kz: 50 }],
            status: 'published',
            deleted_at: null,
            published_at: pastIso,
            created_at: pastIso,
            likes_count: 15,
            replies_count: 3,
            reposts_count: 2,
            bookmarks_count: 4,
            views_count: 120,
            avg_dwell_ms: 14000,
            skips_count: 0,
            topic: 'tech',
          },
          {
            id: 'pub-2',
            author_id: 'author-other',
            author: { handle: 'author_other' },
            market: [{ volume_kz: 0 }],
            status: 'published',
            deleted_at: null,
            published_at: pastIso,
            created_at: pastIso,
            likes_count: 15,
            replies_count: 3,
            reposts_count: 2,
            bookmarks_count: 4,
            views_count: 120,
            avg_dwell_ms: 14000,
            skips_count: 0,
            topic: 'general',
          },
          {
            id: 'draft-1',
            author_id: 'author-ok',
            author: { handle: 'author_ok' },
            status: 'draft',
            deleted_at: null,
            created_at: pastIso,
          },
          {
            id: 'sched-1',
            author_id: 'author-ok',
            author: { handle: 'author_ok' },
            status: 'scheduled',
            scheduled_for: futureIso,
            deleted_at: null,
            created_at: pastIso,
          },
          {
            id: 'del-1',
            author_id: 'author-ok',
            author: { handle: 'author_ok' },
            status: 'published',
            deleted_at: pastIso,
            created_at: pastIso,
          },
          {
            id: 'blocked-post-1',
            author_id: 'blocked-user',
            author: { handle: 'blocked_user' },
            status: 'published',
            deleted_at: null,
            published_at: pastIso,
            created_at: pastIso,
          },
          {
            id: 'hidden-post-1',
            author_id: 'author-ok',
            author: { handle: 'author_ok' },
            status: 'published',
            deleted_at: null,
            published_at: pastIso,
            created_at: pastIso,
          },
        ]));
        return;
      }

      if (url.pathname.startsWith('/rest/v1/rpc/')) {
        const rpcName = url.pathname.slice('/rest/v1/rpc/'.length);
        if (rpcName === 'get_my_ranking_signals') {
          res.writeHead(200, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({
            ok: true,
            interests: ['tech'],
            campus: 'UNILAG',
            following_handles: ['author_ok'],
            topic_weights: { tech: 1.5 },
            author_signals: {
              author_ok: { dwell_ms: 15000, skips: 0, engagements: 5 },
            },
            blocked_user_ids: ['blocked-user'],
            hidden_post_ids: ['hidden-post-1'],
          }));
          return;
        }
        if (rpcName === 'service_fulfill_paystack_charge' && paystackRpcFail) {
          res.writeHead(500, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ message: 'DB timeout' }));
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
        PAYSTACK_SECRET_KEY: 'sk_test_webhook_secret_123456',
        KRUZ_OG_WORKERS: '0',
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
      serverProc.kill();
      await new Promise((resolve) => {
        serverProc.once('exit', resolve);
        setTimeout(resolve, 1500);
      });
    }
    if (mockSupabase) {
      mockSupabase.closeAllConnections?.();
      await new Promise((resolve) => mockSupabase.close(resolve));
    }
  });

  it('Case 4: POST /v1/feed/for-you joins author+market, applies following/affinity boost, and filters draft/scheduled/deleted/blocked/hidden', async () => {
    const validJwt = signEs256Jwt(
      { sub: '11111111-1111-4111-8111-111111111111', email: 'u@kruz.app', exp: Math.floor(Date.now() / 1000) + 3600 },
      ecKeys.privateKey,
      'k1',
    );
    const beforeAuthCalls = userAuthCalls;
    const res = await fetch(`${apiBase}/v1/feed/for-you`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${validJwt}`,
      },
      body: JSON.stringify({}),
    });
    assert.equal(res.status, 200);
    const json = await res.json();
    assert.ok(json.engineVersion >= 160);
    assert.match(lastPostsQuery, /status=eq\.published/);
    assert.match(lastPostsQuery, /deleted_at=is\.null/);
    assert.match(decodeURIComponent(lastPostsQuery), /author:profiles!posts_author_id_fkey\(handle\)/);
    assert.match(decodeURIComponent(lastPostsQuery), /market:post_markets\(volume_kz\)/);
    assert.equal(json.ranked.length, 2);
    assert.equal(json.ranked[0].item.id, 'pub-1');
    assert.equal(json.ranked[0].item.authorHandle, 'author_ok');
    assert.equal(json.ranked[0].item.dwellSecs, 14);
    assert.equal(json.ranked[0].item.kzVolume, 50);
    assert.ok(json.ranked[0].item.affinity > 1.2, `expected following+author_signals affinity boost > 1.2, got ${json.ranked[0].item.affinity}`);
    assert.equal(json.ranked[1].item.id, 'pub-2');
    assert.equal(json.ranked[1].item.authorHandle, 'author_other');
    assert.equal(json.ranked[1].item.kzVolume, 0);
    assert.ok(json.ranked[0].score > json.ranked[1].score);
    // ES256 JWKS verification succeeded locally without hitting /auth/v1/user!
    assert.equal(userAuthCalls, beforeAuthCalls);
  });

  it('blocks SSRF targets on /v1/link-preview, ogRenderer DNS guard, and 302 redirects to internal endpoints', async () => {
    for (const bad of ['http://127.0.0.1:8080/', 'http://localhost/admin', 'http://169.254.169.254/latest/meta-data/']) {
      const res = await fetch(`${apiBase}/v1/link-preview?url=${encodeURIComponent(bad)}`);
      assert.equal(res.status, 400);
    }
    assert.equal(await isSafePublicHostname('localhost'), false);
    assert.equal(await isSafePublicHostname('127.0.0.1'), false);
    assert.equal(await isSafePublicHostname('10.0.0.1'), false);
    assert.equal(await isSafePublicHostname('192.168.1.5'), false);
    assert.equal(await isSafePublicHostname('::ffff:127.0.0.1'), false);

    // Regression: a 302 redirect to a local internal server must be blocked before fetching the target
    let internalHits = 0;
    const internalSrv = http.createServer((_req, res) => {
      internalHits += 1;
      res.writeHead(200, { 'Content-Type': 'text/plain' });
      res.end('INTERNAL_SECRET');
    });
    await new Promise((resolve) => internalSrv.listen(0, '127.0.0.1', resolve));
    const internalPort = internalSrv.address().port;

    try {
      const fetchWithMock302 = async (targetUrl, opts) => {
        if (targetUrl === 'https://public.example.com/start') {
          return new Response(null, {
            status: 302,
            headers: { location: `http://127.0.0.1:${internalPort}/secret` },
          });
        }
        return fetch(targetUrl, opts);
      };
      const blocked = await fetchWithSafeRedirects('https://public.example.com/start', {
        fetchImpl: fetchWithMock302,
        isSafeHostnameImpl: async (h) => (h === 'public.example.com' ? true : isSafePublicHostname(h)),
      });
      assert.equal(blocked.ok, false);
      assert.match(blocked.error, /Redirect host not permitted/i);
      assert.equal(internalHits, 0, 'SSRF redirect guard must block before hitting internal endpoint');
    } finally {
      internalSrv.closeAllConnections?.();
      await new Promise((resolve) => internalSrv.close(resolve));
    }
  });

  it('returns HTTP 500 on /v1/payments/paystack/webhook when RPC fails so Paystack retries', async () => {
    const payload = JSON.stringify({
      event: 'charge.success',
      data: { reference: 'krz_retry_1', id: 99, amount: 50000, currency: 'NGN', channel: 'card', fees: 500 },
    });
    const sig = crypto.createHmac('sha512', 'sk_test_webhook_secret_123456').update(payload).digest('hex');

    paystackRpcFail = true;
    const failRes = await fetch(`${apiBase}/v1/payments/paystack/webhook`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-paystack-signature': sig },
      body: payload,
    });
    assert.equal(failRes.status, 500);

    paystackRpcFail = false;
    const okRes = await fetch(`${apiBase}/v1/payments/paystack/webhook`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'x-paystack-signature': sig },
      body: payload,
    });
    assert.equal(okRes.status, 200);
  });

  it('survives malformed request URLs without crashing', async () => {
    const { port } = new URL(apiBase);
    const rawResp = await new Promise((resolve) => {
      let data = '';
      let settled = false;
      const done = () => {
        if (settled) return;
        settled = true;
        clearTimeout(guard);
        try { sock.destroy(); } catch {}
        resolve(data);
      };
      const sock = net.createConnection({ host: '127.0.0.1', port: Number(port) }, () => {
        sock.write('GET /health HTTP/1.1\r\nHost: [invalid-host\r\nConnection: close\r\n\r\n');
      });
      const guard = setTimeout(done, 2000);
      sock.on('data', (chunk) => { data += chunk.toString(); });
      sock.on('end', done);
      sock.on('close', done);
      sock.on('error', done);
    });
    assert.match(rawResp, /400 Bad Request|Invalid request/i);
    const health = await fetch(`${apiBase}/health`);
    assert.equal(health.status, 200);
  });

  it('schedulerWorker exports runScheduledPublishTick and runDraftRemindersTick safely', async () => {
    clearBearerCache();
    assert.equal(typeof runScheduledPublishTick, 'function');
    assert.equal(typeof runDraftRemindersTick, 'function');
    assert.equal(typeof verifyBearerUser, 'function');
  });

  it('drainPushOutboxNow uses claim_push_outbox, batch tokens, single-flight OAuth, and transient retry', async () => {
    const { privateKey } = crypto.generateKeyPairSync('rsa', { modulusLength: 2048 });
    const pem = privateKey.export({ type: 'pkcs8', format: 'pem' });
    const prevEnv = {
      SUPABASE_URL: process.env.SUPABASE_URL,
      SUPABASE_SERVICE_ROLE_KEY: process.env.SUPABASE_SERVICE_ROLE_KEY,
      FIREBASE_SERVICE_ACCOUNT_JSON: process.env.FIREBASE_SERVICE_ACCOUNT_JSON,
    };
    const prevFetch = globalThis.fetch;

    process.env.SUPABASE_URL = 'http://127.0.0.1:59999';
    process.env.SUPABASE_SERVICE_ROLE_KEY = 'test-service-role';
    process.env.FIREBASE_SERVICE_ACCOUNT_JSON = JSON.stringify({
      project_id: 'kruz-test',
      client_email: 'fcm@kruz-test.iam.gserviceaccount.com',
      private_key: pem,
    });

    let claimCalls = 0;
    let tokenBatchCalls = 0;
    let oauthCalls = 0;
    let fcmCalls = 0;
    const patches = [];

    globalThis.fetch = async (url, init = {}) => {
      const u = String(url);
      if (u.includes('/rest/v1/rpc/claim_push_outbox')) {
        claimCalls += 1;
        if (claimCalls > 1) {
          return new Response(JSON.stringify([]), { status: 200 });
        }
        return new Response(
          JSON.stringify([
            { id: 'out-1', user_id: 'u1', title: 'Hi 1', body: 'Body 1', attempts: 0, data_json: { kind: 'post' } },
            { id: 'out-2', user_id: 'u2', title: 'Hi 2', body: 'Body 2', attempts: 1, data_json: { kind: 'post' } },
            { id: 'out-3', user_id: 'u3', title: 'Hi 3', body: 'Body 3', attempts: 4, data_json: { kind: 'post' } },
          ]),
          { status: 200 },
        );
      }
      if (u.includes('/rest/v1/device_push_tokens?user_id=in.')) {
        tokenBatchCalls += 1;
        return new Response(
          JSON.stringify([
            { user_id: 'u1', token: 'tok-ok-1', platform: 'android' },
            { user_id: 'u2', token: 'tok-fail-transient', platform: 'android' },
            { user_id: 'u3', token: 'tok-fail-max', platform: 'ios' },
          ]),
          { status: 200 },
        );
      }
      if (u === 'https://oauth2.googleapis.com/token') {
        oauthCalls += 1;
        await new Promise((r) => setTimeout(r, 20));
        return new Response(JSON.stringify({ access_token: 'fcm-access-tok', expires_in: 3500 }), { status: 200 });
      }
      if (u.startsWith('https://fcm.googleapis.com/v1/projects/kruz-test/messages:send')) {
        fcmCalls += 1;
        const body = JSON.parse(init.body || '{}');
        if (body?.message?.token === 'tok-ok-1') {
          return new Response(JSON.stringify({ name: 'msg/1' }), { status: 200 });
        }
        return new Response('INTERNAL_ERROR', { status: 503 });
      }
      if (u.includes('/rest/v1/push_outbox?id=eq.')) {
        const id = decodeURIComponent(u.split('id=eq.')[1]);
        patches.push({ id, body: JSON.parse(init.body || '{}') });
        return new Response('', { status: 204 });
      }
      return new Response('[]', { status: 200 });
    };

    try {
      const res = await drainPushOutboxNow();
      assert.equal(res.ok, true);
      assert.equal(res.processed, 3);
      assert.equal(claimCalls, 1);
      assert.equal(tokenBatchCalls, 1);
      assert.equal(oauthCalls, 1, 'OAuth token exchange must be single-flight across concurrent sends');
      assert.equal(fcmCalls, 3);

      const p1 = patches.find((p) => p.id === 'out-1');
      const p2 = patches.find((p) => p.id === 'out-2');
      const p3 = patches.find((p) => p.id === 'out-3');
      assert.equal(p1.body.status, 'sent');
      assert.equal(p2.body.status, 'pending'); // transient failure with attempts=2 < 5 retries
      assert.equal(p2.body.attempts, 2);
      assert.equal(p3.body.status, 'failed'); // attempts=5 >= 5 stops retrying
      assert.equal(p3.body.attempts, 5);
    } finally {
      globalThis.fetch = prevFetch;
      for (const [k, v] of Object.entries(prevEnv)) {
        if (v === undefined) delete process.env[k];
        else process.env[k] = v;
      }
    }
  });
});
