import type { BlogArticle } from '../data/yuboData';

const env = (import.meta as unknown as { env?: Record<string, string | undefined> }).env ?? {};

export const KRUZ_API_URL = (
  env.VITE_KRUZ_API_URL ||
  env.VITE_API_URL ||
  'https://kruz-production.up.railway.app'
).replace(/\/+$/, '');

export const SUPABASE_URL = (
  env.VITE_SUPABASE_URL || 'https://zdtajtdueppkadhjqvgb.supabase.co'
).replace(/\/+$/, '');

export const SUPABASE_PUBLISHABLE_KEY =
  env.VITE_SUPABASE_PUBLISHABLE_KEY ||
  env.VITE_SUPABASE_ANON_KEY ||
  'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';

export interface DialCodeOption {
  code: string;
  dial: string;
  label: string;
  flag: string;
}

export const DIAL_CODES: DialCodeOption[] = [
  { code: 'NG', dial: '+234', label: 'Nigeria', flag: 'NG' },
  { code: 'GH', dial: '+233', label: 'Ghana', flag: 'GH' },
  { code: 'KE', dial: '+254', label: 'Kenya', flag: 'KE' },
  { code: 'ZA', dial: '+27', label: 'South Africa', flag: 'ZA' },
  { code: 'GB', dial: '+44', label: 'United Kingdom', flag: 'UK' },
  { code: 'US', dial: '+1', label: 'United States', flag: 'US' },
  { code: 'CA', dial: '+1', label: 'Canada', flag: 'CA' },
  { code: 'RW', dial: '+250', label: 'Rwanda', flag: 'RW' },
  { code: 'UG', dial: '+256', label: 'Uganda', flag: 'UG' },
  { code: 'TZ', dial: '+255', label: 'Tanzania', flag: 'TZ' },
  { code: 'EG', dial: '+20', label: 'Egypt', flag: 'EG' },
  { code: 'DE', dial: '+49', label: 'Germany', flag: 'DE' },
  { code: 'FR', dial: '+33', label: 'France', flag: 'FR' },
  { code: 'IN', dial: '+91', label: 'India', flag: 'IN' },
];

export function normalizePhoneE164(raw: string, defaultDialCode = '+234'): string | null {
  const input = String(raw || '').trim();
  if (!input) return null;
  const cleaned = input.replace(/[^\d+]/g, '');
  let candidate = cleaned;
  if (candidate.startsWith('00')) {
    candidate = `+${candidate.slice(2)}`;
  } else if (!candidate.startsWith('+')) {
    const dial = String(defaultDialCode || '+234').replace(/[^\d]/g, '') || '234';
    let local = candidate.replace(/\D/g, '');
    if (local.startsWith('0')) local = local.slice(1);
    if (local.startsWith(dial) && local.length > dial.length + 6) {
      candidate = `+${local}`;
    } else {
      candidate = `+${dial}${local}`;
    }
  } else {
    candidate = `+${candidate.slice(1).replace(/\D/g, '')}`;
  }
  return /^\+[1-9][0-9]{6,14}$/.test(candidate) ? candidate : null;
}

async function callRpc<T>(fnName: string, params: Record<string, unknown> = {}): Promise<{ ok: true; data: T } | { ok: false; error: string }> {
  try {
    const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        apikey: SUPABASE_PUBLISHABLE_KEY,
        Authorization: `Bearer ${SUPABASE_PUBLISHABLE_KEY}`,
      },
      body: JSON.stringify(params),
    });
    const json = await res.json().catch(() => null);
    if (!res.ok) {
      const msg = (json && typeof json === 'object' && (json.message || json.error || json.hint)) || `Request failed (${res.status})`;
      return { ok: false, error: String(msg) };
    }
    return { ok: true, data: json as T };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Network error. Please try again.' };
  }
}

export interface HandleCheckResult {
  handle: string;
  valid: boolean;
  available: boolean;
  reason: 'available' | 'reserved_for_you' | 'waitlist_reserved' | 'public_figure_reserved' | 'taken' | 'reserved' | 'invalid';
  reserved_for_you?: boolean;
  reserved_category?: string;
  message?: string;
}

export interface WaitlistStats {
  total_reserved: number;
  total_claimed: number;
  total_count: number;
}

export type WaitlistPassFinish = 'flame' | 'obsidian' | 'chalk';

export interface WaitlistInviteSummary {
  premium_goal: number;
  free_premium_days: number;
  invites_reserved: number;
  invites_joined: number;
  remaining_for_premium: number;
  free_premium_unlocked: boolean;
  free_premium_granted: boolean;
}

export interface WaitlistReservationResult {
  ok: boolean;
  id?: string;
  position?: number;
  handle?: string;
  campus?: string;
  full_name?: string;
  referral_code?: string;
  referred_by?: string | null;
  pass_finish?: WaitlistPassFinish;
  status?: 'reserved' | 'claimed' | 'released';
  created_at?: string;
  total_reserved?: number;
  invite_summary?: WaitlistInviteSummary;
  reason?: string;
  existing_handle?: string;
  error?: string;
}

export interface WaitlistLookupResult {
  ok: boolean;
  found: boolean;
  handle?: string;
  position?: number;
  status?: 'reserved' | 'claimed' | 'released';
  referral_code?: string;
  campus?: string;
  full_name?: string;
  pass_finish?: WaitlistPassFinish;
  created_at?: string;
  claimed_at?: string | null;
  invite_summary?: WaitlistInviteSummary;
  error?: string;
}

export interface WaitlistPassFinishResult {
  ok: boolean;
  handle?: string;
  position?: number;
  status?: 'reserved' | 'claimed' | 'released';
  referral_code?: string;
  pass_finish?: WaitlistPassFinish;
  error?: string;
}

export interface WaitlistResolvedPass {
  ok: boolean;
  pass?: {
    handle: string;
    position: number;
    status: 'reserved' | 'claimed' | 'released';
    referral_code: string;
    pass_finish: WaitlistPassFinish;
    created_at: string;
    invite_summary?: WaitlistInviteSummary;
  };
  error?: string;
}

export async function fetchWaitlistStats(): Promise<WaitlistStats | null> {
  try {
    const apiRes = await fetch(`${KRUZ_API_URL}/v1/waitlist/stats`);
    if (apiRes.ok) {
      const data = (await apiRes.json().catch(() => null)) as Partial<WaitlistStats> | null;
      if (data && typeof data.total_count !== 'undefined') {
        return {
          total_reserved: Number(data.total_reserved || 0),
          total_claimed: Number(data.total_claimed || 0),
          total_count: Number(data.total_count || 0),
        };
      }
    }
  } catch {
    // Fall back to direct Supabase RPC
  }
  const res = await callRpc<WaitlistStats>('get_waitlist_public_stats', {});
  if (!res.ok || !res.data) return null;
  return {
    total_reserved: Number(res.data.total_reserved || 0),
    total_claimed: Number(res.data.total_claimed || 0),
    total_count: Number(res.data.total_count || 0),
  };
}

export async function checkWaitlistHandle(
  handle: string,
  email?: string,
  phoneE164?: string,
): Promise<HandleCheckResult | null> {
  const qs = new URLSearchParams({ handle });
  if (email?.trim()) qs.set('email', email.trim().toLowerCase());
  if (phoneE164?.trim()) qs.set('phone_e164', phoneE164.trim());

  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/waitlist/check?${qs.toString()}`);
    if (backendRes.ok) {
      const data = (await backendRes.json().catch(() => null)) as HandleCheckResult | null;
      if (data && typeof data.available === 'boolean') return data;
    }
  } catch {
    // Fall back to website serverless route
  }

  try {
    const apiRes = await fetch(`/api/waitlist-check?${qs.toString()}`);
    if (apiRes.ok) {
      const data = (await apiRes.json().catch(() => null)) as HandleCheckResult | null;
      if (data && typeof data.available === 'boolean') return data;
    }
  } catch {
    // Fall back to direct Supabase RPC when serverless route is unavailable
  }
  const res = await callRpc<HandleCheckResult>('check_handle_availability', {
    p_handle: handle,
    p_email: email?.trim().toLowerCase() || null,
    p_phone_e164: phoneE164?.trim() || null,
  });
  return res.ok ? res.data : null;
}

export async function suggestWaitlistHandles(base: string, exclude?: string): Promise<string[]> {
  try {
    const qs = new URLSearchParams({ base, limit: '4' });
    if (exclude) qs.set('exclude', exclude);
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/auth/suggest-handles?${qs.toString()}`);
    if (backendRes.ok) {
      const data = (await backendRes.json().catch(() => null)) as { suggestions?: unknown } | null;
      if (Array.isArray(data?.suggestions)) {
        return data.suggestions.map((s) => String(s)).filter(Boolean);
      }
    }
  } catch {
    // Fall back to direct Supabase RPC
  }
  const res = await callRpc<string[]>('suggest_available_handles', {
    p_base: base,
    p_exclude: exclude || null,
    p_limit: 4,
  });
  return res.ok && Array.isArray(res.data) ? res.data : [];
}

export async function reserveWaitlistUsername(payload: {
  handle: string;
  email: string;
  phoneE164: string;
  fullName: string;
  campus: string;
  referredBy?: string | null;
  passFinish?: WaitlistPassFinish;
}): Promise<WaitlistReservationResult> {
  const finish: WaitlistPassFinish =
    payload.passFinish === 'obsidian' || payload.passFinish === 'chalk' ? payload.passFinish : 'flame';
  const bodyPayload = JSON.stringify({
    handle: payload.handle,
    email: payload.email.trim().toLowerCase(),
    phone_e164: payload.phoneE164,
    full_name: payload.fullName.trim(),
    campus: payload.campus || 'ALL',
    referred_by: payload.referredBy?.trim() || null,
    pass_finish: finish,
  });

  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/waitlist/reserve`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: bodyPayload,
    });
    if (backendRes.status !== 404 && backendRes.status < 500) {
      const json = (await backendRes.json().catch(() => null)) as WaitlistReservationResult | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to website serverless route
  }

  try {
    const apiRes = await fetch('/api/waitlist-reserve', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: bodyPayload,
    });
    if (apiRes.status !== 404 && apiRes.status < 500) {
      const json = (await apiRes.json().catch(() => null)) as WaitlistReservationResult | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to direct Supabase RPC
  }
  const res = await callRpc<WaitlistReservationResult>('reserve_waitlist_username', {
    p_handle: payload.handle,
    p_email: payload.email.trim().toLowerCase(),
    p_phone_e164: payload.phoneE164,
    p_full_name: payload.fullName.trim(),
    p_campus: payload.campus || 'ALL',
    p_referred_by: payload.referredBy?.trim() || null,
    p_pass_finish: finish,
  });
  if (!res.ok) return { ok: false, error: res.error };
  return res.data || { ok: false, error: 'Could not complete reservation.' };
}

export async function updateWaitlistPassFinish(
  email: string,
  phoneE164: string,
  passFinish: WaitlistPassFinish,
): Promise<WaitlistPassFinishResult> {
  const payload = JSON.stringify({
    email: email.trim().toLowerCase(),
    phone_e164: phoneE164,
    pass_finish: passFinish,
  });

  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/waitlist/pass-finish`, {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: payload,
    });
    if (backendRes.status !== 404 && backendRes.status < 500) {
      const json = (await backendRes.json().catch(() => null)) as WaitlistPassFinishResult | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to website serverless route
  }

  try {
    const apiRes = await fetch('/api/waitlist-pass-finish', {
      method: 'PATCH',
      headers: { 'Content-Type': 'application/json' },
      body: payload,
    });
    if (apiRes.status !== 404 && apiRes.status < 500) {
      const json = (await apiRes.json().catch(() => null)) as WaitlistPassFinishResult | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to direct Supabase RPC
  }

  const res = await callRpc<WaitlistPassFinishResult>('update_waitlist_pass_finish', {
    p_email: email.trim().toLowerCase(),
    p_phone_e164: phoneE164,
    p_pass_finish: passFinish,
  });
  if (!res.ok) return { ok: false, error: res.error };
  return res.data || { ok: false, error: 'Could not update pass finish.' };
}

export async function resolveWaitlistPass(code: string): Promise<WaitlistResolvedPass> {
  const clean = encodeURIComponent(code.trim());
  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/waitlist/pass/${clean}`);
    if (backendRes.status !== 404 && backendRes.status < 500) {
      const json = (await backendRes.json().catch(() => null)) as WaitlistResolvedPass | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to direct Supabase RPC
  }

  try {
    const apiRes = await fetch(`/api/waitlist-pass?code=${clean}`);
    if (apiRes.status !== 404 && apiRes.status < 500) {
      const json = (await apiRes.json().catch(() => null)) as WaitlistResolvedPass | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to direct Supabase RPC
  }

  const res = await callRpc<WaitlistResolvedPass>('resolve_waitlist_pass', { p_code: code.trim() });
  if (!res.ok) return { ok: false, error: res.error };
  return res.data || { ok: false, error: 'Reserve Pass not found.' };
}

export async function fetchWaitlistInviteProgress(
  code: string,
): Promise<{ ok: boolean; invite_summary?: WaitlistInviteSummary; error?: string }> {
  const clean = encodeURIComponent(code.trim().toUpperCase());
  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/waitlist/invite/${clean}`);
    if (backendRes.status !== 404 && backendRes.status < 500) {
      const json = (await backendRes.json().catch(() => null)) as {
        ok: boolean;
        invite_summary?: WaitlistInviteSummary;
        error?: string;
      } | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to website route
  }

  try {
    const apiRes = await fetch(`/api/waitlist-invite?code=${clean}`);
    if (apiRes.status !== 404 && apiRes.status < 500) {
      const json = (await apiRes.json().catch(() => null)) as {
        ok: boolean;
        invite_summary?: WaitlistInviteSummary;
        error?: string;
      } | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to direct Supabase RPC
  }

  const res = await callRpc<{ ok: boolean; invite_summary?: WaitlistInviteSummary; error?: string }>(
    'get_waitlist_invite_progress',
    { p_code: code.trim().toUpperCase() },
  );
  if (!res.ok) return { ok: false, error: res.error };
  return res.data || { ok: false, error: 'Invite code not found.' };
}

export async function lookupWaitlistReservation(email: string, phoneE164: string): Promise<WaitlistLookupResult> {
  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/waitlist/lookup`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        email: email.trim().toLowerCase(),
        phone_e164: phoneE164,
      }),
    });
    if (backendRes.status !== 404 && backendRes.status < 500) {
      const json = (await backendRes.json().catch(() => null)) as WaitlistLookupResult | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to direct Supabase RPC
  }
  const res = await callRpc<WaitlistLookupResult>('lookup_waitlist_reservation', {
    p_email: email.trim().toLowerCase(),
    p_phone_e164: phoneE164,
  });
  if (!res.ok) return { ok: false, found: false, error: res.error };
  return res.data || { ok: false, found: false };
}

interface RawBlogRow {
  id: string;
  slug: string;
  title: string;
  short_card_title?: string;
  category?: string;
  category_pill_class?: string;
  author_name?: string;
  author_role?: string;
  read_time?: string;
  visual_type?: string;
  cover_image_url?: string | null;
  excerpt?: string;
  content_markdown?: string;
  lead_paragraphs?: unknown;
  sections?: unknown;
  tags?: string[];
  featured?: boolean;
  published_at?: string | null;
  created_at?: string;
  views_count?: number;
}

const VALID_CATEGORIES = new Set<BlogArticle['category']>(['Economy', 'Safety', 'Product', 'Engineering']);
const VALID_VISUALS = new Set<BlogArticle['visualType']>(['photo', 'age-verification', 'safeblur', 'moderation']);

function formatArticleDate(iso?: string | null): string {
  if (!iso) return 'Recent';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return 'Recent';
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
}

function mapBlogRow(row: RawBlogRow, allSlugs: string[]): BlogArticle {
  const cat = VALID_CATEGORIES.has(row.category as BlogArticle['category'])
    ? (row.category as BlogArticle['category'])
    : 'Product';
  const visual = VALID_VISUALS.has(row.visual_type as BlogArticle['visualType'])
    ? (row.visual_type as BlogArticle['visualType'])
    : row.cover_image_url
      ? 'photo'
      : 'moderation';
  const leadParagraphs = Array.isArray(row.lead_paragraphs)
    ? row.lead_paragraphs.map((x) => String(x || '')).filter(Boolean)
    : [];
  const sections = Array.isArray(row.sections)
    ? (row.sections as BlogArticle['sections']).filter((s) => s && typeof s.heading === 'string')
    : [];

  return {
    id: row.slug,
    slug: row.slug,
    category: cat,
    categoryPillClass: row.category_pill_class || 'bg-[#22C55E] text-[#0C0C0E]',
    title: row.title,
    shortCardTitle: row.short_card_title || row.title,
    readTime: row.read_time || '4 min read',
    author: row.author_name || 'Kruz Product Team',
    date: formatArticleDate(row.published_at || row.created_at),
    visualType: visual,
    image: row.cover_image_url || undefined,
    excerpt: row.excerpt || '',
    contentMarkdown: row.content_markdown || '',
    leadParagraphs,
    sections,
    tags: Array.isArray(row.tags) ? row.tags : [],
    featured: Boolean(row.featured),
    viewsCount: Number(row.views_count || 0),
    relatedIds: allSlugs.filter((s) => s !== row.slug).slice(0, 2),
  };
}

export async function fetchPublishedBlogPosts(category?: string, query?: string): Promise<BlogArticle[] | null> {
  try {
    const qs = new URLSearchParams({ limit: '60' });
    if (category && category !== 'All') qs.set('category', category);
    if (query?.trim()) qs.set('q', query.trim());
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/blog/posts?${qs.toString()}`);
    if (backendRes.ok) {
      const json = (await backendRes.json().catch(() => null)) as { posts?: RawBlogRow[] } | null;
      if (Array.isArray(json?.posts) && json.posts.length > 0) {
        const allSlugs = json.posts.map((r) => r.slug);
        return json.posts.map((r) => mapBlogRow(r, allSlugs));
      }
    }
  } catch {
    // Fall back to direct Supabase RPC
  }
  const res = await callRpc<RawBlogRow[]>('list_published_blog_posts', {
    p_category: category && category !== 'All' ? category : null,
    p_query: query?.trim() || null,
    p_limit: 60,
  });
  if (!res.ok || !Array.isArray(res.data) || res.data.length === 0) return null;
  const allSlugs = res.data.map((r) => r.slug);
  return res.data.map((r) => mapBlogRow(r, allSlugs));
}

export async function recordBlogView(slug: string): Promise<void> {
  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/blog/post?slug=${encodeURIComponent(slug)}`);
    if (backendRes.ok) return;
  } catch {
    // Fall back to direct Supabase RPC
  }
  await callRpc('get_published_blog_post', { p_slug: slug });
}

// ─── v87 Careers (Job Postings & Applications) ──────────────────────────────

export interface JobPosting {
  id: string;
  slug: string;
  title: string;
  team: string;
  location: string;
  work_mode: 'remote' | 'hybrid' | 'onsite';
  employment_type: string;
  experience_level?: string;
  compensation_range?: string;
  summary: string;
  description_markdown?: string;
  responsibilities?: string[];
  requirements?: string[];
  benefits?: string[];
  application_deadline?: string | null;
  featured?: boolean;
  status?: string;
  applications_count?: number;
  published_at?: string | null;
}

export interface JobApplicationPayload {
  jobId: string;
  fullName: string;
  email: string;
  dialCode?: string;
  phone?: string;
  location?: string;
  linkedinUrl?: string;
  portfolioUrl?: string;
  githubUrl?: string;
  resumeUrl?: string;
  resumeFile?: {
    filename: string;
    contentType: string;
    dataUrl: string;
  } | null;
  yearsExperience?: string;
  availability?: string;
  salaryExpectation?: string;
  coverLetter?: string;
}

export interface JobApplicationResult {
  ok: boolean;
  id?: string;
  reference_code?: string;
  job_id?: string;
  job_slug?: string;
  job_title?: string;
  status?: string;
  reason?: string;
  error?: string;
}

function normalizeJobRow(row: Partial<JobPosting>): JobPosting {
  const toStrArray = (v: unknown) =>
    Array.isArray(v) ? v.map((x) => String(x || '').trim()).filter(Boolean) : [];
  const mode = row.work_mode === 'hybrid' || row.work_mode === 'onsite' ? row.work_mode : 'remote';
  return {
    id: String(row.id || ''),
    slug: String(row.slug || row.id || ''),
    title: String(row.title || 'Open Role'),
    team: String(row.team || 'General'),
    location: String(row.location || 'Lagos / Remote'),
    work_mode: mode,
    employment_type: String(row.employment_type || 'Full-time'),
    experience_level: String(row.experience_level || ''),
    compensation_range: String(row.compensation_range || ''),
    summary: String(row.summary || ''),
    description_markdown: String(row.description_markdown || ''),
    responsibilities: toStrArray(row.responsibilities),
    requirements: toStrArray(row.requirements),
    benefits: toStrArray(row.benefits),
    application_deadline: row.application_deadline || null,
    featured: Boolean(row.featured),
    status: row.status || 'open',
    applications_count: Number(row.applications_count || 0),
    published_at: row.published_at || null,
  };
}

export async function fetchOpenJobPostings(params?: {
  team?: string;
  workMode?: string;
  query?: string;
}): Promise<JobPosting[] | null> {
  const qs = new URLSearchParams({ limit: '60' });
  if (params?.team && params.team !== 'All') qs.set('team', params.team);
  if (params?.workMode && params.workMode !== 'all') qs.set('work_mode', params.workMode);
  if (params?.query?.trim()) qs.set('q', params.query.trim());

  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/jobs?${qs.toString()}`);
    if (backendRes.ok) {
      const json = (await backendRes.json().catch(() => null)) as { jobs?: Partial<JobPosting>[] } | null;
      if (Array.isArray(json?.jobs)) {
        return json.jobs.map(normalizeJobRow);
      }
    }
  } catch {
    // Fall back to direct Supabase RPC
  }

  const res = await callRpc<Partial<JobPosting>[]>('list_open_job_postings', {
    p_team: params?.team && params.team !== 'All' ? params.team : null,
    p_work_mode: params?.workMode && params.workMode !== 'all' ? params.workMode : null,
    p_query: params?.query?.trim() || null,
    p_limit: 60,
  });
  if (!res.ok || !Array.isArray(res.data)) return null;
  return res.data.map(normalizeJobRow);
}

export async function submitJobApplication(payload: JobApplicationPayload): Promise<JobApplicationResult> {
  const phoneE164 = payload.phone?.trim()
    ? normalizePhoneE164(payload.phone.trim(), payload.dialCode || '+234')
    : null;
  if (payload.phone?.trim() && !phoneE164) {
    return { ok: false, error: 'Please enter a valid phone number with country code.' };
  }

  const bodyJson = JSON.stringify({
    job_id: payload.jobId,
    full_name: payload.fullName.trim(),
    email: payload.email.trim().toLowerCase(),
    dial_code: payload.dialCode || '+234',
    phone_e164: phoneE164,
    location: payload.location?.trim() || '',
    linkedin_url: payload.linkedinUrl?.trim() || null,
    portfolio_url: payload.portfolioUrl?.trim() || null,
    github_url: payload.githubUrl?.trim() || null,
    resume_url: payload.resumeUrl?.trim() || null,
    resume_file: payload.resumeFile || null,
    years_experience: payload.yearsExperience?.trim() || '',
    availability: payload.availability?.trim() || '',
    salary_expectation: payload.salaryExpectation?.trim() || '',
    cover_letter: payload.coverLetter?.trim() || '',
    source: 'website',
  });

  try {
    const backendRes = await fetch(`${KRUZ_API_URL}/v1/jobs/apply`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: bodyJson,
    });
    if (backendRes.status !== 404 && backendRes.status < 500) {
      const json = (await backendRes.json().catch(() => null)) as JobApplicationResult | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to website API route or direct Supabase RPC
  }

  try {
    const apiRes = await fetch('/api/jobs-apply', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: bodyJson,
    });
    if (apiRes.status !== 404 && apiRes.status < 500) {
      const json = (await apiRes.json().catch(() => null)) as JobApplicationResult | null;
      if (json && typeof json.ok === 'boolean') return json;
    }
  } catch {
    // Fall back to direct Supabase RPC (without binary file upload if server unavailable)
  }

  if (payload.resumeFile) {
    return {
      ok: false,
      error: 'Direct CV file upload is temporarily unavailable. Please paste a Google Drive, Dropbox, or Notion link to your resume instead.',
    };
  }

  const res = await callRpc<JobApplicationResult>('submit_job_application', {
    p_job_id: payload.jobId,
    p_full_name: payload.fullName.trim(),
    p_email: payload.email.trim().toLowerCase(),
    p_phone_e164: phoneE164,
    p_location: payload.location?.trim() || '',
    p_linkedin_url: payload.linkedinUrl?.trim() || null,
    p_portfolio_url: payload.portfolioUrl?.trim() || null,
    p_github_url: payload.githubUrl?.trim() || null,
    p_resume_url: payload.resumeUrl?.trim() || null,
    p_years_experience: payload.yearsExperience?.trim() || '',
    p_availability: payload.availability?.trim() || '',
    p_salary_expectation: payload.salaryExpectation?.trim() || '',
    p_cover_letter: payload.coverLetter?.trim() || '',
    p_source: 'website',
  });
  if (!res.ok) return { ok: false, error: res.error };
  return res.data || { ok: false, error: 'Could not submit application.' };
}
