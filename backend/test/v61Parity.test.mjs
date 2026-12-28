import { describe, it, before, after } from 'node:test';
import assert from 'node:assert/strict';
import http from 'node:http';
import net from 'node:net';
import crypto from 'node:crypto';
import { spawn } from 'node:child_process';
import fs from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import { buildFcmMessage } from '../src/fcmPush.mjs';
import { attachRtcSignaling } from '../src/rtcSignaling.mjs';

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

function encodeClientWsFrame(payload, opcode = 0x1, mask = true) {
  const buf = Buffer.isBuffer(payload) ? payload : Buffer.from(String(payload), 'utf8');
  const len = buf.length;
  const maskBit = mask ? 0x80 : 0x00;
  let header;
  if (len < 126) {
    header = Buffer.alloc(2);
    header[0] = 0x80 | opcode;
    header[1] = maskBit | len;
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[0] = 0x80 | opcode;
    header[1] = maskBit | 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x80 | opcode;
    header[1] = maskBit | 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  if (!mask) return Buffer.concat([header, buf]);
  const key = crypto.randomBytes(4);
  const masked = Buffer.from(buf);
  for (let i = 0; i < masked.length; i += 1) {
    masked[i] ^= key[i & 3];
  }
  return Buffer.concat([header, key, masked]);
}

function connectRawWs({ port, pathWithQuery }) {
  return new Promise((resolve, reject) => {
    const wsKey = crypto.randomBytes(16).toString('base64');
    const socket = net.createConnection({ host: '127.0.0.1', port }, () => {
      socket.write(
        `GET ${pathWithQuery} HTTP/1.1\r\n` +
          `Host: 127.0.0.1:${port}\r\n` +
          `Upgrade: websocket\r\n` +
          `Connection: Upgrade\r\n` +
          `Sec-WebSocket-Key: ${wsKey}\r\n` +
          `Sec-WebSocket-Version: 13\r\n\r\n`,
      );
    });

    let headerBuf = Buffer.alloc(0);
    let upgraded = false;
    let rxBuf = Buffer.alloc(0);
    const messages = [];
    const waiters = [];
    let closeCode = null;
    let closed = false;

    const flushFrames = () => {
      while (rxBuf.length >= 2) {
        const b0 = rxBuf[0];
        const b1 = rxBuf[1];
        const opcode = b0 & 0x0f;
        let len = b1 & 0x7f;
        let offset = 2;
        if (len === 126) {
          if (rxBuf.length < 4) return;
          len = rxBuf.readUInt16BE(2);
          offset = 4;
        } else if (len === 127) {
          if (rxBuf.length < 10) return;
          len = Number(rxBuf.readBigUInt64BE(2));
          offset = 10;
        }
        if (rxBuf.length < offset + len) return;
        const payload = rxBuf.subarray(offset, offset + len);
        rxBuf = rxBuf.subarray(offset + len);

        if (opcode === 0x8) {
          closeCode = payload.length >= 2 ? payload.readUInt16BE(0) : 1000;
          closed = true;
          while (waiters.length > 0) waiters.shift().reject(new Error(`WS closed (${closeCode})`));
          return;
        }
        if (opcode === 0x1) {
          const parsed = JSON.parse(payload.toString('utf8'));
          if (waiters.length > 0) {
            waiters.shift().resolve(parsed);
          } else {
            messages.push(parsed);
          }
        }
      }
    };

    socket.on('data', (chunk) => {
      if (!upgraded) {
        headerBuf = Buffer.concat([headerBuf, chunk]);
        const idx = headerBuf.indexOf('\r\n\r\n');
        if (idx === -1) return;
        const headerStr = headerBuf.subarray(0, idx).toString('utf8');
        const statusLine = headerStr.split('\r\n')[0] || '';
        if (!statusLine.includes('101')) {
          socket.destroy();
          reject(new Error(statusLine));
          return;
        }
        upgraded = true;
        rxBuf = headerBuf.subarray(idx + 4);
        flushFrames();
        resolve({
          sendJson(obj) {
            socket.write(encodeClientWsFrame(JSON.stringify(obj), 0x1, true));
          },
          sendRawText(str) {
            socket.write(encodeClientWsFrame(str, 0x1, true));
          },
          sendRawFrame(buf) {
            socket.write(buf);
          },
          nextMessage(timeoutMs = 3000) {
            if (messages.length > 0) return Promise.resolve(messages.shift());
            if (closed) return Promise.reject(new Error(`WS already closed (${closeCode})`));
            return new Promise((res, rej) => {
              const t = setTimeout(() => rej(new Error('Timed out waiting for WS message')), timeoutMs);
              waiters.push({
                resolve: (v) => {
                  clearTimeout(t);
                  res(v);
                },
                reject: (e) => {
                  clearTimeout(t);
                  rej(e);
                },
              });
            });
          },
          waitForClose(timeoutMs = 3000) {
            if (closed) return Promise.resolve(closeCode);
            return new Promise((res, rej) => {
              const t = setTimeout(() => rej(new Error('Timed out waiting for WS close')), timeoutMs);
              socket.once('close', () => {
                clearTimeout(t);
                res(closeCode ?? 1006);
              });
            });
          },
          close() {
            try {
              socket.write(encodeClientWsFrame(Buffer.from([0x03, 0xe8]), 0x8, true));
              socket.end();
              const t = setTimeout(() => socket.destroy(), 50);
              if (typeof t.unref === 'function') t.unref();
            } catch {
              // ignore
            }
          },
          destroy() {
            try {
              socket.destroy();
            } catch {
              // ignore
            }
          },
        });
        return;
      }
      rxBuf = Buffer.concat([rxBuf, chunk]);
      flushFrames();
    });

    socket.on('error', (err) => {
      if (!upgraded) reject(err);
    });
  });
}

function closeServerForce(srv) {
  if (!srv) return Promise.resolve();
  return new Promise((resolve) => {
    const t = setTimeout(resolve, 500);
    if (typeof t.unref === 'function') t.unref();
    try {
      srv.closeAllConnections?.();
      srv.close(() => {
        clearTimeout(t);
        resolve();
      });
    } catch {
      clearTimeout(t);
      resolve();
    }
  });
}

describe('R6: All 8 transaction push notification payloads + budget protection', () => {
  const cases = [
    {
      name: '1. Wallet deposit (kruz_account -> wallet)',
      kind: 'transfer',
      tx_type: 'wallet_deposit',
      target_tab: 'wallet',
      extra: { amount_kobo: 500000, reference: 'kdep_1001', actor_name: 'Kruz Wallet' },
    },
    {
      name: '2a. P2P transfer received',
      kind: 'transfer',
      tx_type: 'p2p_received',
      target_tab: 'wallet',
      extra: { amount_kobo: 250000, reference: 'kp2p_2001', conversation_id: 'conv-1', actor_name: 'Ada' },
    },
    {
      name: '2b. P2P transfer sent',
      kind: 'transfer',
      tx_type: 'p2p_sent',
      target_tab: 'wallet',
      extra: { amount_kobo: 250000, reference: 'kp2p_2001', conversation_id: 'conv-1', actor_name: 'Tunde' },
    },
    {
      name: '3. Withdrawal completed / failed / rejected',
      kind: 'withdrawal',
      tx_type: 'withdrawal_completed',
      target_tab: 'wallet',
      extra: { amount_kobo: 1200000, reference: 'kwd_3001', actor_name: 'GTBank' },
    },
    {
      name: '4. Creator tip received / sent',
      kind: 'tip',
      tx_type: 'tip_received',
      target_tab: 'wallet',
      extra: { amount_kobo: 95000, reference: 'ktip_4001', actor_name: 'Lola' },
    },
    {
      name: '5. Creator subscription earned / activated',
      kind: 'subscribe',
      tx_type: 'creator_subscription_earned',
      target_tab: 'wallet',
      extra: { amount_kobo: 135000, reference: 'kcsub_5001', actor_name: 'Seyi' },
    },
    {
      name: '6. Premium / Org subscription',
      kind: 'subscribe',
      tx_type: 'org_verification',
      target_tab: 'profile',
      extra: { amount_kobo: 2500000, reference: 'krz_6001', plan_id: 'org_starter', actor_name: 'Kruz' },
    },
    {
      name: '7. Post Market trade & creator royalty',
      kind: 'market_trade',
      tx_type: 'creator_royalty',
      target_tab: 'pulse',
      extra: { amount_kz: 1.5, reference: 'trd-7001', target_post_id: 'post-7001', market_id: 'mkt-1', side: 'buy' },
    },
    {
      name: '8. KZ Points reward',
      kind: 'kz_reward',
      tx_type: 'kz_reward',
      target_tab: 'wallet',
      extra: { amount_kz: 25, reference: 'kz_daily_2026-12-28', streak_count: 4, actor_name: 'Kruz Rewards' },
    },
  ];

  for (const c of cases) {
    it(`formats Android & iOS push for ${c.name}`, () => {
      const androidMsg = buildFcmMessage({
        token: 'tok-android',
        title: `Test ${c.tx_type}`,
        body: 'Transaction update',
        channel: 'kruz_account',
        platform: 'android',
        data: {
          notification_id: `notif-${c.tx_type}`,
          kind: c.kind,
          target_tab: c.target_tab,
          tx_type: c.tx_type,
          ...c.extra,
        },
      });
      assert.equal(androidMsg.notification, undefined);
      assert.equal(androidMsg.android.priority, 'HIGH');
      assert.equal(androidMsg.data.channel, 'kruz_account');
      assert.equal(androidMsg.data.kind, c.kind);
      assert.equal(androidMsg.data.tx_type, c.tx_type);
      assert.equal(androidMsg.data.reference, c.extra.reference);

      const iosMsg = buildFcmMessage({
        token: 'tok-ios',
        title: `Test ${c.tx_type}`,
        body: 'Transaction update',
        channel: 'kruz_account',
        platform: 'ios',
        data: {
          notification_id: `notif-${c.tx_type}`,
          kind: c.kind,
          target_tab: c.target_tab,
          tx_type: c.tx_type,
          ...c.extra,
        },
      });
      assert.equal(iosMsg.apns.headers['apns-push-type'], 'alert');
      assert.equal(iosMsg.apns.headers['apns-priority'], '10');
      assert.equal(iosMsg.apns.payload.aps.sound, 'default');
    });
  }

  it('preserves tx_type, amount_kobo, amount_kz, and reference when trimming oversized extra payload', () => {
    const msg = buildFcmMessage({
      token: 'tok-trim-tx',
      title: 'Market Trade Executed',
      body: 'X'.repeat(800),
      channel: 'kruz_account',
      data: {
        notification_id: 'notif-trim-tx',
        kind: 'market_trade',
        tx_type: 'market_trade_buy',
        amount_kobo: 50000,
        amount_kz: 120.5,
        reference: 'ref-preserve-123',
        bloated_note: 'Z'.repeat(4000),
      },
    });
    const bytes = Buffer.byteLength(JSON.stringify(msg.data), 'utf8');
    assert.ok(bytes <= 3600, `Expected <= 3600 bytes, got ${bytes}`);
    assert.equal(msg.data.tx_type, 'market_trade_buy');
    assert.equal(msg.data.amount_kobo, '50000');
    assert.equal(msg.data.amount_kz, '120.5');
    assert.equal(msg.data.reference, 'ref-preserve-123');
  });
});

describe('R5: Silent call-dismiss APNs background push & Android dismiss', () => {
  it('emits silent background APNs push (no alert/sound) on iOS when call status is ended or declined', () => {
    for (const status of ['ended', 'declined']) {
      const msg = buildFcmMessage({
        token: 'tok-ios-call-dismiss',
        title: '',
        body: '',
        channel: 'kruz_calls_v2',
        platform: 'ios',
        data: {
          kind: 'call',
          call_id: 'call-uuid-123',
          status,
          silent: 'true',
        },
      });
      assert.equal(msg.android, undefined);
      assert.equal(msg.apns.headers['apns-push-type'], 'background');
      assert.equal(msg.apns.headers['apns-priority'], '5');
      assert.deepEqual(msg.apns.payload.aps, { 'content-available': 1 });
      assert.equal(msg.apns.payload.aps.alert, undefined);
      assert.equal(msg.apns.payload.aps.sound, undefined);
      assert.equal(msg.data.kind, 'call');
      assert.equal(msg.data.call_id, 'call-uuid-123');
      assert.equal(msg.data.status, status);
      assert.equal(msg.data.silent, 'true');
    }
  });

  it('emits silent background APNs push when silent === "true" on iOS call', () => {
    const msg = buildFcmMessage({
      token: 'tok-ios-silent-flag',
      title: 'Ignored',
      body: 'Ignored',
      channel: 'kruz_calls_v2',
      platform: 'ios',
      data: {
        kind: 'call',
        call_id: 'call-uuid-456',
        silent: 'true',
      },
    });
    assert.equal(msg.apns.headers['apns-push-type'], 'background');
    assert.deepEqual(msg.apns.payload.aps, { 'content-available': 1 });
  });

  it('emits data-only HIGH priority Android push with 30s ttl for kruz_calls_v2 dismiss', () => {
    const msg = buildFcmMessage({
      token: 'tok-android-call-dismiss',
      title: '',
      body: '',
      channel: 'kruz_calls_v2',
      platform: 'android',
      data: {
        kind: 'call',
        call_id: 'call-uuid-789',
        status: 'ended',
        silent: 'true',
      },
    });
    assert.equal(msg.notification, undefined);
    assert.equal(msg.apns, undefined);
    assert.equal(msg.android.priority, 'HIGH');
    assert.equal(msg.android.ttl, '30s');
    assert.equal(msg.data.channel, 'kruz_calls_v3');
    assert.equal(msg.data.status, 'ended');
  });
});

describe('R5 Backend Routes: VibeMatch, Calls, and Error Sanitization', () => {
  let mockSupabase;
  let serverProc;
  let apiBase;
  const rpcCalls = [];
  let nextRpcError = null;

  before(async () => {
    mockSupabase = http.createServer(async (req, res) => {
      const url = new URL(req.url || '/', 'http://127.0.0.1');
      let bodyText = '';
      for await (const chunk of req) bodyText += chunk;
      const parsedBody = bodyText ? JSON.parse(bodyText) : {};

      if (url.pathname === '/auth/v1/user') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ id: '11111111-1111-4111-8111-111111111111', email: 'vibe@kruz.app' }));
        return;
      }

      if (url.pathname === '/auth/v1/token' || url.pathname === '/auth/v1/signup') {
        res.writeHead(400, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ error_description: 'Supabase PGRST postgres rpc failure' }));
        return;
      }

      if (url.pathname.startsWith('/rest/v1/rpc/')) {
        const rpcName = url.pathname.slice('/rest/v1/rpc/'.length);
        rpcCalls.push({ rpcName, body: parsedBody });
        if (nextRpcError) {
          const errObj = nextRpcError;
          nextRpcError = null;
          res.writeHead(errObj.status || 400, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ message: errObj.message, code: errObj.code || 'P0001' }));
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
    if (mockSupabase) {
      await closeServerForce(mockSupabase);
    }
  });

  it('forwards /v1/vibe/* routes with canonical 4-arg join_vibe_queue', async () => {
    rpcCalls.length = 0;
    const sessionId = '44444444-4444-4444-8444-444444444444';

    const joinRes = await fetch(`${apiBase}/v1/vibe/join`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ mode: 'voice', campus: 'UNILAG', topic: 'Tech', verifiedOnly: true }),
    });
    assert.equal(joinRes.status, 200);
    const joinCall = rpcCalls.find((c) => c.rpcName === 'join_vibe_queue');
    assert.deepEqual(joinCall.body, {
      p_mode: 'voice',
      p_campus: 'UNILAG',
      p_topic: 'Tech',
      p_verified_only: true,
    });

    const hbRes = await fetch(`${apiBase}/v1/vibe/heartbeat`, {
      method: 'POST',
      headers: { Authorization: 'Bearer tok' },
    });
    assert.equal(hbRes.status, 200);

    const leaveRes = await fetch(`${apiBase}/v1/vibe/leave`, {
      method: 'POST',
      headers: { Authorization: 'Bearer tok' },
    });
    assert.equal(leaveRes.status, 200);

    const msgRes = await fetch(`${apiBase}/v1/vibe/message`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ sessionId, body: 'Hello from VibeMatch!' }),
    });
    assert.equal(msgRes.status, 200);

    const endRes = await fetch(`${apiBase}/v1/vibe/end`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ sessionId, reason: 'next' }),
    });
    assert.equal(endRes.status, 200);

    const reportRes = await fetch(`${apiBase}/v1/vibe/report`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ sessionId, reason: 'spam' }),
    });
    assert.equal(reportRes.status, 200);

    assert.deepEqual(
      rpcCalls.map((c) => c.rpcName),
      ['join_vibe_queue', 'heartbeat_vibe_queue', 'leave_vibe_queue', 'send_vibe_message', 'end_vibe_session', 'report_vibe_session'],
    );
  });

  it('forwards /v1/calls/start-scheduled and /v1/calls/respond cleanly', async () => {
    rpcCalls.length = 0;
    const callId = '55555555-5555-4555-8555-555555555555';

    const startRes = await fetch(`${apiBase}/v1/calls/start-scheduled`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ callId }),
    });
    assert.equal(startRes.status, 200);

    const respRes = await fetch(`${apiBase}/v1/calls/respond`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ callId, action: 'decline' }),
    });
    assert.equal(respRes.status, 200);

    assert.equal(rpcCalls[0].rpcName, 'start_scheduled_call');
    assert.equal(rpcCalls[0].body.p_call_id, callId);
    assert.equal(rpcCalls[1].rpcName, 'respond_to_call');
    assert.equal(rpcCalls[1].body.p_action, 'decline');
  });

  it('sanitizes internal PostgREST/SQL/UUID errors and rejects malformed requests safely', async () => {
    nextRpcError = {
      status: 400,
      message: 'PGRST203: Could not choose the best candidate function public.join_vibe_queue; invalid input syntax for type uuid',
      code: 'PGRST203',
    };
    const errRes = await fetch(`${apiBase}/v1/vibe/join`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ mode: 'video' }),
    });
    assert.equal(errRes.status, 400);
    const errJson = await errRes.json();
    assert.equal(errJson.ok, false);
    assert.equal(errJson.error, 'Could not join VibeMatch right now.');
    assert.equal(/pgrst|uuid|public\.|supabase/i.test(errJson.error), false);

    const badJsonRes = await fetch(`${apiBase}/v1/calls/respond`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: '{bad-json',
    });
    assert.equal(badJsonRes.status, 400);
    const badJson = await badJsonRes.json();
    assert.equal(badJson.ok, false);

    const badUuidRes = await fetch(`${apiBase}/v1/vibe/end`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
      body: JSON.stringify({ sessionId: 'not-a-uuid' }),
    });
    assert.equal(badUuidRes.status, 400);
  });

  it('sanitizes errors and omits detail across wallet, payout, market, auth, and social routes', async () => {
    const leakMsg = 'PGRST204: rpc execute_kz_trade_v2 violates rls on relation "creator_earnings_ledger" uuid 123';
    const routes = [
      { path: '/v1/wallet/send', body: { recipientHandle: 'ada', amountKobo: 10000, pin: '1234' } },
      { path: '/v1/wallet/tip', body: { creatorId: '22222222-2222-4222-8222-222222222222', amountKobo: 20000, pin: '1234' } },
      { path: '/v1/wallet/pin', body: { pin: '1234' } },
      { path: '/v1/wallet/pay-premium', body: { planId: 'premium', billingCycle: 'monthly', pin: '1234' } },
      { path: '/v1/wallet/claim-daily', body: {} },
      { path: '/v1/payouts/withdraw', body: { payoutAccountId: '33333333-3333-4333-8333-333333333333', amountKobo: 200000 } },
      { path: '/v1/market/trade', body: { postId: '44444444-4444-4444-8444-444444444444', side: 'buy', kzAmount: 5 } },
      { path: '/v1/chat/dm', body: { otherUserId: '22222222-2222-4222-8222-222222222222' } },
      { path: '/v1/communities/join', body: { slug: 'k/tech' } },
      { path: '/v1/groups/join', body: { inviteCode: 'ABC123' } },
    ];

    for (const r of routes) {
      nextRpcError = { status: 400, message: leakMsg, code: 'PGRST204' };
      const res = await fetch(`${apiBase}${r.path}`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: 'Bearer tok' },
        body: JSON.stringify(r.body),
      });
      assert.equal(res.status, 400, `${r.path} should return 400`);
      const json = await res.json();
      assert.equal(json.ok, false);
      assert.equal(json.detail, undefined, `${r.path} must not leak raw detail`);
      assert.equal(/pgrst|rls|relation|uuid|rpc|supabase|paystack/i.test(json.error || ''), false, `${r.path} leaked raw error: ${json.error}`);
    }

    const loginErrRes = await fetch(`${apiBase}/v1/auth/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'user@kruz.app', password: 'password123' }),
    });
    assert.equal(loginErrRes.status, 400);
    const loginErr = await loginErrRes.json();
    assert.equal(/pgrst|supabase|postgres|rpc/i.test(loginErr.error || ''), false);

    const signupErrRes = await fetch(`${apiBase}/v1/auth/signup`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: 'user@kruz.app', password: 'password123' }),
    });
    assert.equal(signupErrRes.status, 400);
    const signupErr = await signupErrRes.json();
    assert.equal(/pgrst|supabase|postgres|rpc/i.test(signupErr.error || ''), false);
  });
});

describe('R5 RTC Signaling WebSocket relay & crash resilience', () => {
  let wsServer;
  let wsPort;

  before(async () => {
    wsServer = http.createServer((_req, res) => {
      res.writeHead(404);
      res.end();
    });
    attachRtcSignaling(wsServer, {
      verifyBearerUser: async (authHeader) => {
        if (authHeader === 'Bearer tok-u1') return { user: { id: 'user-1' } };
        if (authHeader === 'Bearer tok-u2') return { user: { id: 'user-2' } };
        return null;
      },
    });
    await new Promise((resolve) => wsServer.listen(0, '127.0.0.1', resolve));
    wsPort = wsServer.address().port;
  });

  after(async () => {
    await closeServerForce(wsServer);
  });

  it('rejects invalid room names and missing/invalid tokens', async () => {
    await assert.rejects(
      () => connectRawWs({ port: wsPort, pathWithQuery: '/v1/rtc/ws?room=bad:123&token=tok-u1' }),
      /400/,
    );
    await assert.rejects(
      () => connectRawWs({ port: wsPort, pathWithQuery: '/v1/rtc/ws?room=vibe:room_1234&token=invalid' }),
      /401/,
    );
  });

  it('relays offer, answer, ice, and media-state across call:, space:, and vibe: rooms and handles malformed/oversized frames', async () => {
    for (const room of ['call:room_abc1', 'space:room_abc2', 'vibe:room_abc3']) {
      const c1 = await connectRawWs({
        port: wsPort,
        pathWithQuery: `/v1/rtc/ws?room=${encodeURIComponent(room)}&token=tok-u1&role=caller&name=Ada`,
      });
      const peers1 = await c1.nextMessage();
      assert.equal(peers1.type, 'room-peers');
      assert.equal(peers1.selfId, 'user-1');
      assert.ok(Array.isArray(peers1.iceServers) && peers1.iceServers.length >= 2);
      assert.equal(peers1.peers.length, 0);

      const c2 = await connectRawWs({
        port: wsPort,
        pathWithQuery: `/v1/rtc/ws?room=${encodeURIComponent(room)}&token=tok-u2&role=caller&name=Tunde`,
      });
      const peers2 = await c2.nextMessage();
      assert.equal(peers2.type, 'room-peers');
      assert.equal(peers2.peers.length, 1);
      assert.equal(peers2.peers[0].userId, 'user-1');

      const joined1 = await c1.nextMessage();
      assert.equal(joined1.type, 'peer-joined');
      assert.equal(joined1.userId, 'user-2');

      // Malformed JSON & non-object JSON must be ignored without dropping valid peers
      c1.sendRawText('{not-valid-json');
      c1.sendRawText('[1,2,3]');

      // Relay offer u1 -> u2
      c1.sendJson({ type: 'offer', to: 'user-2', sdp: 'v=0-offer' });
      const offerMsg = await c2.nextMessage();
      assert.equal(offerMsg.type, 'offer');
      assert.equal(offerMsg.from, 'user-1');
      assert.equal(offerMsg.sdp, 'v=0-offer');

      // Broadcast media-state u2 -> u1
      c2.sendJson({ type: 'media-state', muted: true, camOn: false });
      const stateMsg = await c1.nextMessage();
      assert.equal(stateMsg.type, 'media-state');
      assert.equal(stateMsg.from, 'user-2');
      assert.equal(stateMsg.muted, true);
      assert.equal(stateMsg.camOn, false);

      c2.close();
      const leftMsg = await c1.nextMessage();
      assert.equal(leftMsg.type, 'peer-left');
      assert.equal(leftMsg.userId, 'user-2');

      c1.close();
      c1.destroy();
      c2.destroy();
    }

    // Oversized frame (> 256 KB) cleanly closes with 1009 without crashing server
    const cOversize = await connectRawWs({
      port: wsPort,
      pathWithQuery: '/v1/rtc/ws?room=vibe:oversize_1234&token=tok-u1',
    });
    await cOversize.nextMessage();
    const bigHeader = Buffer.alloc(10);
    bigHeader[0] = 0x81;
    bigHeader[1] = 0x80 | 127;
    bigHeader.writeBigUInt64BE(BigInt(300 * 1024), 2);
    cOversize.sendRawFrame(Buffer.concat([bigHeader, crypto.randomBytes(4)]));
    const code = await cOversize.waitForClose();
    assert.equal(code, 1009);
    cOversize.destroy();
  });

  it('does not broadcast ghost peer-joined when client TCP socket closes mid-auth', async () => {
    let releaseSlowAuth;
    let markSlowEntered;
    const slowEnteredPromise = new Promise((resolve) => {
      markSlowEntered = resolve;
    });
    const slowAuthPromise = new Promise((resolve) => {
      releaseSlowAuth = resolve;
    });

    const raceServer = http.createServer((_req, res) => {
      res.writeHead(404);
      res.end();
    });
    attachRtcSignaling(raceServer, {
      verifyBearerUser: async (authHeader) => {
        if (authHeader === 'Bearer tok-fast') return { user: { id: 'fast-user' } };
        if (authHeader === 'Bearer tok-slow') {
          markSlowEntered();
          await slowAuthPromise;
          return { user: { id: 'slow-user' } };
        }
        return null;
      },
    });
    await new Promise((resolve) => raceServer.listen(0, '127.0.0.1', resolve));
    const racePort = raceServer.address().port;

    let fastPeer = null;
    try {
      fastPeer = await connectRawWs({
        port: racePort,
        pathWithQuery: '/v1/rtc/ws?room=vibe:race_room_1&token=tok-fast&role=caller&name=Fast',
      });
      const snap = await fastPeer.nextMessage();
      assert.equal(snap.type, 'room-peers');

      // Start slow client upgrade, wait until server enters verifyBearerUser, then destroy TCP socket
      const wsKey = crypto.randomBytes(16).toString('base64');
      const abortSock = net.createConnection({ host: '127.0.0.1', port: racePort }, () => {
        abortSock.write(
          `GET /v1/rtc/ws?room=vibe:race_room_1&token=tok-slow&role=caller&name=Slow HTTP/1.1\r\n` +
            `Host: 127.0.0.1:${racePort}\r\n` +
            `Upgrade: websocket\r\n` +
            `Connection: Upgrade\r\n` +
            `Sec-WebSocket-Key: ${wsKey}\r\n` +
            `Sec-WebSocket-Version: 13\r\n\r\n`,
        );
      });

      await slowEnteredPromise;
      abortSock.destroy();
      await new Promise((r) => setTimeout(r, 50));
      releaseSlowAuth();

      await assert.rejects(() => fastPeer.nextMessage(200), /Timed out waiting for WS message/);
      fastPeer.close();
      fastPeer.destroy();
    } finally {
      fastPeer?.destroy();
      await closeServerForce(raceServer);
    }
  });
});

describe('v61 SQL migration static invariants', () => {
  const v61Path = path.resolve(backendDir, '..', 'supabase', 'migrations', '20261228000004_v61_calls_vibe_tx_push_parity.sql');
  const sql = fs.readFileSync(v61Path, 'utf8');

  it('uses vibe_queue.user_id instead of nonexistent q.id / queue_id', () => {
    assert.equal(/\bq\.id\b/i.test(sql), false, 'v61 must not reference q.id on vibe_queue');
    assert.equal(/\bqueue_id\b/i.test(sql), false, 'v61 must not reference queue_id on vibe_queue');
    assert.match(sql, /DELETE\s+FROM\s+public\.vibe_queue\s+WHERE\s+user_id\s+IN\s*\(\s*v_uid\s*,\s*v_cand\.user_id\s*\)/i);
  });

  it('updates vibe_sessions_status_check to permit active, ended, skipped, reported', () => {
    assert.match(sql, /ADD\s+CONSTRAINT\s+vibe_sessions_status_check[\s\S]*?'active'[\s\S]*?'ended'[\s\S]*?'skipped'[\s\S]*?'reported'/i);
  });

  it('validates conversation_members membership for both sender and recipient in send_wallet_p2p', () => {
    assert.match(sql, /SELECT\s+1\s+FROM\s+public\.conversation_members[\s\S]*?conversation_id\s*=\s*v_conv_id\s+AND\s+user_id\s*=\s*v_uid[\s\S]*?conversation_id\s*=\s*v_conv_id\s+AND\s+user_id\s*=\s*v_recip\.id/i);
  });
});
