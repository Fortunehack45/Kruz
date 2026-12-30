interface ServerlessRequest {
  method?: string;
  query?: Record<string, string | string[] | undefined>;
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
  if (req.method !== 'GET') {
    res.status(405).json({ ok: false, error: 'Method not allowed.' });
    return;
  }

  const rawCode = req.query?.code;
  const code = String(Array.isArray(rawCode) ? rawCode[0] : rawCode || '').trim();
  if (!code) {
    res.status(400).json({ ok: false, error: 'Missing referral code.' });
    return;
  }

  const response = await fetch(`${SUPABASE_URL}/rest/v1/rpc/get_waitlist_invite_progress`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: SUPABASE_KEY,
      Authorization: `Bearer ${SUPABASE_KEY}`,
    },
    body: JSON.stringify({ p_code: code }),
  });
  const data = (await response.json().catch(() => null)) as Record<string, unknown> | null;
  if (!response.ok || !data) {
    res.status(response.status || 502).json({ ok: false, error: 'Could not load invite progress.' });
    return;
  }
  res.status(data.ok === false ? 404 : 200).json(data);
}
