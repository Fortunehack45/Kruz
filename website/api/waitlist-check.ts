import { detectNotableHandle } from '../src/utils/notabilityDetector.ts';
import { validateKruzHandle } from '../src/utils/handleValidation.ts';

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

async function checkHandleRpc(handle: string, email?: string | null, phoneE164?: string | null) {
  const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/check_handle_availability`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: SUPABASE_KEY,
      Authorization: `Bearer ${SUPABASE_KEY}`,
    },
    body: JSON.stringify({
      p_handle: handle,
      p_email: email?.trim().toLowerCase() || null,
      p_phone_e164: phoneE164?.trim() || null,
    }),
  });
  if (!res.ok) return null;
  return (await res.json()) as Record<string, any>;
}

export default async function handler(req: ServerlessRequest, res: ServerlessResponse): Promise<void> {
  if (req.method !== 'GET') {
    res.status(405).json({ ok: false, error: 'Method not allowed.' });
    return;
  }

  const pick = (v: string | string[] | undefined) => (Array.isArray(v) ? v[0] : v) || '';
  const handle = pick(req.query?.handle).trim();
  const email = pick(req.query?.email).trim() || null;
  const phone = pick(req.query?.phone_e164 || req.query?.phone).trim() || null;

  const v = validateKruzHandle(handle);
  if (!v.valid) {
    res.status(200).json({
      handle: v.handle,
      valid: false,
      available: false,
      reason: 'invalid',
      error_code: v.code,
      reserved_for_you: false,
      override_allowed: false,
      cached_notability_clear: true,
      message: v.error,
    });
    return;
  }

  const base = await checkHandleRpc(v.handle, email, phone);
  if (!base) {
    res.status(502).json({ ok: false, error: 'Could not check username availability.' });
    return;
  }

  if (base.available && !base.override_allowed && !base.cached_notability_clear) {
    const det = await detectNotableHandle(String(base.handle || v.handle));
    if (det.reserved) {
      res.status(200).json({
        ...base,
        handle: det.handle,
        valid: true,
        available: false,
        reason: det.category === 'official' ? 'reserved' : 'public_figure_reserved',
        reserved_category: det.category,
        reserved_for_you: false,
        message:
          det.category === 'official'
            ? 'This username is reserved by Kruz. Please choose another.'
            : `@${det.handle} is reserved for a notable public figure or brand. If this is you, contact verification to claim it.`,
      });
      return;
    }
  }

  res.status(200).json(base);
}
