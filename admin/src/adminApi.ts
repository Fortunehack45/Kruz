export const KRUZ_API_URL = (
  import.meta.env.VITE_KRUZ_API_URL || 'https://kruz-production.up.railway.app'
).replace(/\/+$/, '');

export const SUPABASE_URL = (
  import.meta.env.VITE_SUPABASE_URL || 'https://zdtajtdueppkadhjqvgb.supabase.co'
).replace(/\/+$/, '');

export const SUPABASE_PUBLISHABLE_KEY =
  import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY ||
  import.meta.env.VITE_SUPABASE_ANON_KEY ||
  'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';

const SESSION_KEY = 'kruz-admin-railway-session';

export interface AdminSession {
  accessToken: string;
  refreshToken: string;
  email: string;
}

export function getAdminSession(): AdminSession | null {
  try {
    const raw = window.localStorage.getItem(SESSION_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as Partial<AdminSession>;
    if (!parsed.accessToken || !parsed.email) return null;
    return {
      accessToken: parsed.accessToken,
      refreshToken: parsed.refreshToken || '',
      email: parsed.email,
    };
  } catch {
    return null;
  }
}

function saveAdminSession(session: AdminSession | null) {
  if (!session) {
    window.localStorage.removeItem(SESSION_KEY);
  } else {
    window.localStorage.setItem(SESSION_KEY, JSON.stringify(session));
  }
}

export async function adminLogin(
  email: string,
  password: string,
): Promise<{ ok: true; session: AdminSession } | { ok: false; error: string }> {
  try {
    const res = await fetch(`${KRUZ_API_URL}/v1/admin/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ email: email.trim(), password }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data?.ok || !data?.access_token) {
      return { ok: false, error: data?.error || 'Sign in failed' };
    }
    const session: AdminSession = {
      accessToken: data.access_token,
      refreshToken: data.refresh_token || '',
      email: data.email || email.trim(),
    };
    saveAdminSession(session);
    return { ok: true, session };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Network error' };
  }
}

export function adminLogout() {
  saveAdminSession(null);
}

async function tryRefreshSession(): Promise<AdminSession | null> {
  const cur = getAdminSession();
  if (!cur?.refreshToken) return null;
  try {
    const res = await fetch(`${KRUZ_API_URL}/v1/admin/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refresh_token: cur.refreshToken }),
    });
    const data = await res.json().catch(() => ({}));
    if (!res.ok || !data?.ok || !data?.access_token) {
      saveAdminSession(null);
      return null;
    }
    const next: AdminSession = {
      accessToken: data.access_token,
      refreshToken: data.refresh_token || cur.refreshToken,
      email: data.email || cur.email,
    };
    saveAdminSession(next);
    return next;
  } catch {
    return null;
  }
}

async function callSupabaseAdminRpc(
  fnName: string,
  params: Record<string, unknown>,
  accessToken: string,
): Promise<{ ok: true; data: any } | { ok: false; status: number; error: string }> {
  const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: SUPABASE_PUBLISHABLE_KEY,
      Authorization: `Bearer ${accessToken}`,
    },
    body: JSON.stringify(params),
  });
  const json = await res.json().catch(() => null);
  if (!res.ok) {
    const errMsg =
      (json && typeof json === 'object' && (json.message || json.error || json.hint)) ||
      `Supabase RPC failed (${res.status})`;
    return { ok: false, status: res.status, error: String(errMsg) };
  }
  return { ok: true, data: json };
}

function decodeJwtSub(token: string): string | null {
  try {
    const parts = token.split('.');
    if (parts.length !== 3) return null;
    const normalized = parts[1].replace(/-/g, '+').replace(/_/g, '/');
    const pad = normalized.length % 4 === 0 ? '' : '='.repeat(4 - (normalized.length % 4));
    const payload = JSON.parse(atob(normalized + pad)) as { sub?: unknown };
    return typeof payload.sub === 'string' && payload.sub.trim() ? payload.sub.trim() : null;
  } catch {
    return null;
  }
}

function parseBodyJson(options: RequestInit): Record<string, any> {
  if (!options.body || typeof options.body !== 'string') return {};
  try {
    const parsed = JSON.parse(options.body);
    return parsed && typeof parsed === 'object' ? parsed : {};
  } catch {
    return {};
  }
}

async function trySupabaseV81Fallback<T>(
  path: string,
  options: RequestInit,
  session: AdminSession,
): Promise<{ ok: true; data: T } | { ok: false; status: number; error: string } | null> {
  const method = (options.method || 'GET').toUpperCase();
  let parsedUrl: URL;
  try {
    parsedUrl = new URL(path, 'https://kruz-admin.local');
  } catch {
    return null;
  }
  const pathname = parsedUrl.pathname;

  if (pathname === '/v1/admin/waitlist') {
    if (method === 'GET') {
      const status = parsedUrl.searchParams.get('status') || null;
      const q = parsedUrl.searchParams.get('q') || '';
      const limit = Math.min(500, Math.max(1, Number(parsedUrl.searchParams.get('limit') || 200)));
      const rpc = await callSupabaseAdminRpc(
        'admin_list_waitlist',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      return { ok: true, data: { ok: true, data: rpc.data } as T };
    }
    if (method === 'PATCH') {
      const body = parseBodyJson(options);
      const id = String(body.id || body.p_id || '').trim();
      const status = String(body.status || body.p_status || '').trim();
      const rpc = await callSupabaseAdminRpc(
        'admin_update_waitlist_status',
        { p_id: id, p_status: status },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      return { ok: true, data: rpc.data as T };
    }
    if (method === 'DELETE') {
      const body = parseBodyJson(options);
      const id = String(parsedUrl.searchParams.get('id') || body.id || body.p_id || '').trim();
      const rpc = await callSupabaseAdminRpc('admin_delete_waitlist', { p_id: id }, session.accessToken);
      if (!rpc.ok) return rpc;
      return { ok: true, data: rpc.data as T };
    }
  }

  if (pathname === '/v1/admin/reserved-handles') {
    if (method === 'GET') {
      const status = parsedUrl.searchParams.get('status') || null;
      const q = parsedUrl.searchParams.get('q') || '';
      const limit = Math.min(500, Math.max(1, Number(parsedUrl.searchParams.get('limit') || 200)));
      const rpc = await callSupabaseAdminRpc(
        'admin_list_reserved_usernames',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      return { ok: true, data: { ok: true, data: rpc.data } as T };
    }
    if (method === 'POST') {
      const body = parseBodyJson(options);
      const rpc = await callSupabaseAdminRpc(
        'admin_upsert_reserved_username',
        {
          p_handle: String(body.handle || ''),
          p_category: String(body.category || 'public_figure'),
          p_entity_name: String(body.entity_name ?? body.entityName ?? ''),
          p_status: String(body.status || 'active'),
          p_assigned_email: body.assigned_email ?? body.assignedEmail ?? null,
          p_assigned_phone_e164: body.assigned_phone_e164 ?? body.assignedPhoneE164 ?? null,
          p_notes: String(body.notes || ''),
        },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
        return { ok: false, status: 400, error: String(rpc.data.error || 'Could not save reserved handle') };
      }
      return { ok: true, data: rpc.data as T };
    }
    if (method === 'DELETE') {
      const body = parseBodyJson(options);
      const handle = String(parsedUrl.searchParams.get('handle') || body.handle || '').trim();
      const rpc = await callSupabaseAdminRpc('admin_delete_reserved_username', { p_handle: handle }, session.accessToken);
      if (!rpc.ok) return rpc;
      return { ok: true, data: rpc.data as T };
    }
  }

  if (pathname === '/v1/admin/blog') {
    if (method === 'GET') {
      const status = parsedUrl.searchParams.get('status') || null;
      const q = parsedUrl.searchParams.get('q') || '';
      const limit = Math.min(200, Math.max(1, Number(parsedUrl.searchParams.get('limit') || 100)));
      const rpc = await callSupabaseAdminRpc(
        'admin_list_blog_posts',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      return { ok: true, data: { ok: true, data: rpc.data } as T };
    }
    if (method === 'POST') {
      const body = parseBodyJson(options);
      const tags = Array.isArray(body.tags)
        ? body.tags.map((t: unknown) => String(t || '').trim()).filter(Boolean).slice(0, 12)
        : String(body.tags || '')
            .split(',')
            .map((t) => t.trim())
            .filter(Boolean)
            .slice(0, 12);
      const rpc = await callSupabaseAdminRpc(
        'admin_upsert_blog_post',
        {
          p_id: body.id || null,
          p_slug: body.slug || null,
          p_title: String(body.title || ''),
          p_short_card_title: String(body.short_card_title ?? body.shortCardTitle ?? ''),
          p_category: String(body.category || 'Product'),
          p_category_pill_class: String(body.category_pill_class ?? body.categoryPillClass ?? 'bg-[#22C55E] text-[#0C0C0E]'),
          p_author_name: String(body.author_name ?? body.author ?? 'Kruz Product Team'),
          p_author_role: String(body.author_role ?? body.authorRole ?? 'Editorial'),
          p_read_time: String(body.read_time ?? body.readTime ?? '4 min read'),
          p_visual_type: String(body.visual_type ?? body.visualType ?? 'photo'),
          p_cover_image_url: body.cover_image_url ?? body.image ?? null,
          p_excerpt: String(body.excerpt || ''),
          p_content_markdown: String(body.content_markdown ?? body.contentMarkdown ?? ''),
          p_lead_paragraphs: Array.isArray(body.lead_paragraphs ?? body.leadParagraphs) ? (body.lead_paragraphs ?? body.leadParagraphs) : [],
          p_sections: Array.isArray(body.sections) ? body.sections : [],
          p_tags: tags,
          p_meta_description: String(body.meta_description ?? body.metaDescription ?? ''),
          p_featured: Boolean(body.featured),
          p_status: String(body.status || 'draft'),
        },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
        return { ok: false, status: 400, error: String(rpc.data.error || 'Could not save article') };
      }
      return { ok: true, data: rpc.data as T };
    }
    if (method === 'DELETE') {
      const body = parseBodyJson(options);
      const id = String(parsedUrl.searchParams.get('id') || body.id || body.p_id || '').trim();
      const rpc = await callSupabaseAdminRpc('admin_delete_blog_post', { p_id: id }, session.accessToken);
      if (!rpc.ok) return rpc;
      return { ok: true, data: rpc.data as T };
    }
  }

  if (pathname === '/v1/admin/blog/upload-image' && method === 'POST') {
    const uid = decodeJwtSub(session.accessToken);
    if (!uid) {
      return { ok: false, status: 401, error: 'Could not verify admin session for image upload.' };
    }
    const body = parseBodyJson(options);
    const rawData = String(body.dataUrl || body.data || '').trim();
    const rawName = String(body.filename || 'blog-image.jpg').trim();
    if (!rawData) return { ok: false, status: 400, error: 'No image data provided.' };

    const match = rawData.match(/^data:(image\/(?:png|jpeg|jpg|webp|gif));base64,([A-Za-z0-9+/=]+)$/i);
    const contentType = match
      ? match[1].toLowerCase().replace('image/jpg', 'image/jpeg')
      : String(body.contentType || 'image/jpeg').toLowerCase();
    const base64Payload = match ? match[2] : rawData;
    if (!['image/png', 'image/jpeg', 'image/webp', 'image/gif'].includes(contentType)) {
      return { ok: false, status: 400, error: 'Only PNG, JPEG, WebP, or GIF images are allowed.' };
    }

    const binaryStr = atob(base64Payload);
    if (!binaryStr.length || binaryStr.length > 5 * 1024 * 1024) {
      return { ok: false, status: 400, error: 'Image must be between 1 byte and 5 MB.' };
    }
    const bytes = new Uint8Array(binaryStr.length);
    for (let i = 0; i < binaryStr.length; i += 1) {
      bytes[i] = binaryStr.charCodeAt(i);
    }

    const extMap: Record<string, string> = { 'image/png': 'png', 'image/jpeg': 'jpg', 'image/webp': 'webp', 'image/gif': 'gif' };
    const ext = extMap[contentType] || 'jpg';
    const safeStem = rawName.replace(/\.[^.]+$/, '').toLowerCase().replace(/[^a-z0-9_-]+/g, '-').slice(0, 48) || 'blog';
    const objectPath = `${uid}/blog/${Date.now()}-${safeStem}.${ext}`;
    const encodedPath = objectPath.split('/').map(encodeURIComponent).join('/');

    const upRes = await fetch(`${SUPABASE_URL}/storage/v1/object/kruz-media/${encodedPath}`, {
      method: 'POST',
      headers: {
        apikey: SUPABASE_PUBLISHABLE_KEY,
        Authorization: `Bearer ${session.accessToken}`,
        'Content-Type': contentType,
        'x-upsert': 'true',
      },
      body: bytes,
    });
    if (!upRes.ok) {
      const upErr = await upRes.json().catch(() => ({}));
      return {
        ok: false,
        status: upRes.status,
        error: String(upErr?.message || upErr?.error || `Upload failed (${upRes.status})`),
      };
    }
    const publicUrl = `${SUPABASE_URL}/storage/v1/object/public/kruz-media/${encodedPath}`;
    return { ok: true, data: { ok: true, url: publicUrl, path: objectPath } as T };
  }

  if (pathname === '/v1/admin/jobs') {
    if (method === 'GET') {
      const status = parsedUrl.searchParams.get('status') || null;
      const q = parsedUrl.searchParams.get('q') || '';
      const limit = Math.min(300, Math.max(1, Number(parsedUrl.searchParams.get('limit') || 150)));
      const rpc = await callSupabaseAdminRpc(
        'admin_list_job_postings',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      return { ok: true, data: { ok: true, data: rpc.data } as T };
    }
    if (method === 'POST') {
      const body = parseBodyJson(options);
      const cleanList = (val: unknown) =>
        Array.isArray(val)
          ? val.map((x) => String(x || '').trim()).filter(Boolean).slice(0, 30)
          : String(val || '')
              .split(/\r?\n/)
              .map((x) => x.replace(/^[-*•]\s*/, '').trim())
              .filter(Boolean)
              .slice(0, 30);
      const deadlineRaw = String(body.application_deadline ?? body.applicationDeadline ?? '').trim();
      const deadline = /^\d{4}-\d{2}-\d{2}$/.test(deadlineRaw) ? deadlineRaw : null;
      const rpc = await callSupabaseAdminRpc(
        'admin_upsert_job_posting',
        {
          p_id: body.id || null,
          p_slug: body.slug || null,
          p_title: String(body.title || ''),
          p_team: String(body.team || 'Engineering'),
          p_location: String(body.location || 'Lagos / Remote'),
          p_work_mode: String(body.work_mode ?? body.workMode ?? 'remote'),
          p_employment_type: String(body.employment_type ?? body.employmentType ?? 'Full-time'),
          p_experience_level: String(body.experience_level ?? body.experienceLevel ?? 'Mid-Senior'),
          p_compensation_range: String(body.compensation_range ?? body.compensationRange ?? ''),
          p_summary: String(body.summary || ''),
          p_description_markdown: String(body.description_markdown ?? body.descriptionMarkdown ?? ''),
          p_responsibilities: cleanList(body.responsibilities),
          p_requirements: cleanList(body.requirements),
          p_benefits: cleanList(body.benefits),
          p_application_deadline: deadline,
          p_featured: Boolean(body.featured),
          p_status: String(body.status || 'draft'),
          p_sort_order: Number.isFinite(Number(body.sort_order ?? body.sortOrder))
            ? Number(body.sort_order ?? body.sortOrder)
            : 100,
        },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
        return { ok: false, status: 400, error: String(rpc.data.error || 'Could not save job posting.') };
      }
      return { ok: true, data: rpc.data as T };
    }
    if (method === 'DELETE') {
      const body = parseBodyJson(options);
      const id = String(parsedUrl.searchParams.get('id') || body.id || body.p_id || '').trim();
      const rpc = await callSupabaseAdminRpc('admin_delete_job_posting', { p_id: id }, session.accessToken);
      if (!rpc.ok) return rpc;
      return { ok: true, data: rpc.data as T };
    }
  }

  if (pathname === '/v1/admin/job-applications') {
    if (method === 'GET') {
      const jobIdRaw = String(parsedUrl.searchParams.get('job_id') || parsedUrl.searchParams.get('jobId') || '').trim();
      const jobId = /^[0-9a-f-]{36}$/i.test(jobIdRaw) ? jobIdRaw : null;
      const status = parsedUrl.searchParams.get('status') || null;
      const q = parsedUrl.searchParams.get('q') || '';
      const limit = Math.min(500, Math.max(1, Number(parsedUrl.searchParams.get('limit') || 250)));
      const rpc = await callSupabaseAdminRpc(
        'admin_list_job_applications',
        { p_job_id: jobId, p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      return { ok: true, data: { ok: true, data: rpc.data } as T };
    }
    if (method === 'PATCH') {
      const body = parseBodyJson(options);
      const clearRating = Boolean(body.clear_rating || body.rating === null);
      const ratingNum = !clearRating && body.rating !== undefined && body.rating !== '' ? Number(body.rating) : null;
      const rpc = await callSupabaseAdminRpc(
        'admin_update_job_application',
        {
          p_id: String(body.id || body.p_id || ''),
          p_status: body.status ? String(body.status) : null,
          p_rating: Number.isInteger(ratingNum) ? ratingNum : null,
          p_reviewer_notes: typeof body.reviewer_notes === 'string' ? body.reviewer_notes : null,
          p_clear_rating: clearRating,
        },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
        return { ok: false, status: 400, error: String(rpc.data.error || 'Could not update application.') };
      }
      return { ok: true, data: rpc.data as T };
    }
    if (method === 'DELETE') {
      const body = parseBodyJson(options);
      const id = String(parsedUrl.searchParams.get('id') || body.id || body.p_id || '').trim();
      const rpc = await callSupabaseAdminRpc('admin_delete_job_application', { p_id: id }, session.accessToken);
      if (!rpc.ok) return rpc;
      return { ok: true, data: rpc.data as T };
    }
  }

  if (pathname === '/v1/admin/job-applications/resume-url' && method === 'GET') {
    const objectPath = String(parsedUrl.searchParams.get('path') || '').trim();
    if (!objectPath || objectPath.includes('..')) {
      return { ok: false, status: 400, error: 'Invalid resume path.' };
    }
    const encodedPath = objectPath.split('/').map(encodeURIComponent).join('/');
    const signRes = await fetch(`${SUPABASE_URL}/storage/v1/object/sign/kruz-resumes/${encodedPath}`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        apikey: SUPABASE_PUBLISHABLE_KEY,
        Authorization: `Bearer ${session.accessToken}`,
      },
      body: JSON.stringify({ expiresIn: 300 }),
    });
    const signJson = await signRes.json().catch(() => null);
    if (!signRes.ok || !signJson?.signedURL) {
      return { ok: false, status: signRes.status, error: String(signJson?.message || signJson?.error || 'Could not open resume.') };
    }
    const raw = String(signJson.signedURL);
    const signedUrl = raw.startsWith('http') ? raw : `${SUPABASE_URL}/storage/v1${raw.startsWith('/') ? '' : '/'}${raw}`;
    return { ok: true, data: { ok: true, signedUrl } as T };
  }

  if (pathname === '/v1/admin/square') {
    if (method === 'GET') {
      const msgLimit = Math.min(150, Math.max(1, Number(parsedUrl.searchParams.get('msg_limit') || 60)));
      const q = String(parsedUrl.searchParams.get('q') || '').trim();
      const memberLimit = Math.min(200, Math.max(1, Number(parsedUrl.searchParams.get('member_limit') || 80)));
      const rpc = await callSupabaseAdminRpc(
        'get_the_square_admin_overview',
        { p_msg_limit: msgLimit, p_member_query: q, p_member_limit: memberLimit },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
        return { ok: false, status: 400, error: String(rpc.data.error || 'Could not load The Square.') };
      }
      return { ok: true, data: rpc.data as T };
    }
    if (method === 'PATCH') {
      const body = parseBodyJson(options);
      const rpc = await callSupabaseAdminRpc(
        'update_the_square_settings',
        {
          p_title: typeof body.title === 'string' ? body.title : null,
          p_description: typeof body.description === 'string' ? body.description : null,
          p_avatar_url: body.avatar_url === null || typeof body.avatar_url === 'string' ? body.avatar_url : null,
          p_slow_mode_seconds: Number.isInteger(Number(body.slow_mode_seconds)) ? Number(body.slow_mode_seconds) : null,
          p_is_read_only: typeof body.is_read_only === 'boolean' ? body.is_read_only : null,
        },
        session.accessToken,
      );
      if (!rpc.ok) return rpc;
      if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
        return { ok: false, status: 400, error: String(rpc.data.error || 'Could not update The Square.') };
      }
      return { ok: true, data: rpc.data as T };
    }
  }

  if (pathname === '/v1/admin/square/member' && method === 'POST') {
    const body = parseBodyJson(options);
    const rpc = await callSupabaseAdminRpc(
      'manage_square_member',
      {
        p_target_user_id: String(body.user_id || body.target_user_id || ''),
        p_action: String(body.action || ''),
        p_duration_minutes: body.duration_minutes != null ? Number(body.duration_minutes) : null,
        p_reason: typeof body.reason === 'string' ? body.reason : '',
      },
      session.accessToken,
    );
    if (!rpc.ok) return rpc;
    if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
      return { ok: false, status: 400, error: String(rpc.data.error || 'Could not update member.') };
    }
    return { ok: true, data: rpc.data as T };
  }

  if (pathname === '/v1/admin/square/message' && method === 'DELETE') {
    const body = parseBodyJson(options);
    const id = String(parsedUrl.searchParams.get('id') || body.message_id || body.id || '').trim();
    const rpc = await callSupabaseAdminRpc('square_delete_message', { p_message_id: id }, session.accessToken);
    if (!rpc.ok) return rpc;
    if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
      return { ok: false, status: 400, error: String(rpc.data.error || 'Could not delete message.') };
    }
    return { ok: true, data: rpc.data as T };
  }

  if (pathname === '/v1/admin/square/pin' && method === 'POST') {
    const body = parseBodyJson(options);
    const rpc = await callSupabaseAdminRpc(
      'square_pin_message',
      { p_message_id: String(body.message_id || body.id || ''), p_pin: typeof body.pin === 'boolean' ? body.pin : null },
      session.accessToken,
    );
    if (!rpc.ok) return rpc;
    if (rpc.data && typeof rpc.data === 'object' && rpc.data.ok === false) {
      return { ok: false, status: 400, error: String(rpc.data.error || 'Could not pin message.') };
    }
    return { ok: true, data: rpc.data as T };
  }

  return null;
}

export async function adminFetch<T = any>(
  path: string,
  options: RequestInit = {},
  allowRetry = true,
): Promise<{ ok: true; data: T } | { ok: false; status: number; error: string }> {
  const session = getAdminSession();
  if (!session?.accessToken) {
    return { ok: false, status: 401, error: 'Not signed in' };
  }
  const headers: Record<string, string> = {
    Authorization: `Bearer ${session.accessToken}`,
    ...(options.body ? { 'Content-Type': 'application/json' } : {}),
    ...((options.headers as Record<string, string>) || {}),
  };
  try {
    const res = await fetch(`${KRUZ_API_URL}${path}`, { ...options, headers });
    if (res.status === 401 && allowRetry) {
      const refreshed = await tryRefreshSession();
      if (refreshed) return adminFetch<T>(path, options, false);
      saveAdminSession(null);
    }
    if (res.status === 404) {
      const fallback = await trySupabaseV81Fallback<T>(path, options, session);
      if (fallback) return fallback;
    }
    const json = await res.json().catch(() => ({}));
    if (!res.ok) {
      const errMsg =
        typeof json?.error === 'string'
          ? json.error
          : json?.data?.message || json?.message || `Request failed (${res.status})`;
      return { ok: false, status: res.status, error: errMsg };
    }
    return { ok: true, data: json as T };
  } catch (err) {
    return { ok: false, status: 0, error: err instanceof Error ? err.message : 'Network error' };
  }
}

export async function adminCheckSession(): Promise<string | null> {
  const session = getAdminSession();
  if (!session) return null;
  const res = await adminFetch<{ ok: boolean; email: string }>('/v1/admin/me');
  if (!res.ok) {
    if (res.status === 401 || res.status === 403) saveAdminSession(null);
    return null;
  }
  return res.data.email || session.email;
}
