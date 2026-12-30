interface ServerlessRequest {
  method?: string;
  body?: Record<string, unknown>;
}

interface ServerlessResponse {
  status(code: number): { json(payload: unknown): void };
}

const SUPABASE_URL = (
  process.env.VITE_SUPABASE_URL ||
  process.env.SUPABASE_URL ||
  'https://zdtajtdueppkadhjqvgb.supabase.co'
).replace(/\/+$/, '');

const SUPABASE_KEY =
  process.env.VITE_SUPABASE_PUBLISHABLE_KEY ||
  process.env.SUPABASE_PUBLISHABLE_KEY ||
  process.env.VITE_SUPABASE_ANON_KEY ||
  'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';

export default async function handler(req: ServerlessRequest, res: ServerlessResponse): Promise<void> {
  if (req.method !== 'PATCH' && req.method !== 'POST') {
    res.status(405).json({ ok: false, error: 'Method not allowed.' });
    return;
  }

  const body = req.body && typeof req.body === 'object' ? req.body : {};
  const email = String(body.email || '').trim().toLowerCase();
  const phoneE164 = String(body.phone_e164 || body.phone || '').trim();
  const passFinish = String(body.pass_finish || body.passFinish || '').trim().toLowerCase();

  if (!email || !phoneE164) {
    res.status(400).json({ ok: false, error: 'Email and phone number are required.' });
    return;
  }
  if (passFinish !== 'flame' && passFinish !== 'obsidian' && passFinish !== 'chalk') {
    res.status(400).json({ ok: false, error: 'Pass finish must be flame, obsidian, or chalk.' });
    return;
  }

  const response = await fetch(`${SUPABASE_URL}/rest/v1/rpc/update_waitlist_pass_finish`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: SUPABASE_KEY,
      Authorization: `Bearer ${SUPABASE_KEY}`,
    },
    body: JSON.stringify({
      p_email: email,
      p_phone_e164: phoneE164,
      p_pass_finish: passFinish,
    }),
  });
  const data = (await response.json().catch(() => null)) as Record<string, unknown> | null;
  if (!response.ok || !data) {
    res.status(response.status || 502).json({ ok: false, error: 'Could not update pass finish.' });
    return;
  }
  res.status(data.ok === false ? 404 : 200).json(data);
}
