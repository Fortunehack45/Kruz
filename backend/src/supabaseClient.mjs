import crypto from 'node:crypto';
import { validateKruzHandle } from './handleValidator.mjs';

export function getSupabaseUrl() {
  return (process.env.SUPABASE_URL || 'https://zdtajtdueppkadhjqvgb.supabase.co').replace(/\/+$/, '');
}

function getAnonKey() {
  return (
    process.env.SUPABASE_PUBLISHABLE_KEY ||
    process.env.SUPABASE_ANON_KEY ||
    'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy'
  );
}

function getServiceKey() {
  return process.env.SUPABASE_SERVICE_ROLE_KEY || '';
}

function getJwtSecret() {
  return String(process.env.SUPABASE_JWT_SECRET || '').trim();
}

const FETCH_TIMEOUT_MS = Math.max(1000, Number(process.env.KRUZ_SUPABASE_TIMEOUT_MS || 5000));
const AUTH_CACHE_MAX = 2000;
const AUTH_CACHE_TTL_MS = Math.max(0, Number(process.env.KRUZ_AUTH_CACHE_TTL_MS || 30_000));
const JWKS_TTL_MS = 15 * 60_000;
const JWKS_KID_REFRESH_COOLDOWN_MS = 30_000;

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** @type {Map<string, { user: any, exp: number }>} */
const authLruCache = new Map();
/** @type {Map<string, Promise<any>>} */
const inflightAuthLookups = new Map();

let jwksKeys = [];
let jwksKeyObjects = new Map();
let jwksFetchedAt = 0;
let jwksLastKidRefreshAt = 0;
let inflightJwksPromise = null;

function base64UrlDecode(str) {
  const normalized = String(str || '').replace(/-/g, '+').replace(/_/g, '/');
  const pad = normalized.length % 4 === 0 ? '' : '='.repeat(4 - (normalized.length % 4));
  return Buffer.from(`${normalized}${pad}`, 'base64');
}

function setAuthCache(tokenHash, user, ttlMs) {
  if (AUTH_CACHE_TTL_MS <= 0 || ttlMs <= 0 || !user) return;
  if (authLruCache.has(tokenHash)) {
    authLruCache.delete(tokenHash);
  } else if (authLruCache.size >= AUTH_CACHE_MAX) {
    const oldestKey = authLruCache.keys().next().value;
    if (oldestKey !== undefined) authLruCache.delete(oldestKey);
  }
  authLruCache.set(tokenHash, { user, exp: Date.now() + ttlMs });
}

function getAuthCache(tokenHash) {
  const entry = authLruCache.get(tokenHash);
  if (!entry) return null;
  if (Date.now() >= entry.exp) {
    authLruCache.delete(tokenHash);
    return null;
  }
  // Refresh LRU recency
  authLruCache.delete(tokenHash);
  authLruCache.set(tokenHash, entry);
  return entry.user;
}

export function evictBearerCache(authHeaderOrToken) {
  const raw = String(authHeaderOrToken || '').trim();
  const token = raw.startsWith('Bearer ') ? raw.slice(7).trim() : raw;
  if (!token) return;
  const tokenHash = crypto.createHash('sha256').update(token).digest('hex');
  authLruCache.delete(tokenHash);
}

export function clearBearerCache() {
  authLruCache.clear();
}

async function fetchJwks(force = false) {
  const now = Date.now();
  if (!force && jwksKeys.length > 0 && now - jwksFetchedAt < JWKS_TTL_MS) {
    return jwksKeys;
  }
  if (inflightJwksPromise) return inflightJwksPromise;
  inflightJwksPromise = (async () => {
    try {
      const res = await fetch(`${getSupabaseUrl()}/auth/v1/.well-known/jwks.json`, {
        headers: {
          apikey: getAnonKey() || getServiceKey(),
        },
        signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
      });
      if (!res.ok) return jwksKeys;
      const body = await res.json().catch(() => null);
      const keys = Array.isArray(body?.keys) ? body.keys : [];
      if (keys.length > 0) {
        jwksKeys = keys;
        jwksKeyObjects = new Map();
        jwksFetchedAt = Date.now();
      }
      return jwksKeys;
    } catch {
      return jwksKeys;
    } finally {
      inflightJwksPromise = null;
    }
  })();
  return inflightJwksPromise;
}

function getKeyObjectForJwk(jwk) {
  const cacheId = `${jwk.kid || ''}:${jwk.kty || ''}:${jwk.x || jwk.n || ''}`;
  let keyObj = jwksKeyObjects.get(cacheId);
  if (!keyObj) {
    keyObj = crypto.createPublicKey({ key: jwk, format: 'jwk' });
    jwksKeyObjects.set(cacheId, keyObj);
  }
  return keyObj;
}

async function tryVerifyJwtLocally(token) {
  const parts = token.split('.');
  if (parts.length !== 3) return { handled: false, user: null };

  let header;
  let payload;
  try {
    header = JSON.parse(base64UrlDecode(parts[0]).toString('utf8'));
    payload = JSON.parse(base64UrlDecode(parts[1]).toString('utf8'));
  } catch {
    return { handled: false, user: null };
  }
  if (!header || typeof header !== 'object' || !payload || typeof payload !== 'object') {
    return { handled: false, user: null };
  }

  const nowSec = Math.floor(Date.now() / 1000);
  if (typeof payload.exp === 'number' && payload.exp <= nowSec) {
    return { handled: true, user: null };
  }
  if (typeof payload.nbf === 'number' && payload.nbf > nowSec + 30) {
    return { handled: true, user: null };
  }
  if (!payload.sub) {
    return { handled: false, user: null };
  }

  const alg = String(header.alg || '');
  const signingInput = Buffer.from(`${parts[0]}.${parts[1]}`, 'utf8');
  let sigBuf;
  try {
    sigBuf = base64UrlDecode(parts[2]);
  } catch {
    return { handled: true, user: null };
  }

  const buildUser = () => ({
    id: String(payload.sub),
    email: typeof payload.email === 'string' ? payload.email : '',
    phone: typeof payload.phone === 'string' ? payload.phone : '',
    role: typeof payload.role === 'string' ? payload.role : 'authenticated',
    aud: typeof payload.aud === 'string' ? payload.aud : 'authenticated',
    app_metadata: payload.app_metadata && typeof payload.app_metadata === 'object' ? payload.app_metadata : {},
    user_metadata: payload.user_metadata && typeof payload.user_metadata === 'object' ? payload.user_metadata : {},
  });

  const jwtSecret = getJwtSecret();
  if (alg === 'HS256' && jwtSecret) {
    const expected = crypto.createHmac('sha256', jwtSecret).update(signingInput).digest();
    if (expected.length !== sigBuf.length || !crypto.timingSafeEqual(expected, sigBuf)) {
      return { handled: true, user: null };
    }
    const ttlMs = typeof payload.exp === 'number'
      ? Math.min(AUTH_CACHE_TTL_MS, Math.max(0, payload.exp * 1000 - Date.now()))
      : AUTH_CACHE_TTL_MS;
    return { handled: true, user: buildUser(), ttlMs };
  }

  if (alg === 'ES256' || alg === 'RS256') {
    let keys = await fetchJwks(false);
    const kid = header.kid ? String(header.kid) : '';
    let match = kid ? keys.find((k) => k?.kid === kid) : (keys.length === 1 ? keys[0] : null);
    if (!match && kid && Date.now() - jwksLastKidRefreshAt > JWKS_KID_REFRESH_COOLDOWN_MS) {
      jwksLastKidRefreshAt = Date.now();
      keys = await fetchJwks(true);
      match = keys.find((k) => k?.kid === kid) || null;
    }
    if (!match) {
      return { handled: false, user: null };
    }
    try {
      const pubKey = getKeyObjectForJwk(match);
      const ok = alg === 'ES256'
        ? crypto.verify('sha256', signingInput, { key: pubKey, dsaEncoding: 'ieee-p1363' }, sigBuf)
        : crypto.verify('RSA-SHA256', signingInput, pubKey, sigBuf);
      if (!ok) {
        return { handled: true, user: null };
      }
      const ttlMs = typeof payload.exp === 'number'
        ? Math.min(AUTH_CACHE_TTL_MS, Math.max(0, payload.exp * 1000 - Date.now()))
        : AUTH_CACHE_TTL_MS;
      return { handled: true, user: buildUser(), ttlMs };
    } catch {
      return { handled: false, user: null };
    }
  }

  return { handled: false, user: null };
}

export function isUuid(val) {
  return UUID_RE.test(String(val || '').trim());
}

export function isSupabaseConfigured() {
  return Boolean(getSupabaseUrl() && (getAnonKey() || getServiceKey()));
}

export function hasServiceRoleKey() {
  return Boolean(getSupabaseUrl() && getServiceKey());
}

export async function signUpWithPassword(email, password, metadata = {}, redirectTo = 'https://app.kruzsocial.xyz') {
  if (!isSupabaseConfigured()) {
    return { ok: false, status: 503, error: 'Supabase not configured on server' };
  }
  const key = getAnonKey() || getServiceKey();
  const qs = redirectTo ? `?redirect_to=${encodeURIComponent(redirectTo)}` : '';
  const res = await fetch(`${getSupabaseUrl()}/auth/v1/signup${qs}`, {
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
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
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
  const key = getAnonKey() || getServiceKey();
  const res = await fetch(`${getSupabaseUrl()}/auth/v1/token?grant_type=password`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${key}`,
    },
    body: JSON.stringify({ email: String(email || '').trim(), password: String(password || '') }),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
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
  const key = getAnonKey() || getServiceKey();
  const res = await fetch(`${getSupabaseUrl()}/auth/v1/token?grant_type=refresh_token`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${key}`,
    },
    body: JSON.stringify({ refresh_token: String(refreshToken || '').trim() }),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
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

  const tokenHash = crypto.createHash('sha256').update(token).digest('hex');
  const cached = getAuthCache(tokenHash);
  if (cached) return cached;

  const localRes = await tryVerifyJwtLocally(token);
  if (localRes.handled) {
    if (localRes.user) {
      setAuthCache(tokenHash, localRes.user, localRes.ttlMs ?? AUTH_CACHE_TTL_MS);
    } else {
      authLruCache.delete(tokenHash);
    }
    return localRes.user;
  }

  let inflight = inflightAuthLookups.get(tokenHash);
  if (!inflight) {
    inflight = (async () => {
      try {
        const res = await fetch(`${getSupabaseUrl()}/auth/v1/user`, {
          headers: {
            Authorization: `Bearer ${token}`,
            apikey: getAnonKey() || getServiceKey(),
          },
          signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
        });
        if (!res.ok) {
          authLruCache.delete(tokenHash);
          return null;
        }
        const user = await res.json().catch(() => null);
        if (!user || !user.id) {
          authLruCache.delete(tokenHash);
          return null;
        }
        setAuthCache(tokenHash, user, AUTH_CACHE_TTL_MS);
        return user;
      } catch {
        return null;
      } finally {
        inflightAuthLookups.delete(tokenHash);
      }
    })();
    inflightAuthLookups.set(tokenHash, inflight);
  }
  return inflight;
}

export async function callSupabaseRpc(fnName, params, userBearerToken) {
  if (!isSupabaseConfigured()) {
    return { ok: false, configured: false, error: 'Supabase not configured on server' };
  }
  const key = userBearerToken ? (getAnonKey() || getServiceKey()) : (getServiceKey() || getAnonKey());
  const res = await fetch(`${getSupabaseUrl()}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${userBearerToken || key}`,
    },
    body: JSON.stringify(params || {}),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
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

export async function callSupabaseRpcWithToken(fnName, params, userBearerToken, { timeoutMs = FETCH_TIMEOUT_MS } = {}) {
  if (!isSupabaseConfigured()) {
    return { ok: false, status: 503, error: 'Supabase not configured on server' };
  }
  const key = getAnonKey() || getServiceKey();
  const tok = String(userBearerToken || '').replace(/^Bearer\s+/i, '').trim();
  const res = await fetch(`${getSupabaseUrl()}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      apikey: key,
      Authorization: `Bearer ${tok || key}`,
    },
    body: JSON.stringify(params || {}),
    signal: AbortSignal.timeout(timeoutMs),
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  const error = !res.ok
    ? (data && typeof data === 'object' ? (data.message || data.error || data.hint || data.details) : String(data || '')) || `Supabase RPC ${fnName} failed (${res.status})`
    : undefined;
  return { ok: res.ok, status: res.status, data, ...(error ? { error } : {}) };
}

export async function callSupabaseRpcService(fnName, params, { timeoutMs = FETCH_TIMEOUT_MS } = {}) {
  if (!hasServiceRoleKey()) {
    return { ok: false, configured: false, status: 503, error: 'SUPABASE_SERVICE_ROLE_KEY not configured on server' };
  }
  const serviceKey = getServiceKey();
  const headers = {
    'Content-Type': 'application/json',
    apikey: serviceKey,
  };
  // Legacy service_role JWTs work in Authorization: Bearer; new sb_secret_... keys must use apikey only.
  if (isJwtLike(serviceKey)) {
    headers.Authorization = `Bearer ${serviceKey}`;
  }
  const res = await fetch(`${getSupabaseUrl()}/rest/v1/rpc/${encodeURIComponent(fnName)}`, {
    method: 'POST',
    headers,
    body: JSON.stringify(params || {}),
    signal: AbortSignal.timeout(timeoutMs),
  });
  const text = await res.text();
  let data = null;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  const error = !res.ok
    ? (data && typeof data === 'object' ? (data.message || data.error || data.hint || data.details) : String(data || '')) || `Supabase RPC ${fnName} failed (${res.status})`
    : undefined;
  return { ok: res.ok, status: res.status, data, ...(error ? { error } : {}) };
}

export async function fetchSupabaseTable(table, queryString = '', userBearerToken = '', { useServiceRole = false } = {}) {
  if (!isSupabaseConfigured()) return [];
  const serviceKey = useServiceRole ? getServiceKey() : '';
  const key = serviceKey || getAnonKey() || getServiceKey();
  const headers = { apikey: key };
  if (userBearerToken) {
    headers.Authorization = `Bearer ${userBearerToken}`;
  } else if (!serviceKey || isJwtLike(serviceKey)) {
    headers.Authorization = `Bearer ${key}`;
  }
  const qs = queryString ? `?${queryString.replace(/^\?/, '')}` : '';
  const res = await fetch(`${getSupabaseUrl()}/rest/v1/${encodeURIComponent(table)}${qs}`, {
    headers,
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  if (!res.ok) return [];
  return res.json().catch(() => []);
}

export async function fetchPostForOg(postId) {
  const cleanId = String(postId || '').trim();
  if (!isUuid(cleanId)) return null;
  const qs =
    `id=eq.${encodeURIComponent(cleanId)}` +
    `&select=id,kind,title,body,campus,community_slug,media_json,link_preview_json,quoted_post_id,quoted_comment_id,likes_count,replies_count,reposts_count,views_count,created_at,edited_at,author:profiles!posts_author_id_fkey(handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url)` +
    `&limit=1`;
  const rows = await fetchSupabaseTable('posts', qs);
  return Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
}

export async function fetchProfileForOg(handle) {
  const clean = String(handle || '').trim().replace(/^@+/, '').toLowerCase();
  if (!clean || !/^[a-z0-9_]{1,32}$/.test(clean)) return null;
  const qs =
    `handle=ilike.${encodeURIComponent(clean)}` +
    `&select=id,handle,display_name,bio,campus,avatar_url,banner_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url,pass_finish,followers_count,following_count,karma_score` +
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
    `&select=slug,name,description,campus,accent_color,icon_url,banner_url,members_count,created_at,updated_at` +
    `&limit=1`;
  const rows = await fetchSupabaseTable('communities', qs);
  return Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
}

export async function fetchGroupForOg(codeOrId) {
  const clean = String(codeOrId || '').trim();
  if (!clean) return null;
  // conversations RLS blocks anon reads. Use service_role strictly for safe invite/public card metadata.
  // Never expose private group metadata when looked up by raw UUID alone.
  const filter = isUuid(clean)
    ? `id=eq.${encodeURIComponent(clean)}&is_public=eq.true`
    : `invite_code=ilike.${encodeURIComponent(clean)}`;
  const qs =
    `${filter}&kind=eq.group` +
    `&select=id,title,description,avatar_url,banner_url,accent_color,invite_code,members_count,is_public,created_at,updated_at` +
    `&limit=1`;
  const rows = await fetchSupabaseTable('conversations', qs, '', { useServiceRole: true });
  return Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
}

const ALLOWED_GENDERS = new Set(['female', 'male', 'non_binary', 'prefer_not_to_say']);

export async function upsertProfile({ id, handle, displayName, campus, homeHub, bio, dob, gender, interests, avatarUrl, onboardingCompleted, userBearerToken }) {
  if (!isSupabaseConfigured()) {
    return { ok: false, configured: false, error: 'Supabase not configured on server' };
  }
  const handleCheck = validateKruzHandle(handle);
  if (!handleCheck.valid) {
    return { ok: false, status: 400, error: handleCheck.error };
  }
  const key = userBearerToken ? (getAnonKey() || getServiceKey()) : (getServiceKey() || getAnonKey());
  const payload = {
    id,
    handle: handleCheck.handle,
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
  if (onboardingCompleted === true) payload.onboarding_completed = true;

  const res = await fetch(`${getSupabaseUrl()}/rest/v1/profiles`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Prefer: 'resolution=merge-duplicates,return=representation',
      apikey: key,
      Authorization: `Bearer ${userBearerToken || key}`,
    },
    body: JSON.stringify(payload),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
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
  if (typeof fields.handle === 'string') {
    const handleCheck = validateKruzHandle(fields.handle);
    if (!handleCheck.valid) {
      return { ok: false, status: 400, error: handleCheck.error };
    }
    allowed.handle = handleCheck.handle;
  }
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
  if (fields.avatar_shape === 'circle' || fields.avatar_shape === 'square') {
    if (fields.avatar_shape === 'square') {
      const checkKey = userBearerToken ? (getAnonKey() || getServiceKey()) : (getServiceKey() || getAnonKey());
      const tierRes = await fetch(`${getSupabaseUrl()}/rest/v1/profiles?id=eq.${encodeURIComponent(id)}&select=account_tier&limit=1`, {
        headers: {
          apikey: checkKey,
          Authorization: `Bearer ${userBearerToken || checkKey}`,
        },
        signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
      });
      const tierRows = await tierRes.json().catch(() => []);
      const currentTier = String((Array.isArray(tierRows) && tierRows[0]?.account_tier) || '').toLowerCase();
      if (!currentTier.startsWith('org_')) {
        return { ok: false, status: 403, error: 'Square profile frame is only available for organization accounts' };
      }
    }
    allowed.avatar_shape = fields.avatar_shape;
  }
  if (fields.pass_finish === 'flame' || fields.pass_finish === 'obsidian' || fields.pass_finish === 'chalk') {
    allowed.pass_finish = fields.pass_finish;
  }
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

  const key = userBearerToken ? (getAnonKey() || getServiceKey()) : (getServiceKey() || getAnonKey());
  const res = await fetch(`${getSupabaseUrl()}/rest/v1/profiles?id=eq.${encodeURIComponent(id)}`, {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
      Prefer: 'return=representation',
      apikey: key,
      Authorization: `Bearer ${userBearerToken || key}`,
    },
    body: JSON.stringify(allowed),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  const data = await res.json().catch(() => null);
  return { ok: res.ok, status: res.status, data };
}

export async function resolveKruzPass(code) {
  const clean = String(code || '').trim();
  if (!clean) return { ok: false, status: 404, error: 'Kruz Pass not found' };
  const rpc = await callSupabaseRpc('resolve_kruz_pass', { p_code: clean });
  if (!rpc.ok || !rpc.data?.ok || !rpc.data?.profile) {
    return { ok: false, status: 404, error: rpc.data?.error || 'Kruz Pass not found' };
  }
  return { ok: true, status: 200, profile: rpc.data.profile };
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
  const serviceKey = getServiceKey();
  const headers = {
    'Content-Type': 'application/json',
    apikey: serviceKey,
    ...extra,
  };
  if (isJwtLike(serviceKey)) {
    headers.Authorization = `Bearer ${serviceKey}`;
  }
  return headers;
}

export async function fetchServiceTable(table, queryString = '') {
  if (!hasServiceRoleKey()) return [];
  const qs = queryString ? `?${queryString.replace(/^\?/, '')}` : '';
  const res = await fetch(`${getSupabaseUrl()}/rest/v1/${encodeURIComponent(table)}${qs}`, {
    headers: serviceHeaders(),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  if (!res.ok) return [];
  return res.json().catch(() => []);
}

export async function createAuthUserAdmin({ email, password, metadata = {} }) {
  if (!hasServiceRoleKey()) {
    return { ok: false, status: 503, error: 'Phone signup is temporarily unavailable.' };
  }
  const res = await fetch(`${getSupabaseUrl()}/auth/v1/admin/users`, {
    method: 'POST',
    headers: serviceHeaders(),
    body: JSON.stringify({
      email: String(email || '').trim(),
      password: String(password || ''),
      email_confirm: true,
      user_metadata: metadata && typeof metadata === 'object' ? metadata : {},
    }),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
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
  const res = await fetch(`${getSupabaseUrl()}/auth/v1/admin/users/${encodeURIComponent(userId)}`, {
    headers: serviceHeaders(),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  if (!res.ok) return null;
  return res.json().catch(() => null);
}

export async function findProfileEmailByIdentifierAdmin(identifier) {
  const clean = String(identifier || '').trim();
  if (!clean) return { email: null, handle: '' };
  if (clean.includes('@') && !clean.startsWith('@')) {
    return { email: clean.toLowerCase(), handle: '' };
  }
  if (!hasServiceRoleKey()) return { email: null, handle: '' };
  const handle = clean.replace(/^@+/, '').toLowerCase();
  if (!handle) return { email: null, handle: '' };
  const res = await fetch(
    `${getSupabaseUrl()}/rest/v1/profiles?select=id,handle&handle=eq.${encodeURIComponent(handle)}&limit=1`,
    { headers: serviceHeaders(), signal: AbortSignal.timeout(FETCH_TIMEOUT_MS) },
  );
  if (!res.ok) return { email: null, handle };
  const rows = await res.json().catch(() => []);
  const row = Array.isArray(rows) ? rows[0] : null;
  if (!row?.id) return { email: null, handle };
  const authUser = await getAuthUserByIdAdmin(row.id);
  const email = authUser?.email ? String(authUser.email).trim().toLowerCase() : null;
  // Never try to send recovery emails to synthetic phone-only placeholder emails
  if (!email || email.endsWith('@phone.kruz.local') || email.endsWith('@kruz.invalid')) {
    return { email: null, handle: String(row.handle || handle) };
  }
  return { email, handle: String(row.handle || handle) };
}

export async function generateRecoveryLinkAdmin(email, redirectTo = 'https://app.kruzsocial.xyz?reset_password=1') {
  if (!hasServiceRoleKey()) {
    return { ok: false, status: 503, error: 'Service key unavailable.' };
  }
  const res = await fetch(`${getSupabaseUrl()}/auth/v1/admin/generate_link`, {
    method: 'POST',
    headers: serviceHeaders(),
    body: JSON.stringify({
      type: 'recovery',
      email: String(email || '').trim().toLowerCase(),
      options: { redirect_to: redirectTo },
    }),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      error: data.msg || data.error_description || data.message || data.error || 'Could not generate reset link.',
    };
  }
  const actionLink = data.action_link || data.properties?.action_link || null;
  return { ok: Boolean(actionLink), status: 200, actionLink, data };
}

export async function triggerSupabaseRecover(email, redirectTo = 'https://app.kruzsocial.xyz?reset_password=1') {
  const encodedRedirect = encodeURIComponent(redirectTo);
  const res = await fetch(`${getSupabaseUrl()}/auth/v1/recover?redirect_to=${encodedRedirect}`, {
    method: 'POST',
    headers: {
      apikey: getSupabaseAnonKey(),
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ email: String(email || '').trim().toLowerCase() }),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok) {
    return {
      ok: false,
      status: res.status,
      error: data.msg || data.error_description || data.message || data.error || 'Could not send reset email.',
    };
  }
  return { ok: true, status: 200 };
}

export async function uploadStorageObjectAdmin({ bucket = 'kruz-media', objectPath, buffer, contentType = 'image/jpeg' }) {
  if (!hasServiceRoleKey()) {
    return { ok: false, status: 503, error: 'Storage uploads require SUPABASE_SERVICE_ROLE_KEY on server.' };
  }
  const cleanPath = String(objectPath || '').replace(/^\/+/, '');
  if (!cleanPath || cleanPath.includes('..')) {
    return { ok: false, status: 400, error: 'Invalid storage path.' };
  }
  const encodedPath = cleanPath.split('/').map(encodeURIComponent).join('/');
  const res = await fetch(`${getSupabaseUrl()}/storage/v1/object/${encodeURIComponent(bucket)}/${encodedPath}`, {
    method: 'POST',
    headers: serviceHeaders({
      'Content-Type': contentType,
      'x-upsert': 'true',
    }),
    body: buffer,
    signal: AbortSignal.timeout(Math.max(FETCH_TIMEOUT_MS, 15_000)),
  });
  if (!res.ok) {
    const data = await res.json().catch(() => ({}));
    return {
      ok: false,
      status: res.status,
      error: data.message || data.error || `Upload failed (${res.status})`,
    };
  }
  const publicUrl = `${getSupabaseUrl()}/storage/v1/object/public/${encodeURIComponent(bucket)}/${encodedPath}`;
  return { ok: true, status: 200, path: cleanPath, publicUrl };
}

export async function createStorageSignedUrlAdmin({ bucket = 'kruz-resumes', objectPath, expiresIn = 300 }) {
  if (!hasServiceRoleKey()) {
    return { ok: false, status: 503, error: 'Signed downloads require SUPABASE_SERVICE_ROLE_KEY on server.' };
  }
  const cleanPath = String(objectPath || '').replace(/^\/+/, '');
  if (!cleanPath || cleanPath.includes('..')) {
    return { ok: false, status: 400, error: 'Invalid storage path.' };
  }
  const encodedPath = cleanPath.split('/').map(encodeURIComponent).join('/');
  const res = await fetch(`${getSupabaseUrl()}/storage/v1/object/sign/${encodeURIComponent(bucket)}/${encodedPath}`, {
    method: 'POST',
    headers: serviceHeaders(),
    body: JSON.stringify({ expiresIn: Math.min(3600, Math.max(60, Number(expiresIn) || 300)) }),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  const data = await res.json().catch(() => ({}));
  if (!res.ok || !data?.signedURL) {
    return { ok: false, status: res.status, error: data?.message || data?.error || 'Could not create download link.' };
  }
  const raw = String(data.signedURL);
  const signedUrl = raw.startsWith('http') ? raw : `${getSupabaseUrl()}/storage/v1${raw.startsWith('/') ? '' : '/'}${raw}`;
  return { ok: true, status: 200, signedUrl };
}

export async function deleteStorageObjectAdmin({ bucket = 'kruz-resumes', objectPath }) {
  if (!hasServiceRoleKey()) return { ok: false, status: 503 };
  const cleanPath = String(objectPath || '').replace(/^\/+/, '');
  if (!cleanPath || cleanPath.includes('..')) return { ok: false, status: 400 };
  const encodedPath = cleanPath.split('/').map(encodeURIComponent).join('/');
  const res = await fetch(`${getSupabaseUrl()}/storage/v1/object/${encodeURIComponent(bucket)}/${encodedPath}`, {
    method: 'DELETE',
    headers: serviceHeaders(),
    signal: AbortSignal.timeout(FETCH_TIMEOUT_MS),
  });
  return { ok: res.ok, status: res.status };
}
