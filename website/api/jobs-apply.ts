import crypto from 'node:crypto';

interface ServerlessRequest {
  method?: string;
  body?: unknown;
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

const SERVICE_KEY = process.env.SUPABASE_SERVICE_ROLE_KEY || '';
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

function serviceHeaders(extra: Record<string, string> = {}) {
  const headers: Record<string, string> = { apikey: SERVICE_KEY, ...extra };
  if (SERVICE_KEY.startsWith('eyJ') && SERVICE_KEY.split('.').length === 3) {
    headers.Authorization = `Bearer ${SERVICE_KEY}`;
  }
  return headers;
}

export default async function handler(req: ServerlessRequest, res: ServerlessResponse): Promise<void> {
  if (req.method !== 'POST') {
    res.status(405).json({ ok: false, error: 'Method not allowed.' });
    return;
  }

  const body =
    req.body && typeof req.body === 'object' ? (req.body as Record<string, unknown>) : {};
  const jobId = String(body.job_id ?? body.jobId ?? '').trim();
  if (!UUID_RE.test(jobId)) {
    res.status(400).json({ ok: false, error: 'Please select a valid open role.' });
    return;
  }

  let resumeStoragePath: string | null = null;
  let resumeFilename: string | null = null;
  let resumeMimeType: string | null = null;
  let resumeSizeBytes: number | null = null;

  const resumeFile =
    body.resume_file && typeof body.resume_file === 'object'
      ? (body.resume_file as Record<string, unknown>)
      : null;

  if (resumeFile && resumeFile.dataUrl) {
    if (!SERVICE_KEY) {
      res.status(503).json({
        ok: false,
        error: 'Direct file upload is not configured on this edge route. Please provide a resume link instead.',
      });
      return;
    }
    const rawData = String(resumeFile.dataUrl || '').trim();
    const rawName = String(resumeFile.filename || 'resume.pdf').trim();
    const match = rawData.match(/^data:([^;]+);base64,([A-Za-z0-9+/=\s]+)$/);
    if (!match) {
      res.status(400).json({ ok: false, error: 'Invalid resume file encoding.' });
      return;
    }
    const mime = match[1].toLowerCase().trim();
    const extMap: Record<string, string> = {
      'application/pdf': 'pdf',
      'application/msword': 'doc',
      'application/vnd.openxmlformats-officedocument.wordprocessingml.document': 'docx',
    };
    const ext = extMap[mime];
    if (!ext) {
      res.status(400).json({ ok: false, error: 'Resume must be a PDF, DOC, or DOCX file.' });
      return;
    }
    const buf = Buffer.from(match[2].replace(/\s+/g, ''), 'base64');
    if (!buf.length || buf.length > 10 * 1024 * 1024) {
      res.status(400).json({ ok: false, error: 'Resume file must be under 10 MB.' });
      return;
    }
    const safeStem =
      rawName
        .replace(/\.[^.]+$/, '')
        .toLowerCase()
        .replace(/[^a-z0-9_-]+/g, '-')
        .slice(0, 48) || 'resume';
    const objectPath = `applications/${jobId}/${Date.now()}-${safeStem}-${crypto.randomBytes(4).toString('hex')}.${ext}`;
    const encodedPath = objectPath.split('/').map(encodeURIComponent).join('/');
    const upRes = await fetch(`${SUPABASE_URL}/storage/v1/object/kruz-resumes/${encodedPath}`, {
      method: 'POST',
      headers: serviceHeaders({ 'Content-Type': mime, 'x-upsert': 'true' }),
      body: buf,
    });
    if (!upRes.ok) {
      res.status(502).json({ ok: false, error: 'Could not upload resume. Please paste a resume link instead.' });
      return;
    }
    resumeStoragePath = objectPath;
    resumeFilename = rawName.slice(0, 180);
    resumeMimeType = mime;
    resumeSizeBytes = buf.length;
  }

  const rpcRes = await fetch(`${SUPABASE_URL}/rest/v1/rpc/submit_job_application`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: SUPABASE_KEY,
      Authorization: `Bearer ${SUPABASE_KEY}`,
    },
    body: JSON.stringify({
      p_job_id: jobId,
      p_full_name: String(body.full_name ?? body.fullName ?? ''),
      p_email: String(body.email ?? ''),
      p_phone_e164: body.phone_e164 || null,
      p_location: String(body.location ?? ''),
      p_linkedin_url: body.linkedin_url ?? body.linkedinUrl ?? null,
      p_portfolio_url: body.portfolio_url ?? body.portfolioUrl ?? null,
      p_github_url: body.github_url ?? body.githubUrl ?? null,
      p_resume_url: body.resume_url ?? body.resumeUrl ?? null,
      p_resume_storage_path: resumeStoragePath,
      p_resume_filename: resumeFilename,
      p_resume_mime_type: resumeMimeType,
      p_resume_size_bytes: resumeSizeBytes,
      p_years_experience: String(body.years_experience ?? body.yearsExperience ?? ''),
      p_availability: String(body.availability ?? ''),
      p_salary_expectation: String(body.salary_expectation ?? body.salaryExpectation ?? ''),
      p_cover_letter: String(body.cover_letter ?? body.coverLetter ?? ''),
      p_source: String(body.source || 'website'),
    }),
  });
  const json = (await rpcRes.json().catch(() => null)) as Record<string, any> | null;
  if (!rpcRes.ok || !json || json.ok === false) {
    if (resumeStoragePath && SERVICE_KEY) {
      const encodedPath = resumeStoragePath.split('/').map(encodeURIComponent).join('/');
      await fetch(`${SUPABASE_URL}/storage/v1/object/kruz-resumes/${encodedPath}`, {
        method: 'DELETE',
        headers: serviceHeaders(),
      }).catch(() => {});
    }
    const statusCode = json?.reason === 'duplicate' ? 409 : rpcRes.ok ? 400 : 502;
    res.status(statusCode).json(json || { ok: false, error: 'Could not submit application.' });
    return;
  }

  res.status(200).json(json);
}
