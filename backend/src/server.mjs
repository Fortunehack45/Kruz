import http from 'node:http';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import zlib from 'node:zlib';
import { sendPasswordResetEmail } from './mailer.mjs';
import { attachRtcSignaling, getIceServers } from './rtcSignaling.mjs';
import {
  computeAffinityV16,
  getEngineVersion,
  initWasmEngine,
  isWasmLoaded,
  quoteBundle,
  rankForYou,
  rankReels,
  rankSquads,
  rankStories,
} from './wasmEngine.mjs';
import {
  callSupabaseRpc,
  callSupabaseRpcService,
  callSupabaseRpcWithToken,
  createAuthUserAdmin,
  fetchCommunityForOg,
  fetchGroupForOg,
  fetchPostForOg,
  fetchProfileForOg,
  fetchServiceTable,
  fetchSupabaseTable,
  findProfileEmailByIdentifierAdmin,
  generateRecoveryLinkAdmin,
  getAuthUserByIdAdmin,
  hasServiceRoleKey,
  hashPhoneE164,
  isSupabaseConfigured,
  isUuid,
  normalizePhoneE164,
  phoneSyntheticEmail,
  refreshAccessToken,
  resolveKruzPass,
  signInWithPassword,
  signUpWithPassword,
  triggerSupabaseRecover,
  updateProfile,
  createStorageSignedUrlAdmin,
  deleteStorageObjectAdmin,
  uploadStorageObjectAdmin,
  upsertProfile,
  verifyBearerUser,
} from './supabaseClient.mjs';
import {
  MAX_DEPOSIT_KOBO,
  MAX_TIP_KOBO,
  MIN_DEPOSIT_KOBO,
  MIN_TIP_KOBO,
  calcWithdrawalFeesKobo,
  chargeBankTransfer,
  chargeUssd,
  createDedicatedVirtualAccount,
  createOrUpdateCustomer,
  createTransferRecipient,
  getPaystackPublicKey,
  initializeTransaction,
  initiateTransfer,
  isPaystackConfigured,
  listNigerianBanks,
  resolveBankAccount,
  resolvePlanAmountKobo,
  verifyPaystackSignature,
  verifyTransaction,
} from './paystack.mjs';
import {
  fetchWithSafeRedirects,
  renderCommunityOgPng,
  renderDefaultOgPng,
  renderGroupOgPng,
  renderPostOgPng,
  renderProfileOgPng,
  shutdownOgWorkers,
} from './ogRenderer.mjs';
import { drainPushOutboxNow, getPushHealth, sendDmTypingPush, sendTestPushForUser, startExpiredStoriesCleanupWorker, startPushOutboxWorker } from './fcmPush.mjs';
import { startSchedulerWorker } from './schedulerWorker.mjs';
import { detectNotableHandle } from './notabilityDetector.mjs';
import { validateKruzHandle } from './handleValidator.mjs';
import { GIF_CATEGORIES, searchCuratedGifs } from './gifCatalog.mjs';

const gifSearchCache = new Map();
const GIF_CACHE_TTL_MS = 5 * 60 * 1000;
const GIF_CAT_CACHE_TTL_MS = 6 * 60 * 60 * 1000;
const GIF_TAG_CACHE_TTL_MS = 10 * 60 * 1000;
let giphyCategoriesCache = { ts: 0, categories: null };

function mapGiphyObject(it, fallbackTitle, cleanCat) {
  const imgs = it?.images || {};
  const orig = imgs.downsized_medium || imgs.fixed_width || imgs.original || imgs.downsized;
  const prev = imgs.fixed_width_small || imgs.fixed_width || imgs.fixed_height_small || imgs.downsized_small || orig;
  const url = orig?.url || prev?.url || '';
  if (!url) return null;
  return {
    id: String(it.id || url),
    title: String(it.title || fallbackTitle || 'GIF').trim() || 'GIF',
    url,
    previewUrl: prev?.url || url,
    width: Number(orig?.width || prev?.width || 480),
    height: Number(orig?.height || prev?.height || 270),
    category: cleanCat || 'trending',
    provider: 'giphy',
    variationCount: Number(it.variation_count || 0),
    tags: [],
  };
}

async function fetchGiphyCategories() {
  const giphyKey = String(process.env.GIPHY_API_KEY || '').trim();
  if (!giphyKey) return { ok: true, provider: 'kruz', needsGiphyKey: true, categories: GIF_CATEGORIES };
  if (giphyCategoriesCache.categories && Date.now() - giphyCategoriesCache.ts < GIF_CAT_CACHE_TTL_MS) {
    return { ok: true, provider: 'giphy', categories: giphyCategoriesCache.categories };
  }
  try {
    const r = await fetch(
      `https://api.giphy.com/v1/gifs/categories?api_key=${encodeURIComponent(giphyKey)}`,
      { signal: AbortSignal.timeout(5500) },
    );
    if (r.ok) {
      const json = await r.json();
      const rows = Array.isArray(json?.data) ? json.data : [];
      const seen = new Set(['trending', 'campus']);
      const list = [
        { id: 'trending', label: 'Trending' },
        { id: 'campus', label: 'Campus' },
      ];
      for (const row of rows) {
        const name = String(row?.name || '').trim();
        const encoded = String(row?.name_encoded || name).trim().toLowerCase();
        if (!name || !encoded || seen.has(encoded)) continue;
        seen.add(encoded);
        list.push({ id: encoded, label: name });
      }
      if (list.length > 2) {
        giphyCategoriesCache = { ts: Date.now(), categories: list };
        return { ok: true, provider: 'giphy', categories: list };
      }
    }
  } catch {}
  return { ok: true, provider: 'kruz', needsGiphyKey: false, categories: GIF_CATEGORIES };
}

async function fetchGiphyAutocomplete(q = '') {
  const cleanQ = String(q || '').trim();
  if (!cleanQ) return { ok: true, provider: 'kruz', terms: [] };
  const cacheKey = `ac:${cleanQ.toLowerCase()}`;
  const cached = gifSearchCache.get(cacheKey);
  if (cached && Date.now() - cached.ts < GIF_TAG_CACHE_TTL_MS) return cached.payload;

  const giphyKey = String(process.env.GIPHY_API_KEY || '').trim();
  if (giphyKey) {
    try {
      const r = await fetch(
        `https://api.giphy.com/v1/gifs/search/tags?api_key=${encodeURIComponent(giphyKey)}&q=${encodeURIComponent(cleanQ)}&limit=8`,
        { signal: AbortSignal.timeout(4500) },
      );
      if (r.ok) {
        const json = await r.json();
        const terms = (Array.isArray(json?.data) ? json.data : [])
          .map((t) => String(t?.name || '').trim())
          .filter(Boolean)
          .slice(0, 8);
        const payload = { ok: true, provider: 'giphy', terms };
        gifSearchCache.set(cacheKey, { ts: Date.now(), payload });
        return payload;
      }
    } catch {}
  }

  const lower = cleanQ.toLowerCase();
  const seen = new Set();
  const terms = [];
  for (const cat of GIF_CATEGORIES) {
    if (cat.id !== 'trending' && cat.label.toLowerCase().includes(lower) && !seen.has(cat.label.toLowerCase())) {
      seen.add(cat.label.toLowerCase());
      terms.push(cat.label.toLowerCase());
    }
  }
  const curated = searchCuratedGifs(cleanQ, '', 20);
  for (const g of curated) {
    for (const tag of g.tags || []) {
      const tl = String(tag).toLowerCase();
      if (tl.includes(lower) && !seen.has(tl)) {
        seen.add(tl);
        terms.push(tl);
        if (terms.length >= 8) break;
      }
    }
    if (terms.length >= 8) break;
  }
  const payload = { ok: true, provider: 'kruz', terms: terms.slice(0, 8) };
  gifSearchCache.set(cacheKey, { ts: Date.now(), payload });
  return payload;
}

async function fetchLiveGifs({ mode, q = '', category = '', limit = 24, pos = '' }) {
  const safeLim = Math.min(48, Math.max(1, Number(limit) || 24));
  const cleanQ = String(q || '').trim();
  const cleanCat = String(category || '').trim().toLowerCase();
  const cacheKey = `${mode}:${cleanQ.toLowerCase()}:${cleanCat}:${safeLim}:${pos}`;
  const cached = gifSearchCache.get(cacheKey);
  if (cached && Date.now() - cached.ts < GIF_CACHE_TTL_MS) return cached.payload;

  const giphyKey = String(process.env.GIPHY_API_KEY || '').trim();
  const klipyKey = String(process.env.KLIPY_API_KEY || '').trim();

  // Primary engine: GIPHY (GIFs, Stickers, & Official Animated Emoji /v2/emoji)
  if (giphyKey) {
    try {
      const offset = Math.max(0, parseInt(pos, 10) || 0);
      const queryTerm = cleanQ || (cleanCat && cleanCat !== 'trending' && cleanCat !== 'all' ? cleanCat : '');
      let endpoint;
      if (mode === 'emoji') {
        endpoint = cleanQ
          ? `https://api.giphy.com/v1/stickers/search?api_key=${encodeURIComponent(giphyKey)}&q=${encodeURIComponent(cleanQ)}&limit=${safeLim}&offset=${offset}&rating=pg-13&bundle=messaging_non_clips`
          : `https://api.giphy.com/v2/emoji?api_key=${encodeURIComponent(giphyKey)}&limit=${safeLim}&offset=${offset}`;
      } else if (mode === 'search' || queryTerm) {
        endpoint = `https://api.giphy.com/v1/gifs/search?api_key=${encodeURIComponent(giphyKey)}&q=${encodeURIComponent(queryTerm || 'reaction')}&limit=${safeLim}&offset=${offset}&rating=pg-13&bundle=messaging_non_clips`;
      } else {
        endpoint = `https://api.giphy.com/v1/gifs/trending?api_key=${encodeURIComponent(giphyKey)}&limit=${safeLim}&offset=${offset}&rating=pg-13&bundle=messaging_non_clips`;
      }
      const r = await fetch(endpoint, { signal: AbortSignal.timeout(5500) });
      if (r.ok) {
        const json = await r.json();
        const rows = Array.isArray(json?.data) ? json.data : [];
        const items = rows.map((it) => mapGiphyObject(it, cleanQ || (mode === 'emoji' ? 'Emoji' : 'GIF'), cleanCat || 'trending')).filter(Boolean);
        const totalCount = Number(json?.pagination?.total_count || items.length);
        const nextOff = offset + items.length;
        const payload = {
          ok: true,
          provider: 'giphy',
          items,
          nextPos: items.length > 0 && nextOff < Math.min(totalCount, 4999) ? String(nextOff) : '',
          totalCount,
        };
        gifSearchCache.set(cacheKey, { ts: Date.now(), payload });
        return payload;
      }
    } catch {}
  }

  // Secondary engine: Klipy (if configured)
  if (klipyKey && mode !== 'emoji') {
    try {
      const page = Math.max(1, parseInt(pos, 10) || 1);
      const queryTerm = cleanQ || (cleanCat && cleanCat !== 'trending' && cleanCat !== 'all' ? cleanCat : '');
      const endpoint = mode === 'search' || queryTerm
        ? `https://api.klipy.com/api/v1/${encodeURIComponent(klipyKey)}/gifs/search?q=${encodeURIComponent(queryTerm || 'reaction')}&page=${page}&per_page=${safeLim}`
        : `https://api.klipy.com/api/v1/${encodeURIComponent(klipyKey)}/gifs/trending?page=${page}&per_page=${safeLim}`;
      const r = await fetch(endpoint, { signal: AbortSignal.timeout(5500) });
      if (r.ok) {
        const json = await r.json();
        const rows = json?.data?.data || json?.data || [];
        const items = Array.isArray(rows) ? rows.map((it) => {
          const gifObj = it?.file?.hd?.gif || it?.file?.md?.gif || it?.file?.sm?.gif || it?.file?.gif || null;
          const prevObj = it?.file?.sm?.gif || it?.file?.xs?.gif || gifObj;
          const url = gifObj?.url || it?.url || '';
          if (!url) return null;
          return {
            id: String(it.id || it.slug || url),
            title: String(it.title || cleanQ || 'GIF'),
            url,
            previewUrl: prevObj?.url || url,
            width: Number(gifObj?.width || 480),
            height: Number(gifObj?.height || 270),
            category: cleanCat || 'trending',
            provider: 'klipy',
            tags: Array.isArray(it.tags) ? it.tags.map(String) : [],
          };
        }).filter(Boolean) : [];
        if (items.length > 0) {
          const payload = { ok: true, provider: 'klipy', items, nextPos: json?.data?.has_next ? String(page + 1) : '', totalCount: items.length };
          gifSearchCache.set(cacheKey, { ts: Date.now(), payload });
          return payload;
        }
      }
    } catch {}
  }

  const curated = searchCuratedGifs(cleanQ, mode === 'emoji' ? 'reactions' : (cleanCat || (mode === 'trending' ? 'trending' : '')), safeLim);
  const payload = {
    ok: true,
    provider: 'kruz',
    needsGiphyKey: !giphyKey,
    items: curated,
    nextPos: '',
    totalCount: curated.length,
  };
  gifSearchCache.set(cacheKey, { ts: Date.now(), payload });
  return payload;
}

async function checkHandleWithDynamicNotability(rawHandle, emailParam = null, phoneParam = null) {
  const localCheck = validateKruzHandle(rawHandle);
  if (!localCheck.valid) {
    return {
      ok: true,
      status: 200,
      data: {
        handle: localCheck.handle,
        valid: false,
        available: false,
        reason: 'invalid',
        error_code: localCheck.code,
        reserved_for_you: false,
        override_allowed: false,
        cached_notability_clear: true,
        message: localCheck.error,
      },
    };
  }
  const email = emailParam ? String(emailParam).trim().toLowerCase() : null;
  const phone = phoneParam ? String(phoneParam).trim() : null;
  const rpc = await callSupabaseRpc('check_handle_availability', {
    p_handle: localCheck.handle,
    p_email: email || null,
    p_phone_e164: phone || null,
  });
  if (!rpc.ok || !rpc.data) return rpc;

  const data = rpc.data;
  if (data.available && !data.override_allowed && !data.cached_notability_clear) {
    const det = await detectNotableHandle(data.handle || rawHandle);
    if (!det.uncertain && !det.skipped) {
      void callSupabaseRpcService('service_upsert_notability_result', {
        p_handle: det.handle,
        p_is_notable: Boolean(det.reserved),
        p_category: det.category || 'public_figure',
        p_entity_name: det.entity_name || '',
        p_entity_id: det.entity_id || null,
        p_confidence: det.confidence ?? 0,
        p_sitelinks_count: det.sitelinks_count ?? 0,
        p_match_reason: det.match_reason || '',
        p_metadata: det.reserved ? { detected_via: 'backend_live' } : {},
      }).catch(() => {});
    }
    if (det.reserved) {
      return {
        ok: true,
        status: 200,
        data: {
          ...data,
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

const DEV_ERROR_RE = /(rpc\s+\w+|pgrst|postgrest|supabase|paystack|railway|sqlstate|row[- ]level security|\brls\b|postgres|syntax error|invalid input syntax|\buuid\b|null value in column|violates\s+\w+|relation\s+"|function\s+public\.|stack\s*trace|env(?:ironment)?\s+var|service_role|monetization_config|http\s*[45]\d\d|econnrefused|enotfound|etimedout|fetch failed|socket hang up)/i;
function sanitizeUserError(raw, fallback = 'Something went wrong. Please try again.') {
  const msg = String(raw || '').trim();
  if (!msg) return fallback;
  const lower = msg.toLowerCase();
  if (lower.includes('invalid login credentials') || lower.includes('invalid_grant')) return 'Incorrect email or password.';
  if (lower.includes('email not confirmed')) return 'Unable to sign in right now. Please try again or reset your password.';
  if (lower.includes('already registered') || lower.includes('duplicate key')) return 'That account or username is already taken.';
  if (lower.includes('rate limit') || lower.includes('too many requests')) return 'Too many attempts. Please wait a moment and try again.';
  if (msg.length > 160 || DEV_ERROR_RE.test(msg)) return fallback;
  return msg;
}

function sendRpcResult(req, res, rpc, fallback = 'Something went wrong. Please try again.') {
  if (rpc?.ok) {
    return sendJson(req, res, 200, rpc);
  }
  const rawErr =
    rpc?.error ||
    (rpc?.data && typeof rpc.data === 'object' ? (rpc.data.message || rpc.data.error || '') : (typeof rpc?.data === 'string' ? rpc.data : ''));
  return sendJson(req, res, rpc?.status || 400, {
    ok: false,
    error: sanitizeUserError(rawErr, fallback),
  });
}

const PORT = Number(process.env.PORT || 8080);
const CORS_ORIGIN = process.env.CORS_ORIGIN || '*';
const PUBLIC_APP_URL = (process.env.PUBLIC_APP_URL || 'https://app.kruzsocial.xyz').replace(/\/+$/, '');
const PUBLIC_API_URL = (process.env.PUBLIC_API_URL || 'https://kruz-production.up.railway.app').replace(/\/+$/, '');
const MAX_BODY_BYTES = 1024 * 1024;

function resolveCorsHeaders(req) {
  if (CORS_ORIGIN.trim() === '*') {
    return {
      'Access-Control-Allow-Origin': '*',
      'Access-Control-Allow-Methods': 'GET, POST, PATCH, DELETE, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    };
  }
  const allowed = CORS_ORIGIN.split(',').map((s) => s.trim().replace(/\/+$/, '')).filter(Boolean);
  if (!allowed.includes(PUBLIC_APP_URL)) allowed.push(PUBLIC_APP_URL);
  const reqOrigin = String(req.headers.origin || '').trim().replace(/\/+$/, '');
  const match = reqOrigin && allowed.includes(reqOrigin) ? reqOrigin : allowed[0] || PUBLIC_APP_URL;
  return {
    'Access-Control-Allow-Origin': match,
    'Vary': 'Origin',
    'Access-Control-Allow-Methods': 'GET, POST, PATCH, DELETE, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
  };
}

function sendJson(req, res, status, payload, extraHeaders = {}) {
  if (res.headersSent || res.writableEnded) return;
  const raw = Buffer.from(JSON.stringify(payload), 'utf8');
  const cors = resolveCorsHeaders(req);
  const varyParts = new Set(
    String(cors.Vary || '')
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean),
  );
  const headers = {
    'Content-Type': 'application/json; charset=utf-8',
    ...cors,
    ...extraHeaders,
  };
  const acceptEnc = String(req.headers['accept-encoding'] || '').toLowerCase();
  let body = raw;
  if (raw.length >= 1024) {
    varyParts.add('Accept-Encoding');
    if (acceptEnc.includes('br')) {
      body = zlib.brotliCompressSync(raw, {
        params: { [zlib.constants.BROTLI_PARAM_QUALITY]: 4 },
      });
      headers['Content-Encoding'] = 'br';
    } else if (acceptEnc.includes('gzip')) {
      body = zlib.gzipSync(raw, { level: 5 });
      headers['Content-Encoding'] = 'gzip';
    }
  }
  if (varyParts.size > 0) {
    headers.Vary = Array.from(varyParts).join(', ');
  }
  headers['Content-Length'] = body.length;
  res.writeHead(status, headers);
  res.end(body);
}

function parseUserAgentSummary(uaRaw) {
  const ua = String(uaRaw || '');
  let osName = '';
  let osVersion = '';
  let browser = '';
  let platform = 'web';

  if (/android/i.test(ua)) {
    platform = 'android';
    osName = 'Android';
    const m = ua.match(/Android\s+([\d.]+)/i);
    if (m) osVersion = m[1];
  } else if (/iPhone|iPad|iPod/i.test(ua)) {
    platform = 'ios';
    osName = /iPad/i.test(ua) ? 'iPadOS' : 'iOS';
    const m = ua.match(/OS\s+([\d_]+)/i);
    if (m) osVersion = m[1].replace(/_/g, '.');
  } else if (/Windows NT/i.test(ua)) {
    osName = 'Windows';
    const m = ua.match(/Windows NT\s+([\d.]+)/i);
    if (m) osVersion = m[1] === '10.0' ? '10/11' : m[1];
  } else if (/Mac OS X/i.test(ua)) {
    osName = 'macOS';
    const m = ua.match(/Mac OS X\s+([\d_]+)/i);
    if (m) osVersion = m[1].replace(/_/g, '.');
  } else if (/Linux/i.test(ua)) {
    osName = 'Linux';
  }

  if (/Edg\//i.test(ua)) {
    const m = ua.match(/Edg\/(\d+)/i);
    browser = m ? `Edge ${m[1]}` : 'Edge';
  } else if (/OPR\/|Opera/i.test(ua)) {
    const m = ua.match(/(?:OPR|Opera)\/(\d+)/i);
    browser = m ? `Opera ${m[1]}` : 'Opera';
  } else if (/Chrome\//i.test(ua) && !/Chromium/i.test(ua)) {
    const m = ua.match(/Chrome\/(\d+)/i);
    browser = m ? `Chrome ${m[1]}` : 'Chrome';
  } else if (/Firefox\//i.test(ua)) {
    const m = ua.match(/Firefox\/(\d+)/i);
    browser = m ? `Firefox ${m[1]}` : 'Firefox';
  } else if (/Safari\//i.test(ua) && !/Chrome/i.test(ua)) {
    const m = ua.match(/Version\/([\d.]+)/i);
    browser = m ? `Safari ${m[1]}` : 'Safari';
  }

  return { osName, osVersion, browser, platform };
}

function resolveApproxLocationFromHeaders(req) {
  const city = String(
    req.headers['cf-ipcity'] ||
      req.headers['x-vercel-ip-city'] ||
      req.headers['x-city'] ||
      '',
  ).trim();
  const region = String(
    req.headers['x-vercel-ip-country-region'] ||
      req.headers['cf-region'] ||
      '',
  ).trim();
  const country = String(
    req.headers['cf-ipcountry'] ||
      req.headers['x-vercel-ip-country'] ||
      req.headers['x-country'] ||
      '',
  ).trim();
  const cleanCountry = country && country.toUpperCase() !== 'XX' ? country : '';
  const safeCity = city ? decodeURIComponent(city) : '';
  const parts = [safeCity, region && region !== safeCity ? region : '', cleanCountry].filter(Boolean);
  return parts.join(', ') || null;
}

function sendPng(reqOrRes, resOrBuf, maybeBuf) {
  const hasReq = Boolean(maybeBuf);
  const req = hasReq ? reqOrRes : null;
  const res = hasReq ? resOrBuf : reqOrRes;
  const buf = hasReq ? maybeBuf : resOrBuf;
  if (res.headersSent || res.writableEnded) return;
  res.writeHead(200, {
    'Content-Type': 'image/png',
    'Content-Length': buf.length,
    'Cache-Control': 'public, max-age=300, s-maxage=900',
  });
  res.end(req?.method === 'HEAD' ? undefined : buf);
}

// ─── Sliding-Window Rate Limiter ──────────────────────────────────────────────
const rateBuckets = new Map();
const MAX_RATE_BUCKETS = 20_000;
const RATE_WINDOW_MS = 60_000;

const ratePruneTimer = setInterval(() => {
  const cutoff = Date.now() - RATE_WINDOW_MS;
  for (const [k, timestamps] of rateBuckets.entries()) {
    while (timestamps.length > 0 && timestamps[0] <= cutoff) {
      timestamps.shift();
    }
    if (timestamps.length === 0) rateBuckets.delete(k);
  }
}, 60_000);
if (typeof ratePruneTimer.unref === 'function') ratePruneTimer.unref();

function getClientIp(req) {
  const xff = String(req.headers['x-forwarded-for'] || '').split(',')[0].trim();
  return xff || req.socket?.remoteAddress || 'unknown';
}

function resolveRateRule(pathname) {
  if (pathname.startsWith('/v1/auth/')) return { group: 'auth', limit: Number(process.env.KRUZ_RL_AUTH || 60) };
  if (pathname.startsWith('/v1/payments/')) return { group: 'pay', limit: Number(process.env.KRUZ_RL_PAYMENTS || 90) };
  if (pathname === '/v1/link-preview') return { group: 'lp', limit: Number(process.env.KRUZ_RL_LINK_PREVIEW || 600) };
  if (pathname.startsWith('/og/')) return { group: 'og', limit: Number(process.env.KRUZ_RL_OG || 1200) };
  if (pathname.startsWith('/v1/feed/')) return { group: 'feed', limit: Number(process.env.KRUZ_RL_FEED || 1500) };
  return null;
}

function checkRateLimit(req, pathname) {
  if (process.env.KRUZ_DISABLE_RATE_LIMIT === '1') return { allowed: true };
  const rule = resolveRateRule(pathname);
  if (!rule || rule.limit <= 0) return { allowed: true };
  const now = Date.now();
  const cutoff = now - RATE_WINDOW_MS;
  const key = `${rule.group}:${getClientIp(req)}`;
  let timestamps = rateBuckets.get(key);
  if (!timestamps) {
    if (rateBuckets.size >= MAX_RATE_BUCKETS) {
      const oldestKey = rateBuckets.keys().next().value;
      if (oldestKey !== undefined) rateBuckets.delete(oldestKey);
    }
    timestamps = [];
    rateBuckets.set(key, timestamps);
  }
  while (timestamps.length > 0 && timestamps[0] <= cutoff) {
    timestamps.shift();
  }
  if (timestamps.length >= rule.limit) {
    const retryAfterSec = Math.max(1, Math.ceil((timestamps[0] + RATE_WINDOW_MS - now) / 1000));
    return { allowed: false, retryAfterSec };
  }
  timestamps.push(now);
  return { allowed: true };
}

function timingSafeEqualStr(a, b) {
  const bufA = Buffer.from(String(a || ''), 'utf8');
  const bufB = Buffer.from(String(b || ''), 'utf8');
  if (bufA.length !== bufB.length) return false;
  return crypto.timingSafeEqual(bufA, bufB);
}

function escHtml(raw) {
  return String(raw || '')
    .replace(/\u2014/g, '-')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

const CRAWLER_UA_RE = /(bot|crawl|spider|facebookexternalhit|Facebot|Twitterbot|WhatsApp|TelegramBot|Slackbot|Discordbot|LinkedInBot|Applebot|iMessage|Pinterest|Bluesky|redditbot|Embedly|Quora|vkShare|SkypeUriPreview|Googlebot|bingbot|MetaInspector|curl)/i;

const TRACKING_QUERY_PARAMS = new Set([
  'fbclid', 'gclid', 'gclsrc', 'dclid', 'msclkid', 'twclid', 'yclid', 'igshid',
  'mc_cid', 'mc_eid', '_hsenc', '_hsmi', 'mkt_tok', 'oly_anon_id', 'oly_enc_id',
  'vero_id', 'vero_conv', 'wickedid', 'spm', 'si', 'feature',
]);

export function stripTrackingParams(rawUrl) {
  try {
    const parsed = new URL(String(rawUrl || '').trim());
    if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return String(rawUrl || '').trim();
    const toDelete = [];
    for (const key of parsed.searchParams.keys()) {
      const k = key.toLowerCase();
      if (k.startsWith('utm_') || k.startsWith('ref_') || TRACKING_QUERY_PARAMS.has(k)) {
        toDelete.push(key);
      }
    }
    for (const key of toDelete) parsed.searchParams.delete(key);
    return parsed.toString();
  } catch {
    return String(rawUrl || '').trim();
  }
}

export function buildAppDeepLinkPath(canonicalUrl) {
  try {
    const u = new URL(canonicalUrl);
    return `${u.pathname}${u.search}${u.hash}`.replace(/^\/+/, '');
  } catch {
    return '';
  }
}

export function buildShareHtml({ title, description, canonicalUrl, imageUrl, ogType = 'website', cardType = 'summary_large_image', userAgent = '' }) {
  const t = escHtml(title);
  const d = escHtml(description);
  const u = escHtml(canonicalUrl);
  const img = escHtml(imageUrl);
  const deepPath = buildAppDeepLinkPath(canonicalUrl);
  const appSchemeUrl = deepPath ? `kruz://${deepPath}` : 'kruz://home';
  const appSchemeEsc = escHtml(appSchemeUrl);
  const parsedCanon = (() => { try { return new URL(canonicalUrl); } catch { return null; } })();
  const androidIntentUrl = parsedCanon
    ? `intent://${parsedCanon.host}${parsedCanon.pathname}${parsedCanon.search}#Intent;scheme=https;package=xyz.kruzsocial.app;S.browser_fallback_url=${encodeURIComponent(canonicalUrl)};end`
    : canonicalUrl;
  const isCrawler = CRAWLER_UA_RE.test(String(userAgent || ''));
  const isAndroid = /android/i.test(String(userAgent || ''));
  const isIos = /iPhone|iPad|iPod/i.test(String(userAgent || ''));
  const redirectScript = isCrawler ? '' : `<script>
    (function () {
      var fallback = ${JSON.stringify(canonicalUrl)};
      var scheme = ${JSON.stringify(appSchemeUrl)};
      var isAndroid = ${isAndroid ? 'true' : 'false'};
      var isIos = ${isIos ? 'true' : 'false'};
      if (isAndroid) {
        window.location.replace(${JSON.stringify(androidIntentUrl)});
        setTimeout(function () {
          if (!document.hidden) window.location.replace(fallback);
        }, 1200);
      } else if (isIos) {
        var timer = setTimeout(function () {
          if (!document.hidden) window.location.replace(fallback);
        }, 900);
        window.addEventListener('pagehide', function () { clearTimeout(timer); }, { once: true });
        window.location.href = scheme;
      } else {
        window.location.replace(fallback);
      }
    })();
  </script>`;
  const metaRefresh = isCrawler ? '' : `<meta http-equiv="refresh" content="2;url=${u}" />`;
  return `<!doctype html>
<html lang="en">
  <head>
    <meta charset="UTF-8" />
    <meta name="viewport" content="width=device-width, initial-scale=1.0" />
    <title>${t}</title>
    <meta name="description" content="${d}" />
    <meta property="og:type" content="${escHtml(ogType)}" />
    <meta property="og:site_name" content="Kruz" />
    <meta property="og:url" content="${u}" />
    <meta property="og:title" content="${t}" />
    <meta property="og:description" content="${d}" />
    <meta property="og:image" content="${img}" />
    <meta property="og:image:secure_url" content="${img}" />
    <meta property="og:image:alt" content="${t}" />
    <meta name="twitter:card" content="${escHtml(cardType)}" />
    <meta name="twitter:title" content="${t}" />
    <meta name="twitter:description" content="${d}" />
    <meta name="twitter:image" content="${img}" />
    <link rel="canonical" href="${u}" />
    ${metaRefresh}
    ${redirectScript}
  </head>
  <body style="background:#0c0c0e;color:#f4f4f6;font-family:Inter,system-ui,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px;text-align:center;">
    <div style="max-width:360px;">
      <p style="font-size:18px;font-weight:700;margin:0 0 8px;">${t}</p>
      <p style="font-size:14px;color:#9b9ba8;margin:0 0 20px;">Opening in Kruz...</p>
      <div style="display:flex;flex-direction:column;gap:10px;align-items:center;">
        <a href="${isAndroid ? escHtml(androidIntentUrl) : appSchemeEsc}" style="display:inline-block;padding:11px 22px;border-radius:999px;background:#ff4f04;color:#ffffff;text-decoration:none;font-weight:700;font-size:14px;">Open in Kruz App</a>
        <a href="${u}" style="display:inline-block;padding:8px 18px;border-radius:999px;border:1px solid #2b2b34;color:#d4d4dc;text-decoration:none;font-weight:600;font-size:13px;">Continue on Web</a>
      </div>
    </div>
  </body>
</html>`;
}

function sendShareHtml(req, res, opts) {
  if (res.headersSent || res.writableEnded) return;
  const html = buildShareHtml({ ...opts, userAgent: String(req?.headers?.['user-agent'] || '') });
  const buf = Buffer.from(html, 'utf8');
  res.writeHead(200, {
    'Content-Type': 'text/html; charset=utf-8',
    'Content-Length': buf.length,
    'Cache-Control': 'public, max-age=120, s-maxage=300',
    'Vary': 'User-Agent',
  });
  res.end(req?.method === 'HEAD' ? undefined : buf);
}

export function resolvePostShareImage(post, publicApiUrl = PUBLIC_API_URL) {
  const previewMedia = resolvePostPreviewMediaUrl(post);
  if (previewMedia) {
    return { imageUrl: previewMedia, cardType: 'summary_large_image' };
  }
  const authorAvatar = String(post?.author?.avatar_url || '').trim();
  if (/^https?:\/\//i.test(authorAvatar)) {
    return { imageUrl: authorAvatar, cardType: 'summary' };
  }
  const ver = encodeURIComponent(String(post?.edited_at || post?.created_at || '1'));
  return {
    imageUrl: `${publicApiUrl}/og/post/${encodeURIComponent(String(post?.id || ''))}.png?v=${ver}`,
    cardType: 'summary_large_image',
  };
}

export function resolvePostPreviewMediaUrl(post) {
  const arr = Array.isArray(post?.media_json) ? post.media_json : [];
  const pick = (m) => {
    if (!m || typeof m !== 'object') return null;
    const url = String(m.url || '').trim();
    const isVid = String(m.type || '').toLowerCase() === 'video' || /\.(mp4|mov|webm|m4v)(\?|#|$)/i.test(url);
    const cover = String(m.thumbnail_url || m.poster_url || m.cover_url || '').trim();
    if (isVid) return /^https?:\/\//i.test(cover) ? cover : null;
    if (/^https?:\/\//i.test(url)) return url;
    return /^https?:\/\//i.test(cover) ? cover : null;
  };
  if (arr.length > 0) {
    const first = pick(arr[0]);
    if (first) return first;
    for (let i = 1; i < arr.length; i += 1) {
      const candidate = pick(arr[i]);
      if (candidate) return candidate;
    }
  }
  const lpImg = String(post?.link_preview_json?.image || '').trim();
  if (/^https?:\/\//i.test(lpImg)) return lpImg;
  return null;
}

function readRawBody(req, maxBytes = MAX_BODY_BYTES) {
  return new Promise((resolve, reject) => {
    let total = 0;
    const chunks = [];
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > maxBytes) {
        reject(new Error('Body too large'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => resolve(Buffer.concat(chunks)));
    req.on('error', reject);
  });
}

function readJsonBody(req, maxBytes = MAX_BODY_BYTES) {
  return readRawBody(req, maxBytes).then((buf) => {
    try {
      const raw = buf.toString('utf8');
      return raw ? JSON.parse(raw) : {};
    } catch {
      throw new Error('Invalid JSON');
    }
  });
}

function decodeHtml(s) {
  return String(s || '')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .trim();
}

function extractMeta(html, pattern) {
  const m = html.match(pattern);
  return m ? decodeHtml(m[1]) : '';
}

function extractMetaTag(html, attrName, attrValue) {
  const esc = attrValue.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  const forward = new RegExp(`<meta[^>]+${attrName}=["']${esc}["'][^>]+content=["']([^"']+)["']`, 'i');
  const reverse = new RegExp(`<meta[^>]+content=["']([^"']+)["'][^>]+${attrName}=["']${esc}["']`, 'i');
  const m = html.match(forward) || html.match(reverse);
  return m ? decodeHtml(m[1]) : '';
}

const LINK_PREVIEW_CACHE_MAX = 500;
const LINK_PREVIEW_TTL_MS = 2 * 60 * 60_000;
const linkPreviewCache = new Map();

function getCachedLinkPreview(key) {
  const entry = linkPreviewCache.get(key);
  if (!entry) return null;
  if (Date.now() > entry.exp) {
    linkPreviewCache.delete(key);
    return null;
  }
  linkPreviewCache.delete(key);
  linkPreviewCache.set(key, entry);
  return entry.data;
}

function setCachedLinkPreview(key, data) {
  if (linkPreviewCache.size >= LINK_PREVIEW_CACHE_MAX) {
    const oldest = linkPreviewCache.keys().next().value;
    if (oldest !== undefined) linkPreviewCache.delete(oldest);
  }
  linkPreviewCache.set(key, { data, exp: Date.now() + LINK_PREVIEW_TTL_MS });
  return data;
}

function resolvePreviewImageUrl(rawImg, baseUrl) {
  const trimmed = String(rawImg || '').trim();
  if (!trimmed) return '';
  try {
    const resolved = new URL(trimmed, baseUrl);
    if (resolved.protocol === 'http:' || resolved.protocol === 'https:') {
      return resolved.toString().slice(0, 1024);
    }
  } catch {}
  return '';
}

function parseInternalKruzShareTarget(rawUrl) {
  let u;
  try { u = new URL(String(rawUrl || '').trim()); } catch { return null; }
  const host = u.hostname.toLowerCase();
  if (host !== 'app.kruzsocial.xyz' && host !== 'kruzsocial.xyz' && host !== 'www.kruzsocial.xyz') return null;
  const m = u.pathname.match(/^\/(post|p|u|k|g)\/([^/]+)\/?$/i);
  if (!m) return null;
  return {
    type: m[1].toLowerCase(),
    id: decodeURIComponent(m[2]),
    canonicalUrl: `${PUBLIC_APP_URL}/${m[1].toLowerCase() === 'p' ? 'post' : m[1].toLowerCase()}/${encodeURIComponent(decodeURIComponent(m[2]))}`,
  };
}

async function resolveInternalKruzLinkPreview(rawUrl) {
  const target = parseInternalKruzShareTarget(rawUrl);
  if (!target) return null;
  if (target.type === 'post' || target.type === 'p') {
    const post = await fetchPostForOg(target.id);
    if (!post) return null;
    const author = post.author || {};
    const aName = author.display_name || author.handle || 'Kruz User';
    const aHandle = author.handle || 'kruz_user';
    const desc = String(post.title ? `${post.title}: ${post.body || ''}` : post.body || 'Shared on Kruz').slice(0, 260);
    const { imageUrl } = resolvePostShareImage(post, PUBLIC_API_URL);
    return {
      ok: true,
      url: `${PUBLIC_APP_URL}/post/${encodeURIComponent(post.id)}`,
      siteName: 'Kruz',
      title: `${aName} (@${aHandle}) on Kruz`,
      description: desc,
      image: imageUrl,
    };
  }
  if (target.type === 'u') {
    const cleanHandle = target.id.replace(/^@+/, '');
    const profile = await fetchProfileForOg(cleanHandle);
    if (!profile) return null;
    const pName = profile.display_name || profile.handle;
    return {
      ok: true,
      url: `${PUBLIC_APP_URL}/u/${encodeURIComponent(profile.handle)}`,
      siteName: 'Kruz',
      title: `${pName} (@${profile.handle})`,
      description: String(profile.bio || `${pName} on Kruz · ${profile.followers_count || 0} followers`).slice(0, 260),
      image: /^https?:\/\//i.test(String(profile.avatar_url || '')) ? String(profile.avatar_url) : `${PUBLIC_API_URL}/og/u/${encodeURIComponent(profile.handle)}.png`,
    };
  }
  if (target.type === 'k') {
    const comm = await fetchCommunityForOg(target.id);
    if (!comm) return null;
    const cleanSlug = String(comm.slug || '').replace(/^k\//i, '');
    const count = Number(comm.members_count || 0);
    const iconUrl = /^https?:\/\//i.test(String(comm.icon_url || '').trim()) ? String(comm.icon_url).trim() : '';
    return {
      ok: true,
      url: `${PUBLIC_APP_URL}/k/${encodeURIComponent(cleanSlug)}`,
      siteName: 'Kruz Squads',
      title: `${comm.name} (${comm.slug})`,
      description: String(comm.description || `Join ${comm.slug} · ${count} ${count === 1 ? 'member' : 'members'}`).slice(0, 260),
      image: iconUrl || `${PUBLIC_API_URL}/og/k/${encodeURIComponent(cleanSlug)}.png`,
    };
  }
  if (target.type === 'g') {
    const group = await fetchGroupForOg(target.id);
    if (!group) return null;
    const ref = group.invite_code || group.id;
    const count = Number(group.members_count || 0);
    const avatarUrl = /^https?:\/\//i.test(String(group.avatar_url || '').trim()) ? String(group.avatar_url).trim() : '';
    return {
      ok: true,
      url: `${PUBLIC_APP_URL}/g/${encodeURIComponent(ref)}`,
      siteName: 'Kruz Group',
      title: `${group.title}`,
      description: String(group.description || `Join this group chat · ${count} ${count === 1 ? 'member' : 'members'}`).slice(0, 260),
      image: avatarUrl || `${PUBLIC_API_URL}/og/g/${encodeURIComponent(ref)}.png`,
    };
  }
  return null;
}

export async function fetchLinkPreview(rawUrl) {
  const cleanedInput = stripTrackingParams(rawUrl);
  const internalTarget = parseInternalKruzShareTarget(cleanedInput);
  if (internalTarget) {
    try {
      const internal = await resolveInternalKruzLinkPreview(cleanedInput);
      if (internal) return internal;
    } catch {
      // fall through to HTTP fetch
    }
  }
  const cached = getCachedLinkPreview(cleanedInput);
  if (cached) return cached;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 4500);
  try {
    const fetched = await fetchWithSafeRedirects(cleanedInput, {
      signal: controller.signal,
      headers: {
        'User-Agent': `KruzLinkPreviewBot/1.0 (+${PUBLIC_APP_URL})`,
        'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
      },
    });
    if (!fetched.ok) {
      return { ok: false, error: fetched.error || 'Host not permitted' };
    }
    const { res, finalUrl } = fetched;
    const cleanFinalUrl = stripTrackingParams(finalUrl.toString());
    const contentType = res.headers.get('content-type') || '';
    if (!contentType.includes('text/html') && !contentType.includes('application/xhtml')) {
      const host = finalUrl.hostname.replace(/^www\./, '');
      const result = {
        ok: true,
        url: cleanFinalUrl,
        siteName: host.slice(0, 80),
        title: host.slice(0, 140),
        description: '',
        image: contentType.startsWith('image/') ? cleanFinalUrl.slice(0, 1024) : '',
      };
      return setCachedLinkPreview(cleanedInput, result);
    }
    const reader = res.body?.getReader();
    let html = '';
    if (reader) {
      let bytes = 0;
      const decoder = new TextDecoder();
      while (bytes < 160 * 1024) {
        const { done, value } = await reader.read();
        if (done) break;
        bytes += value.byteLength;
        html += decoder.decode(value, { stream: true });
        if (/<\/head>/i.test(html)) break;
      }
      reader.cancel().catch(() => {});
    } else {
      html = (await res.text()).slice(0, 160 * 1024);
    }

    const host = finalUrl.hostname.replace(/^www\./, '');
    const ogTitle =
      extractMetaTag(html, 'property', 'og:title') ||
      extractMetaTag(html, 'name', 'twitter:title') ||
      extractMeta(html, /<title[^>]*>([^<]+)<\/title>/i) ||
      host;
    const ogDesc =
      extractMetaTag(html, 'property', 'og:description') ||
      extractMetaTag(html, 'name', 'twitter:description') ||
      extractMetaTag(html, 'name', 'description');
    const ogSite =
      extractMetaTag(html, 'property', 'og:site_name') ||
      host;
    const rawOgImage =
      extractMetaTag(html, 'property', 'og:image:secure_url') ||
      extractMetaTag(html, 'property', 'og:image') ||
      extractMetaTag(html, 'name', 'twitter:image:src') ||
      extractMetaTag(html, 'name', 'twitter:image');

    const result = {
      ok: true,
      url: cleanFinalUrl,
      siteName: ogSite.slice(0, 80),
      title: ogTitle.slice(0, 160),
      description: ogDesc.slice(0, 300),
      image: resolvePreviewImageUrl(rawOgImage, finalUrl.toString()),
    };
    return setCachedLinkPreview(cleanedInput, result);
  } catch (err) {
    return { ok: false, error: sanitizeUserError(err instanceof Error ? err.message : '', 'Preview unavailable') };
  } finally {
    clearTimeout(timer);
  }
}

async function requireUser(req, res) {
  if (!isSupabaseConfigured()) {
    sendJson(req, res, 503, { ok: false, error: 'Service is temporarily unavailable. Please try again shortly.' });
    return null;
  }
  const user = await verifyBearerUser(req.headers.authorization || '');
  if (!user) {
    sendJson(req, res, 401, { ok: false, error: 'Unauthorized' });
    return null;
  }
  const token = (req.headers.authorization || '').slice(7).trim();
  return { user, token };
}

async function requireAdmin(req, res) {
  const auth = await requireUser(req, res);
  if (!auth) return null;
  const check = await callSupabaseRpc('am_i_kruz_admin', {}, auth.token);
  if (!check.ok || check.data !== true) {
    sendJson(req, res, 403, { ok: false, error: 'Forbidden: admin access required' });
    return null;
  }
  return auth;
}

const UPDATE_CACHE_TTL_MS = 60_000;
let cachedAndroidUpdate = null;
let cachedAndroidUpdateAt = 0;

export async function resolveAndroidUpdateManifest({
  currentVersionCode = 0,
  buildType = 'debug',
  env = process.env,
  fetchImpl = fetch,
} = {}) {
  const curCode = Number.isFinite(Number(currentVersionCode)) ? Number(currentVersionCode) : 0;
  const envCode = Number(env.KRUZ_ANDROID_LATEST_VERSION_CODE || 0);
  const envUrl = String(env.KRUZ_ANDROID_APK_URL || '').trim();
  if (envCode > 0 && envUrl) {
    const minCode = Number(env.KRUZ_ANDROID_MIN_VERSION_CODE || 0) || 0;
    const mandatory = minCode > 0 && curCode < minCode;
    return {
      ok: true,
      channel: 'direct',
      buildType: String(buildType || 'debug'),
      versionCode: envCode,
      versionName: String(env.KRUZ_ANDROID_LATEST_VERSION_NAME || `1.0.${Math.max(1, envCode - 100)}`).trim(),
      minVersionCode: minCode,
      mandatory,
      updateAvailable: envCode > curCode,
      downloadUrl: envUrl,
      sha256: String(env.KRUZ_ANDROID_APK_SHA256 || '').trim() || null,
      releaseNotes: String(env.KRUZ_ANDROID_RELEASE_NOTES || '').trim(),
    };
  }

  const canCache = fetchImpl === fetch && env === process.env;
  const now = Date.now();
  let baseManifest = null;
  if (canCache && cachedAndroidUpdate && now - cachedAndroidUpdateAt < UPDATE_CACHE_TTL_MS) {
    baseManifest = cachedAndroidUpdate;
  } else {
    const repo = String(env.KRUZ_ANDROID_GITHUB_REPO || 'Fortunehack45/Kruz').trim();
    const ghHeaders = { Accept: 'application/vnd.github+json', 'User-Agent': 'kruz-backend' };
    if (env.GITHUB_TOKEN) ghHeaders.Authorization = `Bearer ${env.GITHUB_TOKEN}`;
    // 1. Try non-rate-limited direct release manifest first
    try {
      const directRes = await fetchImpl(`https://github.com/${repo}/releases/latest/download/kruz-direct-update.json`, {
        headers: { Accept: 'application/json', 'User-Agent': 'kruz-backend' },
        redirect: 'follow',
        signal: AbortSignal.timeout(6000),
      });
      if (directRes.ok) {
        const m = await directRes.json();
        const vCode = Number(m?.versionCode || 0);
        const dlUrl = String(m?.downloadUrl || '').trim();
        if (vCode > 0 && /^https:\/\//i.test(dlUrl)) {
          baseManifest = {
            versionCode: vCode,
            versionName: String(m?.versionName || `1.0.${Math.max(1, vCode - 100)}`).trim(),
            minVersionCode: Number(m?.minVersionCode || 0) || 0,
            downloadUrl: dlUrl,
            sha256: String(m?.sha256 || '').trim() || null,
            releaseNotes: String(m?.releaseNotes || '').trim(),
          };
        }
      }
    } catch {
      baseManifest = null;
    }
    // 2. Fallback to GitHub Releases API only if direct manifest failed or was invalid
    if (!baseManifest) try {
      const ghRes = await fetchImpl(`https://api.github.com/repos/${repo}/releases/latest`, {
        headers: ghHeaders,
        signal: AbortSignal.timeout(5000),
      });
      if (ghRes.ok) {
        const rel = await ghRes.json();
        const assets = Array.isArray(rel?.assets) ? rel.assets : [];
        const jsonAsset = assets.find((a) => String(a?.name || '').toLowerCase() === 'kruz-direct-update.json');
        if (jsonAsset?.browser_download_url) {
          const mRes = await fetchImpl(jsonAsset.browser_download_url, {
            headers: { Accept: 'application/json' },
            signal: AbortSignal.timeout(5000),
          });
          if (mRes.ok) {
            const m = await mRes.json();
            const vCode = Number(m?.versionCode || 0);
            const dlUrl = String(m?.downloadUrl || '').trim();
            if (vCode > 0 && /^https:\/\//i.test(dlUrl)) {
              baseManifest = {
                versionCode: vCode,
                versionName: String(m?.versionName || `1.0.${Math.max(1, vCode - 100)}`).trim(),
                minVersionCode: Number(m?.minVersionCode || 0) || 0,
                downloadUrl: dlUrl,
                sha256: String(m?.sha256 || '').trim() || null,
                releaseNotes: String(m?.releaseNotes || '').trim(),
              };
            }
          }
        }
        if (!baseManifest) {
          const apkAssets = assets.filter((a) => String(a?.name || '').toLowerCase().endsWith('.apk') && /^https:\/\//i.test(String(a?.browser_download_url || '')));
          const apk = apkAssets.find((a) => String(a?.name || '').toLowerCase().includes('direct')) || apkAssets[0];
          if (apk) {
            const tag = String(rel?.tag_name || '');
            const match = `${apk.name || ''} ${tag}`.match(/(?:direct-release-|debug-build-|b)(\d+)/i) || tag.match(/(\d+)/);
            const buildNum = match ? Number(match[1]) : 0;
            if (buildNum > 0) {
              let sha256 = null;
              const shaAsset = assets.find((a) => String(a?.name || '').toLowerCase().endsWith('.sha256'));
              if (shaAsset?.browser_download_url) {
                try {
                  const sRes = await fetchImpl(shaAsset.browser_download_url, { signal: AbortSignal.timeout(5000) });
                  if (sRes.ok) sha256 = (await sRes.text()).trim().split(/\s+/)[0] || null;
                } catch {}
              }
              baseManifest = {
                versionCode: 100 + buildNum,
                versionName: `1.0.${buildNum}`,
                minVersionCode: 0,
                downloadUrl: String(apk.browser_download_url).trim(),
                sha256,
                releaseNotes: String(rel?.body || '').trim().slice(0, 600),
              };
            }
          }
        }
      }
    } catch {
      baseManifest = null;
    }
    if (canCache && baseManifest) {
      cachedAndroidUpdate = baseManifest;
      cachedAndroidUpdateAt = now;
    }
  }

  if (!baseManifest) {
    return {
      ok: true,
      channel: 'direct',
      buildType: String(buildType || 'debug'),
      updateAvailable: false,
    };
  }
  const minCode = Number(baseManifest.minVersionCode || 0) || 0;
  return {
    ok: true,
    channel: 'direct',
    buildType: String(buildType || 'debug'),
    versionCode: baseManifest.versionCode,
    versionName: baseManifest.versionName,
    minVersionCode: minCode,
    mandatory: minCode > 0 && curCode < minCode,
    updateAvailable: baseManifest.versionCode > curCode,
    downloadUrl: baseManifest.downloadUrl,
    sha256: baseManifest.sha256 || null,
    releaseNotes: baseManifest.releaseNotes || '',
  };
}

await initWasmEngine();

let pulseFeedCache = null;
let pulseFeedCacheExp = 0;
let pulseFeedInflight = null;
const PULSE_FEED_CACHE_MS = Math.max(0, Number(process.env.KRUZ_FEED_CACHE_MS || 500));
const SIGNALS_CACHE_MAX = 2000;
const SIGNALS_CACHE_TTL_MS = Math.max(0, Number(process.env.KRUZ_SIGNALS_CACHE_MS || 15_000));
const rankingSignalsCache = new Map();
const rankingSignalsInflight = new Map();

function getCachedRankingSignals(userId) {
  if (SIGNALS_CACHE_TTL_MS <= 0 || !userId) return null;
  const entry = rankingSignalsCache.get(userId);
  if (!entry) return null;
  if (Date.now() >= entry.exp) {
    rankingSignalsCache.delete(userId);
    return null;
  }
  rankingSignalsCache.delete(userId);
  rankingSignalsCache.set(userId, entry);
  return entry.data;
}

function setCachedRankingSignals(userId, data) {
  if (SIGNALS_CACHE_TTL_MS <= 0 || !userId || !data) return;
  if (rankingSignalsCache.has(userId)) {
    rankingSignalsCache.delete(userId);
  } else if (rankingSignalsCache.size >= SIGNALS_CACHE_MAX) {
    const oldest = rankingSignalsCache.keys().next().value;
    if (oldest !== undefined) rankingSignalsCache.delete(oldest);
  }
  rankingSignalsCache.set(userId, { data, exp: Date.now() + SIGNALS_CACHE_TTL_MS });
}

async function fetchUserRankingSignals(userId, token) {
  const hit = getCachedRankingSignals(userId);
  if (hit) return hit;
  const inflight = rankingSignalsInflight.get(userId);
  if (inflight) return inflight;
  const promise = (async () => {
    try {
      const sigRes = await callSupabaseRpc('get_my_ranking_signals', {}, token).catch(() => null);
      if (sigRes?.ok && sigRes.data && typeof sigRes.data === 'object') {
        setCachedRankingSignals(userId, sigRes.data);
        return sigRes.data;
      }
      return null;
    } finally {
      rankingSignalsInflight.delete(userId);
    }
  })();
  rankingSignalsInflight.set(userId, promise);
  return promise;
}

async function fetchPublishedPulseFeedCached() {
  const now = Date.now();
  if (PULSE_FEED_CACHE_MS > 0 && pulseFeedCache && now < pulseFeedCacheExp) {
    return pulseFeedCache;
  }
  if (pulseFeedInflight) return pulseFeedInflight;
  pulseFeedInflight = (async () => {
    try {
      const rows = await fetchSupabaseTable(
        'posts',
        'select=*,author:profiles!posts_author_id_fkey(handle),market:post_markets(volume_kz)&kind=eq.pulse&status=eq.published&deleted_at=is.null&order=published_at.desc.nullslast,created_at.desc&limit=40',
      );
      if (PULSE_FEED_CACHE_MS > 0 && Array.isArray(rows)) {
        pulseFeedCache = rows;
        pulseFeedCacheExp = Date.now() + PULSE_FEED_CACHE_MS;
      }
      return rows;
    } finally {
      pulseFeedInflight = null;
    }
  })();
  return pulseFeedInflight;
}

const server = http.createServer(async (req, res) => {
  try {
    const url = new URL(req.url || '/', `http://${req.headers.host || '127.0.0.1'}`);
    if (req.method === 'OPTIONS') {
      if (!res.headersSent && !res.writableEnded) {
        res.writeHead(204, resolveCorsHeaders(req));
        res.end();
      }
      return;
    }

    const rl = checkRateLimit(req, url.pathname);
    if (!rl.allowed) {
      if (!res.headersSent && !res.writableEnded) {
        res.writeHead(429, {
          'Content-Type': 'application/json; charset=utf-8',
          'Retry-After': String(rl.retryAfterSec || 60),
          ...resolveCorsHeaders(req),
        });
        res.end(JSON.stringify({ ok: false, error: 'Too many requests. Please slow down.' }));
      }
      return;
    }
    if (req.method === 'GET' && url.pathname === '/') {
      return sendJson(req, res, 200, {
        ok: true,
        service: 'kruz-backend',
        status: 'live',
        appUrl: PUBLIC_APP_URL,
        engineVersion: getEngineVersion(),
        wasmLoaded: isWasmLoaded(),
        supabaseConfigured: isSupabaseConfigured(),
        health: '/health',
      });
    }

    if (req.method === 'GET' && url.pathname === '/health') {
      return sendJson(req, res, 200, {
        ok: true,
        service: 'kruz-backend',
        appUrl: PUBLIC_APP_URL,
        engineVersion: getEngineVersion(),
        wasmLoaded: isWasmLoaded(),
        supabaseConfigured: isSupabaseConfigured(),
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/app/android-update') {
      const channel = String(url.searchParams.get('channel') || 'direct').toLowerCase();
      if (channel !== 'direct') {
        return sendJson(req, res, 200, { ok: true, channel, updateAvailable: false });
      }
      const curCode = Number(url.searchParams.get('currentVersionCode') || 0);
      const buildType = String(url.searchParams.get('buildType') || 'debug').trim();
      const manifest = await resolveAndroidUpdateManifest({ currentVersionCode: curCode, buildType });
      return sendJson(req, res, 200, manifest);
    }

    // ─── Dynamic Open Graph Preview Images (GET + HEAD) ────────────────────────
    const isGetOrHead = req.method === 'GET' || req.method === 'HEAD';
    if (isGetOrHead && url.pathname === '/og/default.png') {
      return sendPng(req, res, await renderDefaultOgPng());
    }
    if (isGetOrHead && url.pathname.startsWith('/og/post/')) {
      const id = decodeURIComponent(url.pathname.slice('/og/post/'.length)).replace(/\.png$/i, '');
      const post = await fetchPostForOg(id);
      return sendPng(req, res, await renderPostOgPng(post));
    }
    if (isGetOrHead && url.pathname.startsWith('/og/u/')) {
      const handle = decodeURIComponent(url.pathname.slice('/og/u/'.length)).replace(/\.png$/i, '');
      const profile = await fetchProfileForOg(handle);
      return sendPng(req, res, await renderProfileOgPng(profile));
    }
    if (isGetOrHead && url.pathname.startsWith('/og/k/')) {
      const slug = decodeURIComponent(url.pathname.slice('/og/k/'.length)).replace(/\.png$/i, '');
      const comm = await fetchCommunityForOg(slug);
      return sendPng(req, res, await renderCommunityOgPng(comm));
    }
    if (isGetOrHead && url.pathname.startsWith('/og/g/')) {
      const code = decodeURIComponent(url.pathname.slice('/og/g/'.length)).replace(/\.png$/i, '');
      const group = await fetchGroupForOg(code);
      return sendPng(req, res, await renderGroupOgPng(group));
    }

    // ─── Crawler-Aware Share HTML Routes (GET + HEAD) ──────────────────────────
    if (isGetOrHead && (url.pathname.startsWith('/share/post/') || url.pathname.startsWith('/share/p/'))) {
      const prefix = url.pathname.startsWith('/share/post/') ? '/share/post/' : '/share/p/';
      const id = decodeURIComponent(url.pathname.slice(prefix.length)).replace(/\/+$/, '');
      const post = await fetchPostForOg(id);
      if (!post) {
        return sendShareHtml(req, res, {
          title: 'Kruz',
          description: 'Posts, Squads, Reels, live Messaging, and Post Market on Kruz.',
          canonicalUrl: `${PUBLIC_APP_URL}/post/${encodeURIComponent(id)}`,
          imageUrl: `${PUBLIC_API_URL}/og/default.png`,
        });
      }
      const author = post.author || {};
      const aName = author.display_name || author.handle || 'Kruz User';
      const aHandle = author.handle || 'kruz_user';
      const desc = String(post.title ? `${post.title}: ${post.body || ''}` : post.body || 'Shared on Kruz').slice(0, 200);
      // Image post -> post image; video post -> video cover/thumbnail; link post -> link preview image;
      // no image/video cover -> author's profile picture (compact summary card); last resort -> unique generated OG card.
      const { imageUrl, cardType } = resolvePostShareImage(post, PUBLIC_API_URL);
      return sendShareHtml(req, res, {
        title: `${aName} (@${aHandle}) on Kruz`,
        description: desc,
        canonicalUrl: `${PUBLIC_APP_URL}/post/${encodeURIComponent(post.id)}`,
        imageUrl,
        cardType,
        ogType: 'article',
      });
    }

    if (isGetOrHead && url.pathname.startsWith('/share/u/')) {
      const handle = decodeURIComponent(url.pathname.slice('/share/u/'.length)).replace(/^@+/, '').replace(/\/+$/, '');
      const profile = await fetchProfileForOg(handle);
      if (!profile) {
        return sendShareHtml(req, res, {
          title: `@${handle} on Kruz`,
          description: 'View profile on Kruz.',
          canonicalUrl: `${PUBLIC_APP_URL}/u/${encodeURIComponent(handle)}`,
          imageUrl: `${PUBLIC_API_URL}/og/default.png`,
          ogType: 'profile',
        });
      }
      const pName = profile.display_name || profile.handle;
      return sendShareHtml(req, res, {
        title: `${pName} (@${profile.handle}) on Kruz`,
        description: String(profile.bio || `${pName} on Kruz · ${profile.followers_count || 0} followers`).slice(0, 200),
        canonicalUrl: `${PUBLIC_APP_URL}/u/${encodeURIComponent(profile.handle)}`,
        imageUrl: profile.avatar_url || `${PUBLIC_API_URL}/og/u/${encodeURIComponent(profile.handle)}.png`,
        ogType: 'profile',
        cardType: profile.avatar_url ? 'summary' : 'summary_large_image',
      });
    }

    if (isGetOrHead && url.pathname.startsWith('/share/k/')) {
      const rawSlug = decodeURIComponent(url.pathname.slice('/share/k/'.length)).replace(/\/+$/, '');
      const comm = await fetchCommunityForOg(rawSlug);
      if (!comm) {
        return sendShareHtml(req, res, {
          title: `k/${rawSlug} on Kruz`,
          description: 'Join this community on Kruz Squads.',
          canonicalUrl: `${PUBLIC_APP_URL}/k/${encodeURIComponent(rawSlug)}`,
          imageUrl: `${PUBLIC_API_URL}/og/default.png`,
        });
      }
      const cleanSlug = String(comm.slug || '').replace(/^k\//i, '');
      const commMemberCount = Number(comm.members_count || 0);
      const ver = encodeURIComponent(String(comm.updated_at || comm.created_at || '1'));
      // Community link preview always uses the community profile picture (icon_url), falling back to its unique OG card.
      const commIconUrl = /^https?:\/\//i.test(String(comm.icon_url || '').trim()) ? String(comm.icon_url).trim() : '';
      return sendShareHtml(req, res, {
        title: `${comm.name} (${comm.slug}) on Kruz`,
        description: String(comm.description || `Join ${comm.slug} · ${commMemberCount} ${commMemberCount === 1 ? 'member' : 'members'}`).slice(0, 200),
        canonicalUrl: `${PUBLIC_APP_URL}/k/${encodeURIComponent(cleanSlug)}`,
        imageUrl: commIconUrl || `${PUBLIC_API_URL}/og/k/${encodeURIComponent(cleanSlug)}.png?v=${ver}`,
        cardType: commIconUrl ? 'summary' : 'summary_large_image',
      });
    }

    if (isGetOrHead && url.pathname.startsWith('/share/g/')) {
      const code = decodeURIComponent(url.pathname.slice('/share/g/'.length)).replace(/\/+$/, '');
      const group = await fetchGroupForOg(code);
      if (!group) {
        return sendShareHtml(req, res, {
          title: 'Join group chat on Kruz',
          description: 'Accept this invite to join a group chat on Kruz.',
          canonicalUrl: `${PUBLIC_APP_URL}/g/${encodeURIComponent(code)}`,
          imageUrl: `${PUBLIC_API_URL}/og/default.png`,
        });
      }
      const ref = group.invite_code || group.id;
      const groupMemberCount = Number(group.members_count || 0);
      const ver = encodeURIComponent(String(group.updated_at || group.created_at || '1'));
      // Group link preview always uses the group profile picture (avatar_url), falling back to its unique OG card.
      const groupAvatarUrl = /^https?:\/\//i.test(String(group.avatar_url || '').trim()) ? String(group.avatar_url).trim() : '';
      return sendShareHtml(req, res, {
        title: `${group.title} on Kruz`,
        description: String(group.description || `Join this group chat · ${groupMemberCount} ${groupMemberCount === 1 ? 'member' : 'members'}`).slice(0, 200),
        canonicalUrl: `${PUBLIC_APP_URL}/g/${encodeURIComponent(ref)}`,
        imageUrl: groupAvatarUrl || `${PUBLIC_API_URL}/og/g/${encodeURIComponent(ref)}.png?v=${ver}`,
        cardType: groupAvatarUrl ? 'summary' : 'summary_large_image',
      });
    }

    // ─── Admin Console API (strictly allowlisted via am_i_kruz_admin RPC) ──────
    if (req.method === 'POST' && url.pathname === '/v1/admin/login') {
      const body = await readJsonBody(req);
      const login = await signInWithPassword(body.email, body.password);
      if (!login.ok) {
        return sendJson(req, res, login.status || 401, { ok: false, error: login.error || 'Invalid email or password' });
      }
      const accessToken = login.data?.access_token;
      const refreshToken = login.data?.refresh_token;
      const userEmail = login.data?.user?.email || body.email;
      const check = await callSupabaseRpc('am_i_kruz_admin', {}, accessToken);
      if (!check.ok || check.data !== true) {
        return sendJson(req, res, 403, { ok: false, error: 'Access denied. Account is not on the Kruz Admin allowlist.' });
      }
      return sendJson(req, res, 200, {
        ok: true,
        access_token: accessToken,
        refresh_token: refreshToken,
        email: userEmail,
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/refresh') {
      const body = await readJsonBody(req);
      const refreshed = await refreshAccessToken(body.refresh_token || body.refreshToken);
      if (!refreshed.ok) {
        return sendJson(req, res, refreshed.status || 401, { ok: false, error: refreshed.error || 'Session expired' });
      }
      const accessToken = refreshed.data?.access_token;
      const refreshToken = refreshed.data?.refresh_token;
      const userEmail = refreshed.data?.user?.email || '';
      const check = await callSupabaseRpc('am_i_kruz_admin', {}, accessToken);
      if (!check.ok || check.data !== true) {
        return sendJson(req, res, 403, { ok: false, error: 'Access denied.' });
      }
      return sendJson(req, res, 200, {
        ok: true,
        access_token: accessToken,
        refresh_token: refreshToken,
        email: userEmail,
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/me') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      return sendJson(req, res, 200, { ok: true, email: auth.user.email || 'admin' });
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/overview') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const [ov, settingsRows] = await Promise.all([
        callSupabaseRpc('admin_overview', {}, auth.token),
        fetchSupabaseTable('app_settings', 'id=eq.1&limit=1', auth.token),
      ]);
      if (!ov.ok) return sendJson(req, res, ov.status || 400, { ok: false, error: 'Could not load overview', detail: ov.data });
      return sendJson(req, res, 200, {
        ok: true,
        overview: ov.data || {},
        settings: Array.isArray(settingsRows) && settingsRows.length > 0 ? settingsRows[0] : null,
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/ledger-verify') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const postId = url.searchParams.get('postId') || null;
      const rpc = await callSupabaseRpc('verify_market_ledger_chain', { p_post_id: postId }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/requests') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const rpc = await callSupabaseRpc('admin_list_verification_requests', { p_status: status === 'all' ? null : status }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/requests/review') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'admin_review_verification_request',
        {
          p_request_id: body.requestId || body.p_request_id,
          p_decision: body.decision || body.p_decision,
          p_admin_note: body.adminNote ?? body.p_admin_note ?? '',
        },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/users') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const q = url.searchParams.get('q') || '';
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 80)));
      const rpc = await callSupabaseRpc('admin_list_users', { p_query: q, p_limit: limit }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/admin/users') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rawStatus = body.accountStatus ?? body.p_account_status ?? null;
      const accountStatus = rawStatus && ['active', 'restricted', 'suspended'].includes(String(rawStatus)) ? String(rawStatus) : null;
      const rawFeatures = body.restrictedFeatures ?? body.p_restricted_features ?? null;
      const restrictedFeatures = Array.isArray(rawFeatures)
        ? rawFeatures.map((x) => String(x || '').trim().toLowerCase()).filter(Boolean)
        : null;
      const rpc = await callSupabaseRpc(
        'admin_update_user',
        {
          p_user_id: body.userId || body.p_user_id,
          p_account_tier: body.accountTier ?? body.p_account_tier ?? 'free',
          p_affiliated_org: body.clearAffiliation ? null : (body.affiliatedOrg ?? body.p_affiliated_org ?? null),
          p_clear_affiliation: Boolean(body.clearAffiliation ?? body.p_clear_affiliation),
          p_is_banned: accountStatus ? accountStatus === 'suspended' : Boolean(body.isBanned ?? body.p_is_banned),
          p_ban_reason: String(body.banReason ?? body.p_ban_reason ?? ''),
          p_kz_delta: Number(body.kzDelta ?? body.p_kz_delta ?? 0) || 0,
          p_account_status: accountStatus,
          p_restricted_until: body.restrictedUntil ?? body.p_restricted_until ?? null,
          p_restriction_reason: body.restrictionReason !== undefined || body.p_restriction_reason !== undefined
            ? String(body.restrictionReason ?? body.p_restriction_reason ?? '')
            : null,
          p_restricted_features: restrictedFeatures,
        },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/appeals') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const rpc = await callSupabaseRpc('admin_list_appeals', { p_status: status === 'all' ? null : status }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/appeals/review') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'admin_review_appeal',
        {
          p_appeal_id: body.appealId || body.p_appeal_id,
          p_decision: body.decision || body.p_decision,
          p_reviewer_note: String(body.reviewerNote ?? body.p_reviewer_note ?? ''),
        },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/account/moderation-status') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('get_my_account_moderation_status', {}, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/account/appeal') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const message = String(body.message || body.p_message || '').trim();
      const rpc = await callSupabaseRpc('submit_account_appeal', { p_message: message }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    // ─── v64 Achievements Routes ──────────────────────────────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/achievements/catalog') {
      const rows = await fetchSupabaseTable(
        'achievements',
        'is_active=eq.true&order=difficulty_rank.asc,sort_order.asc',
      );
      return sendJson(req, res, 200, { ok: true, items: Array.isArray(rows) ? rows : [] });
    }

    if (req.method === 'GET' && url.pathname === '/v1/achievements/summary') {
      const handle = String(url.searchParams.get('handle') || '').trim().replace(/^@+/, '');
      if (!handle) {
        return sendJson(req, res, 400, { ok: false, error: 'Missing handle' });
      }
      const rpc = await callSupabaseRpc('get_profile_achievements_summary', { p_handle: handle });
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/achievements/profile') {
      const handle = String(url.searchParams.get('handle') || '').trim().replace(/^@+/, '');
      if (!handle) {
        return sendJson(req, res, 400, { ok: false, error: 'Missing handle' });
      }
      const bearer = String(req.headers.authorization || '').startsWith('Bearer ')
        ? String(req.headers.authorization).slice(7).trim()
        : '';
      const rpc = await callSupabaseRpc('list_profile_achievements', { p_handle: handle }, bearer || undefined);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/achievements/pin') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const slug = String(body.slug || body.p_slug || '').trim();
      if (!slug) {
        return sendJson(req, res, 400, { ok: false, error: 'Missing achievement slug' });
      }
      const rpc = await callSupabaseRpc('toggle_pin_achievement', { p_slug: slug }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/achievements/recompute') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('recompute_my_achievements', {}, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/achievements/grant') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const userId = String(body.userId || body.user_id || body.p_user_id || '').trim();
      const slug = String(body.slug || body.p_slug || '').trim();
      const reason = String(body.reason || body.p_reason || '').trim();
      if (!userId || !slug) {
        return sendJson(req, res, 400, { ok: false, error: 'userId and slug are required' });
      }
      const rpc = await callSupabaseRpc(
        'admin_grant_achievement',
        { p_user_id: userId, p_slug: slug, p_reason: reason },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/reports') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const rpc = await callSupabaseRpc('admin_list_reports', { p_status: status === 'all' ? null : status }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/reports/resolve') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'admin_resolve_report',
        {
          p_report_id: body.reportId || body.p_report_id,
          p_status: body.status || body.p_status,
          p_delete_post: Boolean(body.deletePost ?? body.p_delete_post),
        },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/posts') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const kind = url.searchParams.get('kind') || null;
      const q = url.searchParams.get('q') || '';
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 80)));
      const rpc = await callSupabaseRpc(
        'admin_list_posts',
        { p_kind: kind === 'all' ? null : kind, p_query: q, p_limit: limit },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/posts') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const postId = url.searchParams.get('id') || body.postId || body.p_post_id;
      const rpc = await callSupabaseRpc('admin_delete_post', { p_post_id: postId }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/communities') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('admin_list_communities_and_groups', {}, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/communities') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const slug = url.searchParams.get('slug') || body.slug || body.p_slug;
      const rpc = await callSupabaseRpc('admin_delete_community', { p_slug: slug }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/groups') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const id = url.searchParams.get('id') || body.conversationId || body.p_conversation_id;
      const rpc = await callSupabaseRpc('admin_delete_group', { p_conversation_id: id }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/admin/settings') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'admin_update_settings',
        {
          p_maintenance_mode: Boolean(body.maintenance_mode),
          p_signups_enabled: body.signups_enabled !== false,
          p_post_market_enabled: body.post_market_enabled !== false,
          p_vibematch_enabled: body.vibematch_enabled !== false,
          p_announcement_banner: String(body.announcement_banner || ''),
        },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/broadcast') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'admin_send_broadcast',
        {
          p_title: String(body.title || '').trim(),
          p_body: String(body.body || '').trim(),
          p_campus: String(body.campus || 'ALL').trim().toUpperCase() || 'ALL',
        },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/audit') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 100)));
      const rpc = await callSupabaseRpc('admin_list_audit_logs', { p_limit: limit }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    // ─── v81 Admin Waitlist & Website Blog CMS Routes ─────────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/admin/waitlist') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const q = url.searchParams.get('q') || '';
      const limit = Math.min(500, Math.max(1, Number(url.searchParams.get('limit') || 200)));
      const rpc = await callSupabaseRpc(
        'admin_list_waitlist',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/admin/waitlist') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const id = String(body.id || body.p_id || '').trim();
      const status = String(body.status || body.p_status || '').trim();
      if (!id || !['reserved', 'claimed', 'released'].includes(status)) {
        return sendJson(req, res, 400, { ok: false, error: 'Valid id and status are required.' });
      }
      const rpc = await callSupabaseRpc(
        'admin_update_waitlist_status',
        { p_id: id, p_status: status },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/waitlist') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const id = String(url.searchParams.get('id') || body.id || body.p_id || '').trim();
      if (!id) return sendJson(req, res, 400, { ok: false, error: 'Missing waitlist id.' });
      const rpc = await callSupabaseRpc('admin_delete_waitlist', { p_id: id }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    // ─── v82 Admin Reserved Usernames Routes ──────────────────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/admin/reserved-handles') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const q = url.searchParams.get('q') || '';
      const limit = Math.min(500, Math.max(1, Number(url.searchParams.get('limit') || 200)));
      const rpc = await callSupabaseRpc(
        'admin_list_reserved_usernames',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/reserved-handles') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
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
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/reserved-handles') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const handle = String(url.searchParams.get('handle') || body.handle || '').trim();
      if (!handle) return sendJson(req, res, 400, { ok: false, error: 'Missing handle.' });
      const rpc = await callSupabaseRpc('admin_delete_reserved_username', { p_handle: handle }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/blog') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const q = url.searchParams.get('q') || '';
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 100)));
      const rpc = await callSupabaseRpc(
        'admin_list_blog_posts',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/blog') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req, 2 * 1024 * 1024);
      const tags = Array.isArray(body.tags)
        ? body.tags.map((t) => String(t || '').trim()).filter(Boolean).slice(0, 12)
        : String(body.tags || '')
            .split(',')
            .map((t) => t.trim())
            .filter(Boolean)
            .slice(0, 12);
      const rpc = await callSupabaseRpc(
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
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/blog') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const id = String(url.searchParams.get('id') || body.id || body.p_id || '').trim();
      if (!id) return sendJson(req, res, 400, { ok: false, error: 'Missing blog post id.' });
      const rpc = await callSupabaseRpc('admin_delete_blog_post', { p_id: id }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/blog/upload-image') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req, 8 * 1024 * 1024);
      const rawData = String(body.dataUrl || body.data || '').trim();
      const rawName = String(body.filename || 'blog-image.jpg').trim();
      if (!rawData) {
        return sendJson(req, res, 400, { ok: false, error: 'No image data provided.' });
      }
      const match = rawData.match(/^data:(image\/(?:png|jpeg|jpg|webp|gif));base64,([A-Za-z0-9+/=]+)$/i);
      const contentType = match ? match[1].toLowerCase().replace('image/jpg', 'image/jpeg') : String(body.contentType || 'image/jpeg').toLowerCase();
      const base64Payload = match ? match[2] : rawData;
      if (!['image/png', 'image/jpeg', 'image/webp', 'image/gif'].includes(contentType)) {
        return sendJson(req, res, 400, { ok: false, error: 'Only PNG, JPEG, WebP, or GIF images are allowed.' });
      }
      const buffer = Buffer.from(base64Payload, 'base64');
      if (!buffer.length || buffer.length > 5 * 1024 * 1024) {
        return sendJson(req, res, 400, { ok: false, error: 'Image must be between 1 byte and 5 MB.' });
      }
      const extMap = { 'image/png': 'png', 'image/jpeg': 'jpg', 'image/webp': 'webp', 'image/gif': 'gif' };
      const ext = extMap[contentType] || 'jpg';
      const safeStem = rawName.replace(/\.[^.]+$/, '').toLowerCase().replace(/[^a-z0-9_-]+/g, '-').slice(0, 48) || 'blog';
      const objectPath = `blog/${Date.now()}-${safeStem}-${crypto.randomBytes(4).toString('hex')}.${ext}`;
      const upload = await uploadStorageObjectAdmin({ bucket: 'kruz-media', objectPath, buffer, contentType });
      if (!upload.ok) {
        return sendJson(req, res, upload.status || 500, { ok: false, error: sanitizeUserError(upload.error, 'Could not upload image.') });
      }
      return sendJson(req, res, 200, { ok: true, url: upload.publicUrl, path: upload.path });
    }

    // ─── v87 Admin Careers (Job Postings & Applications) Routes ───────────────
    if (req.method === 'GET' && url.pathname === '/v1/admin/jobs') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const q = url.searchParams.get('q') || '';
      const limit = Math.min(300, Math.max(1, Number(url.searchParams.get('limit') || 150)));
      const rpc = await callSupabaseRpc(
        'admin_list_job_postings',
        { p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/jobs') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req, 512 * 1024);
      const cleanList = (val) =>
        Array.isArray(val)
          ? val.map((x) => String(x || '').trim()).filter(Boolean).slice(0, 30)
          : String(val || '')
              .split(/\r?\n/)
              .map((x) => x.replace(/^[-*•]\s*/, '').trim())
              .filter(Boolean)
              .slice(0, 30);
      const deadlineRaw = String(body.application_deadline ?? body.applicationDeadline ?? '').trim();
      const deadline = /^\d{4}-\d{2}-\d{2}$/.test(deadlineRaw) ? deadlineRaw : null;
      const rpc = await callSupabaseRpc(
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
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/jobs') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const id = String(url.searchParams.get('id') || body.id || body.p_id || '').trim();
      if (!id) return sendJson(req, res, 400, { ok: false, error: 'Missing job id.' });
      const rpc = await callSupabaseRpc('admin_delete_job_posting', { p_id: id }, auth.token);
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 404, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/job-applications') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const jobIdRaw = String(url.searchParams.get('job_id') || url.searchParams.get('jobId') || '').trim();
      const jobId = isUuid(jobIdRaw) ? jobIdRaw : null;
      const status = url.searchParams.get('status') || null;
      const q = url.searchParams.get('q') || '';
      const limit = Math.min(500, Math.max(1, Number(url.searchParams.get('limit') || 250)));
      const rpc = await callSupabaseRpc(
        'admin_list_job_applications',
        { p_job_id: jobId, p_status: status === 'all' ? null : status, p_query: q, p_limit: limit },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/admin/job-applications') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const id = String(body.id || body.p_id || '').trim();
      if (!id || !isUuid(id)) return sendJson(req, res, 400, { ok: false, error: 'Valid application id is required.' });
      const clearRating = Boolean(body.clear_rating || body.rating === null);
      const ratingNum = !clearRating && body.rating !== undefined && body.rating !== '' ? Number(body.rating) : null;
      const rpc = await callSupabaseRpc(
        'admin_update_job_application',
        {
          p_id: id,
          p_status: body.status ? String(body.status) : null,
          p_rating: Number.isInteger(ratingNum) ? ratingNum : null,
          p_reviewer_notes: typeof body.reviewer_notes === 'string'
            ? body.reviewer_notes
            : typeof body.reviewerNotes === 'string'
              ? body.reviewerNotes
              : null,
          p_clear_rating: clearRating,
        },
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/job-applications') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const id = String(url.searchParams.get('id') || body.id || body.p_id || '').trim();
      if (!id || !isUuid(id)) return sendJson(req, res, 400, { ok: false, error: 'Valid application id is required.' });
      const rpc = await callSupabaseRpc('admin_delete_job_application', { p_id: id }, auth.token);
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 404, rpc.data);
      if (rpc.data?.resume_storage_path) {
        await deleteStorageObjectAdmin({ bucket: 'kruz-resumes', objectPath: rpc.data.resume_storage_path }).catch(() => {});
      }
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/job-applications/resume-url') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const objectPath = String(url.searchParams.get('path') || '').trim();
      if (!objectPath || objectPath.includes('..')) {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid resume path.' });
      }
      const signed = await createStorageSignedUrlAdmin({ bucket: 'kruz-resumes', objectPath, expiresIn: 300 });
      if (!signed.ok) {
        return sendJson(req, res, signed.status || 500, { ok: false, error: sanitizeUserError(signed.error, 'Could not generate resume link.') });
      }
      return sendJson(req, res, 200, { ok: true, signedUrl: signed.signedUrl });
    }

    // ─── v98 Admin The Square (Global Public Chat) Routes ─────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/admin/square') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const msgLimit = Math.min(150, Math.max(1, Number(url.searchParams.get('msg_limit') || 60)));
      const q = String(url.searchParams.get('q') || '').trim();
      const memberLimit = Math.min(200, Math.max(1, Number(url.searchParams.get('member_limit') || 80)));
      const rpc = await callSupabaseRpc(
        'get_the_square_admin_overview',
        { p_msg_limit: msgLimit, p_member_query: q, p_member_limit: memberLimit },
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/admin/square') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req, 64 * 1024);
      const rpc = await callSupabaseRpc(
        'update_the_square_settings',
        {
          p_title: typeof body.title === 'string' ? body.title : null,
          p_description: typeof body.description === 'string' ? body.description : null,
          p_avatar_url: body.avatar_url === null || typeof body.avatar_url === 'string' ? body.avatar_url : null,
          p_slow_mode_seconds: Number.isInteger(Number(body.slow_mode_seconds)) ? Number(body.slow_mode_seconds) : null,
          p_is_read_only: typeof body.is_read_only === 'boolean' ? body.is_read_only : null,
        },
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/square/member') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req, 32 * 1024);
      const targetUserId = String(body.user_id || body.target_user_id || '').trim();
      const action = String(body.action || '').trim();
      if (!targetUserId || !action) {
        return sendJson(req, res, 400, { ok: false, error: 'user_id and action are required.' });
      }
      const rpc = await callSupabaseRpc(
        'manage_square_member',
        {
          p_target_user_id: targetUserId,
          p_action: action,
          p_duration_minutes: body.duration_minutes != null ? Number(body.duration_minutes) : null,
          p_reason: typeof body.reason === 'string' ? body.reason : '',
        },
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/admin/square/message') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const messageId = String(url.searchParams.get('id') || body.message_id || body.id || '').trim();
      if (!messageId) return sendJson(req, res, 400, { ok: false, error: 'Missing message id.' });
      const rpc = await callSupabaseRpc('square_delete_message', { p_message_id: messageId }, auth.token);
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/square/pin') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req, 16 * 1024);
      const messageId = String(body.message_id || body.id || '').trim();
      if (!messageId) return sendJson(req, res, 400, { ok: false, error: 'Missing message id.' });
      const rpc = await callSupabaseRpc(
        'square_pin_message',
        { p_message_id: messageId, p_pin: typeof body.pin === 'boolean' ? body.pin : null },
        auth.token,
      );
      if (!rpc.ok) return sendJson(req, res, rpc.status || 400, rpc);
      if (rpc.data && rpc.data.ok === false) return sendJson(req, res, 400, rpc.data);
      return sendJson(req, res, 200, rpc.data || rpc);
    }

    if (req.method === 'DELETE' && url.pathname.startsWith('/v1/posts/')) {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const postId = decodeURIComponent(url.pathname.slice('/v1/posts/'.length)).trim();
      const rpc = await callSupabaseRpc('delete_own_post', { p_post_id: postId }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not delete post.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/analytics') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const range = url.searchParams.get('range') || '28D';
      const rpc = await callSupabaseRpc('fetch_my_analytics', { p_range: range }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not load analytics.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/analytics/post') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const postId = (url.searchParams.get('postId') || url.searchParams.get('post_id') || '').trim();
      if (!postId) return sendJson(req, res, 400, { ok: false, error: 'postId is required.' });
      const rpc = await callSupabaseRpc('fetch_post_analytics', { p_post_id: postId }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not load post analytics.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/analytics/event') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const postId = String(body.postId || body.post_id || '').trim();
      const kind = String(body.kind || '').trim().toLowerCase();
      if (!postId || !['detail_expand', 'profile_visit', 'link_click', 'follow'].includes(kind)) {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid analytics event payload.' });
      }
      const rpc = await callSupabaseRpc(
        'record_post_analytics_event',
        { p_post_id: postId, p_kind: kind },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not record analytics event.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/profile/replies') {
      const handle = (url.searchParams.get('handle') || '').trim();
      if (!handle) return sendJson(req, res, 400, { ok: false, error: 'handle is required.' });
      const limit = Math.min(100, Math.max(1, Number(url.searchParams.get('limit') || 40)));
      const token = (req.headers.authorization || '').startsWith('Bearer ') ? (req.headers.authorization || '').slice(7).trim() : '';
      const rpc = await callSupabaseRpc(
        'list_profile_replies',
        { p_handle: handle, p_limit: limit },
        token || undefined,
      );
      return sendRpcResult(req, res, rpc, 'Could not load profile replies.');
    }

    // ─── Existing Public & User API Routes ─────────────────────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/link-preview') {
      const target = url.searchParams.get('url') || '';
      const preview = await fetchLinkPreview(target);
      return sendJson(req, res, preview.ok ? 200 : 400, preview);
    }

    if (req.method === 'POST' && url.pathname === '/v1/feed/for-you') {
      const body = await readJsonBody(req);
      let items = Array.isArray(body.items) ? body.items : null;
      if (!items && isSupabaseConfigured()) {
        const rows = await fetchPublishedPulseFeedCached();
        const nowMs = Date.now();
        let signals = null;
        const authHeader = String(req.headers.authorization || '');
        if (authHeader.startsWith('Bearer ')) {
          const authUser = await verifyBearerUser(authHeader).catch(() => null);
          if (authUser?.id) {
            const token = authHeader.slice(7).trim();
            signals = await fetchUserRankingSignals(String(authUser.id), token);
          }
        }
        const blockedSet = new Set(Array.isArray(signals?.blocked_user_ids) ? signals.blocked_user_ids.map(String) : []);
        const hiddenSet = new Set(Array.isArray(signals?.hidden_post_ids) ? signals.hidden_post_ids.map(String) : []);
        const followingSet = new Set(Array.isArray(signals?.following_handles) ? signals.following_handles.map((h) => String(h).toLowerCase()) : []);
        const interestSet = new Set(Array.isArray(signals?.interests) ? signals.interests.map((t) => String(t).toLowerCase()) : []);
        const topicWeights = signals?.topic_weights && typeof signals.topic_weights === 'object' ? signals.topic_weights : {};
        const authorSignals = signals?.author_signals && typeof signals.author_signals === 'object' ? signals.author_signals : {};
        const userCampus = String(signals?.campus || '').toUpperCase();

        const filteredRows = (Array.isArray(rows) ? rows : []).filter((r) => {
          if (!r || typeof r !== 'object') return false;
          if (r.deleted_at != null) return false;
          if (r.status && r.status !== 'published') return false;
          if (r.scheduled_for && Date.parse(r.scheduled_for) > nowMs) return false;
          if (r.id && hiddenSet.has(String(r.id))) return false;
          if (r.author_id && blockedSet.has(String(r.author_id))) return false;
          return true;
        });

        items = filteredRows.map((r) => {
          const authorHandle = String(r.author_handle || r.author?.handle || '').replace(/^@+/, '').toLowerCase();
          const marketRow = Array.isArray(r.market) ? r.market[0] : r.market;
          const kzVolume = Number(r.kz_volume ?? marketRow?.volume_kz ?? 0);
          let affinity = 1.0;
          if (signals) {
            const topicKey = String(r.topic || r.community_slug || '').trim().toLowerCase();
            const sig = authorHandle ? authorSignals[authorHandle] : null;
            const isFollowing = authorHandle ? followingSet.has(authorHandle) : false;
            const campusMatch = Boolean(userCampus && userCampus !== 'ALL' && String(r.campus || '').toUpperCase() === userCampus);
            const interestOverlap = topicKey && interestSet.has(topicKey) ? 1.0 : 0.0;
            const topicWeight = topicKey && typeof topicWeights[topicKey] === 'number' ? Number(topicWeights[topicKey]) : 0.0;
            affinity = computeAffinityV16({
              isFollowing,
              campusMatch,
              interestOverlap,
              authorDwellSecs: sig?.dwell_ms ? Number(sig.dwell_ms) / 1000 : 0,
              authorSkips: Number(sig?.skips || 0),
              authorEngagements: Number(sig?.engagements || 0),
              topicWeight,
            });
          }
          const createdTs = Date.parse(r.published_at || r.created_at || '');
          const ageHours = Number.isFinite(createdTs) ? Math.max(0.1, (nowMs - createdTs) / 3_600_000) : 1;
          const dwellSecs = typeof r.avg_dwell_ms === 'number' && Number.isFinite(r.avg_dwell_ms)
            ? r.avg_dwell_ms / 1000
            : 3.0;
          return {
            id: r.id,
            authorId: r.author_id,
            authorKey: r.author_id,
            ...(authorHandle ? { authorHandle } : {}),
            likes: Number(r.likes_count || 0),
            replies: Number(r.replies_count || 0),
            authorReplies: Number(r.author_replies_count || 0),
            reposts: Number(r.reposts_count || 0),
            quotes: Number(r.quotes_count || 0),
            bookmarks: Number(r.bookmarks_count || 0),
            views: Number(r.views_count || 0),
            dwellSecs,
            kzVolume,
            ageHours,
            affinity,
            negSignals: Number(r.neg_signals || 0),
            skips: Number(r.skips_count || 0),
            isFreshExplore: Number(r.views_count || 0) < 50,
          };
        });
      }
      return sendJson(req, res, 200, {
        engineVersion: getEngineVersion(),
        ranked: rankForYou(items || []),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/feed/reels') {
      const body = await readJsonBody(req);
      return sendJson(req, res, 200, { engineVersion: getEngineVersion(), ranked: rankReels(body.items || []) });
    }

    if (req.method === 'POST' && url.pathname === '/v1/feed/stories') {
      const body = await readJsonBody(req);
      return sendJson(req, res, 200, { engineVersion: getEngineVersion(), ranked: rankStories(body.items || []) });
    }

    if (req.method === 'POST' && url.pathname === '/v1/feed/squads') {
      const body = await readJsonBody(req);
      return sendJson(req, res, 200, { engineVersion: getEngineVersion(), ranked: rankSquads(body.items || []) });
    }

    if (req.method === 'POST' && url.pathname === '/v1/market/quote') {
      const body = await readJsonBody(req);
      return sendJson(req, res, 200, { engineVersion: getEngineVersion(), quote: quoteBundle(body) });
    }

    if (req.method === 'GET' && url.pathname.startsWith('/v1/market/')) {
      const postId = decodeURIComponent(url.pathname.slice('/v1/market/'.length)).trim();
      const token = (req.headers.authorization || '').startsWith('Bearer ') ? (req.headers.authorization || '').slice(7).trim() : '';
      const rpc = await callSupabaseRpc('fetch_post_market', { p_post_id: postId }, token || undefined);
      return sendRpcResult(req, res, rpc, 'Could not load market details.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/market/trade') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const side = String(body.side || '').toLowerCase();
      const rpc = await callSupabaseRpc(
        'execute_kz_trade_v2',
        {
          p_post_id: body.postId || body.p_post_id,
          p_side: side,
          p_amount_kz: side === 'buy' ? Number(body.kzAmount ?? body.amountKz ?? 0) : null,
          p_shares_to_sell: side === 'sell' ? Number(body.shares ?? body.sharesToSell ?? 0) : null,
          p_idempotency_key: body.idempotencyKey || `api-${auth.user.id}-${Date.now()}`,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not complete trade.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/claim-daily') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('claim_daily_kz_reward', {}, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not claim daily reward.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/polls/vote') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('toggle_poll_vote', { p_post_id: body.postId, p_option_id: body.optionId }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not submit vote.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/engagements/toggle') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'toggle_post_engagement',
        {
          p_post_id: body.postId,
          p_kind: body.kind,
          p_note: body.note ?? null,
        },
        auth.token,
      );
      if (rpc?.ok) rankingSignalsCache.delete(String(auth.user.id));
      return sendRpcResult(req, res, rpc, 'Could not update engagement.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/squads/vote') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('set_squad_vote', { p_post_id: body.postId, p_direction: Number(body.direction) }, auth.token);
      if (rpc?.ok) rankingSignalsCache.delete(String(auth.user.id));
      return sendRpcResult(req, res, rpc, 'Could not record vote.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/vibe/join') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'join_vibe_queue',
        {
          p_mode: body.mode === 'voice' ? 'voice' : 'video',
          p_campus: body.campus || 'ALL',
          p_topic: body.topic || 'Any',
          p_verified_only: Boolean(body.verifiedOnly ?? body.verified_only ?? false),
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not join VibeMatch right now.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/vibe/heartbeat') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('heartbeat_vibe_queue', {}, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not refresh VibeMatch queue.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/vibe/leave') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('leave_vibe_queue', {}, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not leave VibeMatch queue.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/vibe/end') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const sessionId = String(body.sessionId || body.p_session_id || '').trim();
      if (!isUuid(sessionId)) {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid VibeMatch session.' });
      }
      const rpc = await callSupabaseRpc(
        'end_vibe_session',
        { p_session_id: sessionId, p_reason: String(body.reason || 'ended') },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not end VibeMatch session.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/vibe/message') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const sessionId = String(body.sessionId || body.p_session_id || '').trim();
      const text = String(body.body || body.text || '').trim();
      if (!isUuid(sessionId) || !text) {
        return sendJson(req, res, 400, { ok: false, error: 'Enter a valid message.' });
      }
      const rpc = await callSupabaseRpc(
        'send_vibe_message',
        { p_session_id: sessionId, p_body: text },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not send message.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/vibe/report') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const sessionId = String(body.sessionId || body.p_session_id || '').trim();
      if (!isUuid(sessionId)) {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid VibeMatch session.' });
      }
      const rpc = await callSupabaseRpc(
        'report_vibe_session',
        { p_session_id: sessionId, p_reason: String(body.reason || 'inappropriate') },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not submit report.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/chat/dm') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('start_or_get_dm', { p_other_user_id: body.otherUserId }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not open conversation.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/chat/status') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'mark_conversation_status',
        { p_conversation_id: body.conversationId, p_status: body.status || 'seen' },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update conversation status.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/communities') {
      const q = (url.searchParams.get('q') || '').trim().toLowerCase();
      const rows = await fetchSupabaseTable('communities', 'order=members_count.desc&limit=50');
      const filtered = q
        ? rows.filter((c) => `${c.slug} ${c.name} ${c.description}`.toLowerCase().includes(q))
        : rows;
      return sendJson(req, res, 200, { ok: true, communities: filtered });
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'create_community',
        {
          p_slug: body.slug,
          p_name: body.name,
          p_description: body.description || '',
          p_campus: body.campus || 'ALL',
          p_accent_color: body.accentColor || '#FF4F04',
          p_icon_url: body.iconUrl || null,
          p_banner_url: body.bannerUrl || null,
          p_rules: Array.isArray(body.rules) ? body.rules : [],
          p_is_private: Boolean(body.isPrivate),
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not create community.');
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/communities') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'update_community',
        {
          p_slug: body.slug,
          p_name: body.name,
          p_description: body.description,
          p_icon_url: body.iconUrl ?? null,
          p_banner_url: body.bannerUrl ?? null,
          p_rules: Array.isArray(body.rules) ? body.rules : null,
          p_is_private: typeof body.isPrivate === 'boolean' ? body.isPrivate : null,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update community.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/join') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('join_community', { p_slug: body.slug }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not join community.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/leave') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('leave_community', { p_slug: body.slug }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not leave community.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/groups/discover') {
      const q = (url.searchParams.get('q') || '').trim().toLowerCase();
      const token = (req.headers.authorization || '').startsWith('Bearer ') ? (req.headers.authorization || '').slice(7).trim() : '';
      const rows = await fetchSupabaseTable(
        'conversations',
        'kind=eq.group&is_public=eq.true&order=members_count.desc&limit=40',
        token,
      );
      const filtered = q
        ? rows.filter((g) => `${g.title} ${g.description} ${g.invite_code || ''}`.toLowerCase().includes(q))
        : rows;
      return sendJson(req, res, 200, { ok: true, groups: filtered });
    }

    if (req.method === 'POST' && url.pathname === '/v1/groups') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'create_group_chat',
        {
          p_title: body.title,
          p_description: body.description || '',
          p_rules: Array.isArray(body.rules) ? body.rules : [],
          p_avatar_url: body.avatarUrl || null,
          p_banner_url: body.bannerUrl || null,
          p_accent_color: body.accentColor || '#FF4F04',
          p_is_public: body.isPublic !== false,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not create group.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/groups/join') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'join_group_chat',
        {
          p_conversation_id: body.conversationId || null,
          p_invite_code: body.inviteCode || null,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not join group.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/groups/leave') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('leave_group_chat', { p_conversation_id: body.conversationId }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not leave group.');
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/groups') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'update_group_chat',
        {
          p_conversation_id: body.conversationId,
          p_title: body.title,
          p_description: body.description,
          p_rules: Array.isArray(body.rules) ? body.rules : null,
          p_avatar_url: body.avatarUrl ?? null,
          p_banner_url: body.bannerUrl ?? null,
          p_is_public: typeof body.isPublic === 'boolean' ? body.isPublic : null,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update group.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/communities/members') {
      const slug = url.searchParams.get('slug') || '';
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 60)));
      const token = (req.headers.authorization || '').startsWith('Bearer ') ? (req.headers.authorization || '').slice(7).trim() : '';
      const rpc = await callSupabaseRpc('list_community_members', { p_slug: slug, p_limit: limit }, token || undefined);
      return sendRpcResult(req, res, rpc, 'Could not load community members.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/role') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'set_community_member_role',
        {
          p_slug: body.slug,
          p_target_user_id: body.targetUserId || body.userId,
          p_role: body.role,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update member role.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/communities/flairs') {
      const slug = (url.searchParams.get('slug') || '').trim();
      if (!slug) return sendJson(req, res, 400, { ok: false, error: 'slug is required.' });
      const token = (req.headers.authorization || '').startsWith('Bearer ') ? (req.headers.authorization || '').slice(7).trim() : '';
      const rpc = await callSupabaseRpc('list_community_flairs', { p_community_slug: slug }, token || undefined);
      return sendRpcResult(req, res, rpc, 'Could not load community tags.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/flairs') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'create_community_flair',
        {
          p_community_slug: body.slug || body.communitySlug,
          p_name: body.name,
          p_bg_color: body.bgColor || body.bg_color || '#FF4F04',
          p_text_color: body.textColor || body.text_color || '#FFFFFF',
          p_emoji: body.emoji ?? null,
          p_mod_only: Boolean(body.modOnly ?? body.mod_only),
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not create tag.');
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/communities/flairs') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const flairId = body.id || body.flairId || body.flair_id;
      if (!flairId) return sendJson(req, res, 400, { ok: false, error: 'Tag id is required.' });
      const rpc = await callSupabaseRpc(
        'update_community_flair',
        {
          p_flair_id: flairId,
          p_name: body.name ?? null,
          p_bg_color: body.bgColor ?? body.bg_color ?? null,
          p_text_color: body.textColor ?? body.text_color ?? null,
          p_emoji: body.emoji ?? null,
          p_mod_only: typeof (body.modOnly ?? body.mod_only) === 'boolean' ? Boolean(body.modOnly ?? body.mod_only) : null,
          p_sort_order: typeof (body.sortOrder ?? body.sort_order) === 'number' ? Number(body.sortOrder ?? body.sort_order) : null,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update tag.');
    }

    if (req.method === 'DELETE' && url.pathname === '/v1/communities/flairs') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const flairId = (url.searchParams.get('id') || body.id || body.flairId || '').trim();
      if (!flairId) return sendJson(req, res, 400, { ok: false, error: 'Tag id is required.' });
      const rpc = await callSupabaseRpc('delete_community_flair', { p_flair_id: flairId }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not delete tag.');
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/communities/flair-settings') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'set_community_flair_settings',
        {
          p_community_slug: body.slug || body.communitySlug,
          p_require_post_flair: Boolean(body.requirePostFlair ?? body.require_post_flair),
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update tag settings.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/groups/members') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const conversationId = url.searchParams.get('conversationId') || url.searchParams.get('id') || '';
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 60)));
      const rpc = await callSupabaseRpc('list_group_members', { p_conversation_id: conversationId, p_limit: limit }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not load group members.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/groups/role') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'set_group_member_role',
        {
          p_conversation_id: body.conversationId,
          p_target_user_id: body.targetUserId || body.userId,
          p_role: body.role,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update member role.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/notifications/read') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req).catch(() => ({}));
      const rpc = await callSupabaseRpc(
        'mark_notifications_read',
        { p_notification_id: body.notificationId || body.id || null },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not mark notifications as read.');
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/profile') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const updated = await updateProfile({
        id: auth.user.id,
        fields: {
          display_name: body.displayName ?? body.display_name,
          handle: body.handle,
          bio: body.bio,
          campus: body.campus,
          department: body.department,
          academic_level: body.academicLevel ?? body.academic_level,
          location: body.location,
          website: body.website,
          gender: body.gender,
          avatar_url: body.avatarUrl ?? body.avatar_url,
          banner_url: body.bannerUrl ?? body.banner_url,
          avatar_shape: body.avatarShape ?? body.avatar_shape,
          pass_finish: body.passFinish ?? body.pass_finish,
          ai_preferences: body.aiPreferences ?? body.ai_preferences,
          notification_preferences: body.notificationPreferences ?? body.notification_preferences,
          data_saver: body.dataSaver ?? body.data_saver,
          theme_mode: body.themeMode ?? body.theme_mode,
        },
        userBearerToken: auth.token,
      });
      if (!updated.ok) {
        return sendJson(req, res, updated.status || 400, {
          ok: false,
          error: sanitizeUserError(updated.error, 'Could not update profile.'),
        });
      }
      return sendJson(req, res, 200, updated);
    }

    const passMatch = req.method === 'GET' ? url.pathname.match(/^\/v1\/pass\/([^/]+)$/) : null;
    if (passMatch) {
      let decodedCode = '';
      try {
        decodedCode = decodeURIComponent(passMatch[1]);
      } catch {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid Kruz Pass code' });
      }
      const resolved = await resolveKruzPass(decodedCode);
      if (!resolved.ok) {
        return sendJson(req, res, resolved.status || 404, {
          ok: false,
          error: resolved.error || 'Kruz Pass not found',
        });
      }
      return sendJson(req, res, 200, { ok: true, profile: resolved.profile });
    }

    if (req.method === 'GET' && url.pathname === '/v1/onboarding/suggestions') {
      const limitSquads = Math.min(30, Math.max(1, Number(url.searchParams.get('limitSquads') || 12)));
      const limitCreators = Math.min(50, Math.max(1, Number(url.searchParams.get('limitCreators') || 12)));
      const bearer = String(req.headers.authorization || '').startsWith('Bearer ')
        ? String(req.headers.authorization).slice(7).trim()
        : '';
      const rpc = await callSupabaseRpc(
        'get_onboarding_suggestions',
        { p_limit_squads: limitSquads, p_limit_creators: limitCreators },
        bearer || undefined,
      );
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load suggestions', squads: [], creators: [] });
      }
      return sendJson(req, res, 200, {
        ok: true,
        squads: Array.isArray(rpc.data.squads) ? rpc.data.squads : [],
        creators: Array.isArray(rpc.data.creators) ? rpc.data.creators : [],
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/creators/suggested') {
      const limit = Math.min(50, Math.max(1, Number(url.searchParams.get('limit') || 12)));
      const bearer = String(req.headers.authorization || '').startsWith('Bearer ')
        ? String(req.headers.authorization).slice(7).trim()
        : '';
      const rpc = await callSupabaseRpc('get_suggested_creators', { p_limit: limit }, bearer || undefined);
      if (!rpc.ok || !Array.isArray(rpc.data)) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load creators', creators: [] });
      }
      return sendJson(req, res, 200, { ok: true, creators: rpc.data });
    }

    if (req.method === 'POST' && url.pathname === '/v1/auth/signup') {
      const body = await readJsonBody(req);
      const email = String(body.email || '').trim().toLowerCase();
      const password = String(body.password || '');
      const metadata = body.data && typeof body.data === 'object' ? body.data : {};
      const redirectTo = String(body.redirectTo || PUBLIC_APP_URL).trim();
      if (!email || !email.includes('@') || password.length < 8) {
        return sendJson(req, res, 400, { ok: false, error: 'Enter a valid email and 8+ character password.' });
      }
      if (hasServiceRoleKey()) {
        const created = await createAuthUserAdmin({ email, password, metadata });
        if (!created.ok) {
          return sendJson(req, res, created.status || 400, {
            ok: false,
            error: sanitizeUserError(created.error, 'Could not create account.'),
          });
        }
        let login = await signInWithPassword(email, password);
        if (!login.ok || !login.data?.access_token) {
          await new Promise((r) => setTimeout(r, 300));
          login = await signInWithPassword(email, password);
        }
        if (login.ok && login.data?.access_token) {
          return sendJson(req, res, 200, { ok: true, ...login.data });
        }
        return sendJson(req, res, 200, { ok: true, user: created.data });
      }
      const signup = await signUpWithPassword(email, password, metadata, redirectTo);
      if (!signup.ok) {
        return sendJson(req, res, signup.status || 400, { ok: false, error: sanitizeUserError(signup.error, 'Could not create account.') });
      }
      return sendJson(req, res, 200, { ok: true, ...signup.data });
    }

    if (req.method === 'POST' && url.pathname === '/v1/auth/login') {
      const body = await readJsonBody(req);
      const email = String(body.email || '').trim();
      const password = String(body.password || '');
      if (!email || !password) {
        return sendJson(req, res, 400, { ok: false, error: 'Email and password are required.' });
      }
      const login = await signInWithPassword(email, password);
      if (!login.ok) {
        return sendJson(req, res, login.status || 401, { ok: false, error: sanitizeUserError(login.error, 'Incorrect email or password.') });
      }
      return sendJson(req, res, 200, { ok: true, ...login.data });
    }

    if (req.method === 'POST' && url.pathname === '/v1/auth/forgot-password') {
      const body = await readJsonBody(req);
      const identifier = String(body.identifier || body.email || body.username || '').trim();
      if (!identifier || identifier.length < 3 || identifier.length > 160) {
        return sendJson(req, res, 400, { ok: false, error: 'Enter your account email or @username.' });
      }
      const ipKey = String(req.headers['x-forwarded-for'] || req.socket?.remoteAddress || 'anon').split(',')[0].trim();
      const rlKey = `fp:${ipKey}:${identifier.toLowerCase()}`;
      if (!globalThis.__kruzForgotRl) globalThis.__kruzForgotRl = new Map();
      const rlNow = Date.now();
      const rlRec = globalThis.__kruzForgotRl.get(rlKey);
      if (rlRec && rlNow - rlRec.start < 15 * 60_000) {
        if (rlRec.count >= 5) {
          return sendJson(req, res, 429, { ok: false, error: 'Too many reset requests. Please wait a few minutes and try again.' });
        }
        rlRec.count += 1;
      } else {
        globalThis.__kruzForgotRl.set(rlKey, { start: rlNow, count: 1 });
        if (globalThis.__kruzForgotRl.size > 2000) globalThis.__kruzForgotRl.clear();
      }

      const redirectTo = 'https://app.kruzsocial.xyz?reset_password=1';
      const { email, handle } = await findProfileEmailByIdentifierAdmin(identifier);
      if (!email || !email.includes('@')) {
        // Non-enumerating safe response
        return sendJson(req, res, 200, { ok: true, message: 'If an account matches, a password reset link has been sent.' });
      }

      if (process.env.RESEND_API_KEY) {
        const linkRes = await generateRecoveryLinkAdmin(email, redirectTo);
        if (linkRes.ok && linkRes.actionLink) {
          const mailRes = await sendPasswordResetEmail({ to: email, resetUrl: linkRes.actionLink, handle });
          if (mailRes.ok) {
            return sendJson(req, res, 200, { ok: true, message: 'Password reset link sent. Check your inbox and spam folder.' });
          }
          console.error('[forgot-password] Resend error:', mailRes.error);
        }
      }

      const supaRes = await triggerSupabaseRecover(email, redirectTo);
      if (!supaRes.ok) {
        const errText = String(supaRes.error || '');
        if (/535|badcredentials|username and password not accepted|smtp/i.test(errText)) {
          console.error('[forgot-password] SMTP credentials rejected:', errText);
          return sendJson(req, res, 503, {
            ok: false,
            error: 'Password reset email is temporarily unavailable while our mail server is updated. Please try signing in with Google or try again shortly.',
          });
        }
        return sendJson(req, res, supaRes.status || 500, {
          ok: false,
          error: sanitizeUserError(supaRes.error, 'Could not send reset link right now.'),
        });
      }
      return sendJson(req, res, 200, { ok: true, message: 'Password reset link sent. Check your inbox and spam folder.' });
    }

    const campusLogoMatch = (req.method === 'GET' || req.method === 'HEAD') ? url.pathname.match(/^\/v1\/campus-logo\/([A-Za-z0-9_-]{2,24})$/) : null;
    if (campusLogoMatch) {
      const isHead = req.method === 'HEAD';
      const code = campusLogoMatch[1].toUpperCase();
      if (!globalThis.__kruzCampusLogoCache) globalThis.__kruzCampusLogoCache = new Map();
      const cached = globalThis.__kruzCampusLogoCache.get(code);
      if (cached && (cached.local || Date.now() - cached.ts < 86_400_000)) {
        res.writeHead(200, {
          'Content-Type': cached.contentType,
          'Content-Length': String(cached.buf.length),
          'Cache-Control': cached.local ? 'public, max-age=2592000' : 'public, max-age=604800',
          'Access-Control-Allow-Origin': '*',
        });
        return res.end(isHead ? undefined : cached.buf);
      }
      // Prefer bundled visually-verified local PNG crest (zero upstream 429s or broken hosts)
      try {
        const localDir = path.join(path.dirname(fileURLToPath(import.meta.url)), 'campus-logos');
        const localPath = path.join(localDir, `${code}.png`);
        if (localPath.startsWith(localDir + path.sep) && fs.existsSync(localPath)) {
          const buf = fs.readFileSync(localPath);
          if (buf.length > 0) {
            if (globalThis.__kruzCampusLogoCache.size > 200) globalThis.__kruzCampusLogoCache.clear();
            globalThis.__kruzCampusLogoCache.set(code, { buf, contentType: 'image/png', ts: Date.now(), local: true });
            res.writeHead(200, {
              'Content-Type': 'image/png',
              'Content-Length': String(buf.length),
              'Cache-Control': 'public, max-age=2592000',
              'Access-Control-Allow-Origin': '*',
            });
            return res.end(isHead ? undefined : buf);
          }
        }
      } catch {
        // fall through to URL map fallback
      }
      if (!globalThis.__kruzCampusLogoMap) {
        try {
          const mapPath = path.join(path.dirname(fileURLToPath(import.meta.url)), 'campusLogoMap.json');
          globalThis.__kruzCampusLogoMap = JSON.parse(fs.readFileSync(mapPath, 'utf8'));
        } catch {
          globalThis.__kruzCampusLogoMap = {};
        }
      }
      const targetUrl = globalThis.__kruzCampusLogoMap[code];
      if (!targetUrl || targetUrl.startsWith('/campus-logos/')) {
        res.writeHead(404, { 'Content-Type': 'text/plain', 'Cache-Control': 'public, max-age=3600' });
        return res.end(isHead ? undefined : 'Not found');
      }
      try {
        const imgRes = await fetch(targetUrl, {
          headers: { 'User-Agent': 'KruzApp/1.0 (+https://kruzsocial.xyz)' },
          signal: AbortSignal.timeout(8000),
        });
        if (!imgRes.ok) {
          res.writeHead(404, { 'Content-Type': 'text/plain' });
          return res.end(isHead ? undefined : 'Upstream unavailable');
        }
        const contentType = imgRes.headers.get('content-type') || 'image/png';
        const buf = Buffer.from(await imgRes.arrayBuffer());
        if (buf.length > 0 && buf.length <= 2 * 1024 * 1024) {
          if (globalThis.__kruzCampusLogoCache.size > 200) globalThis.__kruzCampusLogoCache.clear();
          globalThis.__kruzCampusLogoCache.set(code, { buf, contentType, ts: Date.now(), local: false });
        }
        res.writeHead(200, {
          'Content-Type': contentType,
          'Content-Length': String(buf.length),
          'Cache-Control': 'public, max-age=604800',
          'Access-Control-Allow-Origin': '*',
        });
        return res.end(isHead ? undefined : buf);
      } catch {
        res.writeHead(404, { 'Content-Type': 'text/plain' });
        return res.end('Fetch failed');
      }
    }

    if (req.method === 'POST' && (url.pathname === '/v1/auth/phone-signup' || url.pathname === '/api/auth/phone-signup')) {
      const body = await readJsonBody(req);
      const countryCode = String(body.country_code || body.countryCode || 'NG').trim().toUpperCase().slice(0, 4);
      const dialCode = String(body.dial_code || body.dialCode || '+234').trim();
      const phoneE164 = normalizePhoneE164(body.phone || body.phone_e164 || '', dialCode);
      const optionalEmail = String(body.email || '').trim().toLowerCase();
      const password = String(body.password || '');
      const metadata = body.data && typeof body.data === 'object' ? body.data : {};

      if (!phoneE164) {
        return sendJson(req, res, 400, { ok: false, error: 'Enter a valid phone number.' });
      }
      if (!optionalEmail || !/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(optionalEmail)) {
        return sendJson(req, res, 400, { ok: false, error: 'Enter a valid email address.' });
      }
      if (password.length < 8) {
        return sendJson(req, res, 400, { ok: false, error: 'Password must be at least 8 characters.' });
      }

      const phoneHash = hashPhoneE164(phoneE164);
      const existingRows = await fetchServiceTable(
        'user_phone_identities',
        `phone_hash=eq.${encodeURIComponent(phoneHash)}&select=user_id&limit=1`,
      );
      if (Array.isArray(existingRows) && existingRows.length > 0) {
        return sendJson(req, res, 409, {
          ok: false,
          error: 'This phone number is already linked to another Kruz account.',
        });
      }

      if (metadata.handle) {
        const handleCheck = await checkHandleWithDynamicNotability(
          String(metadata.handle),
          optionalEmail,
          phoneE164,
        );
        if (handleCheck.ok && handleCheck.data && handleCheck.data.available === false) {
          return sendJson(req, res, handleCheck.data.reason === 'invalid' ? 400 : 409, {
            ok: false,
            reason: handleCheck.data.reason || 'taken',
            error: handleCheck.data.message || 'This username is not available. Please choose another.',
          });
        }
      }

      const authEmail = optionalEmail;
      const created = await createAuthUserAdmin({
        email: authEmail,
        password,
        metadata: {
          ...metadata,
          phone_e164: phoneE164,
          country_code: countryCode,
          signup_method: 'phone',
          contact_email: optionalEmail,
        },
      });
      if (!created.ok) {
        return sendJson(req, res, created.status || 400, {
          ok: false,
          error: sanitizeUserError(created.error, 'Could not create your account. Please try again.'),
        });
      }

      let login = await signInWithPassword(authEmail, password);
      if (!login.ok || !login.data?.access_token) {
        await new Promise((r) => setTimeout(r, 300));
        login = await signInWithPassword(authEmail, password);
      }
      if (!login.ok || !login.data?.access_token) {
        return sendJson(req, res, 200, {
          ok: true,
          user: created.data,
          phone_e164: phoneE164,
        });
      }

      // Register phone hash & trigger real-time "contact joined" notifications
      await callSupabaseRpc(
        'register_user_phone',
        {
          p_phone_e164: phoneE164,
          p_country_code: countryCode,
          p_verified: false,
        },
        login.data.access_token,
      ).catch(() => {});

      return sendJson(req, res, 200, {
        ok: true,
        ...login.data,
        phone_e164: phoneE164,
      });
    }

    if (req.method === 'POST' && (url.pathname === '/v1/auth/phone-login' || url.pathname === '/api/auth/phone-login')) {
      const body = await readJsonBody(req);
      const dialCode = String(body.dial_code || body.dialCode || '+234').trim();
      const phoneE164 = normalizePhoneE164(body.phone || body.phone_e164 || '', dialCode);
      const password = String(body.password || '');

      if (!phoneE164 || !password) {
        return sendJson(req, res, 400, { ok: false, error: 'Phone number and password are required.' });
      }

      const candidates = [phoneSyntheticEmail(phoneE164)];
      try {
        const phoneHash = hashPhoneE164(phoneE164);
        const rows = await fetchServiceTable(
          'user_phone_identities',
          `phone_hash=eq.${encodeURIComponent(phoneHash)}&select=user_id&limit=1`,
        );
        const uid = Array.isArray(rows) && rows[0]?.user_id;
        if (uid) {
          const authUser = await getAuthUserByIdAdmin(uid);
          if (authUser?.email && !candidates.includes(authUser.email)) {
            candidates.unshift(authUser.email);
          }
        }
      } catch {
        // fall through to synthetic email login
      }

      for (const email of candidates) {
        const login = await signInWithPassword(email, password);
        if (login.ok) {
          return sendJson(req, res, 200, { ok: true, ...login.data });
        }
      }

      return sendJson(req, res, 401, {
        ok: false,
        error: 'Incorrect phone number or password.',
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/auth/register-session') {
      const authHeader = String(req.headers.authorization || '');
      const user = await verifyBearerUser(authHeader);
      if (!user) {
        return sendJson(req, res, 401, { ok: false, error: 'Authentication required' });
      }
      const body = await readJsonBody(req);
      const uaRaw = String(body.user_agent || req.headers['user-agent'] || '').slice(0, 360);
      const parsedUa = parseUserAgentSummary(uaRaw);
      const rawIp = getClientIp(req);
      const ipAddress = rawIp && rawIp !== 'unknown' && !/^(127\.|::1$|::ffff:127\.)/.test(rawIp) ? rawIp : null;
      const locationLabel =
        String(body.location_label || '').trim() ||
        resolveApproxLocationFromHeaders(req) ||
        null;
      const isNewLogin = body.is_new_login !== false;

      const rpc = await callSupabaseRpcWithToken(
        'register_login_session',
        {
          p_device_key: String(body.device_key || '').trim(),
          p_platform: String(body.platform || parsedUa.platform || 'unknown').trim().toLowerCase(),
          p_device_name: String(body.device_name || `${parsedUa.browser || 'Kruz'} on ${parsedUa.osName || 'device'}`).trim(),
          p_os_name: String(body.os_name || parsedUa.osName || '').trim(),
          p_os_version: String(body.os_version || parsedUa.osVersion || '').trim(),
          p_browser_or_app: String(body.browser_or_app || body.app_or_browser || parsedUa.browser || '').trim(),
          p_app_version: String(body.app_version || '').trim(),
          p_ip_address: ipAddress,
          p_location_label: locationLabel,
          p_user_agent: uaRaw || null,
          p_is_new_login: isNewLogin,
        },
        authHeader,
      );
      if (rpc.ok && isNewLogin) {
        void drainPushOutboxNow().catch(() => {});
      }
      return sendRpcResult(req, res, rpc, 'Could not register login session.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/auth/check-handle') {
      const rawHandle = url.searchParams.get('handle') || '';
      const emailParam = url.searchParams.get('email') || null;
      const phoneParam = url.searchParams.get('phone_e164') || url.searchParams.get('phone') || null;
      const rpc = await checkHandleWithDynamicNotability(rawHandle, emailParam, phoneParam);
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not check username availability' });
      }
      return sendJson(req, res, 200, { ok: true, ...rpc.data });
    }

    // ─── v81 Public Waitlist & Website Blog Routes ────────────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/waitlist/stats') {
      const rpc = await callSupabaseRpc('get_waitlist_public_stats', {});
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load waitlist stats' });
      }
      return sendJson(req, res, 200, { ok: true, ...rpc.data }, { 'Cache-Control': 'public, max-age=30, stale-while-revalidate=60' });
    }

    if (req.method === 'GET' && url.pathname === '/v1/waitlist/check') {
      const rawHandle = url.searchParams.get('handle') || '';
      const emailParam = url.searchParams.get('email') || null;
      const phoneParam = url.searchParams.get('phone_e164') || url.searchParams.get('phone') || null;
      const rpc = await checkHandleWithDynamicNotability(rawHandle, emailParam, phoneParam);
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not check username availability' });
      }
      return sendJson(req, res, 200, { ok: true, ...rpc.data });
    }

    if (req.method === 'POST' && url.pathname === '/v1/waitlist/reserve') {
      const body = await readJsonBody(req);
      const dialCode = String(body.dial_code || body.dialCode || '+234').trim();
      const phoneE164 = normalizePhoneE164(body.phone || body.phone_e164 || '', dialCode);
      if (!phoneE164) {
        return sendJson(req, res, 400, { ok: false, reason: 'invalid_phone', error: 'Please enter a valid phone number with country code.' });
      }
      const rawFinish = String(body.pass_finish ?? body.passFinish ?? 'flame').trim().toLowerCase();
      const passFinish = rawFinish === 'obsidian' || rawFinish === 'chalk' ? rawFinish : 'flame';
      const handleCheck = await checkHandleWithDynamicNotability(
        String(body.handle || ''),
        String(body.email || ''),
        phoneE164,
      );
      if (handleCheck.ok && handleCheck.data && handleCheck.data.available === false) {
        return sendJson(req, res, handleCheck.data.reason === 'invalid' ? 400 : 409, {
          ok: false,
          reason: handleCheck.data.reason || 'taken',
          error: handleCheck.data.message || 'This username is not available. Please choose another.',
        });
      }
      const rpc = await callSupabaseRpc('reserve_waitlist_username', {
        p_handle: handleCheck.data?.handle || String(body.handle || ''),
        p_email: String(body.email || ''),
        p_phone_e164: phoneE164,
        p_full_name: String(body.full_name ?? body.fullName ?? ''),
        p_campus: String(body.campus || 'ALL'),
        p_referred_by: body.referred_by ?? body.referredBy ?? null,
        p_pass_finish: passFinish,
      });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not reserve username right now.' });
      }
      return sendJson(req, res, rpc.data.ok === false ? 409 : 200, rpc.data);
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/waitlist/pass-finish') {
      const body = await readJsonBody(req);
      const dialCode = String(body.dial_code || body.dialCode || '+234').trim();
      const phoneE164 = normalizePhoneE164(body.phone || body.phone_e164 || '', dialCode);
      const email = String(body.email || '').trim().toLowerCase();
      const passFinish = String(body.pass_finish ?? body.passFinish ?? '').trim().toLowerCase();
      if (!email || !phoneE164) {
        return sendJson(req, res, 400, { ok: false, error: 'Email and phone number are required.' });
      }
      if (passFinish !== 'flame' && passFinish !== 'obsidian' && passFinish !== 'chalk') {
        return sendJson(req, res, 400, { ok: false, error: 'Pass finish must be flame, obsidian, or chalk.' });
      }
      const rpc = await callSupabaseRpc('update_waitlist_pass_finish', {
        p_email: email,
        p_phone_e164: phoneE164,
        p_pass_finish: passFinish,
      });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not update pass finish.' });
      }
      return sendJson(req, res, rpc.data.ok === false ? 404 : 200, rpc.data);
    }

    const waitlistPassMatch = url.pathname.match(/^\/v1\/waitlist\/pass\/([^/]+)$/);
    if (req.method === 'GET' && waitlistPassMatch) {
      const decodedCode = decodeURIComponent(waitlistPassMatch[1] || '').trim();
      if (!decodedCode) {
        return sendJson(req, res, 400, { ok: false, error: 'Missing Reserve Pass code.' });
      }
      const rpc = await callSupabaseRpc('resolve_waitlist_pass', { p_code: decodedCode });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not resolve Reserve Pass.' });
      }
      return sendJson(req, res, rpc.data.ok === false ? 404 : 200, rpc.data);
    }

    const waitlistInviteMatch = url.pathname.match(/^\/v1\/waitlist\/invite\/([^/]+)$/);
    if (req.method === 'GET' && waitlistInviteMatch) {
      const decodedCode = decodeURIComponent(waitlistInviteMatch[1] || '').trim();
      if (!decodedCode) {
        return sendJson(req, res, 400, { ok: false, error: 'Missing referral code.' });
      }
      const rpc = await callSupabaseRpc('get_waitlist_invite_progress', { p_code: decodedCode });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load invite progress.' });
      }
      return sendJson(req, res, rpc.data.ok === false ? 404 : 200, rpc.data);
    }

    if (req.method === 'GET' && url.pathname === '/v1/referrals/me') {
      const auth = await requireAuth(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('get_my_referral_summary', {}, auth.token);
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load referral summary.' });
      }
      return sendJson(req, res, 200, rpc.data);
    }

    if (req.method === 'POST' && url.pathname === '/v1/waitlist/lookup') {
      const body = await readJsonBody(req);
      const dialCode = String(body.dial_code || body.dialCode || '+234').trim();
      const phoneE164 = normalizePhoneE164(body.phone || body.phone_e164 || '', dialCode);
      if (!phoneE164 || !String(body.email || '').trim()) {
        return sendJson(req, res, 400, { ok: false, found: false, error: 'Enter both your email and phone number.' });
      }
      const rpc = await callSupabaseRpc('lookup_waitlist_reservation', {
        p_email: String(body.email || ''),
        p_phone_e164: phoneE164,
      });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not look up reservation.' });
      }
      return sendJson(req, res, 200, rpc.data);
    }

    if (req.method === 'GET' && url.pathname === '/v1/blog/posts') {
      const category = url.searchParams.get('category') || null;
      const query = url.searchParams.get('q') || null;
      const limit = Math.min(100, Math.max(1, Number(url.searchParams.get('limit') || 50)));
      const rpc = await callSupabaseRpc('list_published_blog_posts', {
        p_category: category,
        p_query: query,
        p_limit: limit,
      });
      if (!rpc.ok) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load blog posts', posts: [] });
      }
      return sendJson(req, res, 200, { ok: true, posts: Array.isArray(rpc.data) ? rpc.data : [] }, { 'Cache-Control': 'public, max-age=30, stale-while-revalidate=60' });
    }

    if (req.method === 'GET' && url.pathname === '/v1/blog/post') {
      const slug = (url.searchParams.get('slug') || '').trim();
      if (!slug) return sendJson(req, res, 400, { ok: false, error: 'Missing slug.' });
      const rpc = await callSupabaseRpc('get_published_blog_post', { p_slug: slug });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load article.' });
      }
      return sendJson(req, res, rpc.data.ok === false ? 404 : 200, rpc.data, rpc.data.ok === false ? {} : { 'Cache-Control': 'public, max-age=30, stale-while-revalidate=60' });
    }

    // ─── v87 Public Careers (Job Postings & Applications) Routes ──────────────
    if (req.method === 'GET' && url.pathname === '/v1/jobs') {
      const team = url.searchParams.get('team') || null;
      const workMode = url.searchParams.get('work_mode') || null;
      const q = url.searchParams.get('q') || null;
      const limit = Math.min(100, Math.max(1, Number(url.searchParams.get('limit') || 60)));
      const rpc = await callSupabaseRpc('list_open_job_postings', {
        p_team: team,
        p_work_mode: workMode,
        p_query: q,
        p_limit: limit,
      });
      if (!rpc.ok) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load open roles.', jobs: [] });
      }
      return sendJson(req, res, 200, { ok: true, jobs: Array.isArray(rpc.data) ? rpc.data : [] });
    }

    const jobDetailMatch = url.pathname.match(/^\/v1\/jobs\/([^/]+)$/);
    if (req.method === 'GET' && jobDetailMatch && jobDetailMatch[1] !== 'apply') {
      const slug = decodeURIComponent(jobDetailMatch[1] || '').trim();
      if (!slug) return sendJson(req, res, 400, { ok: false, error: 'Missing role slug.' });
      const rpc = await callSupabaseRpc('get_open_job_posting', { p_slug: slug });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not load role.' });
      }
      return sendJson(req, res, rpc.data.ok === false ? 404 : 200, rpc.data);
    }

    if (req.method === 'POST' && url.pathname === '/v1/jobs/apply') {
      const body = await readJsonBody(req, 15 * 1024 * 1024);
      const jobId = String(body.job_id ?? body.jobId ?? '').trim();
      if (!isUuid(jobId)) {
        return sendJson(req, res, 400, { ok: false, error: 'Please select a valid open role.' });
      }

      const dialCode = String(body.dial_code || body.dialCode || '+234').trim();
      const rawPhone = String(body.phone_e164 ?? body.phone ?? '').trim();
      const phoneE164 = rawPhone ? normalizePhoneE164(rawPhone, dialCode) : null;
      if (rawPhone && !phoneE164) {
        return sendJson(req, res, 400, { ok: false, error: 'Please enter a valid phone number with country code.' });
      }

      let resumeStoragePath = null;
      let resumeFilename = null;
      let resumeMimeType = null;
      let resumeSizeBytes = null;

      const resumeFile = body.resume_file && typeof body.resume_file === 'object' ? body.resume_file : null;
      if (resumeFile && resumeFile.dataUrl) {
        const rawData = String(resumeFile.dataUrl || '').trim();
        const rawName = String(resumeFile.filename || 'resume.pdf').trim();
        const match = rawData.match(/^data:([^;]+);base64,([A-Za-z0-9+/=\s]+)$/);
        if (!match) {
          return sendJson(req, res, 400, { ok: false, error: 'Invalid resume file encoding.' });
        }
        const mime = match[1].toLowerCase().trim();
        const ALLOWED_RESUME_MIMES = new Map([
          ['application/pdf', 'pdf'],
          ['application/msword', 'doc'],
          ['application/vnd.openxmlformats-officedocument.wordprocessingml.document', 'docx'],
        ]);
        const ext = ALLOWED_RESUME_MIMES.get(mime);
        if (!ext) {
          return sendJson(req, res, 400, { ok: false, error: 'Resume must be a PDF, DOC, or DOCX file.' });
        }
        const buf = Buffer.from(match[2].replace(/\s+/g, ''), 'base64');
        if (!buf.length || buf.length > 10 * 1024 * 1024) {
          return sendJson(req, res, 400, { ok: false, error: 'Resume file must be under 10 MB.' });
        }
        const safeStem = rawName.replace(/\.[^.]+$/, '').toLowerCase().replace(/[^a-z0-9_-]+/g, '-').slice(0, 48) || 'resume';
        const objectPath = `applications/${jobId}/${Date.now()}-${safeStem}-${crypto.randomBytes(4).toString('hex')}.${ext}`;
        const upload = await uploadStorageObjectAdmin({
          bucket: 'kruz-resumes',
          objectPath,
          buffer: buf,
          contentType: mime,
        });
        if (!upload.ok) {
          return sendJson(req, res, upload.status || 500, { ok: false, error: sanitizeUserError(upload.error, 'Could not upload resume. You can paste a resume link instead.') });
        }
        resumeStoragePath = upload.path;
        resumeFilename = rawName.slice(0, 180);
        resumeMimeType = mime;
        resumeSizeBytes = buf.length;
      }

      const rpc = await callSupabaseRpc('submit_job_application', {
        p_job_id: jobId,
        p_full_name: String(body.full_name ?? body.fullName ?? ''),
        p_email: String(body.email || ''),
        p_phone_e164: phoneE164,
        p_location: String(body.location || ''),
        p_linkedin_url: body.linkedin_url ?? body.linkedinUrl ?? null,
        p_portfolio_url: body.portfolio_url ?? body.portfolioUrl ?? null,
        p_github_url: body.github_url ?? body.githubUrl ?? null,
        p_resume_url: body.resume_url ?? body.resumeUrl ?? null,
        p_resume_storage_path: resumeStoragePath,
        p_resume_filename: resumeFilename,
        p_resume_mime_type: resumeMimeType,
        p_resume_size_bytes: resumeSizeBytes,
        p_years_experience: String(body.years_experience ?? body.yearsExperience ?? ''),
        p_availability: String(body.availability || ''),
        p_salary_expectation: String(body.salary_expectation ?? body.salaryExpectation ?? ''),
        p_cover_letter: String(body.cover_letter ?? body.coverLetter ?? ''),
        p_answers: body.answers && typeof body.answers === 'object' ? body.answers : {},
        p_source: String(body.source || 'website'),
      });
      if (!rpc.ok || !rpc.data) {
        if (resumeStoragePath) {
          await deleteStorageObjectAdmin({ bucket: 'kruz-resumes', objectPath: resumeStoragePath }).catch(() => {});
        }
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not submit application right now.' });
      }
      if (rpc.data.ok === false) {
        if (resumeStoragePath) {
          await deleteStorageObjectAdmin({ bucket: 'kruz-resumes', objectPath: resumeStoragePath }).catch(() => {});
        }
        const statusCode = rpc.data.reason === 'duplicate' ? 409 : 400;
        return sendJson(req, res, statusCode, rpc.data);
      }
      return sendJson(req, res, 200, rpc.data);
    }

    if (req.method === 'GET' && url.pathname === '/v1/auth/suggest-handles') {
      const base = url.searchParams.get('base') || '';
      const exclude = url.searchParams.get('exclude') || null;
      const limit = Math.min(8, Math.max(1, Number(url.searchParams.get('limit') || 5)));
      const rpc = await callSupabaseRpc('suggest_available_handles', {
        p_base: base,
        p_exclude: exclude,
        p_limit: limit,
      });
      if (!rpc.ok || !Array.isArray(rpc.data)) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not suggest usernames', suggestions: [] });
      }
      return sendJson(req, res, 200, { ok: true, suggestions: rpc.data });
    }

    if (req.method === 'POST' && url.pathname === '/v1/auth/sync-profile') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const synced = await upsertProfile({
        id: auth.user.id,
        handle: body.handle || auth.user.email?.split('@')[0] || 'kruz_user',
        displayName: String(body.displayName || 'Kruz User').slice(0, 16),
        campus: body.campus || 'ALL',
        homeHub: body.homeHub || body.campus || 'Lagos',
        bio: body.bio,
        dob: body.dob,
        gender: body.gender,
        interests: body.interests,
        avatarUrl: body.avatarUrl,
        onboardingCompleted: body.onboardingCompleted === true || body.onboarding_completed === true,
        userBearerToken: auth.token,
      });
      if (!synced.ok) {
        return sendJson(req, res, synced.status || 400, {
          ok: false,
          error: sanitizeUserError(synced.error, 'Could not save profile.'),
        });
      }
      return sendJson(req, res, 200, synced);
    }

    if (req.method === 'GET' && url.pathname === '/v1/friends/mutual') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('list_mutual_friends', {}, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not load mutual friends.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/calls') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('list_my_calls', {}, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not load your calls.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/calls') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'create_call',
        {
          p_call_type: body.callType === 'video' ? 'video' : 'voice',
          p_title: body.title || '',
          p_invitee_ids: Array.isArray(body.inviteeIds) ? body.inviteeIds : [],
          p_scheduled_for: body.scheduledFor || null,
          p_conversation_id: body.conversationId || null,
        },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not start call.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/calls/invite') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'invite_to_call',
        { p_call_id: body.callId, p_invitee_id: body.inviteeId },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not invite user to call.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/calls/respond') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'respond_to_call',
        { p_call_id: body.callId, p_action: body.action },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not update call.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/calls/start-scheduled') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'start_scheduled_call',
        { p_call_id: body.callId || body.p_call_id },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not start scheduled call.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/calls/join-code') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'join_call_by_code',
        { p_invite_code: body.inviteCode || '' },
        auth.token,
      );
      return sendRpcResult(req, res, rpc, 'Could not join call with that code.');
    }

    // ─── Paystack Payments, Monetization & Payouts API ─────────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/payments/config') {
      return sendJson(req, res, 200, {
        ok: true,
        configured: isPaystackConfigured(),
        serviceRoleConfigured: hasServiceRoleKey(),
        publicKey: getPaystackPublicKey(),
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/push/health') {
      return sendJson(req, res, 200, getPushHealth());
    }

    if (req.method === 'POST' && url.pathname === '/v1/internal/push-dispatch') {
      const expected = String(process.env.KRUZ_PUSH_WEBHOOK_SECRET || '').trim();
      const provided = String(req.headers['x-kruz-webhook-secret'] || url.searchParams.get('secret') || '').trim();
      if (expected) {
        if (!timingSafeEqualStr(provided, expected)) {
          return sendJson(req, res, 401, { ok: false, error: 'Unauthorized' });
        }
      } else if (process.env.NODE_ENV === 'production') {
        return sendJson(req, res, 401, { ok: false, error: 'Unauthorized' });
      }
      void drainPushOutboxNow();
      return sendJson(req, res, 200, { ok: true, dispatched: true });
    }

    if (req.method === 'POST' && url.pathname === '/v1/push/test') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const result = await sendTestPushForUser(auth.user.id);
      return sendJson(req, res, 200, {
        ok: Boolean(result.ok),
        sent: Number(result.sent || 0),
        tokensFound: Number(result.tokensFound || 0),
        error: result.sent > 0
          ? undefined
          : (result.tokensFound === 0
              ? 'Syncing this device for push alerts. Try again in a few seconds.'
              : 'Could not deliver push alert right now. Please try again.'),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/chat/typing-push') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const conversationId = String(body.conversationId || body.conversation_id || '').trim();
      const uuidRe = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
      if (!uuidRe.test(conversationId)) {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid conversationId' });
      }
      const result = await sendDmTypingPush({ senderId: auth.user.id, conversationId });
      return sendJson(req, res, 200, result);
    }

    if (req.method === 'POST' && url.pathname === '/v1/payments/paystack/initialize') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      if (!isPaystackConfigured() || !hasServiceRoleKey()) {
        return sendJson(req, res, 503, {
          ok: false,
          error: 'Payments are temporarily unavailable. Please try again shortly.',
        });
      }
      const body = await readJsonBody(req);
      const kind = String(body.kind || body.planId || '').trim();
      const email = String(auth.user.email || body.email || '').trim();
      if (!email || !email.includes('@')) {
        return sendJson(req, res, 400, { ok: false, error: 'A valid account email is required to continue.' });
      }
      const callbackUrl = typeof body.callbackUrl === 'string' && /^(https:\/\/|kruz:\/\/)/i.test(body.callbackUrl.trim())
        ? body.callbackUrl.trim()
        : `${PUBLIC_APP_URL}/`;

      let purpose = 'subscription';
      let planId = null;
      let billingCycle = body.billingCycle === 'annual' ? 'annual' : 'monthly';
      let amountKobo = 0;
      let targetCreatorId = null;
      let verificationRequestId = null;

      if (kind === 'wallet_deposit') {
        purpose = 'wallet_deposit';
        billingCycle = 'one_time';
        amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
        if (amountKobo < MIN_DEPOSIT_KOBO || amountKobo > MAX_DEPOSIT_KOBO) {
          return sendJson(req, res, 400, { ok: false, error: 'Deposit must be between ₦200 and ₦1,000,000.' });
        }
      } else if (kind === 'creator_tip') {
        purpose = 'creator_tip';
        billingCycle = 'one_time';
        targetCreatorId = String(body.recipientId || body.targetCreatorId || '').trim();
        if (!isUuid(targetCreatorId) || targetCreatorId === auth.user.id) {
          return sendJson(req, res, 400, { ok: false, error: 'Choose a valid creator to tip (cannot tip yourself).' });
        }
        amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
        if (amountKobo < MIN_TIP_KOBO || amountKobo > MAX_TIP_KOBO) {
          return sendJson(req, res, 400, { ok: false, error: 'Tip must be between ₦200 and ₦500,000.' });
        }
        const profRows = await fetchSupabaseTable(
          'profiles',
          `id=eq.${encodeURIComponent(targetCreatorId)}&select=handle,is_banned&limit=1`,
          auth.token,
        );
        const creatorProf = Array.isArray(profRows) && profRows.length > 0 ? profRows[0] : null;
        if (!creatorProf || creatorProf.is_banned) {
          return sendJson(req, res, 404, { ok: false, error: 'Creator is not available for tips.' });
        }
        const monRpc = await callSupabaseRpc('get_creator_monetization_public', { p_handle: creatorProf.handle }, auth.token);
        if (!monRpc.ok || !monRpc.data?.tips_enabled) {
          return sendJson(req, res, 403, { ok: false, error: 'Tips are not enabled for this creator yet.' });
        }
      } else if (kind === 'creator_subscription') {
        purpose = 'creator_subscription';
        billingCycle = 'monthly';
        targetCreatorId = String(body.creatorId || body.recipientId || '').trim();
        if (!isUuid(targetCreatorId) || targetCreatorId === auth.user.id) {
          return sendJson(req, res, 400, { ok: false, error: 'Choose a valid creator to subscribe to.' });
        }
        const profRows = await fetchSupabaseTable(
          'profiles',
          `id=eq.${encodeURIComponent(targetCreatorId)}&select=handle,is_banned&limit=1`,
          auth.token,
        );
        const creatorProf = Array.isArray(profRows) && profRows.length > 0 ? profRows[0] : null;
        if (!creatorProf || creatorProf.is_banned) {
          return sendJson(req, res, 404, { ok: false, error: 'Creator is not available for subscriptions.' });
        }
        const monRpc = await callSupabaseRpc('get_creator_monetization_public', { p_handle: creatorProf.handle }, auth.token);
        const planRow = monRpc.ok && monRpc.data?.subscriptions_eligible ? monRpc.data?.subscription_plan : null;
        if (!planRow) {
          return sendJson(req, res, 403, { ok: false, error: 'Subscriptions are not available for this creator yet.' });
        }
        amountKobo = Math.floor(Number(planRow.monthly_price_kobo || 0));
      } else {
        const resolved = resolvePlanAmountKobo(kind, billingCycle);
        if (!resolved) {
          return sendJson(req, res, 400, { ok: false, error: 'Invalid plan selected for checkout.' });
        }
        planId = kind;
        billingCycle = resolved.billingCycle;
        amountKobo = resolved.amountKobo;

        if (kind.startsWith('org_')) {
          purpose = 'org_verification';
          const reqIdParam = String(body.verificationRequestId || '').trim();
          const reqFilter = isUuid(reqIdParam)
            ? `id=eq.${encodeURIComponent(reqIdParam)}&user_id=eq.${encodeURIComponent(auth.user.id)}`
            : `user_id=eq.${encodeURIComponent(auth.user.id)}&requested_tier=eq.${encodeURIComponent(kind)}&status=eq.approved`;
          const rows = await fetchSupabaseTable('verification_requests', `${reqFilter}&order=created_at.desc&limit=1`, auth.token);
          const approvedRow = Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
          if (!approvedRow || approvedRow.status !== 'approved') {
            return sendJson(req, res, 403, { ok: false, error: 'Organization verification request must be approved before payment.' });
          }
          verificationRequestId = approvedRow.id;
        }
      }

      const reference = `krz_${Date.now()}_${crypto.randomBytes(6).toString('hex')}`;
      const created = await callSupabaseRpcService('service_create_pending_payment', {
        p_user_id: auth.user.id,
        p_reference: reference,
        p_purpose: purpose,
        p_plan_id: planId,
        p_billing_cycle: billingCycle,
        p_amount_kobo: amountKobo,
        p_target_creator_id: targetCreatorId,
        p_verification_request_id: verificationRequestId,
        p_metadata: { source: String(body.source || 'app').slice(0, 32) },
      });
      if (!created.ok) {
        const msg = sanitizeUserError(created.error, 'Could not record pending payment.');
        console.error('[paystack/initialize] service_create_pending_payment failed:', created.status, created.error);
        return sendJson(req, res, created.status || 500, { ok: false, error: msg });
      }

      const sep = callbackUrl.includes('?') ? '&' : '?';
      const initRes = await initializeTransaction({
        email,
        amountKobo,
        reference,
        channels: purpose === 'wallet_deposit' ? ['bank_transfer', 'card', 'ussd'] : undefined,
        callbackUrl: callbackUrl.includes('paystack_ref=') ? callbackUrl : `${callbackUrl}${sep}paystack_ref=${encodeURIComponent(reference)}`,
        metadata: { user_id: auth.user.id, purpose, plan_id: planId, billing_cycle: billingCycle, target_creator_id: targetCreatorId },
      });
      if (!initRes.ok) {
        return sendJson(req, res, initRes.status || 502, { ok: false, error: sanitizeUserError(initRes.error, 'Could not start payment. Please try again.') });
      }
      return sendJson(req, res, 200, {
        ok: true,
        reference,
        amount_kobo: amountKobo,
        authorization_url: initRes.data?.authorization_url,
        access_code: initRes.data?.access_code,
      });
    }

    // Kruz-native Direct Charge (Bank Transfer / USSD) for ALL payment kinds — zero Paystack hosted UI!
    if (req.method === 'POST' && url.pathname === '/v1/payments/direct-charge') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      if (!isPaystackConfigured() || !hasServiceRoleKey()) {
        return sendJson(req, res, 503, { ok: false, error: 'Payments are temporarily unavailable. Try again shortly.' });
      }
      const body = await readJsonBody(req);
      const kind = String(body.kind || body.planId || '').trim();
      const channel = body.channel === 'ussd' ? 'ussd' : 'bank_transfer';
      const ussdType = String(body.ussdType || '737').trim();
      const email = String(auth.user.email || body.email || '').trim();
      if (!email || !email.includes('@')) {
        return sendJson(req, res, 400, { ok: false, error: 'A valid account email is required to continue.' });
      }

      let purpose = 'subscription';
      let planId = null;
      let billingCycle = body.billingCycle === 'annual' ? 'annual' : 'monthly';
      let amountKobo = 0;
      let targetCreatorId = null;
      let verificationRequestId = null;

      if (kind === 'wallet_deposit') {
        purpose = 'wallet_deposit';
        billingCycle = 'one_time';
        amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
        if (amountKobo < MIN_DEPOSIT_KOBO || amountKobo > MAX_DEPOSIT_KOBO) {
          return sendJson(req, res, 400, { ok: false, error: 'Deposit must be between ₦200 and ₦1,000,000.' });
        }
      } else if (kind === 'creator_tip') {
        purpose = 'creator_tip';
        billingCycle = 'one_time';
        targetCreatorId = String(body.recipientId || body.targetCreatorId || '').trim();
        if (!isUuid(targetCreatorId) || targetCreatorId === auth.user.id) {
          return sendJson(req, res, 400, { ok: false, error: 'Choose a valid creator to tip.' });
        }
        amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
        if (amountKobo < MIN_TIP_KOBO || amountKobo > MAX_TIP_KOBO) {
          return sendJson(req, res, 400, { ok: false, error: 'Tip must be between ₦200 and ₦500,000.' });
        }
        const profRows = await fetchSupabaseTable('profiles', `id=eq.${encodeURIComponent(targetCreatorId)}&select=handle,is_banned&limit=1`, auth.token);
        const creatorProf = Array.isArray(profRows) && profRows.length > 0 ? profRows[0] : null;
        if (!creatorProf || creatorProf.is_banned) return sendJson(req, res, 404, { ok: false, error: 'Creator is not available for tips.' });
        const monRpc = await callSupabaseRpc('get_creator_monetization_public', { p_handle: creatorProf.handle }, auth.token);
        if (!monRpc.ok || !monRpc.data?.tips_enabled) return sendJson(req, res, 403, { ok: false, error: 'Tips are not enabled for this creator yet.' });
      } else if (kind === 'creator_subscription') {
        purpose = 'creator_subscription';
        billingCycle = 'monthly';
        targetCreatorId = String(body.creatorId || body.recipientId || '').trim();
        if (!isUuid(targetCreatorId) || targetCreatorId === auth.user.id) {
          return sendJson(req, res, 400, { ok: false, error: 'Choose a valid creator to subscribe to.' });
        }
        const profRows = await fetchSupabaseTable('profiles', `id=eq.${encodeURIComponent(targetCreatorId)}&select=handle,is_banned&limit=1`, auth.token);
        const creatorProf = Array.isArray(profRows) && profRows.length > 0 ? profRows[0] : null;
        if (!creatorProf || creatorProf.is_banned) return sendJson(req, res, 404, { ok: false, error: 'Creator is not available for subscriptions.' });
        const monRpc = await callSupabaseRpc('get_creator_monetization_public', { p_handle: creatorProf.handle }, auth.token);
        const planRow = monRpc.ok && monRpc.data?.subscriptions_eligible ? monRpc.data?.subscription_plan : null;
        if (!planRow) return sendJson(req, res, 403, { ok: false, error: 'Subscriptions are not available for this creator yet.' });
        amountKobo = Math.floor(Number(planRow.monthly_price_kobo || 0));
      } else {
        const resolved = resolvePlanAmountKobo(kind, billingCycle);
        if (!resolved) return sendJson(req, res, 400, { ok: false, error: 'Invalid plan selected.' });
        planId = kind;
        billingCycle = resolved.billingCycle;
        amountKobo = resolved.amountKobo;
        if (kind.startsWith('org_')) {
          purpose = 'org_verification';
          const reqIdParam = String(body.verificationRequestId || '').trim();
          const reqFilter = isUuid(reqIdParam)
            ? `id=eq.${encodeURIComponent(reqIdParam)}&user_id=eq.${encodeURIComponent(auth.user.id)}`
            : `user_id=eq.${encodeURIComponent(auth.user.id)}&requested_tier=eq.${encodeURIComponent(kind)}&status=eq.approved`;
          const rows = await fetchSupabaseTable('verification_requests', `${reqFilter}&order=created_at.desc&limit=1`, auth.token);
          const approvedRow = Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
          if (!approvedRow || approvedRow.status !== 'approved') {
            return sendJson(req, res, 403, { ok: false, error: 'Organization verification request must be approved before payment.' });
          }
          verificationRequestId = approvedRow.id;
        }
      }

      const prefix = purpose === 'wallet_deposit' ? 'kdep' : 'krz';
      const reference = `${prefix}_${Date.now()}_${crypto.randomBytes(6).toString('hex')}`;
      const created = await callSupabaseRpcService('service_create_pending_payment', {
        p_user_id: auth.user.id,
        p_reference: reference,
        p_purpose: purpose,
        p_plan_id: planId,
        p_billing_cycle: billingCycle,
        p_amount_kobo: amountKobo,
        p_target_creator_id: targetCreatorId,
        p_verification_request_id: verificationRequestId,
        p_metadata: { source: String(body.source || 'app').slice(0, 32), channel, ussd_type: channel === 'ussd' ? ussdType : null },
      });
      if (!created.ok) {
        return sendJson(req, res, created.status || 500, { ok: false, error: sanitizeUserError(created.error, 'Could not start payment.') });
      }
      const chargeRes = channel === 'ussd'
        ? await chargeUssd({ email, amountKobo, reference, ussdType, metadata: { user_id: auth.user.id, purpose, plan_id: planId, billing_cycle: billingCycle, target_creator_id: targetCreatorId } })
        : await chargeBankTransfer({ email, amountKobo, reference, metadata: { user_id: auth.user.id, purpose, plan_id: planId, billing_cycle: billingCycle, target_creator_id: targetCreatorId } });
      if (!chargeRes.ok) {
        return sendJson(req, res, chargeRes.status || 502, { ok: false, error: sanitizeUserError(chargeRes.error, 'Could not generate payment details.') });
      }
      const d = chargeRes.data || {};
      return sendJson(req, res, 200, {
        ok: true,
        reference: d.reference || reference,
        purpose,
        plan_id: planId,
        billing_cycle: billingCycle,
        channel,
        status: String(d.status || 'pending'),
        amount_kobo: amountKobo,
        bank_name: String(d.bank?.name || d.bank_name || ''),
        account_number: String(d.account_number || ''),
        account_name: String(d.account_name || ''),
        expires_at: String(d.account_expires_at || ''),
        ussd_code: String(d.ussd_code || ''),
        display_text: String(d.display_text || ''),
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/payments/paystack/verify') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const reference = String(url.searchParams.get('reference') || '').trim();
      if (!reference || !/^[a-zA-Z0-9_-]{6,80}$/.test(reference)) {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid payment reference.' });
      }
      const ownRows = await fetchSupabaseTable(
        'payments',
        `reference=eq.${encodeURIComponent(reference)}&user_id=eq.${encodeURIComponent(auth.user.id)}&limit=1`,
        auth.token,
      );
      if (!Array.isArray(ownRows) || ownRows.length === 0) {
        return sendJson(req, res, 404, { ok: false, error: 'Payment reference not found for your account.' });
      }
      const existing = ownRows[0];
      if (existing.status === 'success') {
        return sendJson(req, res, 200, { ok: true, status: 'success', already_fulfilled: true, purpose: existing.purpose, plan_id: existing.plan_id, amount_kobo: existing.amount_kobo });
      }
      const txRes = await verifyTransaction(reference);
      if (!txRes.ok) {
        return sendJson(req, res, txRes.status || 502, { ok: false, error: sanitizeUserError(txRes.error, 'Could not verify payment.') });
      }
      const tx = txRes.data || {};
      if (tx.status !== 'success') {
        return sendJson(req, res, 200, { ok: false, status: tx.status || 'pending', error: sanitizeUserError(tx.gateway_response, 'Payment not completed yet.') });
      }
      const ful = await callSupabaseRpcService('service_fulfill_paystack_charge', {
        p_reference: reference,
        p_paystack_tx_id: Number(tx.id || 0),
        p_amount_kobo: Math.floor(Number(tx.amount || 0)),
        p_currency: String(tx.currency || 'NGN'),
        p_channel: String(tx.channel || 'card'),
        p_fee_kobo: Math.floor(Number(tx.fees || 0)),
      });
      if (!ful.ok) {
        return sendJson(req, res, ful.status || 500, {
          ok: false,
          error: sanitizeUserError(ful.error || ful.data?.message || ful.data?.error, 'Could not fulfill verified payment.'),
        });
      }
      return sendJson(req, res, 200, { ok: true, status: 'success', ...ful.data });
    }

    if (req.method === 'POST' && url.pathname === '/v1/payments/paystack/webhook') {
      const rawBuf = await readRawBody(req);
      const sig = req.headers['x-paystack-signature'];
      if (!verifyPaystackSignature(rawBuf, sig)) {
        return sendJson(req, res, 401, { ok: false, error: 'Invalid Paystack signature' });
      }
      let payload = {};
      try {
        payload = rawBuf.length ? JSON.parse(rawBuf.toString('utf8')) : {};
      } catch {
        return sendJson(req, res, 400, { ok: false, error: 'Invalid JSON payload' });
      }
      const event = String(payload.event || '').trim();
      const d = payload.data || {};
      let rpcRes = null;
      if (event === 'charge.success' && d.reference) {
        const ch = String(d.channel || d.authorization?.channel || 'card');
        const acctNum = String(d.authorization?.receiver_bank_account_number || '').trim();
        if (ch === 'dedicated_nuban' && /^[0-9]{10}$/.test(acctNum)) {
          rpcRes = await callSupabaseRpcService('service_credit_dva_deposit', {
            p_account_number: acctNum,
            p_reference: String(d.reference),
            p_paystack_tx_id: Number(d.id || 0),
            p_amount_kobo: Math.floor(Number(d.amount || 0)),
            p_fee_kobo: Math.floor(Number(d.fees || 0)),
            p_sender_name: String(d.authorization?.sender_name || ''),
            p_sender_bank: String(d.authorization?.sender_bank || ''),
          });
        } else {
          rpcRes = await callSupabaseRpcService('service_fulfill_paystack_charge', {
            p_reference: String(d.reference),
            p_paystack_tx_id: Number(d.id || 0),
            p_amount_kobo: Math.floor(Number(d.amount || 0)),
            p_currency: String(d.currency || 'NGN'),
            p_channel: ch,
            p_fee_kobo: Math.floor(Number(d.fees || 0)),
          });
        }
      } else if ((event === 'transfer.success' || event === 'transfer.failed' || event === 'transfer.reversed') && d.reference) {
        const st = event === 'transfer.success' ? 'success' : event === 'transfer.reversed' ? 'reversed' : 'failed';
        rpcRes = await callSupabaseRpcService('service_finalize_paystack_transfer', {
          p_reference: String(d.reference),
          p_status: st,
          p_transfer_code: d.transfer_code ? String(d.transfer_code) : null,
          p_failure_reason: String(d.reason || d.failures || ''),
        });
      }
      if (rpcRes && !rpcRes.ok) {
        return sendJson(req, res, 500, { ok: false, error: 'Webhook fulfillment failed' });
      }
      return sendJson(req, res, 200, { ok: true, received: event || 'unknown' });
    }

    if (req.method === 'GET' && url.pathname === '/v1/rtc/ice-servers') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      return sendJson(req, res, 200, { ok: true, iceServers: getIceServers() });
    }

    if (req.method === 'GET' && url.pathname === '/v1/monetization/status') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('get_my_monetization_status', {}, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not load monetization status.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/monetization/enroll') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('enroll_creator_monetization', { p_program: String(body.program || '') }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not enroll in creator monetization.');
    }

    // ─── v42 Wallet Deposits (Kruz-Native Transfer / USSD / DVA), PIN, P2P Send & Creator Subs ─
    if (req.method === 'POST' && url.pathname === '/v1/wallet/deposit/charge') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      if (!isPaystackConfigured() || !hasServiceRoleKey()) {
        return sendJson(req, res, 503, { ok: false, error: 'Deposits are temporarily unavailable. Please try again shortly.' });
      }
      const body = await readJsonBody(req);
      const channel = body.channel === 'ussd' ? 'ussd' : 'bank_transfer';
      const ussdType = String(body.ussdType || '737').trim();
      const amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
      if (amountKobo < MIN_DEPOSIT_KOBO || amountKobo > MAX_DEPOSIT_KOBO) {
        return sendJson(req, res, 400, { ok: false, error: 'Deposit must be between ₦200 and ₦1,000,000.' });
      }
      const email = String(auth.user.email || '').trim();
      if (!email.includes('@')) {
        return sendJson(req, res, 400, { ok: false, error: 'Account email is required to fund wallet.' });
      }
      const reference = `kdep_${Date.now()}_${crypto.randomBytes(6).toString('hex')}`;
      const created = await callSupabaseRpcService('service_create_pending_payment', {
        p_user_id: auth.user.id,
        p_reference: reference,
        p_purpose: 'wallet_deposit',
        p_plan_id: null,
        p_billing_cycle: 'one_time',
        p_amount_kobo: amountKobo,
        p_target_creator_id: null,
        p_verification_request_id: null,
        p_metadata: { source: String(body.source || 'app').slice(0, 32), channel, ussd_type: channel === 'ussd' ? ussdType : null },
      });
      if (!created.ok) {
        return sendJson(req, res, created.status || 500, { ok: false, error: sanitizeUserError(created.error, 'Could not initialize deposit.') });
      }
      const chargeRes = channel === 'ussd'
        ? await chargeUssd({ email, amountKobo, reference, ussdType, metadata: { user_id: auth.user.id, purpose: 'wallet_deposit' } })
        : await chargeBankTransfer({ email, amountKobo, reference, metadata: { user_id: auth.user.id, purpose: 'wallet_deposit' } });
      if (!chargeRes.ok) {
        return sendJson(req, res, chargeRes.status || 502, { ok: false, error: sanitizeUserError(chargeRes.error, 'Could not generate payment details.') });
      }
      const d = chargeRes.data || {};
      return sendJson(req, res, 200, {
        ok: true,
        reference: d.reference || reference,
        channel,
        status: String(d.status || 'pending'),
        amount_kobo: amountKobo,
        bank_name: String(d.bank?.name || d.bank_name || ''),
        account_number: String(d.account_number || ''),
        account_name: String(d.account_name || ''),
        expires_at: String(d.account_expires_at || ''),
        ussd_code: String(d.ussd_code || ''),
        display_text: String(d.display_text || ''),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/deposit/initialize') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      if (!isPaystackConfigured() || !hasServiceRoleKey()) {
        return sendJson(req, res, 503, { ok: false, error: 'Deposits are temporarily unavailable. Please try again shortly.' });
      }
      const body = await readJsonBody(req);
      const amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
      if (amountKobo < MIN_DEPOSIT_KOBO || amountKobo > MAX_DEPOSIT_KOBO) {
        return sendJson(req, res, 400, { ok: false, error: 'Deposit must be between ₦200 and ₦1,000,000.' });
      }
      const email = String(auth.user.email || '').trim();
      if (!email.includes('@')) {
        return sendJson(req, res, 400, { ok: false, error: 'Account email is required to fund wallet.' });
      }
      const callbackUrl = typeof body.callbackUrl === 'string' && /^(https:\/\/|kruz:\/\/)/i.test(body.callbackUrl.trim())
        ? body.callbackUrl.trim()
        : `${PUBLIC_APP_URL}/`;
      const reference = `kdep_${Date.now()}_${crypto.randomBytes(6).toString('hex')}`;
      const created = await callSupabaseRpcService('service_create_pending_payment', {
        p_user_id: auth.user.id,
        p_reference: reference,
        p_purpose: 'wallet_deposit',
        p_plan_id: null,
        p_billing_cycle: 'one_time',
        p_amount_kobo: amountKobo,
        p_target_creator_id: null,
        p_verification_request_id: null,
        p_metadata: { source: String(body.source || 'app').slice(0, 32) },
      });
      if (!created.ok) {
        const msg = sanitizeUserError(created.error, 'Could not initialize deposit.');
        console.error('[wallet/deposit/initialize] service_create_pending_payment failed:', created.status, created.error);
        return sendJson(req, res, created.status || 500, { ok: false, error: msg });
      }
      const sep = callbackUrl.includes('?') ? '&' : '?';
      const initRes = await initializeTransaction({
        email,
        amountKobo,
        reference,
        channels: ['bank_transfer', 'card', 'ussd'],
        callbackUrl: `${callbackUrl}${sep}paystack_ref=${encodeURIComponent(reference)}`,
        metadata: { user_id: auth.user.id, purpose: 'wallet_deposit' },
      });
      if (!initRes.ok) return sendJson(req, res, initRes.status || 502, { ok: false, error: sanitizeUserError(initRes.error, 'Could not start your deposit. Please try again.') });
      return sendJson(req, res, 200, {
        ok: true,
        reference,
        amount_kobo: amountKobo,
        authorization_url: initRes.data?.authorization_url,
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/wallet/virtual-account') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rows = await fetchSupabaseTable('user_virtual_accounts', `user_id=eq.${encodeURIComponent(auth.user.id)}&limit=1`, auth.token);
      const va = Array.isArray(rows) && rows.length > 0 ? rows[0] : null;
      return sendJson(req, res, 200, { ok: true, virtual_account: va });
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/virtual-account/request') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      if (!isPaystackConfigured() || !hasServiceRoleKey()) {
        return sendJson(req, res, 200, { ok: true, available: false, fallback: 'bank_transfer_checkout', message: 'Use Instant Bank Transfer Checkout while server Paystack keys are being configured.' });
      }
      const existing = await fetchSupabaseTable('user_virtual_accounts', `user_id=eq.${encodeURIComponent(auth.user.id)}&limit=1`, auth.token);
      if (Array.isArray(existing) && existing.length > 0) {
        return sendJson(req, res, 200, { ok: true, available: true, virtual_account: existing[0] });
      }
      const body = await readJsonBody(req);
      const email = String(auth.user.email || '').trim();
      const firstName = String(body.firstName || 'Kruz').trim();
      const lastName = String(body.lastName || 'User').trim();
      const phone = String(body.phone || '').trim();
      if (!email.includes('@') || !phone) {
        return sendJson(req, res, 400, { ok: false, error: 'Phone number and account email are required to activate a permanent bank account.' });
      }
      const custRes = await createOrUpdateCustomer({ email, firstName, lastName, phone });
      if (!custRes.ok || !custRes.data?.customer_code) {
        return sendJson(req, res, 200, { ok: true, available: false, fallback: 'bank_transfer_checkout', message: sanitizeUserError(custRes.error, 'Could not activate permanent virtual account right now.') });
      }
      const dvaRes = await createDedicatedVirtualAccount({ customerCode: custRes.data.customer_code });
      if (!dvaRes.ok || !dvaRes.data?.account_number) {
        return sendJson(req, res, 200, {
          ok: true,
          available: false,
          fallback: 'bank_transfer_checkout',
          message: sanitizeUserError(dvaRes.error, 'Permanent virtual accounts are not available yet. Use Instant Bank Transfer Deposit right now!'),
        });
      }
      const saved = await callSupabaseRpcService('service_save_virtual_account', {
        p_user_id: auth.user.id,
        p_customer_code: String(custRes.data.customer_code),
        p_dva_id: Number(dvaRes.data.id || 0) || null,
        p_bank_name: String(dvaRes.data.bank?.name || 'Kruz Virtual Bank'),
        p_bank_slug: String(dvaRes.data.bank?.slug || 'titan-paystack'),
        p_account_number: String(dvaRes.data.account_number),
        p_account_name: String(dvaRes.data.account_name || `${firstName} ${lastName}`),
      });
      if (!saved.ok) {
        return sendJson(req, res, saved.status || 500, {
          ok: false,
          available: false,
          error: sanitizeUserError(saved.error, 'Could not save virtual account.'),
        });
      }
      return sendJson(req, res, 200, { ok: true, available: true, virtual_account: saved.data?.virtual_account || null });
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/pin') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('set_wallet_pin', {
        p_pin: String(body.pin || ''),
        p_current_pin: body.currentPin ? String(body.currentPin) : null,
      }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not update Wallet PIN.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/send') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
      const rpc = await callSupabaseRpc('send_wallet_p2p', {
        p_recipient_handle: String(body.recipientHandle || ''),
        p_amount_kobo: amountKobo,
        p_note: String(body.note || ''),
        p_pin: String(body.pin || ''),
        p_conversation_id: isUuid(body.conversationId) ? body.conversationId : null,
      }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not send transfer.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/tip') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
      const rpc = await callSupabaseRpc('tip_creator_from_wallet', {
        p_creator_id: String(body.creatorId || body.recipientId || ''),
        p_amount_kobo: amountKobo,
        p_note: String(body.note || ''),
        p_post_id: isUuid(body.postId) ? body.postId : null,
        p_pin: String(body.pin || ''),
      }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not send tip.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/pay-premium') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('pay_kruz_premium_from_wallet', {
        p_plan_id: String(body.planId || ''),
        p_billing_cycle: body.billingCycle === 'annual' ? 'annual' : 'monthly',
        p_pin: String(body.pin || ''),
      }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not complete subscription payment.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/creator/monetization') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const handle = String(url.searchParams.get('handle') || '').trim();
      const rpc = await callSupabaseRpc('get_creator_monetization_public', { p_handle: handle }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not load creator monetization details.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/subscriptions/creator/plan') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('upsert_my_creator_subscription_plan', {
        p_enabled: Boolean(body.enabled),
        p_title: String(body.title || 'Supporter Tier'),
        p_description: String(body.description || ''),
        p_monthly_price_kobo: Math.floor(Number(body.monthlyPriceKobo || 150000)),
        p_perks: Array.isArray(body.perks) ? body.perks : null,
      }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not update subscription plan.');
    }

    if (req.method === 'POST' && url.pathname === '/v1/subscriptions/creator/subscribe') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('subscribe_to_creator_from_wallet', {
        p_creator_id: String(body.creatorId || ''),
        p_pin: String(body.pin || ''),
      }, auth.token);
      return sendRpcResult(req, res, rpc, 'Could not complete subscription.');
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/p2p-transfers') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 80)));
      const rpc = await callSupabaseRpc('admin_list_p2p_transfers', { p_limit: limit }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/creator-subscriptions') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 80)));
      const rpc = await callSupabaseRpc('admin_list_creator_subscriptions', { p_limit: limit }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/payouts/banks') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const banks = await listNigerianBanks();
      if (!banks.ok) {
        return sendJson(req, res, banks.status || 502, {
          ok: false,
          error: sanitizeUserError(banks.error, 'Could not load banks right now.'),
        });
      }
      return sendJson(req, res, 200, banks);
    }

    if (req.method === 'POST' && url.pathname === '/v1/payouts/resolve-account') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const resolved = await resolveBankAccount(body.accountNumber, body.bankCode);
      if (!resolved.ok) {
        return sendJson(req, res, resolved.status || 400, {
          ok: false,
          error: sanitizeUserError(resolved.error, 'Could not verify bank account.'),
        });
      }
      return sendJson(req, res, 200, resolved);
    }

    if (req.method === 'POST' && url.pathname === '/v1/payouts/bank-account') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      if (!isPaystackConfigured() || !hasServiceRoleKey()) {
        return sendJson(req, res, 503, { ok: false, error: 'Withdrawals are temporarily unavailable. Please try again shortly.' });
      }
      const body = await readJsonBody(req);
      const accountNumber = String(body.accountNumber || '').replace(/\D/g, '');
      const bankCode = String(body.bankCode || '').trim();
      const bankName = String(body.bankName || '').trim();
      if (!/^[0-9]{10}$/.test(accountNumber) || !bankCode || !bankName) {
        return sendJson(req, res, 400, { ok: false, error: 'Select a bank and enter a 10-digit NUBAN account number.' });
      }
      const resolved = await resolveBankAccount(accountNumber, bankCode);
      if (!resolved.ok || !resolved.data?.account_name) {
        return sendJson(req, res, resolved.status || 400, { ok: false, error: sanitizeUserError(resolved.error, 'Could not verify bank account name.') });
      }
      const accountName = String(resolved.data.account_name).trim();
      const recipient = await createTransferRecipient({ name: accountName, accountNumber, bankCode });
      if (!recipient.ok || !recipient.data?.recipient_code) {
        return sendJson(req, res, recipient.status || 502, { ok: false, error: sanitizeUserError(recipient.error, 'Could not register payout recipient.') });
      }
      const saved = await callSupabaseRpcService('service_save_payout_account', {
        p_user_id: auth.user.id,
        p_bank_code: bankCode,
        p_bank_name: bankName,
        p_account_number: accountNumber,
        p_account_name: accountName,
        p_recipient_code: String(recipient.data.recipient_code),
      });
      if (!saved.ok) {
        return sendJson(req, res, saved.status || 500, {
          ok: false,
          error: sanitizeUserError(saved.error, 'Could not save bank account.'),
        });
      }
      return sendJson(req, res, 200, saved);
    }

    if (req.method === 'POST' && url.pathname === '/v1/payouts/withdraw') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const accountId = String(body.payoutAccountId || body.accountId || '').trim();
      const amountKobo = Math.floor(Number(body.amountKobo ?? (Number(body.amountNgn || 0) * 100)) || 0);
      if (!isUuid(accountId) || amountKobo <= 0) {
        return sendJson(req, res, 400, { ok: false, error: 'Select a verified bank account and enter a valid amount.' });
      }
      const feePreview = calcWithdrawalFeesKobo(amountKobo);
      const rpc = await callSupabaseRpc('request_creator_withdrawal', {
        p_payout_account_id: accountId,
        p_amount_kobo: amountKobo,
      }, auth.token);
      if (!rpc.ok || !rpc.data?.request) {
        return sendJson(req, res, rpc.status || 400, {
          ok: false,
          error: sanitizeUserError(rpc.error || rpc.data?.message || rpc.data?.error, 'Could not submit withdrawal.'),
        });
      }
      const reqRow = rpc.data.request;
      if (reqRow.status === 'processing' && rpc.data.recipient_code && hasServiceRoleKey() && isPaystackConfigured()) {
        const tr = await initiateTransfer({
          amountKobo: Number(reqRow.net_kobo || feePreview.netKobo),
          recipientCode: String(rpc.data.recipient_code),
          reference: String(reqRow.reference),
          reason: String(rpc.data.reason || 'Kruz Creator Payout'),
        });
        if (!tr.ok) {
          await callSupabaseRpcService('service_finalize_paystack_transfer', {
            p_reference: String(reqRow.reference),
            p_status: 'failed',
            p_transfer_code: null,
            p_failure_reason: sanitizeUserError(tr.error, 'Transfer could not be completed.'),
          });
          return sendJson(req, res, tr.status || 502, { ok: false, error: sanitizeUserError(tr.error, 'Transfer failed and was refunded to your Cash Wallet.') });
        }
      }
      return sendJson(req, res, 200, { ok: true, request: reqRow, fees: feePreview });
    }

    // ─── Admin Monetization & Payouts API ──────────────────────────────────────
    if (req.method === 'GET' && url.pathname === '/v1/admin/payments') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 80)));
      const rpc = await callSupabaseRpc('admin_list_payments', { p_status: status === 'all' ? null : status, p_limit: limit }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/payouts') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const status = url.searchParams.get('status') || null;
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 80)));
      const rpc = await callSupabaseRpc('admin_list_payouts', { p_status: status === 'all' ? null : status, p_limit: limit }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/payouts/decide') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const decision = String(body.decision || '').trim();
      const rpc = await callSupabaseRpc('admin_decide_payout', {
        p_request_id: body.requestId || body.id,
        p_decision: decision,
        p_reason: String(body.reason || '').trim(),
      }, auth.token);
      if (!rpc.ok || !rpc.data?.ok) {
        return sendJson(req, res, rpc.status || 400, { ok: false, error: rpc.data?.message || rpc.data?.error || 'Could not update payout request.', detail: rpc.data });
      }
      if (decision === 'approve') {
        if (!isPaystackConfigured() || !hasServiceRoleKey()) {
          return sendJson(req, res, 503, { ok: false, error: 'Payout service is temporarily unavailable. Please try again shortly.' });
        }
        const tr = await initiateTransfer({
          amountKobo: Number(rpc.data.net_kobo || 0),
          recipientCode: String(rpc.data.recipient_code || ''),
          reference: String(rpc.data.reference || ''),
          reason: String(rpc.data.reason || 'Kruz Creator Payout'),
        });
        if (!tr.ok) {
          await callSupabaseRpcService('service_finalize_paystack_transfer', {
            p_reference: String(rpc.data.reference || ''),
            p_status: 'failed',
            p_transfer_code: null,
            p_failure_reason: tr.error || 'Paystack transfer dispatch failed',
          });
          return sendJson(req, res, tr.status || 502, { ok: false, error: tr.error || 'Transfer failed; funds refunded to creator.' });
        }
        return sendJson(req, res, 200, { ok: true, data: rpc.data, transfer: tr.data });
      }
      return sendJson(req, res, 200, { ok: true, data: rpc.data });
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/monetization/config') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const rows = await fetchSupabaseTable('monetization_config', 'id=eq.1&limit=1', auth.token);
      return sendJson(req, res, 200, { ok: true, config: Array.isArray(rows) && rows.length > 0 ? rows[0] : null });
    }

    if (req.method === 'PATCH' && url.pathname === '/v1/admin/monetization/config') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('admin_update_monetization_config', { p_patch: body || {} }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/admin/monetization/cycle-preview') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const days = Math.min(90, Math.max(1, Number(url.searchParams.get('days') || 14)));
      const poolRaw = url.searchParams.get('poolKobo');
      const poolKobo = poolRaw !== null && poolRaw !== '' ? Math.max(0, Math.floor(Number(poolRaw))) : null;
      const rpc = await callSupabaseRpc('admin_preview_monetization_cycle', { p_days: days, p_pool_kobo: poolKobo }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/admin/monetization/cycle-finalize') {
      const auth = await requireAdmin(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const days = Math.min(90, Math.max(1, Number(body.days || 14)));
      const poolKobo = body.poolKobo !== undefined && body.poolKobo !== null && body.poolKobo !== '' ? Math.max(0, Math.floor(Number(body.poolKobo))) : null;
      const rpc = await callSupabaseRpc('admin_finalize_monetization_cycle', {
        p_label: String(body.label || '').trim(),
        p_days: days,
        p_pool_kobo: poolKobo,
      }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    // ─── v109/v110 GIPHY GIFs, Animated Emojis & Discord-style Custom Emojis ──
    if (req.method === 'GET' && url.pathname === '/v1/gifs/categories') {
      const result = await fetchGiphyCategories();
      return sendJson(req, res, 200, result, {
        'Cache-Control': 'public, max-age=1800',
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/gifs/autocomplete') {
      const q = String(url.searchParams.get('q') || '').trim();
      const result = await fetchGiphyAutocomplete(q);
      return sendJson(req, res, 200, result, {
        'Cache-Control': 'public, max-age=300',
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/gifs/emoji') {
      const q = String(url.searchParams.get('q') || '').trim();
      const limit = Math.min(48, Math.max(1, Number(url.searchParams.get('limit') || 28)));
      const pos = String(url.searchParams.get('pos') || '').trim();
      const result = await fetchLiveGifs({ mode: 'emoji', q, limit, pos });
      return sendJson(req, res, 200, result, { 'Cache-Control': 'public, max-age=120' });
    }

    if (req.method === 'GET' && url.pathname === '/v1/gifs/trending') {
      const limit = Math.min(48, Math.max(1, Number(url.searchParams.get('limit') || 24)));
      const pos = String(url.searchParams.get('pos') || '').trim();
      const category = String(url.searchParams.get('category') || 'trending').trim();
      const result = await fetchLiveGifs({ mode: 'trending', category, limit, pos });
      return sendJson(req, res, 200, result, { 'Cache-Control': 'public, max-age=120' });
    }

    if (req.method === 'GET' && url.pathname === '/v1/gifs/search') {
      const q = String(url.searchParams.get('q') || '').trim();
      const category = String(url.searchParams.get('category') || '').trim();
      const limit = Math.min(48, Math.max(1, Number(url.searchParams.get('limit') || 24)));
      const pos = String(url.searchParams.get('pos') || '').trim();
      const result = await fetchLiveGifs({ mode: q ? 'search' : 'trending', q, category, limit, pos });
      return sendJson(req, res, 200, result, { 'Cache-Control': 'public, max-age=60' });
    }

    if (req.method === 'POST' && url.pathname === '/v1/emojis/upload') {
      const authHeader = String(req.headers.authorization || '');
      const token = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
      if (!token) return sendJson(req, res, 401, { ok: false, error: 'Authentication required.' });
      const user = await verifyBearerUser(token);
      if (!user?.id) return sendJson(req, res, 401, { ok: false, error: 'Invalid or expired session.' });
      const body = await readJsonBody(req, 4 * 1024 * 1024);
      const rawData = String(body.dataUrl || body.data || '').trim();
      const rawCode = String(body.shortcode || '').toLowerCase().replace(/[^a-z0-9_]/g, '').slice(0, 32);
      if (rawCode.length < 2) {
        return sendJson(req, res, 400, { ok: false, error: 'Emoji name must be at least 2 letters, numbers, or underscores.' });
      }
      if (!rawData) {
        return sendJson(req, res, 400, { ok: false, error: 'No emoji image provided.' });
      }
      const match = rawData.match(/^data:(image\/(?:png|jpeg|jpg|webp|gif));base64,([A-Za-z0-9+/=]+)$/i);
      const contentType = match
        ? match[1].toLowerCase().replace('image/jpg', 'image/jpeg')
        : String(body.contentType || 'image/png').toLowerCase().replace('image/jpg', 'image/jpeg');
      const base64Payload = match ? match[2] : rawData;
      if (!['image/png', 'image/jpeg', 'image/webp', 'image/gif'].includes(contentType)) {
        return sendJson(req, res, 400, { ok: false, error: 'Only PNG, JPEG, WebP, or GIF emojis are allowed.' });
      }
      const buffer = Buffer.from(base64Payload, 'base64');
      if (!buffer.length || buffer.length > 2 * 1024 * 1024) {
        return sendJson(req, res, 400, { ok: false, error: 'Emoji file must be under 2 MB.' });
      }
      const extMap = { 'image/png': 'png', 'image/jpeg': 'png', 'image/webp': 'webp', 'image/gif': 'gif' };
      const ext = extMap[contentType] || 'png';
      const isAnimated = Boolean(body.isAnimated) || contentType === 'image/gif' || (contentType === 'image/webp' && buffer.includes(Buffer.from('ANIM')));
      const visibility = 'private';
      const emojiId = isUuid(body.emojiId) ? String(body.emojiId) : crypto.randomUUID();
      const objectPath = `${user.id}/custom-emojis/${emojiId}.${ext}`;
      const upload = await uploadStorageObjectAdmin({ bucket: 'kruz-media', objectPath, buffer, contentType });
      if (!upload.ok) {
        return sendJson(req, res, upload.status || 500, { ok: false, error: sanitizeUserError(upload.error, 'Could not upload emoji image.') });
      }
      const rpc = await callSupabaseRpc('create_custom_emoji', {
        p_id: emojiId,
        p_shortcode: rawCode,
        p_image_url: upload.publicUrl,
        p_format: ext,
        p_is_animated: isAnimated,
        p_visibility: visibility,
        p_community_slug: body.communitySlug || null,
      }, token);
      if (!rpc.ok) {
        const msg = sanitizeUserError(rpc.error, 'Could not save emoji.');
        const status = /premium/i.test(String(rpc.error || '')) ? 403 : (rpc.status || 400);
        return sendJson(req, res, status, { ok: false, error: msg });
      }
      return sendJson(req, res, 200, { ok: true, emoji: rpc.data });
    }

    return sendJson(req, res, 404, { ok: false, error: 'Not found' });
  } catch (err) {
    if (!res.headersSent && !res.writableEnded) {
      return sendJson(req, res, 400, {
        ok: false,
        error: sanitizeUserError(err instanceof Error ? err.message : '', 'Invalid request.'),
      });
    }
  }
});

server.requestTimeout = 30_000;
server.headersTimeout = 15_000;
server.keepAliveTimeout = 65_000;

server.on('clientError', (err, socket) => {
  if (err?.code === 'ECONNRESET' || !socket.writable) {
    try { socket.destroy(); } catch {}
    return;
  }
  try {
    socket.end('HTTP/1.1 400 Bad Request\r\nConnection: close\r\nContent-Length: 0\r\n\r\n');
  } catch {
    try { socket.destroy(); } catch {}
  }
});

if (process.env.KRUZ_DISABLE_AUTO_LISTEN !== '1') {
  const pushOutboxHandle = startPushOutboxWorker();
  const storiesCleanupHandle = startExpiredStoriesCleanupWorker();
  const schedulerHandle = startSchedulerWorker();
  attachRtcSignaling(server, { verifyBearerUser });

  let shuttingDown = false;
  function gracefulShutdown(signal) {
    if (shuttingDown) return;
    shuttingDown = true;
    clearInterval(ratePruneTimer);
    pushOutboxHandle?.stop?.();
    storiesCleanupHandle?.stop?.();
    schedulerHandle?.stop?.();
    void shutdownOgWorkers();
    const forceExit = setTimeout(() => process.exit(0), 5000);
    if (typeof forceExit.unref === 'function') forceExit.unref();
    try {
      server.close(() => {
        clearTimeout(forceExit);
        process.exit(0);
      });
    } catch {
      process.exit(0);
    }
  }

  process.once('SIGTERM', () => gracefulShutdown('SIGTERM'));
  process.once('SIGINT', () => gracefulShutdown('SIGINT'));

  server.listen(PORT, '0.0.0.0', () => {
    console.log(`kruz-backend listening on http://0.0.0.0:${PORT} (wasm v${getEngineVersion()}, app=${PUBLIC_APP_URL}, supabase=${isSupabaseConfigured()})`);
  });
} else {
  clearInterval(ratePruneTimer);
}
