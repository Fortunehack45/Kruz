import crypto from 'node:crypto';

const SUPABASE_URL = (process.env.SUPABASE_URL || 'https://zdtajtdueppkadhjqvgb.supabase.co').replace(/\/+$/, '');
const SUPABASE_ANON_KEY =
  process.env.SUPABASE_PUBLISHABLE_KEY ||
  process.env.SUPABASE_ANON_KEY ||
  'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';
const SUPABASE_SERVICE_KEY = process.env.SUPABASE_SERVICE_ROLE_KEY || '';

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export function isUuid(val) {
  return UUID_RE.test(String(val || '').trim());
}

export function isSupabaseConfigured() {
  return Boolean(SUPABASE_URL && (SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY));
}

export function hasServiceRoleKey() {
  return Boolean(SUPABASE_URL && SUPABASE_SERVICE_KEY);
}

export function getSupabaseUrl() {
  return SUPABASE_URL;
}

export async function signUpWithPassword(email, password, metadata = {}, redirectTo = 'https://app.kruzsocial.xyz') {
  if (!isSupabaseConfigured()) {
    return { ok: false, status: 503, error: 'Supabase not configured on server' };
  }
  const key = SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY;
  const qs = redirectTo ? `?redirect_to=${encodeURIComponent(redirectTo)}` : '';
  const res = await fetch(`${SUPABASE_URL}/auth/v1/signup${qs}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${key}`,
    },
    body: JSON.stringify({
      email: String(email || '').trim(),
      password: String(password || ''),
      data: metadata && typeof metadata === 'object' ? metadata : {},
    }),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      error: data.msg || data.error_description || data.error || 'Could not create account',
    };
  }
  return { ok: true, status: 200, data };
}

export async function signInWithPassword(email, password) {
  if (!isSupabaseConfigured()) {
    return { ok: false, status: 503, error: 'Supabase not configured on server' };
  }
  const key = SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY;
  const res = await fetch(`${SUPABASE_URL}/auth/v1/token?grant_type=password`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${key}`,
    },
    body: JSON.stringify({ email: String(email || '').trim(), password: String(password || '') }),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      error: data.msg || data.error_description || data.error || 'Invalid credentials',
    };
  }
  return { ok: true, status: 200, data };
}

export async function refreshAccessToken(refreshToken) {
  if (!isSupabaseConfigured()) {
    return { ok: false, status: 503, error: 'Supabase not configured on server' };
  }
  const key = SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY;
  const res = await fetch(`${SUPABASE_URL}/auth/v1/token?grant_type=refresh_token`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${key}`,
    },
    body: JSON.stringify({ refresh_token: String(refreshToken || '').trim() }),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      error: data.msg || data.error_description || data.error || 'Session expired',
    };
  }
  return { ok: true, status: 200, data };
}

export async function verifyBearerUser(authHeader) {
  if (!authHeader || !authHeader.startsWith('Bearer ')) return null;
  if (!isSupabaseConfigured()) return null;
  const token = authHeader.slice(7).trim();
  if (!token) return null;
  const res = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
    headers: {
      Authorization: `Bearer ${token}`,
      apikey: SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY,
    },
  });
  if (!res.ok) return null;
  return res.json();
}

export async function callSupabaseRpc(fnName, params, userBearerToken) {
  if (!isSupabaseConfigured()) {
    return { ok: false, configured: false, error: 'Supabase not configured on server' };
  }
  const key = userBearerToken ? (SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY) : (SUPABASE_SERVICE_KEY || SUPABASE_ANON_KEY);
  const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${userBearerToken || key}`,
    },
    body: JSON.stringify(params || {}),
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { ok: res.ok, status: res.status, data };
}

function isJwtLike(token) {
  const s = String(token || '').trim();
  return s.startsWith('eyJ') && s.split('.').length === 3;
}

export async function callSupabaseRpcService(fnName, params) {
  if (!hasServiceRoleKey()) {
    return { ok: false, configured: false, status: 503, error: 'SUPABASE_SERVICE_ROLE_KEY not configured on server' };
  }
  const headers = {
    'Content-Type': 'application/json',
    apikey: SUPABASE_SERVICE_KEY,
  };
  // Legacy service_role JWTs work in Authorization: Bearer; new sb_secret_... keys must use apikey only.
  if (isJwtLike(SUPABASE_SERVICE_KEY)) {
    headers.Authorization = `Bearer ${SUPABASE_SERVICE_KEY}`;
  }
  const res = await fetch(`${SUPABASE_URL}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers,
    body: JSON.stringify(params || {}),
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  const error = !res.ok
    ? (data && typeof data === 'object' ? (data.message || data.error || data.hint || data.details) : String(data || '')) || `Supabase RPC ${fnName} failed (${res.status})`
    : undefined;
  return { ok: res.ok, status: res.status, data, ...(error ? { error } : {}) };
}

export async function fetchSupabaseTable(table, queryString = '', userBearerToken = '') {
  if (!isSupabaseConfigured()) return [];
  const key = SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY;
  const qs = queryString ? `?${queryString.replace(/^\?/, '')}` : '';
  const res = await fetch(`${SUPABASE_URL}/rest/v1/${encodeURIComponent(table)}${qs}`, {
    headers: {
      apikey: key,
      Authorization: `Bearer ${userBearerToken || key}`,
    },
  });
  if (!res.ok) return [];
  return res.json().catch(() => []);
}

export async function fetchPostForOg(postId) {
  const cleanId = String(postId || '').trim();
  if (!isUuid(cleanId)) return null;
  const qs =
    `id=eq.${encodeURIComponent(cleanId)}` +
    `&select=id,kind,title,body,campus,community_slug,media_json,quoted_post_id,quoted_comment_id,likes_count,replies_count,reposts_count,views_count,created_at,author:profiles!posts_author_id_fkey(handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url)` +
    `&limit=1`;
  const rows = await fetchSupabaseTable('posts', qs);
  return Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
}

export async function fetchProfileForOg(handle) {
  const clean = String(handle || '').trim().replace(/^@+/, '').toLowerCase();
  if (!clean || !/^[a-z0-9_]{1,32}$/.test(clean)) return null;
  const qs =
    `handle=ilike.${encodeURIComponent(clean)}` +
    `&select=id,handle,display_name,bio,campus,avatar_url,banner_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url,followers_count,following_count,karma_score` +
    `&limit=1`;
  const rows = await fetchSupabaseTable('profiles', qs);
  return Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
}

export async function fetchCommunityForOg(rawSlug) {
  const stripped = String(rawSlug || '').trim().replace(/^k\//i, '').toLowerCase();
  if (!stripped || !/^[a-z0-9_-]{1,48}$/.test(stripped)) return null;
  const slug = `k/${stripped}`;
  const qs =
    `slug=eq.${encodeURIComponent(slug)}` +
    `&select=slug,name,description,campus,accent_color,icon_url,banner_url,members_count` +
    `&limit=1`;
  const rows = await fetchSupabaseTable('communities', qs);
  return Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
}

export async function fetchGroupForOg(codeOrId) {
  const clean = String(codeOrId || '').trim();
  if (!clean) return null;
  const filter = isUuid(clean)
    ? `id=eq.${encodeURIComponent(clean)}`
    : `invite_code=ilike.${encodeURIComponent(clean)}`;
  const qs =
    `${filter}&kind=eq.group` +
    `&select=id,title,description,avatar_url,banner_url,accent_color,invite_code,members_count,is_public` +
    `&limit=1`;
  const rows = await fetchSupabaseTable('conversations', qs);
  return Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
}

const ALLOWED_GENDERS = new Set(['female', 'male', 'non_binary', 'prefer_not_to_say']);

export async function upsertProfile({ id, handle, displayName, campus, homeHub, bio, dob, gender, interests, avatarUrl, userBearerToken }) {
  if (!isSupabaseConfigured()) {
    return { ok: false, configured: false, error: 'Supabase not configured on server' };
  }
  const key = userBearerToken ? (SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY) : (SUPABASE_SERVICE_KEY || SUPABASE_ANON_KEY);
  const payload = {
    id,
    handle: String(handle || '').toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 24),
    display_name: String(displayName || '').trim().slice(0, 16) || 'Kruz User',
    campus: String(campus || 'ALL').slice(0, 24),
    home_hub: String(homeHub || campus || 'Lagos').slice(0, 40),
  };
  if (typeof bio === 'string') payload.bio = bio.slice(0, 160);
  if (typeof dob === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(dob)) payload.dob = dob;
  if (typeof gender === 'string' && gender.trim() !== '') {
    const g = gender.trim().toLowerCase();
    if (!ALLOWED_GENDERS.has(g)) {
      return { ok: false, status: 400, error: 'Invalid gender value' };
    }
    payload.gender = g;
  }
  if (Array.isArray(interests)) payload.interests = interests.slice(0, 20).map((s) => String(s));
  if (typeof avatarUrl === 'string' && /^https?:\/\//i.test(avatarUrl)) payload.avatar_url = avatarUrl;

  const res = await fetch(`${SUPABASE_URL}/rest/v1/profiles`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Prefer: 'resolution=merge-duplicates,return=representation',
      apikey: key,
      Authorization: `Bearer ${userBearerToken || key}`,
    },
    body: JSON.stringify(payload),
  });
  const data = await res.json().catch(() => null);
  return { ok: res.ok, status: res.status, data };
}

export async function updateProfile({ id, fields, userBearerToken }) {
  if (!isSupabaseConfigured()) {
    return { ok: false, configured: false, error: 'Supabase not configured on server' };
  }
  const allowed = {};
  if (typeof fields.display_name === 'string') allowed.display_name = fields.display_name.trim().slice(0, 16);
  if (typeof fields.handle === 'string') allowed.handle = fields.handle.trim().toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 24);
  if (typeof fields.bio === 'string') allowed.bio = fields.bio.slice(0, 160);
  if (typeof fields.campus === 'string') allowed.campus = fields.campus.slice(0, 24);
  if (typeof fields.department === 'string') allowed.department = fields.department.slice(0, 80);
  if (typeof fields.academic_level === 'string') allowed.academic_level = fields.academic_level.slice(0, 20);
  if (typeof fields.location === 'string') allowed.location = fields.location.slice(0, 80);
  if (typeof fields.website === 'string') allowed.website = fields.website.slice(0, 120);
  if (typeof fields.gender === 'string' && fields.gender.trim() !== '') {
    const g = fields.gender.trim().toLowerCase();
    if (!ALLOWED_GENDERS.has(g)) {
      return { ok: false, status: 400, error: 'Invalid gender value' };
    }
    allowed.gender = g;
  }
  if (typeof fields.avatar_url === 'string' && /^https?:\/\//i.test(fields.avatar_url)) allowed.avatar_url = fields.avatar_url;
  if (typeof fields.banner_url === 'string' && /^https?:\/\//i.test(fields.banner_url)) allowed.banner_url = fields.banner_url;
  if (fields.avatar_shape === 'circle' || fields.avatar_shape === 'square') allowed.avatar_shape = fields.avatar_shape;
  if (fields.ai_preferences && typeof fields.ai_preferences === 'object' && !Array.isArray(fields.ai_preferences)) {
    allowed.ai_preferences = fields.ai_preferences;
  }
  if (fields.notification_preferences && typeof fields.notification_preferences === 'object' && !Array.isArray(fields.notification_preferences)) {
    allowed.notification_preferences = fields.notification_preferences;
  }
  if (typeof fields.data_saver === 'boolean') allowed.data_saver = fields.data_saver;
  if (fields.theme_mode === 'dark' || fields.theme_mode === 'oled' || fields.theme_mode === 'light') {
    allowed.theme_mode = fields.theme_mode;
  }

  const key = userBearerToken ? (SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY) : (SUPABASE_SERVICE_KEY || SUPABASE_ANON_KEY);
  const res = await fetch(`${SUPABASE_URL}/rest/v1/profiles?id=eq.${encodeURIComponent(id)}`, {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
      Prefer: 'return=representation',
      apikey: key,
      Authorization: `Bearer ${userBearerToken || key}`,
    },
    body: JSON.stringify(allowed),
  });
  const data = await res.json().catch(() => null);
  return { ok: res.ok, status: res.status, data };
}

export function normalizePhoneE164(raw, defaultDialCode = '+234') {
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

export function hashPhoneE164(e164) {
  return crypto.createHash('sha256').update(`kruz_phone_v1:${e164}`).digest('hex');
}

export function phoneSyntheticEmail(e164) {
  const digits = String(e164 || '').replace(/\D/g, '');
  return `phone_${digits}@phone.kruzsocial.xyz`;
}

function serviceHeaders(extra = {}) {
  const headers = {
    'Content-Type': 'application/json',
    apikey: SUPABASE_SERVICE_KEY,
    ...extra,
  };
  if (isJwtLike(SUPABASE_SERVICE_KEY)) {
    headers.Authorization = `Bearer ${SUPABASE_SERVICE_KEY}`;
  }
  return headers;
}

export async function fetchServiceTable(table, queryString = '') {
  if (!hasServiceRoleKey()) return [];
  const qs = queryString ? `?${queryString.replace(/^\?/, '')}` : '';
  const res = await fetch(`${SUPABASE_URL}/rest/v1/${encodeURIComponent(table)}${qs}`, {
    headers: serviceHeaders(),
  });
  if (!res.ok) return [];
  return res.json().catch(() => []);
}

export async function createAuthUserAdmin({ email, password, metadata = {} }) {
  if (!hasServiceRoleKey()) {
    return { ok: false, status: 503, error: 'Phone signup is temporarily unavailable.' };
  }
  const res = await fetch(`${SUPABASE_URL}/auth/v1/admin/users`, {
    method: 'POST',
    headers: serviceHeaders(),
    body: JSON.stringify({
      email: String(email || '').trim(),
      password: String(password || ''),
      email_confirm: true,
      user_metadata: metadata && typeof metadata === 'object' ? metadata : {},
    }),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      error: data.msg || data.error_description || data.message || data.error || 'Could not create account.',
    };
  }
  return { ok: true, status: 200, data };
}

export async function getAuthUserByIdAdmin(userId) {
  if (!hasServiceRoleKey() || !isUuid(userId)) return null;
  const res = await fetch(`${SUPABASE_URL}/auth/v1/admin/users/${encodeURIComponent(userId)}`, {
    headers: serviceHeaders(),
  });
  if (!res.ok) return null;
  return res.json().catch(() => null);
}
