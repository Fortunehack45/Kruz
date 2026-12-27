import crypto from 'node:crypto';

let cachedToken = null;
let cachedTokenExpiry = 0;

function parseServiceAccount() {
  const raw = process.env.FIREBASE_SERVICE_ACCOUNT_JSON || '';
  if (!raw.trim()) return null;
  try {
    const obj = raw.trim().startsWith('{')
      ? JSON.parse(raw)
      : JSON.parse(Buffer.from(raw.trim(), 'base64').toString('utf8'));
    if (obj.project_id && obj.client_email && obj.private_key) return obj;
    return null;
  } catch {
    return null;
  }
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

/**
 * Send a high-priority FCM HTTP v1 push notification to a single device token.
 * Delivers immediately even when the Android/iOS app is killed or swiped from recent apps.
 */
export async function sendFcmPush({ token, title, body, channel = 'kruz_social', data = {} }) {
  const sa = parseServiceAccount();
  if (!sa) return { ok: false, skipped: true, reason: 'FIREBASE_SERVICE_ACCOUNT_JSON not configured' };

  const accessToken = await getFcmAccessToken(sa);
  const stringData = {};
  for (const [k, v] of Object.entries(data || {})) {
    if (v !== null && v !== undefined) stringData[k] = String(v);
  }
  stringData.title = title;
  stringData.body = body;
  stringData.channel = channel;

  const message = {
    token,
    notification: { title, body },
    data: stringData,
    android: {
      priority: 'HIGH',
      notification: {
        channel_id: channel,
        sound: 'default',
        default_sound: true,
        notification_priority: channel === 'kruz_calls' ? 'PRIORITY_MAX' : 'PRIORITY_HIGH',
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

/**
 * Background worker that drains `public.push_outbox` every 5 seconds using the
 * Supabase service-role key (server-side ONLY on Railway) and dispatches real FCM pushes.
 */
export function startPushOutboxWorker() {
  const supabaseUrl = (process.env.SUPABASE_URL || '').replace(/\/$/, '');
  const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
  if (!supabaseUrl || !serviceKey) return;

  let running = false;
  const tick = async () => {
    if (running) return;
    const sa = parseServiceAccount();
    if (!sa) return;
    running = true;
    try {
      const headers = {
        apikey: serviceKey,
        Authorization: `Bearer ${serviceKey}`,
        'Content-Type': 'application/json',
      };
      const outRes = await fetch(
        `${supabaseUrl}/rest/v1/push_outbox?status=eq.pending&order=created_at.asc&limit=25`,
        { headers },
      );
      if (!outRes.ok) return;
      const items = await outRes.json();
      if (!Array.isArray(items) || items.length === 0) return;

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
          if (r.ok) delivered += 1;
          else lastErr = r.error || r.reason || 'send failed';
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
      }
    } catch {
      // swallow transient network error; retry on next tick
    } finally {
      running = false;
    }
  };

  setInterval(tick, 5000);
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
