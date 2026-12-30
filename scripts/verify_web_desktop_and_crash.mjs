#!/usr/bin/env node
/**
 * Black-box Desktop Viewport & Crash Verification for Kruz Web (`web/`)
 *
 * - Never touches http://127.0.0.1:5173 (spawns an isolated `vite preview` on 4179 or an ephemeral free port).
 * - Uses Chrome or Edge headless via CDP over Node's built-in HTTP + WebSocket (zero npm deps).
 * - Intercepts all Supabase / Railway / external API requests via CDP Fetch.enable so NO live data is mutated.
 * - Tests 1280x800 and 1440x900 viewports across auth flows and all 14 authenticated desktop views,
 *   checking sidebar non-clipping, zero horizontal overflow, zero overlapping buttons, and crash/error resilience.
 */

import { spawn, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT = path.resolve(__dirname, '..');
const WEB_DIR = path.join(ROOT, 'web');
const DIST_DIR = path.join(WEB_DIR, 'dist');

const PREFERRED_PREVIEW_PORT = 4179;
const VIEWPORTS = [
  { name: '1280x800', width: 1280, height: 800 },
  { name: '1440x900', width: 1440, height: 900 },
];

const SUPABASE_PROJECT_REF = 'zdtajtdueppkadhjqvgb';
const AUTH_STORAGE_KEY = `sb-${SUPABASE_PROJECT_REF}-auth-token`;
const MOCK_USER_ID = '11111111-1111-4111-8111-111111111111';
const MOCK_PEER_ID = '22222222-2222-4222-8222-222222222222';
const MOCK_POST_ID = '33333333-3333-4333-8333-333333333333';
const MOCK_SQUAD_POST_ID = '44444444-4444-4444-8444-444444444444';
const MOCK_CONVO_ID = '55555555-5555-4555-8555-555555555555';
const MOCK_CALL_ID = '66666666-6666-4666-8666-666666666666';

const TECHNICAL_LEAK_PATTERNS = [
  /\bpgrst\d*\b/i,
  /\bsqlstate\b/i,
  /\brpc\b/i,
  /\bsupabase\b/i,
  /\bpaystack\b/i,
  /\bstack\s*trace\b/i,
  /\bpostgres(ql)?\b/i,
  /\bTypeError:/,
  /\bReferenceError:/,
  /\bSyntaxError:/,
  /\brow-level security\b/i,
  /\bviolates\s+.*\s+constraint\b/i,
];

const STRICT_PAGE_LEAK_PATTERNS = [
  /\bpgrst\d*\b/i,
  /\bsqlstate\b/i,
  /\bstack\s*trace\b/i,
  /\bpostgres(ql)?\b/i,
  /\bTypeError:/,
  /\bReferenceError:/,
  /\bSyntaxError:/,
  /\brow-level security\b/i,
  /\bviolates\s+.*\s+constraint\b/i,
];

const DESKTOP_VIEWS = [
  { id: 'pulse', label: 'Home', query: '?tab=pulse', navKeywords: ['home', 'pulse'] },
  { id: 'squads', label: 'Squads', query: '?tab=squads', navKeywords: ['squads'] },
  { id: 'search', label: 'Explore / Search', query: '?view=search', navKeywords: ['explore', 'search'] },
  { id: 'notifications', label: 'Notifications', query: '?view=notifications', navKeywords: ['notifications', 'alerts'] },
  { id: 'chat', label: 'Messages', query: '?tab=chat', navKeywords: ['messages', 'chat'] },
  { id: 'calls', label: 'Calls', query: '?view=calls', navKeywords: ['calls'] },
  { id: 'vibe', label: 'VibeMatch', query: '?tab=vibe', navKeywords: ['vibematch', 'vibe'] },
  { id: 'reels', label: 'Reels', query: '?tab=reels', navKeywords: ['reels'] },
  { id: 'wallet', label: 'Wallet', query: '?view=wallet', navKeywords: ['wallet'] },
  { id: 'creator-studio', label: 'Creator Studio', query: '?view=creator-studio', navKeywords: ['creator studio', 'studio'] },
  { id: 'premium', label: 'Premium', query: '?view=premium', navKeywords: ['premium'] },
  { id: 'bookmarks', label: 'Bookmarks', query: '?view=bookmarks', navKeywords: ['bookmarks', 'saved'] },
  { id: 'profile', label: 'Profile', query: '?view=profile', navKeywords: ['profile'] },
  { id: 'settings', label: 'Settings', query: '?view=settings', navKeywords: ['settings'] },
];

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function isPortFree(port) {
  return new Promise((resolve) => {
    const srv = net.createServer();
    srv.once('error', () => resolve(false));
    srv.once('listening', () => {
      srv.close(() => resolve(true));
    });
    srv.listen(port, '127.0.0.1');
  });
}

function getFreePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.once('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const addr = srv.address();
      const port = typeof addr === 'object' && addr ? addr.port : 0;
      srv.close(() => resolve(port));
    });
  });
}

async function resolvePreviewPort() {
  if (PREFERRED_PREVIEW_PORT !== 5173 && (await isPortFree(PREFERRED_PREVIEW_PORT))) {
    return PREFERRED_PREVIEW_PORT;
  }
  const p = await getFreePort();
  if (p === 5173) return getFreePort();
  return p;
}

function findBrowserExecutable() {
  const candidates = [
    process.env.KRUZ_BROWSER_PATH,
    'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Google\\Chrome\\Application\\chrome.exe',
    'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
    'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
    '/usr/bin/google-chrome',
    '/usr/bin/chromium',
    '/usr/bin/chromium-browser',
  ].filter(Boolean);

  for (const c of candidates) {
    if (fs.existsSync(c)) return c;
  }
  throw new Error('Could not locate Chrome or Edge executable.');
}

function ensureWebBuilt() {
  const indexHtml = path.join(DIST_DIR, 'index.html');
  if (fs.existsSync(indexHtml)) return;
  console.log('[verify-web] web/dist not found — building web/...');
  const res =
    process.platform === 'win32'
      ? spawnSync('cmd.exe', ['/c', 'npx vite build'], { cwd: WEB_DIR, stdio: 'inherit' })
      : spawnSync('npx', ['vite', 'build'], { cwd: WEB_DIR, stdio: 'inherit' });
  if (res.status !== 0 || !fs.existsSync(indexHtml)) {
    throw new Error(`Failed to build web/ (exit code ${res.status})`);
  }
}

async function waitForHttpReady(url, timeoutMs = 20000) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    try {
      const res = await fetch(url);
      if (res.ok) return;
    } catch {
      // retry
    }
    await sleep(200);
  }
  throw new Error(`Timed out waiting for ${url}`);
}

function killProcessTree(child) {
  if (!child || child.pid == null) return;
  try {
    if (process.platform === 'win32') {
      spawnSync('taskkill', ['/PID', String(child.pid), '/T', '/F'], { stdio: 'ignore' });
    } else {
      child.kill('SIGTERM');
    }
  } catch {
    // ignore cleanup failure
  }
}

class CdpClient {
  constructor(wsUrl) {
    this.ws = new WebSocket(wsUrl);
    this.nextId = 1;
    this.pending = new Map();
    this.listeners = new Map();
    this.readyPromise = new Promise((resolve, reject) => {
      this.ws.addEventListener('open', () => resolve());
      this.ws.addEventListener('error', (err) => reject(err));
    });
    this.ws.addEventListener('message', (event) => {
      let msg;
      try {
        msg = JSON.parse(String(event.data));
      } catch {
        return;
      }
      if (msg.id !== undefined) {
        const entry = this.pending.get(msg.id);
        if (entry) {
          this.pending.delete(msg.id);
          if (msg.error) {
            entry.reject(new Error(`CDP ${entry.method}: ${msg.error.message || JSON.stringify(msg.error)}`));
          } else {
            entry.resolve(msg.result);
          }
        }
      } else if (msg.method) {
        const handlers = this.listeners.get(msg.method);
        if (handlers) {
          for (const h of handlers) {
            try {
              h(msg.params || {}, msg.sessionId);
            } catch (e) {
              console.error('[cdp listener error]', e);
            }
          }
        }
      }
    });
  }

  async connect() {
    await this.readyPromise;
  }

  send(method, params = {}, sessionId = undefined) {
    const id = this.nextId++;
    const payload = sessionId ? { id, method, params, sessionId } : { id, method, params };
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject, method });
      this.ws.send(JSON.stringify(payload));
    });
  }

  on(method, fn) {
    if (!this.listeners.has(method)) this.listeners.set(method, new Set());
    this.listeners.get(method).add(fn);
    return () => this.listeners.get(method)?.delete(fn);
  }

  async evaluate(expression, sessionId) {
    const res = await this.send(
      'Runtime.evaluate',
      {
        expression,
        awaitPromise: true,
        returnByValue: true,
      },
      sessionId,
    );
    if (res?.exceptionDetails) {
      throw new Error(`Page eval exception: ${res.exceptionDetails.text || JSON.stringify(res.exceptionDetails)}`);
    }
    return res?.result?.value;
  }

  close() {
    try {
      this.ws.close();
    } catch {
      // ignore
    }
  }
}

function buildMockSession() {
  const nowSec = Math.floor(Date.now() / 1000);
  const user = {
    id: MOCK_USER_ID,
    aud: 'authenticated',
    role: 'authenticated',
    email: 'tester@kruz.local',
    email_confirmed_at: new Date().toISOString(),
    app_metadata: { provider: 'email', providers: ['email'] },
    user_metadata: { display_name: 'Ada Tester', handle: 'adatester', campus: 'UNILAG' },
    created_at: new Date().toISOString(),
  };
  return {
    access_token: 'mock-jwt-access-token',
    token_type: 'bearer',
    expires_in: 3600,
    expires_at: nowSec + 3600,
    refresh_token: 'mock-refresh-token',
    user,
  };
}

function buildMockResponse(urlStr, method, mode) {
  const u = new URL(urlStr);
  const p = u.pathname;
  const nowIso = new Date().toISOString();

  if (mode === 'error500') {
    if (p.includes('/auth/v1/user')) {
      return { status: 200, body: buildMockSession().user };
    }
    if (p.includes('/auth/v1/token')) {
      return { status: 200, body: buildMockSession() };
    }
    return {
      status: 500,
      body: {
        code: 'PGRST500',
        message: 'Simulated PGRST SQLSTATE 42P01 Supabase Paystack failure',
        details: 'Internal rpc postgres error',
      },
    };
  }

  // Auth endpoints
  if (p.includes('/auth/v1/user')) {
    return { status: 200, body: buildMockSession().user };
  }
  if (p.includes('/auth/v1/token') || p.includes('/auth/v1/session')) {
    return { status: 200, body: buildMockSession() };
  }
  if (p.includes('/auth/v1/logout')) {
    return { status: 204, body: null };
  }

  if (mode === 'empty') {
    if (p.includes('/rest/v1/rpc/get_monetization_status')) {
      return { status: 200, body: null };
    }
    if (p.includes('/rest/v1/rpc/')) {
      return { status: 200, body: [] };
    }
    return { status: 200, body: [] };
  }

  // Normal hydrated data mode
  const profileRow = {
    id: MOCK_USER_ID,
    display_name: 'Ada Tester',
    handle: 'adatester',
    bio: 'Testing Kruz desktop layout & reliability.',
    campus: 'UNILAG',
    department: 'Computer Science',
    academic_level: '300L',
    avatar_url: null,
    banner_url: null,
    account_tier: 'premium',
    verified: true,
    is_gov: false,
    avatar_shape: 'circle',
    followers_count: 142,
    following_count: 38,
    posts_count: 12,
    kz_balance: 250.5,
    lifetime_earned_kz: 800,
    streak_count: 4,
    claimed_today: false,
    pinned_post_id: null,
    data_saver: true,
    theme_mode: 'dark',
    created_at: nowIso,
    verified_since: nowIso,
    notification_preferences: {
      push_enabled: true,
      profile_visits: true,
      mentions_replies: true,
      likes_reposts: true,
      new_followers: true,
      direct_messages: true,
      vibe_calls: true,
      live_spaces: true,
      campus_highlights: true,
      wallet_monetization: true,
      account_alerts: true,
      posts: true,
      suggested_posts: true,
      community_posts: true,
      contact_joined: true,
      draft_reminders: true,
    },
    ai_preferences: {},
  };

  if (p.includes('/rest/v1/rpc/get_suggested_creators')) {
    const creators = Array.from({ length: 12 }, (_, idx) => {
      const isFortune = idx === 5;
      return {
        id: isFortune ? 'b388ea86-562a-4059-93e1-a396942860a1' : `99999999-9999-4999-8999-${String(idx).padStart(12, '0')}`,
        display_name: isFortune ? 'Fortune' : `Campus Creator ${idx + 1}`,
        handle: isFortune ? 'fortune' : `creator_${idx + 1}`,
        bio: isFortune ? 'Founder at Kruz' : `UNILAG Creator ${idx + 1}`,
        campus: 'UNILAG',
        avatar_url: null,
        account_tier: isFortune ? 'premium' : 'free',
        verified: isFortune,
        avatar_shape: 'circle',
        followers_count: 100 + idx * 5,
        is_following: false,
        is_featured: isFortune,
      };
    });
    return { status: 200, body: creators };
  }

  if (p.includes('/rest/v1/post_drafts')) {
    return {
      status: 200,
      body: [
        {
          id: 'dddddddd-dddd-4ddd-8ddd-dddddddddddd',
          user_id: MOCK_USER_ID,
          kind: 'pulse',
          thread_items_json: [{ id: 'd1', text: 'Saved lecture thread draft', mediaItems: [] }],
          media_json: [],
          reply_policy: 'everyone',
          reminder_at: null,
          created_at: nowIso,
          updated_at: nowIso,
        },
      ],
    };
  }

  if (p.includes('/rest/v1/rpc/get_my_monetization_status') || p.includes('/rest/v1/rpc/get_monetization_status') || p.includes('/v1/monetization/status')) {
    return {
      status: 200,
      body: {
        has_pin: true,
        virtual_account: null,
        subscription_plan: null,
        my_subscriptions: [],
        balances: {
          available_kobo: 1250000,
          pending_kobo: 150000,
          lifetime_earned_kobo: 4500000,
          estimated_cycle_kobo: 320000,
          current_cycle_pool_kobo: 10000000,
          current_cycle_quality_score: 88,
          current_cycle_qualified_views: 12000,
          current_cycle_verified_views: 3400,
          tier_multiplier_bps: 10000,
        },
        enrollment: {
          tips_enabled: true,
          rewards_enabled: true,
          suspended: false,
          tier1_eligible: true,
          tier2_eligible: true,
        },
        config: {
          tips_min_followers: 100,
          tips_min_views_90d: 1000,
          tips_min_account_days: 7,
          tips_min_posts_30d: 3,
          tips_platform_fee_bps: 500,
          rewards_min_followers: 500,
          rewards_min_verified_followers: 10,
          rewards_min_views_90d: 5000,
          rewards_min_account_days: 30,
          rewards_min_posts_30d: 5,
          rewards_pool_bps: 2000,
          rewards_per_creator_cap_bps: 1000,
          min_withdrawal_kobo: 100000,
          daily_withdrawal_limit_kobo: 50000000,
          hold_days: 7,
          wallet_deposits_enabled: true,
          p2p_transfers_enabled: true,
          creator_subscriptions_enabled: true,
          subscription_platform_fee_bps: 1000,
        },
        tier1_gates: [],
        tier2_gates: [],
        accounts: [],
        payout_requests: [],
        ledger: [],
      },
    };
  }

  if (p.includes('/rest/v1/rpc/list_my_calls')) {
    return {
      status: 200,
      body: [
        {
          id: MOCK_CALL_ID,
          host_id: MOCK_USER_ID,
          call_type: 'voice',
          mode: 'direct',
          title: 'Design Sync',
          status: 'ended',
          my_status: 'joined',
          invite_code: 'KRZ-104',
          created_at: nowIso,
          participants: [],
        },
      ],
    };
  }

  if (p.includes('/rest/v1/rpc/list_mutual_friends')) {
    return {
      status: 200,
      body: [
        {
          id: MOCK_PEER_ID,
          display_name: 'Chidi Obi',
          handle: 'chidi',
          campus: 'UNILAG',
          avatar_url: null,
        },
      ],
    };
  }

  if (p.includes('/rest/v1/rpc/join_vibe_queue')) {
    return { status: 200, body: { matched: false, queued: true } };
  }

  if (p.includes('/rest/v1/rpc/')) {
    return { status: 200, body: [] };
  }

  if (p.includes('/rest/v1/profiles')) {
    const single = (u.searchParams.get('id') || '').includes(MOCK_USER_ID);
    return { status: 200, body: single ? [profileRow] : [profileRow] };
  }

  if (p.includes('/rest/v1/posts')) {
    const isScheduledQuery = (u.searchParams.get('status') || '').includes('scheduled');
    if (isScheduledQuery || u.searchParams.has('thread_root_id')) {
      return { status: 200, body: [] };
    }
    const pulseItems = Array.from({ length: 12 }, (_, idx) => ({
      id: idx === 0 ? MOCK_POST_ID : `33333333-3333-4333-8333-${String(idx + 10).padStart(12, '0')}`,
      kind: 'pulse',
      status: 'published',
      deleted_at: null,
      author_id: MOCK_USER_ID,
      body: idx === 0
        ? 'Welcome to Kruz desktop verification run! #UNILAG #CampusTech'
        : `Campus update #${idx + 1}: smooth 60fps virtualized feed check on #UNILAG #Kruz — testing real multi-line desktop card layout and scroll restoration`,
      campus: 'UNILAG',
      topic: idx % 2 === 0 ? 'Campus Life' : 'Tech',
      created_at: new Date(Date.now() - idx * 60000).toISOString(),
      likes_count: 14 + idx,
      reposts_count: 3,
      replies_count: 1,
      views_count: 120 + idx * 10,
      author: profileRow,
    }));
    const squadItems = [
      {
        id: MOCK_SQUAD_POST_ID,
        kind: 'squad',
        status: 'published',
        deleted_at: null,
        community_slug: 'k/unilag-tech',
        flair: 'Discussion',
        title: 'Desktop verification check',
        body: 'Squads desktop card check on Kruz',
        author_id: MOCK_USER_ID,
        campus: 'UNILAG',
        upvotes_count: 14,
        downvotes_count: 2,
        replies_count: 1,
        created_at: nowIso,
        author: profileRow,
      },
      {
        id: '44444444-4444-4444-8444-000000000002',
        kind: 'squad',
        status: 'published',
        deleted_at: null,
        community_slug: 'k/unilag-tech',
        flair: 'Resources',
        title: 'Second squad thread',
        body: 'Another published squad thread for scroll and layout verification',
        author_id: MOCK_USER_ID,
        campus: 'UNILAG',
        upvotes_count: 8,
        downvotes_count: 1,
        replies_count: 0,
        created_at: new Date(Date.now() - 120000).toISOString(),
        author: profileRow,
      },
    ];
    const kindParam = u.searchParams.get('kind') || '';
    if (kindParam.includes('eq.squad')) return { status: 200, body: squadItems };
    if (kindParam.includes('eq.pulse')) return { status: 200, body: pulseItems };
    return { status: 200, body: [...pulseItems, ...squadItems] };
  }

  if (p.includes('/rest/v1/communities')) {
    return {
      status: 200,
      body: [
        {
          id: '77777777-7777-4777-8777-777777777777',
          slug: 'k/unilag-tech',
          name: 'UNILAG Tech',
          description: 'Builders on campus',
          campus: 'UNILAG',
          members_count: 42,
        },
      ],
    };
  }

  if (p.includes('/rest/v1/conversations')) {
    return {
      status: 200,
      body: [
        {
          id: MOCK_CONVO_ID,
          title: 'Chidi Obi',
          is_group: false,
          updated_at: nowIso,
        },
      ],
    };
  }

  if (p.includes('/rest/v1/notifications')) {
    return {
      status: 200,
      body: [
        {
          id: '88888888-8888-4888-8888-888888888888',
          user_id: MOCK_USER_ID,
          kind: 'transfer',
          title: 'Transfer Received',
          body: 'You received ₦1,500.00 from @chidi',
          target_tab: 'wallet',
          read: false,
          created_at: nowIso,
        },
      ],
    };
  }

  if (p.includes('/rest/v1/')) {
    return { status: 200, body: method === 'POST' ? {} : [] };
  }

  return { status: 200, body: { ok: true } };
}

function makeMockInterceptor(cdp, sessionId, state) {
  return async (params) => {
    const reqUrl = params.request?.url || '';
    const isInterceptTarget =
      reqUrl.includes('supabase.co') ||
      reqUrl.includes('railway.app') ||
      reqUrl.includes('paystack.co');

    if (!isInterceptTarget) {
      await cdp.send('Fetch.continueRequest', { requestId: params.requestId }, sessionId).catch(() => {});
      return;
    }

    if (params.request?.method === 'OPTIONS') {
      await cdp
        .send(
          'Fetch.fulfillRequest',
          {
            requestId: params.requestId,
            responseCode: 204,
            responseHeaders: [
              { name: 'Access-Control-Allow-Origin', value: '*' },
              { name: 'Access-Control-Allow-Headers', value: '*' },
              { name: 'Access-Control-Allow-Methods', value: 'GET,POST,PUT,PATCH,DELETE,OPTIONS' },
            ],
            body: '',
          },
          sessionId,
        )
        .catch(() => {});
      return;
    }

    const mock = buildMockResponse(reqUrl, params.request?.method || 'GET', state.mockMode);
    const jsonText = mock.body === null ? '' : JSON.stringify(mock.body);
    await cdp
      .send(
        'Fetch.fulfillRequest',
        {
          requestId: params.requestId,
          responseCode: mock.status,
          responseHeaders: [
            { name: 'Content-Type', value: 'application/json; charset=utf-8' },
            { name: 'Access-Control-Allow-Origin', value: '*' },
            { name: 'Access-Control-Allow-Headers', value: '*' },
          ],
          body: Buffer.from(jsonText, 'utf8').toString('base64'),
        },
        sessionId,
      )
      .catch(() => {});
  };
}

async function seedAuthStorage(cdp, sessionId, baseUrl) {
  const session = buildMockSession();
  const sessionJson = JSON.stringify(session);
  await cdp.evaluate(
    `(() => {
      try {
        localStorage.setItem(${JSON.stringify(AUTH_STORAGE_KEY)}, ${JSON.stringify(sessionJson)});
        localStorage.setItem('kruz_theme_mode', 'dark');
      } catch (e) {}
      return true;
    })()`,
    sessionId,
  );
  // Ensure page is on baseUrl
  if (!baseUrl) return;
}

async function clearAuthStorage(cdp, sessionId) {
  await cdp.evaluate(
    `(() => {
      try {
        localStorage.removeItem(${JSON.stringify(AUTH_STORAGE_KEY)});
      } catch (e) {}
      return true;
    })()`,
    sessionId,
  );
}

async function navigateAndWait(cdp, sessionId, url, waitMs = 450) {
  await cdp.send('Page.navigate', { url }, sessionId);
  await sleep(waitMs);
  await cdp.evaluate(
    `new Promise((resolve) => {
      if (document.readyState === 'complete') requestAnimationFrame(() => setTimeout(resolve, 120));
      else window.addEventListener('load', () => requestAnimationFrame(() => setTimeout(resolve, 120)), { once: true });
    })`,
    sessionId,
  );
}

async function inspectViewportMetrics(cdp, sessionId, options = { checkRail: true }) {
  return cdp.evaluate(
    `(() => {
      const vw = window.innerWidth;
      const vh = window.innerHeight;
      const docOverflow = document.documentElement.scrollWidth > vw + 1;
      const bodyOverflow = document.body ? document.body.scrollWidth > vw + 1 : false;

      const isLayoutVisible = (el) => {
        const st = getComputedStyle(el);
        if (st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity) === 0) return false;
        const r = el.getBoundingClientRect();
        return r.width > 1 && r.height > 1;
      };

      const isExposedToUser = (el) => {
        if (!isLayoutVisible(el)) return false;
        const r = el.getBoundingClientRect();
        if (r.bottom <= 0 || r.top >= vh || r.right <= 0 || r.left >= vw) return false;
        const cx = Math.min(vw - 1, Math.max(0, r.left + r.width / 2));
        const cy = Math.min(vh - 1, Math.max(0, r.top + r.height / 2));
        const hit = document.elementFromPoint(cx, cy);
        if (!hit) return false;
        return el.contains(hit) || hit.contains(el);
      };

      const rectsOverlap = (a, b) => {
        const pad = 2;
        return !(a.right <= b.left + pad || b.right <= a.left + pad || a.bottom <= b.top + pad || b.bottom <= a.top + pad);
      };

      const describeEl = (el) => {
        const txt = (el.innerText || el.getAttribute('aria-label') || '').trim().replace(/\\s+/g, ' ').slice(0, 40);
        return (el.tagName.toLowerCase() + (el.className ? '.' + String(el.className).trim().split(/\\s+/).join('.') : '') + (txt ? '[' + txt + ']' : ''));
      };

      const buttons = Array.from(document.querySelectorAll('button, a[role="button"], [role="button"]')).filter(isExposedToUser);
      const overlaps = [];
      for (let i = 0; i < buttons.length; i++) {
        const aEl = buttons[i];
        const a = aEl.getBoundingClientRect();
        for (let j = i + 1; j < buttons.length; j++) {
          const bEl = buttons[j];
          if (aEl.contains(bEl) || bEl.contains(aEl)) continue;
          const b = bEl.getBoundingClientRect();
          if (rectsOverlap(a, b)) {
            overlaps.push(describeEl(aEl) + ' <-> ' + describeEl(bEl));
          }
        }
      }

      let railReport = null;
      if (${options.checkRail ? 'true' : 'false'}) {
        const rail = document.querySelector('.desktop-rail-left');
        if (!rail) {
          railReport = { present: false };
        } else {
          const railStyle = getComputedStyle(rail);
          const railRect = rail.getBoundingClientRect();
          const railBtns = Array.from(rail.querySelectorAll('button, a')).filter(isLayoutVisible);
          const clippedButtons = [];
          for (const btn of railBtns) {
            const br = btn.getBoundingClientRect();
            if (br.bottom > vh + 1 || br.top < -1) {
              clippedButtons.push({
                label: describeEl(btn),
                top: Math.round(br.top),
                bottom: Math.round(br.bottom),
                vh,
              });
            }
          }
          railReport = {
            present: railStyle.display !== 'none' && railRect.width > 0,
            scrollHeight: Math.round(rail.scrollHeight),
            clientHeight: Math.round(rail.clientHeight),
            verticalClip: rail.scrollHeight > rail.clientHeight + 2,
            buttonCount: railBtns.length,
            clippedButtons,
          };
        }
      }

      const visibleText = (document.body?.innerText || '').slice(0, 12000);
      const alertText = Array.from(document.querySelectorAll('[role="alert"], .toast, .toast-banner, .kchat-live-banner, .error-banner, .auth-error'))
        .map((el) => el.innerText || '')
        .join('\\n');
      return {
        vw,
        vh,
        scrollWidth: document.documentElement.scrollWidth,
        docOverflow,
        bodyOverflow,
        overlaps: overlaps.slice(0, 8),
        railReport,
        visibleText,
        alertText,
      };
    })()`,
    sessionId,
  );
}

async function tryClickRailNav(cdp, sessionId, viewSpec) {
  return cdp.evaluate(
    `(() => {
      const keywords = ${JSON.stringify(viewSpec.navKeywords)};
      const rail = document.querySelector('.desktop-rail-left');
      if (!rail) return { clicked: false, reason: 'no-rail' };
      const btns = Array.from(rail.querySelectorAll('button, a'));
      const matchBtn = (list) => list.find((b) => {
        const st = getComputedStyle(b);
        if (st.display === 'none' || st.visibility === 'hidden') return false;
        const txt = ((b.innerText || '') + ' ' + (b.getAttribute('aria-label') || '') + ' ' + (b.getAttribute('title') || '')).toLowerCase();
        return keywords.some((kw) => txt.includes(kw));
      });
      let target = matchBtn(btns);
      if (target) {
        target.click();
        return { clicked: true, via: 'rail-direct' };
      }
      // Try opening a "More" popover inside the left rail if consolidated
      const moreBtn = btns.find((b) => {
        const txt = ((b.innerText || '') + ' ' + (b.getAttribute('aria-label') || '')).toLowerCase();
        return txt.includes('more');
      });
      if (moreBtn) {
        moreBtn.click();
        const allBtns = Array.from(document.querySelectorAll('button, a'));
        target = matchBtn(allBtns);
        if (target) {
          target.click();
          return { clicked: true, via: 'rail-more' };
        }
      }
      return { clicked: false, reason: 'button-not-found' };
    })()`,
    sessionId,
  );
}

function findTechnicalLeaks(metrics) {
  const hits = [];
  for (const re of STRICT_PAGE_LEAK_PATTERNS) {
    const m = (metrics.visibleText || '').match(re);
    if (m) hits.push(m[0]);
  }
  for (const re of TECHNICAL_LEAK_PATTERNS) {
    const m = (metrics.alertText || '').match(re);
    if (m && !hits.includes(m[0])) hits.push(m[0]);
  }
  return hits;
}

const STATIC_MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.wasm': 'application/wasm',
  '.woff2': 'font/woff2',
};

function startStaticPreviewServer(distDir, port) {
  return new Promise((resolve, reject) => {
    const indexHtml = fs.readFileSync(path.join(distDir, 'index.html'));
    const server = http.createServer((req, res) => {
      try {
        const reqPath = decodeURIComponent((req.url || '/').split('?')[0]);
        const safeRel = path.normalize(reqPath).replace(/^(\.\.(\/|\\|$))+/, '').replace(/^[/\\]+/, '');
        let filePath = safeRel ? path.join(distDir, safeRel) : path.join(distDir, 'index.html');
        if (!filePath.startsWith(distDir) || !fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
          filePath = path.join(distDir, 'index.html');
          res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-cache' });
          res.end(indexHtml);
          return;
        }
        const ext = path.extname(filePath).toLowerCase();
        res.writeHead(200, {
          'Content-Type': STATIC_MIME[ext] || 'application/octet-stream',
          'Cache-Control': ext === '.wasm' ? 'public, max-age=3600' : 'no-cache',
        });
        fs.createReadStream(filePath).pipe(res);
      } catch {
        res.writeHead(500);
        res.end('Internal error');
      }
    });
    server.once('error', reject);
    server.listen(port, '127.0.0.1', () => resolve(server));
  });
}

async function runTests() {
  const failures = [];
  const warnings = [];
  const report = [];

  ensureWebBuilt();
  const previewPort = await resolvePreviewPort();
  const baseUrl = `http://127.0.0.1:${previewPort}`;
  const browserBin = findBrowserExecutable();
  const userDataDir = fs.mkdtempSync(path.join(os.tmpdir(), 'kruz-web-cdp-'));

  let staticServer = null;
  let browserProc = null;
  let cdp = null;

  try {
    console.log(`[verify-web] Starting Node HTTP preview server for web/dist at ${baseUrl}`);
    staticServer = await startStaticPreviewServer(DIST_DIR, previewPort);

    const debugPort = await getFreePort();
    console.log(`[verify-web] Launching headless browser (${path.basename(browserBin)}) on CDP port ${debugPort}`);
    browserProc = spawn(
      browserBin,
      [
        '--headless=new',
        `--remote-debugging-port=${debugPort}`,
        `--user-data-dir=${userDataDir}`,
        '--no-first-run',
        '--no-default-browser-check',
        '--disable-gpu',
        '--disable-background-timer-throttling',
        '--autoplay-policy=no-user-gesture-required',
        'about:blank',
      ],
      { stdio: ['ignore', 'pipe', 'pipe'] },
    );

    await waitForHttpReady(`http://127.0.0.1:${debugPort}/json/version`, 15000);
    const verResp = await fetch(`http://127.0.0.1:${debugPort}/json/version`);
    const verJson = await verResp.json();
    cdp = new CdpClient(verJson.webSocketDebuggerUrl);
    await cdp.connect();

    const { targetId } = await cdp.send('Target.createTarget', { url: 'about:blank' });
    const { sessionId } = await cdp.send('Target.attachToTarget', { targetId, flatten: true });

    const runtimeErrors = [];
    const consoleErrors = [];
    const mockState = { mockMode: 'normal' };

    cdp.on('Runtime.exceptionThrown', (params, sid) => {
      if (sid && sid !== sessionId) return;
      const desc = params?.exceptionDetails?.exception?.description || params?.exceptionDetails?.text || 'Unknown exception';
      runtimeErrors.push(desc);
    });

    cdp.on('Runtime.consoleAPICalled', (params, sid) => {
      if (sid && sid !== sessionId) return;
      if (params.type === 'error') {
        const txt = (params.args || []).map((a) => a.value ?? a.description ?? '').join(' ');
        // Ignore expected simulated 500 network resource log during error500 phase
        if (mockState.mockMode === 'error500' && /status of 500|Failed to load resource/i.test(txt)) return;
        consoleErrors.push(txt);
      }
    });

    await cdp.send('Page.enable', {}, sessionId);
    await cdp.send('Runtime.enable', {}, sessionId);
    await cdp.send('Network.enable', {}, sessionId);
    await cdp.send(
      'Fetch.enable',
      {
        patterns: [
          { urlPattern: '*supabase.co*', requestStage: 'Request' },
          { urlPattern: '*railway.app*', requestStage: 'Request' },
          { urlPattern: '*paystack.co*', requestStage: 'Request' },
        ],
      },
      sessionId,
    );
    cdp.on('Fetch.requestPaused', (params, sid) => {
      if (sid && sid !== sessionId) return;
      void makeMockInterceptor(cdp, sessionId, mockState)(params);
    });

    for (const vp of VIEWPORTS) {
      await cdp.send(
        'Emulation.setDeviceMetricsOverride',
        { width: vp.width, height: vp.height, deviceScaleFactor: 1, mobile: false },
        sessionId,
      );

      // ------------------------------------------------------------------
      // 1. Auth Flows (Welcome -> Create Account -> Login)
      // ------------------------------------------------------------------
      await navigateAndWait(cdp, sessionId, `${baseUrl}/?view=welcome`, 500);
      await clearAuthStorage(cdp, sessionId);
      await navigateAndWait(cdp, sessionId, `${baseUrl}/?view=welcome`, 500);

      const welcomeMetrics = await inspectViewportMetrics(cdp, sessionId, { checkRail: false });
      if (welcomeMetrics.docOverflow || welcomeMetrics.bodyOverflow) {
        failures.push(`[${vp.name}] Welcome screen horizontal overflow: scrollWidth=${welcomeMetrics.scrollWidth} > vw=${welcomeMetrics.vw}`);
      }
      if (welcomeMetrics.overlaps.length > 0) {
        failures.push(`[${vp.name}] Welcome overlapping buttons: ${welcomeMetrics.overlaps.join(', ')}`);
      }
      const welcomeCtasVisible = await cdp.evaluate(
        `(() => {
          const btns = Array.from(document.querySelectorAll('button')).filter((b) => {
            const r = b.getBoundingClientRect();
            return r.width > 0 && r.height > 0;
          });
          const hasCreate = btns.some((b) => /get started|create account/i.test(b.innerText || '') && b.getBoundingClientRect().bottom <= window.innerHeight);
          const hasLogin = btns.some((b) => /log in|sign in/i.test(b.innerText || '') && b.getBoundingClientRect().bottom <= window.innerHeight);
          return { hasCreate, hasLogin };
        })()`,
        sessionId,
      );
      if (!welcomeCtasVisible.hasCreate || !welcomeCtasVisible.hasLogin) {
        failures.push(`[${vp.name}] Welcome primary CTAs not cleanly visible within viewport (${JSON.stringify(welcomeCtasVisible)})`);
      }

      // Click Get Started / Create Account
      await cdp.evaluate(
        `(() => {
          const btn = Array.from(document.querySelectorAll('button')).find((b) => /get started|create account/i.test(b.innerText || ''));
          if (btn) btn.click();
          return Boolean(btn);
        })()`,
        sessionId,
      );
      await sleep(350);
      const signupMetrics = await inspectViewportMetrics(cdp, sessionId, { checkRail: false });
      if (signupMetrics.docOverflow || signupMetrics.overlaps.length > 0) {
        failures.push(`[${vp.name}] Create Account flow overflow/overlap: overflow=${signupMetrics.docOverflow} overlaps=${signupMetrics.overlaps.join(', ')}`);
      }

      // Navigate to Login flow
      await navigateAndWait(cdp, sessionId, `${baseUrl}/?view=login`, 450);
      const loginMetrics = await inspectViewportMetrics(cdp, sessionId, { checkRail: false });
      if (loginMetrics.docOverflow || loginMetrics.overlaps.length > 0) {
        failures.push(`[${vp.name}] Login flow overflow/overlap: overflow=${loginMetrics.docOverflow} overlaps=${loginMetrics.overlaps.join(', ')}`);
      }
      report.push(`[${vp.name}] Auth flows checked (welcome, signup_1, login)`);

      // ------------------------------------------------------------------
      // 2. Authenticated Desktop Shell + All 14 Views
      // ------------------------------------------------------------------
      mockState.mockMode = 'normal';
      await navigateAndWait(cdp, sessionId, `${baseUrl}/?tab=pulse`, 400);
      await seedAuthStorage(cdp, sessionId, baseUrl);
      await navigateAndWait(cdp, sessionId, `${baseUrl}/?tab=pulse`, 600);

      for (const view of DESKTOP_VIEWS) {
        const navRes = await tryClickRailNav(cdp, sessionId, view);
        if (!navRes.clicked) {
          // Fallback to query route if left rail consolidated item into utility strip/popover
          warnings.push(`[${vp.name}] View "${view.id}" (${view.label}) not directly matched in .desktop-rail-left; navigated via ${view.query}`);
          await navigateAndWait(cdp, sessionId, `${baseUrl}/${view.query}`, 450);
        } else {
          await sleep(350);
        }

        const metrics = await inspectViewportMetrics(cdp, sessionId, { checkRail: true });
        if (metrics.docOverflow || metrics.bodyOverflow) {
          failures.push(`[${vp.name}] View "${view.id}" horizontal overflow: scrollWidth=${metrics.scrollWidth} > vw=${metrics.vw}`);
        }
        if (metrics.overlaps.length > 0) {
          failures.push(`[${vp.name}] View "${view.id}" overlapping buttons: ${metrics.overlaps.join('; ')}`);
        }
        if (!metrics.railReport?.present) {
          failures.push(`[${vp.name}] View "${view.id}" .desktop-rail-left missing or hidden`);
        } else {
          if (metrics.railReport.verticalClip) {
            failures.push(
              `[${vp.name}] View "${view.id}" .desktop-rail-left clipped vertically: scrollHeight=${metrics.railReport.scrollHeight} > clientHeight=${metrics.railReport.clientHeight}`,
            );
          }
          if (metrics.railReport.clippedButtons.length > 0) {
            failures.push(
              `[${vp.name}] View "${view.id}" sidebar buttons extend beyond viewport height: ${JSON.stringify(metrics.railReport.clippedButtons)}`,
            );
          }
        }
        const leaks = findTechnicalLeaks(metrics);
        if (leaks.length > 0) {
          failures.push(`[${vp.name}] View "${view.id}" leaked technical text: ${leaks.join(', ')}`);
        }
      }
      report.push(`[${vp.name}] All ${DESKTOP_VIEWS.length} authenticated desktop views checked`);

      // Verify 3-column desktop geometry, Who to Follow (up to 10 with @fortune #1), and scroll smoothness
      await navigateAndWait(cdp, sessionId, `${baseUrl}/?tab=pulse`, 550);
      const desktopLayoutCheck = await cdp.evaluate(
        `(() => {
          const left = document.querySelector('.desktop-rail-left')?.getBoundingClientRect();
          const center = document.querySelector('.mobile-shell')?.getBoundingClientRect();
          const right = document.querySelector('.desktop-rail-right')?.getBoundingClientRect();
          const cards = Array.from(document.querySelectorAll('.desktop-rail-right .desktop-side-card'));
          const wtfCard = cards.find((c) => /who to follow/i.test(c.innerText || ''));
          const wtfHandles = wtfCard
            ? Array.from(wtfCard.querySelectorAll('span')).map((s) => (s.innerText || '').trim()).filter((t) => t.startsWith('@'))
            : [];
          const wtfFollowButtons = wtfCard
            ? Array.from(wtfCard.querySelectorAll('button')).filter((b) => /^(follow|following)$/i.test((b.innerText || '').trim()))
            : [];
          return {
            leftWidth: left ? Math.round(left.width) : 0,
            centerWidth: center ? Math.round(center.width) : 0,
            rightWidth: right ? Math.round(right.width) : 0,
            wtfCount: wtfFollowButtons.length,
            firstHandle: wtfHandles[0] || null,
          };
        })()`,
        sessionId,
      );
      if (desktopLayoutCheck.leftWidth < 240 || desktopLayoutCheck.centerWidth > 620 || desktopLayoutCheck.rightWidth < 300) {
        failures.push(`[${vp.name}] 3-column desktop geometry invalid: ${JSON.stringify(desktopLayoutCheck)}`);
      }
      if (desktopLayoutCheck.wtfCount !== 10 || desktopLayoutCheck.firstHandle !== '@fortune') {
        failures.push(`[${vp.name}] Who to Follow override failed (expected 10 items with @fortune #1): ${JSON.stringify(desktopLayoutCheck)}`);
      }

      // Scroll smoothness & window.scrollY preservation across post detail open/close
      await cdp.evaluate(
        `(() => {
          window.__kruzLongTasks = 0;
          window.__kruzCls = 0;
          try {
            if (PerformanceObserver.supportedEntryTypes?.includes('longtask')) {
              const po = new PerformanceObserver((list) => { window.__kruzLongTasks += list.getEntries().length; });
              po.observe({ type: 'longtask', buffered: false });
            }
            if (PerformanceObserver.supportedEntryTypes?.includes('layout-shift')) {
              const co = new PerformanceObserver((list) => {
                for (const e of list.getEntries()) {
                  if (!e.hadRecentInput) window.__kruzCls += e.value;
                }
              });
              co.observe({ type: 'layout-shift', buffered: false });
            }
          } catch {}
          window.scrollTo(0, 420);
        })()`,
        sessionId,
      );
      await sleep(220);
      const scrollCheck = await cdp.evaluate(
        `(() => ({
          scrollY: Math.round(window.scrollY),
          longTasks: window.__kruzLongTasks || 0,
          cls: Number((window.__kruzCls || 0).toFixed(4)),
        }))()`,
        sessionId,
      );
      if (scrollCheck.longTasks > 0 || scrollCheck.cls >= 0.02) {
        failures.push(`[${vp.name}] Scroll jank detected: ${JSON.stringify(scrollCheck)}`);
      }
      if (scrollCheck.scrollY <= 50) {
        failures.push(`[${vp.name}] Feed did not scroll meaningfully (expected scrollY > 50, got ${scrollCheck.scrollY})`);
      } else {
        const openedDetail = await cdp.evaluate(
          `(() => {
            const firstPost = document.querySelector('article.k-card[data-post-id]');
            if (firstPost) firstPost.click();
            return Boolean(firstPost);
          })()`,
          sessionId,
        );
        await sleep(220);
        const detailPresent = await cdp.evaluate(`Boolean(document.querySelector('.thread-page'))`, sessionId);
        if (!openedDetail || !detailPresent) {
          failures.push(`[${vp.name}] Clicking pulse card did not open .thread-page (opened=${openedDetail}, present=${detailPresent})`);
        } else {
          await cdp.evaluate(
            `(() => {
              const backBtn = document.querySelector('.thread-page button[aria-label="Back"]');
              if (backBtn) backBtn.click();
            })()`,
            sessionId,
          );
          await sleep(260);
          const restoredY = await cdp.evaluate(`Math.round(window.scrollY)`, sessionId);
          if (Math.abs(restoredY - scrollCheck.scrollY) > 2) {
            failures.push(`[${vp.name}] scrollY not preserved on post open/close (delta > 2px): before=${scrollCheck.scrollY}, after=${restoredY}`);
          }
        }
      }
      report.push(`[${vp.name}] 3-col layout, Who to Follow (10, @fortune #1), and scroll smoothness verified`);
    }

    // ------------------------------------------------------------------
    // 3. Crash Tests: Rapid Navigation, Empty/Null Payloads, 500s, Offline/Online
    // ------------------------------------------------------------------
    await cdp.send(
      'Emulation.setDeviceMetricsOverride',
      { width: 1280, height: 800, deviceScaleFactor: 1, mobile: false },
      sessionId,
    );

    // 3a. Rapid navigation
    mockState.mockMode = 'normal';
    await navigateAndWait(cdp, sessionId, `${baseUrl}/?tab=pulse`, 400);
    for (let round = 0; round < 2; round++) {
      for (const view of DESKTOP_VIEWS) {
        await tryClickRailNav(cdp, sessionId, view);
        await sleep(50);
      }
    }
    await sleep(300);
    report.push('[crash] Rapid navigation across all views completed');

    // 3b. Null / empty API payloads
    mockState.mockMode = 'empty';
    for (const q of ['?tab=pulse', '?tab=squads', '?tab=vibe', '?tab=reels', '?tab=chat', '?view=wallet', '?view=notifications', '?view=calls']) {
      await navigateAndWait(cdp, sessionId, `${baseUrl}/${q}`, 350);
      const m = await inspectViewportMetrics(cdp, sessionId, { checkRail: true });
      if (m.docOverflow) failures.push(`[empty-payload] Horizontal overflow on ${q}`);
    }
    report.push('[crash] Null/empty API payload stress test completed');

    // 3c. HTTP 500 API payloads + error formatting check
    mockState.mockMode = 'error500';
    for (const q of ['?tab=pulse', '?tab=vibe', '?view=wallet', '?view=calls', '?view=notifications']) {
      await navigateAndWait(cdp, sessionId, `${baseUrl}/${q}`, 400);
      const m = await inspectViewportMetrics(cdp, sessionId, { checkRail: true });
      const leaks = findTechnicalLeaks(m);
      if (leaks.length > 0) {
        failures.push(`[error500] Technical error leak on ${q}: ${leaks.join(', ')}`);
      }
    }
    report.push('[crash] HTTP 500 & non-technical error message check completed');

    // 3d. Network disconnect / reconnect
    mockState.mockMode = 'normal';
    await cdp.send('Network.emulateNetworkConditions', {
      offline: true,
      latency: 0,
      downloadThroughput: 0,
      uploadThroughput: 0,
    }, sessionId);
    await cdp.evaluate(`window.dispatchEvent(new Event('offline'))`, sessionId);
    await sleep(300);
    await cdp.send('Network.emulateNetworkConditions', {
      offline: false,
      latency: 0,
      downloadThroughput: -1,
      uploadThroughput: -1,
    }, sessionId);
    await cdp.evaluate(`window.dispatchEvent(new Event('online'))`, sessionId);
    await sleep(400);
    report.push('[crash] Disconnect / reconnect resilience check completed');

    if (runtimeErrors.length > 0) {
      failures.push(`Uncaught Runtime.exceptionThrown (${runtimeErrors.length}): ${runtimeErrors.slice(0, 5).join(' | ')}`);
    }
    if (consoleErrors.length > 0) {
      failures.push(`Console errors (${consoleErrors.length}): ${consoleErrors.slice(0, 5).join(' | ')}`);
    }
  } finally {
    cdp?.close();
    killProcessTree(browserProc);
    if (staticServer) {
      await new Promise((resolve) => staticServer.close(() => resolve()));
    }
    try {
      fs.rmSync(userDataDir, { recursive: true, force: true });
    } catch {
      // ignore temp cleanup errors
    }
  }

  console.log('\n=== Kruz Web Desktop & Crash Verification ===');
  for (const line of report) console.log(`  PASS: ${line}`);
  for (const w of warnings) console.log(`  WARN: ${w}`);
  if (failures.length > 0) {
    console.error('\nFAILURES:');
    for (const f of failures) console.error(`  FAIL: ${f}`);
    process.exitCode = 1;
  } else {
    console.log('\nALL WEB DESKTOP & CRASH CHECKS PASSED.');
  }
}

runTests().catch((err) => {
  console.error('[verify-web] Fatal error:', err);
  process.exitCode = 1;
});
