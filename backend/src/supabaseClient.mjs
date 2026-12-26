const SUPABASE_URL = (process.env.SUPABASE_URL || 'https://zdtajtdueppkadhjqvgb.supabase.co').replace(/\/+$/, '');
const SUPABASE_ANON_KEY =
  process.env.SUPABASE_PUBLISHABLE_KEY ||
  process.env.SUPABASE_ANON_KEY ||
  'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';
const SUPABASE_SERVICE_KEY = process.env.SUPABASE_SERVICE_ROLE_KEY || '';

export function isSupabaseConfigured() {
  return Boolean(SUPABASE_URL && (SUPABASE_ANON_KEY || SUPABASE_SERVICE_KEY));
}

export function getSupabaseUrl() {
  return SUPABASE_URL;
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

export async function upsertProfile({ id, handle, displayName, campus, homeHub, bio, dob, interests, avatarUrl, userBearerToken }) {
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
  if (typeof fields.avatar_url === 'string' && /^https?:\/\//i.test(fields.avatar_url)) allowed.avatar_url = fields.avatar_url;
  if (typeof fields.banner_url === 'string' && /^https?:\/\//i.test(fields.banner_url)) allowed.banner_url = fields.banner_url;
  if (fields.avatar_shape === 'circle' || fields.avatar_shape === 'square') allowed.avatar_shape = fields.avatar_shape;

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
