import assert from 'node:assert/strict';
import { execSync, spawn } from 'node:child_process';
import crypto from 'node:crypto';
import http from 'node:http';
import net from 'node:net';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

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

function signEs256Jwt(payloadObj, privateKey, kid = 'stress-k1') {
  const header = b64u(JSON.stringify({ alg: 'ES256', typ: 'JWT', kid }));
  const payload = b64u(JSON.stringify(payloadObj));
  const input = `${header}.${payload}`;
  const sig = crypto.sign('sha256', Buffer.from(input), { key: privateKey, dsaEncoding: 'ieee-p1363' });
  return `${input}.${b64u(sig)}`;
}

function percentile(sorted, p) {
  if (sorted.length === 0) return 0;
  const idx = Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length));
  return sorted[idx];
}

function getProcessRssMb(pid) {
  try {
    if (process.platform === 'win32') {
      const out = execSync(`tasklist /FI "PID eq ${pid}" /FO CSV /NH`, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
      const parts = out.split('","');
      if (parts.length >= 5) {
        const kbStr = parts[4].replace(/[^0-9]/g, '');
        if (kbStr) return Number(kbStr) / 1024;
      }
    } else {
      const out = execSync(`ps -o rss= -p ${pid}`, { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim();
      if (out) return Number(out) / 1024;
    }
  } catch {
    // fallback
  }
  return process.memoryUsage().rss / (1024 * 1024);
}

function connectWs(port, pathWithQuery) {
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
    let gotRoomPeers = false;

    const timer = setTimeout(() => {
      if (!gotRoomPeers) {
        socket.destroy();
        reject(new Error('WS handshake/room-peers timeout'));
      }
    }, 8000);

    socket.on('data', (chunk) => {
      if (!upgraded) {
        headerBuf = Buffer.concat([headerBuf, chunk]);
        const idx = headerBuf.indexOf('\r\n\r\n');
        if (idx === -1) return;
        const statusLine = headerBuf.subarray(0, idx).toString('utf8').split('\r\n')[0] || '';
        if (!statusLine.includes('101')) {
          clearTimeout(timer);
          socket.destroy();
          reject(new Error(`WS upgrade rejected: ${statusLine}`));
          return;
        }
        upgraded = true;
        rxBuf = headerBuf.subarray(idx + 4);
      } else {
        rxBuf = Buffer.concat([rxBuf, chunk]);
      }

      while (rxBuf.length >= 2) {
        const opcode = rxBuf[0] & 0x0f;
        let len = rxBuf[1] & 0x7f;
        let off = 2;
        if (len === 126) {
          if (rxBuf.length < 4) return;
          len = rxBuf.readUInt16BE(2);
          off = 4;
        } else if (len === 127) {
          if (rxBuf.length < 10) return;
          len = Number(rxBuf.readBigUInt64BE(2));
          off = 10;
        }
        if (rxBuf.length < off + len) return;
        const payload = rxBuf.subarray(off, off + len);
        rxBuf = rxBuf.subarray(off + len);
        if (opcode === 0x1 && !gotRoomPeers) {
          const msg = JSON.parse(payload.toString('utf8'));
          if (msg.type === 'room-peers') {
            gotRoomPeers = true;
            clearTimeout(timer);
            resolve({
              close() {
                try { socket.destroy(); } catch {}
              },
            });
          }
        }
      }
    });

    socket.on('error', (err) => {
      clearTimeout(timer);
      if (!gotRoomPeers) reject(err);
    });
  });
}

async function main() {
  const ecKeys = crypto.generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
  const pubJwk = ecKeys.publicKey.export({ format: 'jwk' });
  pubJwk.kid = 'stress-k1';
  pubJwk.use = 'sig';
  pubJwk.alg = 'ES256';

  const nowIso = new Date(Date.now() - 1800_000).toISOString();
  const samplePosts = Array.from({ length: 40 }, (_, i) => ({
    id: `00000000-0000-4000-8000-${String(i + 1).padStart(12, '0')}`,
    author_id: `00000000-0000-4000-9000-${String((i % 12) + 1).padStart(12, '0')}`,
    author: { handle: `creator_${(i % 12) + 1}` },
    market: [{ volume_kz: i % 10 }],
    status: 'published',
    deleted_at: null,
    published_at: nowIso,
    created_at: nowIso,
    likes_count: 10 + i,
    replies_count: 2 + (i % 5),
    reposts_count: i % 4,
    bookmarks_count: i % 3,
    views_count: 80 + i * 10,
    avg_dwell_ms: 4500 + (i % 8) * 1000,
    skips_count: i % 2,
  }));

  let mockSupabase;
  let serverProc;

  try {
    mockSupabase = http.createServer(async (req, res) => {
      const url = new URL(req.url || '/', 'http://127.0.0.1');
      // Drain body
      for await (const _chunk of req) {}

      if (url.pathname === '/auth/v1/.well-known/jwks.json') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ keys: [pubJwk] }));
        return;
      }
      if (url.pathname === '/auth/v1/user') {
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ id: '11111111-1111-4111-8111-111111111111', email: 'stress@kruz.local' }));
        return;
      }
      if (url.pathname === '/rest/v1/posts') {
        if (url.search.includes('id=eq.')) {
          res.writeHead(200, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify([{
            id: samplePosts[0].id,
            kind: 'pulse',
            title: 'Campus Stress Benchmark',
            body: 'Running local scale validation at 1000 VUs on Kruz.',
            campus: 'UNILAG',
            community_slug: 'k/tech',
            media_json: [],
            likes_count: 42,
            replies_count: 9,
            reposts_count: 5,
            views_count: 400,
            created_at: nowIso,
            author: { handle: 'fortune', display_name: 'Fortune', account_tier: 'premium' },
          }]));
          return;
        }
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify(samplePosts));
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
            following_handles: [],
            topic_weights: {},
            author_signals: {},
            blocked_user_ids: [],
            hidden_post_ids: [],
          }));
          return;
        }
        if (rpcName === 'claim_push_outbox') {
          res.writeHead(200, { 'Content-Type': 'application/json' });
          res.end('[]');
          return;
        }
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ ok: true, rpc: rpcName }));
        return;
      }
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end('[]');
    });

    await new Promise((resolve) => mockSupabase.listen(0, '127.0.0.1', resolve));
    const mockPort = mockSupabase.address().port;
    const apiPort = await getFreePort();
    const apiBase = `http://127.0.0.1:${apiPort}`;

    serverProc = spawn(process.execPath, ['src/server.mjs'], {
      cwd: backendDir,
      env: {
        ...process.env,
        PORT: String(apiPort),
        SUPABASE_URL: `http://127.0.0.1:${mockPort}`,
        SUPABASE_ANON_KEY: 'local-stress-anon',
        SUPABASE_SERVICE_ROLE_KEY: 'local-stress-service',
        KRUZ_RL_FEED: '50000',
        KRUZ_RL_OG: '50000',
        KRUZ_RL_LINK_PREVIEW: '50000',
        KRUZ_RL_AUTH: '50000',
      },
      stdio: ['ignore', 'pipe', 'pipe'],
    });

    let serverExited = false;
    let serverStderr = '';
    serverProc.stderr.on('data', (d) => { serverStderr += d.toString(); });
    serverProc.once('exit', (code) => {
      serverExited = true;
      if (code && code !== 0) {
        console.error('Server exited unexpectedly:', code, serverStderr);
      }
    });

    await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => reject(new Error('Backend startup timed out')), 10_000);
      let out = '';
      serverProc.stdout.on('data', (d) => {
        out += d.toString();
        if (out.includes('kruz-backend listening')) {
          clearTimeout(timeout);
          resolve();
        }
      });
    });

    // Generate 1,000 ES256 tokens for 1,000 distinct virtual users
    const exp = Math.floor(Date.now() / 1000) + 3600;
    const vuTokens = Array.from({ length: 1000 }, (_, i) =>
      signEs256Jwt(
        { sub: `11111111-1111-4111-8111-${String(i + 1).padStart(12, '0')}`, email: `vu${i}@kruz.local`, exp },
        ecKeys.privateKey,
        'stress-k1',
      ));

    // Warm OG cache once before measuring hit/miss mix
    const ogWarm = await fetch(`${apiBase}/og/post/${samplePosts[0].id}.png`);
    assert.equal(ogWarm.status, 200);

    // ─── Stage A: 500 -> 1,000 Virtual Users HTTP Mix ───────────────────────
    const latencies = [];
    let totalReqs = 0;
    let ok2xx = 0;
    let status429 = 0;
    let status5xx = 0;
    let netErrors = 0;

    async function runVuBatch(vuCount, requestsPerVu) {
      await Promise.all(
        Array.from({ length: vuCount }, async (_, vuIdx) => {
          const token = vuTokens[vuIdx % vuTokens.length];
          for (let r = 0; r < requestsPerVu; r += 1) {
            const pick = (vuIdx + r) % 5;
            const t0 = performance.now();
            try {
              let res;
              if (pick === 0) {
                res = await fetch(`${apiBase}/health`);
              } else if (pick === 1 || pick === 2) {
                res = await fetch(`${apiBase}/v1/feed/for-you`, {
                  method: 'POST',
                  headers: {
                    'Content-Type': 'application/json',
                    Authorization: `Bearer ${token}`,
                  },
                  body: JSON.stringify({}),
                });
              } else if (pick === 3) {
                res = await fetch(`${apiBase}/og/post/${samplePosts[0].id}.png`);
              } else {
                res = await fetch(`${apiBase}/v1/engagements/toggle`, {
                  method: 'POST',
                  headers: {
                    'Content-Type': 'application/json',
                    Authorization: `Bearer ${token}`,
                  },
                  body: JSON.stringify({ postId: samplePosts[0].id, kind: 'like' }),
                });
              }
              await res.arrayBuffer();
              const dt = performance.now() - t0;
              latencies.push(dt);
              totalReqs += 1;
              if (res.status >= 200 && res.status < 400) ok2xx += 1;
              else if (res.status === 429) status429 += 1;
              else if (res.status >= 500) status5xx += 1;
            } catch {
              netErrors += 1;
              totalReqs += 1;
            }
          }
        }),
      );
    }

    const tStageA = performance.now();
    await runVuBatch(500, 3);  // 1,500 reqs across 500 concurrent VUs
    await runVuBatch(1000, 3); // 3,000 reqs across 1,000 concurrent VUs
    const stageAMs = performance.now() - tStageA;
    latencies.sort((a, b) => a - b);
    const p50 = percentile(latencies, 50);
    const p95 = percentile(latencies, 95);

    assert.equal(serverExited, false, 'Backend process must remain alive under 1,000 VU HTTP load');
    assert.equal(status5xx, 0, `Expected 0 5xx responses, got ${status5xx}`);
    assert.equal(status429, 0, `Expected 0 429 responses, got ${status429}`);
    assert.equal(ok2xx, totalReqs, `Expected all ${totalReqs} requests to return 2xx, got ${ok2xx}`);
    assert.equal(netErrors, 0, `Expected 0 network errors, got ${netErrors}`);

    // ─── Stage B: 300 Concurrent WebSocket Signaling Clients across 100 Rooms ─
    const wsConns = [];
    const wsPort = apiPort;
    const batchSize = 100;
    for (let offset = 0; offset < 300; offset += batchSize) {
      const batch = await Promise.all(
        Array.from({ length: batchSize }, (_, j) => {
          const idx = offset + j;
          const roomIdx = idx % 100;
          const token = vuTokens[idx];
          return connectWs(
            wsPort,
            `/v1/rtc/ws?room=${encodeURIComponent(`vibe:stress_room_${roomIdx}`)}&token=${encodeURIComponent(token)}&role=caller&name=VU${idx}`,
          );
        }),
      );
      wsConns.push(...batch);
    }
    assert.equal(wsConns.length, 300);

    const peakRssMb = getProcessRssMb(serverProc.pid);
    for (const c of wsConns) c.close();

    // Allow connections and V8 young-gen buffers to settle after burst
    await new Promise((r) => setTimeout(r, 1000));
    const rssMb = getProcessRssMb(serverProc.pid);

    // Verify health after stress
    const healthAfter = await fetch(`${apiBase}/health`);
    assert.equal(healthAfter.status, 200);
    assert.equal(serverExited, false);
    assert.ok(rssMb < 256, `Backend settled RSS (${rssMb.toFixed(1)} MB) exceeded 256 MB budget (peak=${peakRssMb.toFixed(1)} MB)`);

    console.log(
      `LOCAL_LOAD_STRESS_PASSED=true TOTAL_REQS=${totalReqs} OK_2XX=${ok2xx} RATE_429=${status429} ` +
      `ERR_5XX=${status5xx} NET_ERR=${netErrors} P50_MS=${p50.toFixed(1)} P95_MS=${p95.toFixed(1)} ` +
      `STAGE_A_MS=${stageAMs.toFixed(0)} WS_CONNS=300 PEAK_RSS_MB=${peakRssMb.toFixed(1)} RSS_MB=${rssMb.toFixed(1)}`,
    );
  } finally {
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
  }
}

await main();
