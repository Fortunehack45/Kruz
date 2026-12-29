import crypto from 'node:crypto';

let cachedToken = null;
let cachedTokenExpiry = 0;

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

  const header = base64Url(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claim = base64Url(
    JSON.stringify({
      iss: sa.client_email,
      scope: 'https://www.googleapis.com/auth/firebase.messaging',
      aud: 'https://oauth2.googleapis.com/token',
      iat: now,
      exp: now + 3500,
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
  });
  if (!resp.ok) {
    throw new Error(`FCM OAuth token exchange failed (${resp.status})`);
  }
  const json = await resp.json();
  cachedToken = json.access_token;
  cachedTokenExpiry = now + Number(json.expires_in || 3500);
  return cachedToken;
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

  if (resolvedPlatform === 'ios') {
    const kindLower = String(stringData.kind || '').trim().toLowerCase();
    const isSilentCallDismiss =
      kindLower === 'call' &&
      (String(stringData.status || '').trim().toLowerCase() === 'ended' ||
        String(stringData.status || '').trim().toLowerCase() === 'declined' ||
        String(stringData.silent || '').trim().toLowerCase() === 'true');
    const isIncomingCall = kindLower === 'call' && !isSilentCallDismiss;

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
        },
        payload: {
          aps: {
            alert: {
              title: stringData.title,
              body: stringData.body,
            },
            sound: 'default',
            ...(isIncomingCall ? { 'interruption-level': 'time-sensitive' } : {}),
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
  return {
    token,
    data: stringData,
    android: {
      priority: 'HIGH',
      ...(isCallChannel ? { ttl: '30s' } : {}),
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
}) {
  const sa = parseServiceAccount();
  if (!sa) return { ok: false, skipped: true, reason: 'FIREBASE_SERVICE_ACCOUNT_JSON not configured' };

  const accessToken = await getFcmAccessToken(sa);
  const message = buildFcmMessage({ token, title, body, channel, data, platform });

  const resp = await fetch(`https://fcm.googleapis.com/v1/projects/${sa.project_id}/messages:send`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${accessToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ message }),
  });

  if (!resp.ok) {
    const errText = await resp.text();
    return { ok: false, status: resp.status, error: errText.slice(0, 240) };
  }
  return { ok: true };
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

  const headers = {
    apikey: serviceKey,
    Authorization: `Bearer ${serviceKey}`,
    'Content-Type': 'application/json',
  };
  try {
    const tokRes = await fetch(
      `${supabaseUrl}/rest/v1/device_push_tokens?user_id=eq.${encodeURIComponent(userId)}&select=token,platform`,
      { headers },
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
            { method: 'DELETE', headers },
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
    const headers = {
      apikey: serviceKey,
      Authorization: `Bearer ${serviceKey}`,
      'Content-Type': 'application/json',
    };
    do {
      pendingDrain = false;
      const outRes = await fetch(
        `${supabaseUrl}/rest/v1/push_outbox?status=eq.pending&order=created_at.asc&limit=25`,
        { headers },
      );
      if (!outRes.ok) break;
      const items = await outRes.json();
      if (!Array.isArray(items) || items.length === 0) break;

      for (const item of items) {
        const tokRes = await fetch(
          `${supabaseUrl}/rest/v1/device_push_tokens?user_id=eq.${encodeURIComponent(item.user_id)}&select=token,platform`,
          { headers },
        );
        const tokens = tokRes.ok ? await tokRes.json() : [];
        let delivered = 0;
        let lastErr = null;
        for (const t of Array.isArray(tokens) ? tokens : []) {
          if (!t.token) continue;
          const r = await sendFcmPush({
            token: t.token,
            title: item.title,
            body: item.body,
            channel: item.channel || 'kruz_social',
            data: { ...(item.data_json || {}), recipient_user_id: item.user_id },
            platform: t.platform || 'android',
          });
          if (r.ok) {
            delivered += 1;
          } else {
            lastErr = r.error || r.reason || 'send failed';
            if (isStaleTokenError(r.error, r.status)) {
              await fetch(
                `${supabaseUrl}/rest/v1/device_push_tokens?token=eq.${encodeURIComponent(t.token)}`,
                { method: 'DELETE', headers },
              ).catch(() => {});
            }
          }
        }

        await fetch(`${supabaseUrl}/rest/v1/push_outbox?id=eq.${encodeURIComponent(item.id)}`, {
          method: 'PATCH',
          headers,
          body: JSON.stringify({
            status: delivered > 0 || tokens.length === 0 ? 'sent' : 'failed',
            attempts: Number(item.attempts || 0) + 1,
            last_error: delivered > 0 ? null : lastErr,
            sent_at: new Date().toISOString(),
          }),
        });
        processed += 1;
      }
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
  if (!supabaseUrl || !serviceKey) return;
  const timer = setInterval(() => { void drainPushOutboxNow(); }, 1500);
  if (typeof timer.unref === 'function') timer.unref();
}

/**
 * Background worker that physically deletes expired stories (expires_at <= now())
 * every 5 minutes using the Supabase service-role key.
 */
export function startExpiredStoriesCleanupWorker() {
  const supabaseUrl = (process.env.SUPABASE_URL || '').replace(/\/$/, '');
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
  if (!supabaseUrl || !serviceKey) return;

  let running = false;
  const purge = async () => {
    if (running) return;
    running = true;
    try {
      const headers = {
        apikey: serviceKey,
        Authorization: `Bearer ${serviceKey}`,
        'Content-Type': 'application/json',
      };
      const cutoff = encodeURIComponent(new Date().toISOString());
      await fetch(`${supabaseUrl}/rest/v1/stories?expires_at=lte.${cutoff}`, {
        method: 'DELETE',
        headers,
      });
    } catch {
      // retry on next interval
    } finally {
      running = false;
    }
  };

  setTimeout(purge, 10_000);
  setInterval(purge, 5 * 60 * 1000);
}
