import { detectNotableHandle } from '../src/utils/notabilityDetector.ts';
import { validateKruzHandle } from '../src/utils/handleValidation.ts';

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

async function callRpc(fnName: string, params: Record<string, unknown>) {
  const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: SUPABASE_KEY,
      Authorization: `Bearer ${SUPABASE_KEY}`,
    },
    body: JSON.stringify(params),
  });
  const json = (await res.json().catch(() => null)) as Record<string, any> | null;
  return { ok: res.ok, status: res.status, data: json };
}

export default async function handler(req: ServerlessRequest, res: ServerlessResponse): Promise<void> {
  if (req.method !== 'POST') {
    res.status(405).json({ ok: false, error: 'Method not allowed.' });
    return;
  }

  const body = req.body && typeof req.body === 'object' ? req.body : {};
  const rawHandle = String(body.handle || '').trim();
  const v = validateKruzHandle(rawHandle);
  if (!v.valid) {
    res.status(400).json({ ok: false, reason: 'invalid', error: v.error });
    return;
  }
  const handle = v.handle;
  const email = String(body.email || '').trim().toLowerCase();
  const phoneE164 = String(body.phone_e164 || body.phone || '').trim();
  const fullName = String(body.full_name || body.fullName || '').trim();
  const campus = String(body.campus || 'ALL').trim();
  const referredBy = body.referred_by || body.referredBy || null;
  const rawFinish = String(body.pass_finish || body.passFinish || 'flame').trim().toLowerCase();
  const passFinish = rawFinish === 'obsidian' || rawFinish === 'chalk' ? rawFinish : 'flame';

  const check = await callRpc('check_handle_availability', {
    p_handle: handle,
    p_email: email || null,
    p_phone_e164: phoneE164 || null,
  });

  if (check.ok && check.data) {
    if (check.data.available === false) {
      res.status(409).json({
        ok: false,
        reason: check.data.reason || 'taken',
        error: check.data.message || 'This username is not available. Please choose another.',
      });
      return;
    }

    if (!check.data.override_allowed && !check.data.cached_notability_clear) {
      const det = await detectNotableHandle(String(check.data.handle || handle));
      if (det.reserved) {
        res.status(409).json({
          ok: false,
          reason: det.category === 'official' ? 'reserved' : 'public_figure_reserved',
          error:
            det.category === 'official'
              ? 'This username is reserved by Kruz. Please choose another.'
              : `@${det.handle} is reserved for a notable public figure or brand. If this is you, contact verification to claim it.`,
        });
        return;
      }
    }
  }

  const reserve = await callRpc('reserve_waitlist_username', {
    p_handle: handle,
    p_email: email,
    p_phone_e164: phoneE164,
    p_full_name: fullName,
    p_campus: campus,
    p_referred_by: referredBy,
    p_pass_finish: passFinish,
  });

  if (!reserve.ok || !reserve.data) {
    res.status(reserve.status || 502).json({ ok: false, error: 'Could not reserve username right now.' });
    return;
  }

  res.status(reserve.data.ok === false ? 409 : 200).json(reserve.data);
}
