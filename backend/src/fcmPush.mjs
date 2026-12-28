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
  return clean;
}

/**
 * Send a high-priority FCM HTTP v1 push notification to a single device token.
 * Delivers immediately even when the Android/iOS app is killed or swiped from recent apps.
 */
export async function sendFcmPush({ token, title, body, channel = 'kruz_social_v2', data = {} }) {
  const sa = parseServiceAccount();
  if (!sa) return { ok: false, skipped: true, reason: 'FIREBASE_SERVICE_ACCOUNT_JSON not configured' };

  const accessToken = await getFcmAccessToken(sa);
  const resolvedChannel = normalizeAndroidChannel(channel);
  const stringData = {};
  for (const [k, v] of Object.entries(data || {})) {
    if (v !== null && v !== undefined) stringData[k] = String(v);
  }
  stringData.title = title;
  stringData.body = body;
  stringData.channel = resolvedChannel;

  const message = {
    token,
    notification: { title, body },
    data: stringData,
    android: {
      priority: 'HIGH',
      notification: {
        channel_id: resolvedChannel,
        sound: 'default',
        default_sound: true,
        default_vibrate_timings: true,
        visibility: 'PUBLIC',
        notification_priority: resolvedChannel === 'kruz_calls' ? 'PRIORITY_MAX' : 'PRIORITY_HIGH',
      },
    },
    apns: {
      headers: {
        'apns-priority': '10',
        'apns-push-type': 'alert',
      },
      payload: {
        aps: {
          alert: { title, body },
          sound: 'default',
          'content-available': 1,
        },
      },
    },
  };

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
        data: { kind: 'account', target_tab: 'notifications' },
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
            data: item.data_json || {},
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
