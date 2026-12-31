import express from 'express';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import {
  parseGoogleTranslatePayload,
  translateTextsWithCache,
  validateTranslateRequest,
  type AllowedTargetLang,
} from './src/utils/translateServerLogic.ts';
import { detectNotableHandle } from './src/utils/notabilityDetector.ts';
import { injectMetaIntoHtml, resolveStaticMetaByPath } from './src/data/pageMeta.ts';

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

async function callPublicSupabaseRpc(fnName: string, params: Record<string, unknown>) {
  const response = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: SUPABASE_KEY,
      Authorization: `Bearer ${SUPABASE_KEY}`,
    },
    body: JSON.stringify(params),
    signal: AbortSignal.timeout(8000),
  });
  const data = (await response.json().catch(() => null)) as Record<string, any> | null;
  return { ok: response.ok, status: response.status, data };
}

async function resolveHandleWithNotability(handle: string, email?: string | null, phoneE164?: string | null) {
  const rpc = await callPublicSupabaseRpc('check_handle_availability', {
    p_handle: handle,
    p_email: email?.trim().toLowerCase() || null,
    p_phone_e164: phoneE164?.trim() || null,
  });
  if (!rpc.ok || !rpc.data) return rpc;

  const base = rpc.data;
  if (base.available && !base.override_allowed && !base.cached_notability_clear) {
    const det = await detectNotableHandle(String(base.handle || handle));
    if (det.reserved) {
      return {
        ok: true,
        status: 200,
        data: {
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
        },
      };
    }
  }
  return rpc;
}

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const PORT = Number(process.env.PORT) || 3000;
const IS_PROD = process.env.NODE_ENV === 'production';

const translationCache = new Map<string, string>();

async function fetchGoogleTranslation(
  text: string,
  targetLanguage: AllowedTargetLang
): Promise<string> {
  const url = new URL('https://translate.googleapis.com/translate_a/single');
  url.searchParams.set('client', 'gtx');
  url.searchParams.set('sl', 'en');
  url.searchParams.set('tl', targetLanguage);
  url.searchParams.set('dt', 't');
  url.searchParams.set('q', text);

  const response = await fetch(url.toString(), {
    method: 'GET',
    headers: {
      'User-Agent': 'KruzWebTranslator/1.0',
      Accept: 'application/json',
    },
    signal: AbortSignal.timeout(8000),
  });

  if (!response.ok) {
    throw new Error(`Upstream translation failed with status ${response.status}`);
  }

  const data: unknown = await response.json();
  return parseGoogleTranslatePayload(data);
}

async function startServer() {
  const app = express();
  app.disable('x-powered-by');
  app.use(express.json({ limit: '15mb' }));

  app.post('/api/translate', async (req, res) => {
    const validated = validateTranslateRequest(req.body);
    if (!validated.ok) {
      res.status(400).json({ error: validated.error });
      return;
    }

    if (validated.texts.length === 0) {
      res.json({ translations: {} });
      return;
    }

    try {
      const translations = await translateTextsWithCache(
        validated.texts,
        validated.targetLanguage,
        fetchGoogleTranslation,
        translationCache
      );
      res.json({ translations });
    } catch {
      res.status(502).json({ error: 'Translation service temporarily unavailable.' });
    }
  });

  app.get('/api/waitlist-check', async (req, res) => {
    try {
      const handle = String(req.query.handle || '').trim();
      const email = req.query.email ? String(req.query.email) : null;
      const phone = req.query.phone_e164 || req.query.phone ? String(req.query.phone_e164 || req.query.phone) : null;
      const checked = await resolveHandleWithNotability(handle, email, phone);
      if (!checked.ok || !checked.data) {
        res.status(502).json({ ok: false, error: 'Could not check username availability.' });
        return;
      }
      res.status(200).json(checked.data);
    } catch {
      res.status(502).json({ ok: false, error: 'Could not check username availability.' });
    }
  });

  app.post('/api/waitlist-reserve', async (req, res) => {
    try {
      const body = req.body && typeof req.body === 'object' ? (req.body as Record<string, unknown>) : {};
      const handle = String(body.handle || '').trim();
      const email = String(body.email || '').trim().toLowerCase();
      const phoneE164 = String(body.phone_e164 || body.phone || '').trim();
      const fullName = String(body.full_name || body.fullName || '').trim();
      const campus = String(body.campus || 'ALL').trim();
      const referredBy = body.referred_by || body.referredBy || null;
      const rawFinish = String(body.pass_finish || body.passFinish || 'flame').trim().toLowerCase();
      const passFinish = rawFinish === 'obsidian' || rawFinish === 'chalk' ? rawFinish : 'flame';

      const checked = await resolveHandleWithNotability(handle, email, phoneE164);
      if (checked.ok && checked.data && checked.data.available === false) {
        res.status(409).json({
          ok: false,
          reason: checked.data.reason || 'taken',
          error: checked.data.message || 'This username is not available. Please choose another.',
        });
        return;
      }

      const reserve = await callPublicSupabaseRpc('reserve_waitlist_username', {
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
    } catch {
      res.status(502).json({ ok: false, error: 'Could not reserve username right now.' });
    }
  });

  app.patch('/api/waitlist-pass-finish', async (req, res) => {
    try {
      const body = req.body && typeof req.body === 'object' ? (req.body as Record<string, unknown>) : {};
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
      const rpc = await callPublicSupabaseRpc('update_waitlist_pass_finish', {
        p_email: email,
        p_phone_e164: phoneE164,
        p_pass_finish: passFinish,
      });
      if (!rpc.ok || !rpc.data) {
        res.status(rpc.status || 502).json({ ok: false, error: 'Could not update pass finish.' });
        return;
      }
      res.status(rpc.data.ok === false ? 404 : 200).json(rpc.data);
    } catch {
      res.status(502).json({ ok: false, error: 'Could not update pass finish.' });
    }
  });

  app.get('/api/waitlist-pass', async (req, res) => {
    try {
      const code = String(req.query.code || '').trim();
      if (!code) {
        res.status(400).json({ ok: false, error: 'Missing Reserve Pass code.' });
        return;
      }
      const rpc = await callPublicSupabaseRpc('resolve_waitlist_pass', { p_code: code });
      if (!rpc.ok || !rpc.data) {
        res.status(rpc.status || 502).json({ ok: false, error: 'Could not resolve Reserve Pass.' });
        return;
      }
      res.status(rpc.data.ok === false ? 404 : 200).json(rpc.data);
    } catch {
      res.status(502).json({ ok: false, error: 'Could not resolve Reserve Pass.' });
    }
  });

  app.get('/api/waitlist-invite', async (req, res) => {
    try {
      const code = String(req.query.code || '').trim();
      if (!code) {
        res.status(400).json({ ok: false, error: 'Missing referral code.' });
        return;
      }
      const rpc = await callPublicSupabaseRpc('get_waitlist_invite_progress', { p_code: code });
      if (!rpc.ok || !rpc.data) {
        res.status(rpc.status || 502).json({ ok: false, error: 'Could not load invite progress.' });
        return;
      }
      res.status(rpc.data.ok === false ? 404 : 200).json(rpc.data);
    } catch {
      res.status(502).json({ ok: false, error: 'Could not load invite progress.' });
    }
  });

  app.post('/api/jobs-apply', async (req, res) => {
    try {
      const body = req.body && typeof req.body === 'object' ? (req.body as Record<string, unknown>) : {};
      const jobId = String(body.job_id ?? body.jobId ?? '').trim();
      if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(jobId)) {
        res.status(400).json({ ok: false, error: 'Please select a valid open role.' });
        return;
      }
      if (body.resume_file && typeof body.resume_file === 'object' && (body.resume_file as Record<string, unknown>).dataUrl) {
        const serviceKey = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
        if (!serviceKey) {
          res.status(503).json({
            ok: false,
            error: 'Direct CV file upload requires Railway backend or server credentials. Please paste a resume link instead.',
          });
          return;
        }
      }
      const rpc = await callPublicSupabaseRpc('submit_job_application', {
        p_job_id: jobId,
        p_full_name: String(body.full_name ?? body.fullName ?? ''),
        p_email: String(body.email ?? ''),
        p_phone_e164: body.phone_e164 || null,
        p_location: String(body.location ?? ''),
        p_linkedin_url: body.linkedin_url ?? body.linkedinUrl ?? null,
        p_portfolio_url: body.portfolio_url ?? body.portfolioUrl ?? null,
        p_github_url: body.github_url ?? body.githubUrl ?? null,
        p_resume_url: body.resume_url ?? body.resumeUrl ?? null,
        p_years_experience: String(body.years_experience ?? body.yearsExperience ?? ''),
        p_availability: String(body.availability ?? ''),
        p_salary_expectation: String(body.salary_expectation ?? body.salaryExpectation ?? ''),
        p_cover_letter: String(body.cover_letter ?? body.coverLetter ?? ''),
        p_source: String(body.source || 'website'),
      });
      if (!rpc.ok || !rpc.data) {
        res.status(rpc.status || 502).json({ ok: false, error: 'Could not submit application right now.' });
        return;
      }
      res.status(rpc.data.ok === false ? (rpc.data.reason === 'duplicate' ? 409 : 400) : 200).json(rpc.data);
    } catch {
      res.status(502).json({ ok: false, error: 'Could not submit application right now.' });
    }
  });

  if (!IS_PROD) {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(__dirname, 'dist');
    const distIndex = path.resolve(distDir, 'index.html');
    app.use(express.static(distDir, { index: false }));
    app.use((req, res) => {
      const reqPath = req.path || '/';
      if (reqPath.startsWith('/assets/') || reqPath.startsWith('/src/assets/')) {
        res.status(404).send('Not found');
        return;
      }
      if (fs.existsSync(distIndex)) {
        const meta = resolveStaticMetaByPath(reqPath);
        const host = String(req.headers['x-forwarded-host'] || req.headers.host || '').split(',')[0].trim();
        const protoRaw = String(req.headers['x-forwarded-proto'] || req.protocol || 'https').split(',')[0].trim().toLowerCase();
        const proto = protoRaw === 'http' || protoRaw === 'https' ? protoRaw : 'https';
        const requestOrigin = host && /^[a-z0-9.-]+(:\d+)?$/i.test(host) ? `${proto}://${host}` : undefined;
        const html = injectMetaIntoHtml(fs.readFileSync(distIndex, 'utf8'), meta, requestOrigin);
        res.status(200).type('html').send(html);
      } else {
        res.status(404).send('Build output not found.');
      }
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`Kruz server listening on http://0.0.0.0:${PORT}`);
  });
}

void startServer();
