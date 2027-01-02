import crypto from 'node:crypto';
import { callSupabaseRpcService } from './supabaseClient.mjs';

const FCM_HTTP_TIMEOUT_MS = 8000;
const FCM_CONCURRENCY = 10;

let cachedToken = null;
let cachedTokenExpiry = 0;
let inflightTokenPromise = null;

function repairJsonControlChars(str) {
  let out = '';
  let inStr = false;
  let esc = false;
  for (let i = 0; i < str.length; i += 1) {
    const ch = str[i];
    if (inStr) {
      if (esc) {
        out += ch;
        esc = false;
      } else if (ch === '\\') {
        out += ch;
        esc = true;
      } else if (ch === '"') {
        out += ch;
        inStr = false;
      } else if (ch === '\n') {
        out += '\\n';
      } else if (ch === '\r') {
        out += '\\r';
      } else if (ch === '\t') {
        out += '\\t';
      } else {
        out += ch;
      }
    } else {
      if (ch === '"') inStr = true;
      out += ch;
    }
  }
  return out;
}

function parseServiceAccountWithDiag() {
  let raw = String(process.env.FIREBASE_SERVICE_ACCOUNT_JSON || '').trim();
  if (!raw) {
    const pid = String(process.env.FIREBASE_PROJECT_ID || '').trim();
    const email = String(process.env.FIREBASE_CLIENT_EMAIL || '').trim();
    const pk = String(process.env.FIREBASE_PRIVATE_KEY || '').trim().replace(/\\n/g, '\n');
    if (pid && email && pk) {
      return { sa: { project_id: pid, client_email: email, private_key: pk }, diagnostic: 'ok' };
    }
    return { sa: null, diagnostic: 'env_missing' };
  }
  if ((raw.startsWith('"') && raw.endsWith('"')) || (raw.startsWith("'") && raw.endsWith("'"))) {
    raw = raw.slice(1, -1).trim();
  }
  let obj = null;
  const tryParseJson = (s) => {
    try { return JSON.parse(s); } catch { /* retry repaired */ }
    try { return JSON.parse(repairJsonControlChars(s)); } catch { return null; }
  };
  if (raw.startsWith('{')) {
    obj = tryParseJson(raw);
  } else {
    try {
      const decoded = Buffer.from(raw.replace(/\s+/g, ''), 'base64').toString('utf8').trim();
      if (decoded.startsWith('{')) obj = tryParseJson(decoded);
    } catch {
      obj = null;
    }
  }
  if (!obj || typeof obj !== 'object') {
    return { sa: null, diagnostic: 'parse_error' };
  }
  if (obj.project_info && Array.isArray(obj.client)) {
    return { sa: null, diagnostic: 'wrong_file_google_services_json' };
  }
  if (!obj.project_id || !obj.client_email || !obj.private_key) {
    return { sa: null, diagnostic: 'missing_required_fields' };
  }
  obj.private_key = String(obj.private_key).replace(/\\n/g, '\n');
  return { sa: obj, diagnostic: 'ok' };
}

function parseServiceAccount() {
  return parseServiceAccountWithDiag().sa;
}

function base64Url(input) {
  return Buffer.from(input)
    .toString('base64')
    .replace(/=/g, '')
    .replace(/\+/g, '-')
    .replace(/\//g, '_');
}

async function getFcmAccessToken(sa) {
  const now = Math.floor(Date.now() / 1000);
  if (cachedToken && cachedTokenExpiry > now + 60) return cachedToken;
  if (inflightTokenPromise) return inflightTokenPromise;

  inflightTokenPromise = (async () => {
    const reqNow = Math.floor(Date.now() / 1000);
    if (cachedToken && cachedTokenExpiry > reqNow + 60) return cachedToken;

    const header = base64Url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
    const claim = base64Url(
      JSON.stringify({
        iss: sa.client_email,
        scope: 'https://www.googleapis.com/auth/firebase.messaging',
        aud: 'https://oauth2.googleapis.com/token',
        iat: reqNow,
        exp: reqNow + 3500,
      }),
    );
    const signer = crypto.createSign('RSA-SHA256');
    signer.update(`${header}.${claim}`);
    const sig = signer
      .sign(sa.private_key, 'base64')
      .replace(/=/g, '')
      .replace(/\+/g, '-')
      .replace(/\//g, '_');
    const jwt = `${header}.${claim}.${sig}`;

    const resp = await fetch('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: `grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=${encodeURIComponent(jwt)}`,
      signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS),
    });
    if (!resp.ok) {
      throw new Error(`FCM OAuth token exchange failed (${resp.status})`);
    }
    const json = await resp.json();
    cachedToken = json.access_token;
    cachedTokenExpiry = reqNow + Number(json.expires_in || 3500);
    return cachedToken;
  })();

  try {
    return await inflightTokenPromise;
  } finally {
    inflightTokenPromise = null;
  }
}

function normalizeAndroidChannel(channel) {
  const clean = String(channel || '').trim();
  if (!clean || clean === 'kruz_social') return 'kruz_social_v2';
  if (clean === 'kruz_calls' || clean === 'kruz_calls_v2' || clean === 'kruz_calls_v3') return 'kruz_calls_v4';
  return clean;
}

const MAX_FCM_DATA_BYTES = 3600;

function jsonUtf8Bytes(obj) {
  return Buffer.byteLength(JSON.stringify(obj), 'utf8');
}

function truncateUtf8(str, maxBytes, suffix = '…') {
  const s = String(str || '');
  if (Buffer.byteLength(s, 'utf8') <= maxBytes) return s;
  const suffixBytes = suffix ? Buffer.byteLength(suffix, 'utf8') : 0;
  const budget = Math.max(0, maxBytes - suffixBytes);
  let out = '';
  let used = 0;
  for (const ch of s) {
    const chBytes = Buffer.byteLength(ch, 'utf8');
    if (used + chBytes > budget) break;
    out += ch;
    used += chBytes;
  }
  return suffix && budget > 0 ? `${out}${suffix}` : out;
}

function compactRecentMessages(messages, maxBodyChars, maxCount) {
  return messages.slice(-maxCount).map((m) => {
    if (!m || typeof m !== 'object') return m;
    const copy = {};
    for (const [k, v] of Object.entries(m)) {
      if (k === 'sender_avatar_url' || v === null || v === undefined) continue;
      if (k === 'body') {
        const text = String(v);
        const chars = Array.from(text);
        copy.body = chars.length > maxBodyChars
          ? `${chars.slice(0, Math.max(0, maxBodyChars - 1)).join('')}…`
          : text;
      } else {
        copy[k] = v;
      }
    }
    return copy;
  });
}

function enforceDataBudget(stringData, rawData) {
  if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) return stringData;

  let recentArr = null;
  if (Array.isArray(rawData?.recent_messages)) {
    recentArr = rawData.recent_messages;
  } else if (typeof stringData.recent_messages === 'string') {
    try {
      const parsed = JSON.parse(stringData.recent_messages);
      if (Array.isArray(parsed)) recentArr = parsed;
    } catch {
      recentArr = null;
    }
  }

  if (recentArr) {
    for (const [count, chars] of [
      [3, 80],
      [3, 40],
      [2, 40],
      [1, 40],
      [1, 20],
    ]) {
      stringData.recent_messages = JSON.stringify(compactRecentMessages(recentArr, chars, count));
      if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) return stringData;
    }
    stringData.recent_messages = '[]';
    if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) return stringData;
    delete stringData.recent_messages;
    if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) return stringData;
  }

  if (typeof stringData.repost_note === 'string' && stringData.repost_note.length > 0) {
    const over = jsonUtf8Bytes(stringData) - MAX_FCM_DATA_BYTES;
    const currentBytes = Buffer.byteLength(stringData.repost_note, 'utf8');
    if (currentBytes - over >= 24) {
      stringData.repost_note = truncateUtf8(stringData.repost_note, currentBytes - over - 8);
    } else {
      stringData.repost_note = '';
    }
    if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) return stringData;
  }

  if (typeof stringData.body === 'string' && stringData.body.length > 0) {
    const over = jsonUtf8Bytes(stringData) - MAX_FCM_DATA_BYTES;
    const currentBytes = Buffer.byteLength(stringData.body, 'utf8');
    const targetBytes = Math.max(24, currentBytes - over - 16);
    stringData.body = truncateUtf8(stringData.body, targetBytes);
    if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) return stringData;
  }

  if (typeof stringData.title === 'string' && Buffer.byteLength(stringData.title, 'utf8') > 120) {
    stringData.title = truncateUtf8(stringData.title, 120);
    if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) return stringData;
  }

  const protectedKeys = new Set([
    'title',
    'body',
    'channel',
    'kind',
    'notification_id',
    'tx_type',
    'amount_kobo',
    'amount_kz',
    'reference',
    'call_id',
    'status',
    'silent',
    'recipient_user_id',
    'recipient_handle',
    'actor_handle',
    'actor_avatar_url',
    'contact_name',
    'target_tab',
    'session_id',
    'game_session_id',
    'game_type',
    'game_event',
    'missed',
    'post_media_url',
    'post_media_count',
    'post_media_is_video',
    'sticker_url',
    'media_url',
    'media_type',
    'custom_emoji_url',
    'custom_emoji_id',
    'custom_emoji_shortcode',
    'custom_emoji_animated',
  ]);
  const trimOrder = Object.keys(stringData)
    .filter((k) => !protectedKeys.has(k))
    .sort((a, b) => Buffer.byteLength(stringData[b], 'utf8') - Buffer.byteLength(stringData[a], 'utf8'));
  for (const k of trimOrder) {
    if (jsonUtf8Bytes(stringData) <= MAX_FCM_DATA_BYTES) break;
    const over = jsonUtf8Bytes(stringData) - MAX_FCM_DATA_BYTES;
    const cur = Buffer.byteLength(stringData[k], 'utf8');
    if (cur - over > 16) {
      stringData[k] = truncateUtf8(stringData[k], cur - over - 8);
    } else {
      delete stringData[k];
    }
  }

  while (jsonUtf8Bytes(stringData) > MAX_FCM_DATA_BYTES && stringData.body) {
    const cur = Buffer.byteLength(stringData.body, 'utf8');
    if (cur <= 8) {
      stringData.body = '';
      break;
    }
    stringData.body = truncateUtf8(stringData.body, Math.floor(cur / 2));
  }

  return stringData;
}

const IOS_GAME_MARKER_RE = /^\[KRUZ_GAME:[0-9a-fA-F-]+:([a-z0-9_]+)\]$/;
const IOS_CUSTOM_EMOJI_RE = /<a?:([a-zA-Z0-9_]{2,32}):[0-9a-fA-F-]{36}>/g;

function formatIosAlertBody(rawBody, stringData) {
  const s = String(rawBody || '').trim();
  const gm = s.match(IOS_GAME_MARKER_RE);
  if (gm) {
    const gt = gm[1].toLowerCase();
    if (gt === 'chess') return 'Challenged you to a 3D Chess match';
    if (gt === 'checkers') return 'Challenged you to Checkers';
    if (gt === 'connect4') return 'Challenged you to Connect 4';
    if (gt === 'tictactoe') return 'Challenged you to Tic-Tac-Toe';
    return 'Sent a Campus Game challenge';
  }
  const isSticker = String(stringData.media_type || '').toLowerCase() === 'sticker' || Boolean(stringData.sticker_url);
  if (isSticker && (!s || s.toLowerCase() === 'sent a message')) {
    return 'Sticker';
  }
  if (IOS_CUSTOM_EMOJI_RE.test(s)) {
    IOS_CUSTOM_EMOJI_RE.lastIndex = 0;
    const stripped = s.replace(IOS_CUSTOM_EMOJI_RE, '').replace(/\s+/g, ' ').trim();
    return stripped || 'Sent an emoji';
  }
  return String(rawBody || '');
}

/**
 * Pure FCM HTTP v1 message builder.
 * - Android (`platform !== 'ios'`): Data-only high-priority payload so
 *   `KruzFirebaseMessagingService.onMessageReceived` ALWAYS runs even when killed.
 * - iOS (`platform === 'ios'`): Preserves APNs alert payload.
 */
export function buildFcmMessage({
  token,
  title = '',
  body = '',
  channel = 'kruz_social_v2',
  data = {},
  platform = 'android',
  ttlSeconds,
  collapseKey,
}) {
  const resolvedChannel = normalizeAndroidChannel(channel);
  const resolvedPlatform = String(platform || 'android').trim().toLowerCase();
  const stringData = {};

  for (const [k, v] of Object.entries(data || {})) {
    if (v === null || v === undefined) continue;
    stringData[k] = typeof v === 'object' ? JSON.stringify(v) : String(v);
  }
  stringData.title = title === null || title === undefined ? '' : String(title);
  stringData.body = body === null || body === undefined ? '' : String(body);
  stringData.channel = resolvedChannel;

  enforceDataBudget(stringData, data);

  const safeTtl = Number.isFinite(ttlSeconds) && ttlSeconds > 0 ? Math.floor(ttlSeconds) : null;
  const safeCollapse = collapseKey ? String(collapseKey).trim().slice(0, 64) : '';
  const threadId = String(stringData.conversation_id || stringData.target_conversation_id || '').trim();

  if (resolvedPlatform === 'ios') {
    const kindLower = String(stringData.kind || '').trim().toLowerCase();
    const isSilentCallDismiss =
      kindLower === 'call' &&
      (String(stringData.status || '').trim().toLowerCase() === 'ended' ||
        String(stringData.status || '').trim().toLowerCase() === 'declined' ||
        String(stringData.silent || '').trim().toLowerCase() === 'true');
    const isIncomingCall = kindLower === 'call' && !isSilentCallDismiss;
    const isTypingPush = kindLower === 'dm_typing';
    const hasRichMedia = Boolean(
      stringData.post_media_url ||
        stringData.sticker_url ||
        stringData.custom_emoji_url ||
        stringData.media_url,
    );

    if (isSilentCallDismiss) {
      return {
        token,
        data: stringData,
        apns: {
          headers: {
            'apns-priority': '5',
            'apns-push-type': 'background',
          },
          payload: {
            aps: {
              'content-available': 1,
            },
          },
        },
      };
    }

    return {
      token,
      data: stringData,
      apns: {
        headers: {
          'apns-priority': '10',
          'apns-push-type': 'alert',
          ...(safeTtl ? { 'apns-expiration': String(Math.floor(Date.now() / 1000) + safeTtl) } : {}),
          ...(safeCollapse ? { 'apns-collapse-id': safeCollapse } : {}),
        },
        payload: {
          aps: {
            alert: {
              title: stringData.title,
              body: formatIosAlertBody(stringData.body, stringData),
            },
            ...(isTypingPush ? {} : { sound: 'default' }),
            ...(threadId ? { 'thread-id': threadId } : {}),
            ...(isIncomingCall ? { 'interruption-level': 'time-sensitive' } : {}),
            ...(hasRichMedia ? { 'mutable-content': 1 } : {}),
            'content-available': 1,
          },
        },
      },
    };
  }

  const isCallChannel =
    resolvedChannel === 'kruz_calls' ||
    resolvedChannel === 'kruz_calls_v2' ||
    resolvedChannel === 'kruz_calls_v3' ||
    resolvedChannel === 'kruz_calls_v4';
  const androidTtl = safeTtl ? `${safeTtl}s` : (isCallChannel ? '30s' : null);
  return {
    token,
    data: stringData,
    android: {
      priority: 'HIGH',
      ...(androidTtl ? { ttl: androidTtl } : {}),
      ...(safeCollapse ? { collapse_key: safeCollapse } : {}),
    },
  };
}

/**
 * Send a high-priority FCM HTTP v1 push notification to a single device token.
 * Delivers immediately even when the Android/iOS app is killed or swiped from recent apps.
 */
export async function sendFcmPush({
  token,
  title,
  body,
  channel = 'kruz_social_v2',
  data = {},
  platform = 'android',
  ttlSeconds,
  collapseKey,
}) {
  const sa = parseServiceAccount();
  if (!sa) return { ok: false, skipped: true, reason: 'FIREBASE_SERVICE_ACCOUNT_JSON not configured' };

  const accessToken = await getFcmAccessToken(sa);
  const message = buildFcmMessage({ token, title, body, channel, data, platform, ttlSeconds, collapseKey });

  const resp = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ message }),
    signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS),
  });

  if (!resp.ok) {
    if (resp.status === 401) {
      cachedToken = null;
      cachedTokenExpiry = 0;
    }
    const errText = await resp.text();
    return { ok: false, status: resp.status, error: errText.slice(0, 240) };
  }
  return { ok: true };
}

function buildServiceHeaders(serviceKey) {
  const headers = {
    apikey: serviceKey,
    'Content-Type': 'application/json',
  };
  if (!String(serviceKey || '').startsWith('sb_secret_')) {
    headers.Authorization = `Bearer ${serviceKey}`;
  }
  return headers;
}

async function runWithConcurrency(tasks, concurrency = FCM_CONCURRENCY) {
  const results = new Array(tasks.length);
  let nextIdx = 0;
  const workerCount = Math.min(Math.max(1, concurrency), tasks.length);
  await Promise.allSettled(
    Array.from({ length: workerCount }, async () => {
      while (true) {
        const idx = nextIdx++;
        if (idx >= tasks.length) break;
        try {
          results[idx] = { status: 'fulfilled', value: await tasks[idx]() };
        } catch (reason) {
          results[idx] = { status: 'rejected', reason };
        }
      }
    }),
  );
  return results;
}

let outboxRunning = false;
let pendingDrain = false;

function isStaleTokenError(errText, status) {
  if (status === 404) return true;
  return /UNREGISTERED|NotRegistered|INVALID_ARGUMENT/i.test(String(errText || ''));
}

export async function sendTestPushForUser(userId) {
  const supabaseUrl = (process.env.SUPABASE_URL || '').replace(/\/$/, '');
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
  if (!supabaseUrl || !serviceKey || !userId) return { ok: false, sent: 0, tokensFound: 0 };
  if (!parseServiceAccount()) return { ok: false, sent: 0, tokensFound: 0, lastError: 'fcm_not_configured' };

  const headers = buildServiceHeaders(serviceKey);
  try {
    const tokRes = await fetch(
      `${supabaseUrl}/rest/v1/device_push_tokens?user_id=eq.${encodeURIComponent(userId)}&select=token,platform`,
      { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
    );
    const tokens = tokRes.ok ? await tokRes.json() : [];
    if (!Array.isArray(tokens) || tokens.length === 0) {
      return { ok: true, sent: 0, tokensFound: 0 };
    }
    let sent = 0;
    let lastError = null;
    for (const t of tokens) {
      if (!t.token) continue;
      const r = await sendFcmPush({
        token: t.token,
        title: 'Kruz Notifications Active',
        body: 'Real-time push alerts are connected on this device.',
        channel: 'kruz_social_v2',
        data: { kind: 'account', target_tab: 'notifications', recipient_user_id: userId },
        platform: t.platform || 'android',
      });
      if (r.ok) {
        sent += 1;
      } else {
        lastError = r.error || r.reason || 'send failed';
        if (isStaleTokenError(r.error, r.status)) {
          await fetch(
            `${supabaseUrl}/rest/v1/device_push_tokens?token=eq.${encodeURIComponent(t.token)}`,
            { method: 'DELETE', headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
          ).catch(() => {});
        }
      }
    }
    return { ok: true, sent, tokensFound: tokens.length, lastError: sent > 0 ? null : lastError };
  } catch {
    return { ok: false, sent: 0, tokensFound: 0 };
  }
}

export function getPushHealth() {
  const { sa, diagnostic } = parseServiceAccountWithDiag();
  return {
    ok: true,
    fcmConfigured: Boolean(sa),
    fcmDiagnostic: diagnostic,
    supabaseConfigured: Boolean(process.env.SUPABASE_URL && process.env.SUPABASE_SERVICE_ROLE_KEY),
    webhookSecretConfigured: Boolean(process.env.KRUZ_PUSH_WEBHOOK_SECRET),
  };
}

/**
 * Immediately drains pending rows in `public.push_outbox` and sends FCM HTTP v1 pushes.
 * Coalesces concurrent calls so webhook bursts never drop a notification.
 */
export async function drainPushOutboxNow() {
  const supabaseUrl = (process.env.SUPABASE_URL || '').replace(/\/$/, '');
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
  if (!supabaseUrl || !serviceKey) return { ok: false, skipped: true };
  if (!parseServiceAccount()) return { ok: false, skipped: true };

  if (outboxRunning) {
    pendingDrain = true;
    return { ok: true, queued: true };
  }
  outboxRunning = true;
  let processed = 0;
  try {
    const headers = buildServiceHeaders(serviceKey);
    do {
      pendingDrain = false;
      let items = null;
      const claimed = await callSupabaseRpcService('claim_push_outbox', { p_limit: 25 }, { timeoutMs: FCM_HTTP_TIMEOUT_MS });
      if (claimed.ok && Array.isArray(claimed.data)) {
        items = claimed.data;
      } else if (claimed.status === 404 || String(claimed.error || '').includes('PGRST202')) {
        const outRes = await fetch(
          `${supabaseUrl}/rest/v1/push_outbox?status=eq.pending&order=created_at.asc&limit=25`,
          { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
        );
        if (!outRes.ok) break;
        items = await outRes.json();
      } else {
        break;
      }

      if (!Array.isArray(items) || items.length === 0) break;

      const uniqueUsers = Array.from(new Set(items.map((it) => it?.user_id).filter(Boolean)));
      const tokensByUser = new Map();
      if (uniqueUsers.length > 0) {
        const inList = uniqueUsers.map((u) => encodeURIComponent(String(u))).join(',');
        const tokRes = await fetch(
          `${supabaseUrl}/rest/v1/device_push_tokens?user_id=in.(${inList})&select=user_id,token,platform`,
          { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
        );
        const allTokens = tokRes.ok ? await tokRes.json().catch(() => []) : [];
        if (Array.isArray(allTokens)) {
          for (const t of allTokens) {
            if (!t?.user_id || !t?.token) continue;
            let list = tokensByUser.get(t.user_id);
            if (!list) {
              list = [];
              tokensByUser.set(t.user_id, list);
            }
            list.push(t);
          }
        }
      }

      const itemStates = items.map((item) => ({
        item,
        tokens: tokensByUser.get(item.user_id) || [],
        delivered: 0,
        lastErr: null,
      }));

      const sendTasks = [];
      const staleTokens = new Set();
      for (const state of itemStates) {
        for (const t of state.tokens) {
          sendTasks.push(async () => {
            const r = await sendFcmPush({
              token: t.token,
              title: state.item.title,
              body: state.item.body,
              channel: state.item.channel || 'kruz_social',
              data: { ...(state.item.data_json || {}), recipient_user_id: state.item.user_id },
              platform: t.platform || 'android',
            });
            if (r.ok) {
              state.delivered += 1;
            } else {
              state.lastErr = r.error || r.reason || 'send failed';
              if (isStaleTokenError(r.error, r.status)) {
                staleTokens.add(t.token);
              }
            }
          });
        }
      }

      if (sendTasks.length > 0) {
        await runWithConcurrency(sendTasks, FCM_CONCURRENCY);
      }

      if (staleTokens.size > 0) {
        await runWithConcurrency(
          Array.from(staleTokens).map((tok) => () =>
            fetch(
              `${supabaseUrl}/rest/v1/device_push_tokens?token=eq.${encodeURIComponent(tok)}`,
              { method: 'DELETE', headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
            ).catch(() => {})),
          FCM_CONCURRENCY,
        );
      }

      await runWithConcurrency(
        itemStates.map((state) => async () => {
          const nextAttempts = Number(state.item.attempts || 0) + 1;
          const isSuccess = state.delivered > 0 || state.tokens.length === 0;
          const nextStatus = isSuccess ? 'sent' : (nextAttempts < 5 ? 'pending' : 'failed');
          await fetch(`${supabaseUrl}/rest/v1/push_outbox?id=eq.${encodeURIComponent(state.item.id)}`, {
            method: 'PATCH',
            headers,
            body: JSON.stringify({
              status: nextStatus,
              claimed_at: null,
              attempts: nextAttempts,
              last_error: isSuccess ? null : state.lastErr,
              ...(isSuccess ? { sent_at: new Date().toISOString() } : {}),
            }),
            signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS),
          }).catch(() => {});
          processed += 1;
        }),
        FCM_CONCURRENCY,
      );
    } while (pendingDrain);
    return { ok: true, processed };
  } catch {
    return { ok: false };
  } finally {
    outboxRunning = false;
  }
}

/**
 * Fallback background worker draining `public.push_outbox` every 1.5s in addition to
 * instant 0-delay dispatch via `POST /v1/internal/push-dispatch`.
 */
export function startPushOutboxWorker() {
  const supabaseUrl = (process.env.SUPABASE_URL || '').replace(/\/$/, '');
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
  if (!supabaseUrl || !serviceKey) return { stop() {} };
  const timer = setInterval(() => { void drainPushOutboxNow(); }, 1500);
  if (typeof timer.unref === 'function') timer.unref();
  return {
    stop() {
      clearInterval(timer);
    },
  };
}

/**
 * Background worker that physically deletes expired stories (expires_at <= now())
 * every 5 minutes using the Supabase service-role key.
 */
export function startExpiredStoriesCleanupWorker() {
  const supabaseUrl = (process.env.SUPABASE_URL || '').replace(/\/$/, '');
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
  if (!supabaseUrl || !serviceKey) return { stop() {} };

  let running = false;
  const purge = async () => {
    if (running) return;
    running = true;
    try {
      const headers = buildServiceHeaders(serviceKey);
      const cutoff = encodeURIComponent(new Date().toISOString());
      await fetch(`${supabaseUrl}/rest/v1/stories?expires_at=lte.${cutoff}`, {
        method: 'DELETE',
        headers,
        signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS),
      });
    } catch {
      // retry on next interval
    } finally {
      running = false;
    }
  };

  const initTimer = setTimeout(purge, 10_000);
  if (typeof initTimer.unref === 'function') initTimer.unref();
  const loopTimer = setInterval(purge, 5 * 60 * 1000);
  if (typeof loopTimer.unref === 'function') loopTimer.unref();
  return {
    stop() {
      clearTimeout(initTimer);
      clearInterval(loopTimer);
    },
  };
}

const TYPING_PUSH_COOLDOWN_MS = 20_000;
const typingPushCooldown = new Map();

function pruneTypingCooldowns(now) {
  if (typingPushCooldown.size < 500) return;
  for (const [k, ts] of typingPushCooldown.entries()) {
    if (now - ts > TYPING_PUSH_COOLDOWN_MS * 2) {
      typingPushCooldown.delete(k);
    }
  }
}

/**
 * Snapchat-style push-only typing alert for 1:1 DMs ONLY (never groups/channels).
 * Does NOT insert any row into `public.notifications` or `public.push_outbox`.
 * Uses a 45s per-(sender, conversation) cooldown, 15s TTL, and collapse key so
 * stale typing pushes never pile up on offline devices.
 */
export async function sendDmTypingPush({ senderId, conversationId }) {
  const cleanSender = String(senderId || '').trim();
  const cleanConv = String(conversationId || '').trim();
  if (!cleanSender || !cleanConv) return { ok: false, skipped: 'invalid_args' };

  const now = Date.now();
  const cooldownKey = `${cleanSender}:${cleanConv}`;
  const lastSent = typingPushCooldown.get(cooldownKey) || 0;
  if (now - lastSent < TYPING_PUSH_COOLDOWN_MS) {
    return { ok: true, skipped: 'cooldown' };
  }
  pruneTypingCooldowns(now);

  const supabaseUrl = (process.env.SUPABASE_URL || '').replace(/\/$/, '');
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
  if (!supabaseUrl || !serviceKey) return { ok: false, skipped: 'supabase_not_configured' };
  if (!parseServiceAccount()) return { ok: false, skipped: 'fcm_not_configured' };

  const headers = buildServiceHeaders(serviceKey);

  try {
    // 1. Verify strictly 1:1 DM (never groups/channels/global square)
    const convRes = await fetch(
      `${supabaseUrl}/rest/v1/conversations?id=eq.${encodeURIComponent(cleanConv)}&select=id,kind,is_global_square&limit=1`,
      { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
    );
    const convRows = convRes.ok ? await convRes.json() : [];
    const conv = Array.isArray(convRows) ? convRows[0] : null;
    if (!conv || String(conv.kind || '').toLowerCase() !== 'dm' || conv.is_global_square === true) {
      return { ok: true, skipped: 'not_dm' };
    }

    // 2. Verify sender membership & single other recipient (respect mute/snooze/request status)
    const memRes = await fetch(
      `${supabaseUrl}/rest/v1/conversation_members?conversation_id=eq.${encodeURIComponent(cleanConv)}&select=user_id,muted,muted_until,snoozed_until,request_status`,
      { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
    );
    const memRows = memRes.ok ? await memRes.json() : [];
    if (!Array.isArray(memRows) || memRows.length !== 2) {
      return { ok: true, skipped: 'not_two_member_dm' };
    }
    const senderMem = memRows.find((m) => String(m.user_id) === cleanSender);
    const recipientMem = memRows.find((m) => String(m.user_id) !== cleanSender);
    if (!senderMem || !recipientMem || !recipientMem.user_id) {
      return { ok: true, skipped: 'suppressed' };
    }
    const reqStatus = String(recipientMem.request_status || 'accepted').toLowerCase();
    if (recipientMem.muted === true || reqStatus === 'pending' || reqStatus === 'blocked') {
      return { ok: true, skipped: 'suppressed' };
    }
    const mutedUntilMs = recipientMem.muted_until ? Date.parse(recipientMem.muted_until) : 0;
    const snoozedUntilMs = recipientMem.snoozed_until ? Date.parse(recipientMem.snoozed_until) : 0;
    if ((mutedUntilMs && mutedUntilMs > now) || (snoozedUntilMs && snoozedUntilMs > now)) {
      return { ok: true, skipped: 'suppressed' };
    }

    const recipientId = String(recipientMem.user_id);

    // 3. Best-effort block check
    try {
      const blkRes = await fetch(
        `${supabaseUrl}/rest/v1/user_blocks?blocker_id=eq.${encodeURIComponent(recipientId)}&blocked_id=eq.${encodeURIComponent(cleanSender)}&select=blocker_id&limit=1`,
        { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
      );
      if (blkRes.ok) {
        const blkRows = await blkRes.json();
        if (Array.isArray(blkRows) && blkRows.length > 0) {
          return { ok: true, skipped: 'blocked' };
        }
      }
    } catch {
      // ignore if user_blocks query fails
    }

    // 4. Load sender display info + recipient notification preferences
    const profRes = await fetch(
      `${supabaseUrl}/rest/v1/profiles?id=in.(${encodeURIComponent(cleanSender)},${encodeURIComponent(recipientId)})&select=id,display_name,handle,avatar_url,notification_preferences`,
      { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
    );
    const profRows = profRes.ok ? await profRes.json() : [];
    const senderProf = Array.isArray(profRows) ? profRows.find((p) => String(p.id) === cleanSender) : null;
    const recipientProf = Array.isArray(profRows) ? profRows.find((p) => String(p.id) === recipientId) : null;
    const np = recipientProf?.notification_preferences;
    if (np && typeof np === 'object') {
      if (np.push_enabled === false || np.direct_messages === false) {
        return { ok: true, skipped: 'prefs_disabled' };
      }
    }

    const senderHandle = String(senderProf?.handle || '').replace(/^@+/, '');
    const senderDisplayName = String(senderProf?.display_name || '').trim() || (senderHandle ? `@${senderHandle}` : 'Someone');
    const senderAvatarUrl = String(senderProf?.avatar_url || '').trim();

    // 5. Fetch recipient device push tokens
    const tokRes = await fetch(
      `${supabaseUrl}/rest/v1/device_push_tokens?user_id=eq.${encodeURIComponent(recipientId)}&select=token,platform`,
      { headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
    );
    const tokens = tokRes.ok ? await tokRes.json() : [];
    if (!Array.isArray(tokens) || tokens.length === 0) {
      return { ok: true, sent: 0, skipped: 'no_tokens' };
    }

    // Record cooldown immediately before fan-out to prevent duplicate bursts
    typingPushCooldown.set(cooldownKey, now);

    let sent = 0;
    const results = await runWithConcurrency(
      tokens.filter((t) => t?.token).map((t) => async () => {
        const r = await sendFcmPush({
          token: t.token,
          title: senderDisplayName,
          body: 'is typing...',
          channel: 'kruz_messages_v2',
          platform: t.platform || 'android',
          ttlSeconds: 25,
          collapseKey: `kruz_typing_${cleanConv}`,
          data: {
            kind: 'dm_typing',
            ephemeral: 'true',
            conversation_id: cleanConv,
            target_conversation_id: cleanConv,
            target_tab: 'chat',
            actor_id: cleanSender,
            actor_name: senderDisplayName,
            actor_handle: senderHandle,
            actor_avatar_url: senderAvatarUrl,
            recipient_user_id: recipientId,
          },
        });
        if (r.ok) {
          sent += 1;
        } else if (isStaleTokenError(r.error, r.status)) {
          await fetch(
            `${supabaseUrl}/rest/v1/device_push_tokens?token=eq.${encodeURIComponent(t.token)}`,
            { method: 'DELETE', headers, signal: AbortSignal.timeout(FCM_HTTP_TIMEOUT_MS) },
          ).catch(() => {});
        }
        return r;
      }),
      FCM_CONCURRENCY,
    );

    return { ok: true, sent, tokensFound: results.length };
  } catch (err) {
    return { ok: false, error: String(err?.message || err || 'typing_push_failed').slice(0, 120) };
  }
}

