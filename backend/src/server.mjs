import http from 'node:http';
import {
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
  fetchCommunityForOg,
  fetchGroupForOg,
  fetchPostForOg,
  fetchProfileForOg,
  fetchSupabaseTable,
  isSupabaseConfigured,
  refreshAccessToken,
  signInWithPassword,
  updateProfile,
  upsertProfile,
  verifyBearerUser,
} from './supabaseClient.mjs';
import {
  renderCommunityOgPng,
  renderDefaultOgPng,
  renderGroupOgPng,
  renderPostOgPng,
  renderProfileOgPng,
} from './ogRenderer.mjs';
import { startExpiredStoriesCleanupWorker, startPushOutboxWorker } from './fcmPush.mjs';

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

function sendJson(req, res, status, payload) {
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    ...resolveCorsHeaders(req),
  });
  res.end(JSON.stringify(payload));
}

function sendPng(res, buf) {
  res.writeHead(200, {
    'Content-Type': 'image/png',
    'Content-Length': buf.length,
    'Cache-Control': 'public, max-age=300, s-maxage=900',
  });
  res.end(buf);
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

function sendShareHtml(res, { title, description, canonicalUrl, imageUrl, ogType = 'website' }) {
  const t = escHtml(title);
  const d = escHtml(description);
  const u = escHtml(canonicalUrl);
  const img = escHtml(imageUrl);
  const html = `<!doctype html>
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
    <meta property="og:image:width" content="1200" />
    <meta property="og:image:height" content="630" />
    <meta property="og:image:alt" content="${t}" />
    <meta name="twitter:card" content="summary_large_image" />
    <meta name="twitter:title" content="${t}" />
    <meta name="twitter:description" content="${d}" />
    <meta name="twitter:image" content="${img}" />
    <link rel="canonical" href="${u}" />
    <meta http-equiv="refresh" content="0;url=${u}" />
  </head>
  <body style="background:#0c0c0e;color:#f4f4f6;font-family:Inter,system-ui,sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0;padding:24px;text-align:center;">
    <div>
      <p style="font-size:18px;font-weight:700;margin:0 0 8px;">${t}</p>
      <p style="font-size:14px;color:#9b9ba8;margin:0 0 18px;">Opening on Kruz...</p>
      <a href="${u}" style="display:inline-block;padding:10px 20px;border-radius:999px;background:#ff4f04;color:#ffffff;text-decoration:none;font-weight:700;font-size:14px;">Open in Kruz</a>
    </div>
  </body>
</html>`;
  res.writeHead(200, {
    'Content-Type': 'text/html; charset=utf-8',
    'Cache-Control': 'public, max-age=120, s-maxage=300',
  });
  res.end(html);
}

function resolvePostPreviewMediaUrl(post) {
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
  return null;
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let total = 0;
    const chunks = [];
    req.on('data', (chunk) => {
      total += chunk.length;
      if (total > MAX_BODY_BYTES) {
        reject(new Error('Body too large'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      try {
        const raw = Buffer.concat(chunks).toString('utf8');
        resolve(raw ? JSON.parse(raw) : {});
      } catch {
        reject(new Error('Invalid JSON'));
      }
    });
    req.on('error', reject);
  });
}

function isPrivateHost(hostname) {
  const h = hostname.toLowerCase().replace(/^\[|\]$/g, '');
  if (h === 'localhost' || h.endsWith('.localhost') || h.endsWith('.local') || h === '::1') return true;
  if (/^127\./.test(h) || /^10\./.test(h) || /^0\./.test(h) || /^169\.254\./.test(h)) return true;
  if (/^192\.168\./.test(h)) return true;
  const m172 = h.match(/^172\.(\d+)\./);
  if (m172 && Number(m172[1]) >= 16 && Number(m172[1]) <= 31) return true;
  if (/^(fc|fd|fe80)/i.test(h)) return true;
  return false;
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

async function fetchLinkPreview(rawUrl) {
  let parsed;
  try {
    parsed = new URL(rawUrl);
  } catch {
    return { ok: false, error: 'Invalid URL' };
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') {
    return { ok: false, error: 'Only http and https URLs are supported' };
  }
  if (isPrivateHost(parsed.hostname)) {
    return { ok: false, error: 'Host not permitted' };
  }

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 4000);
  try {
    const res = await fetch(parsed.toString(), {
      signal: controller.signal,
      redirect: 'follow',
      headers: { 'User-Agent': `KruzLinkPreview/1.0 (+${PUBLIC_APP_URL})` },
    });
    const finalUrl = new URL(res.url || parsed.toString());
    if (isPrivateHost(finalUrl.hostname)) {
      return { ok: false, error: 'Redirect host not permitted' };
    }
    const contentType = res.headers.get('content-type') || '';
    if (!contentType.includes('text/html')) {
      return {
        ok: true,
        url: finalUrl.toString(),
        siteName: finalUrl.hostname.replace(/^www\./, ''),
        title: finalUrl.hostname.replace(/^www\./, ''),
        description: '',
        image: '',
      };
    }
    const reader = res.body?.getReader();
    let html = '';
    if (reader) {
      let bytes = 0;
      const decoder = new TextDecoder();
      while (bytes < 128 * 1024) {
        const { done, value } = await reader.read();
        if (done) break;
        bytes += value.byteLength;
        html += decoder.decode(value, { stream: true });
      }
      reader.cancel().catch(() => {});
    } else {
      html = (await res.text()).slice(0, 128 * 1024);
    }

    const ogTitle =
      extractMeta(html, /<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']/i) ||
      extractMeta(html, /<title[^>]*>([^<]+)<\/title>/i) ||
      finalUrl.hostname.replace(/^www\./, '');
    const ogDesc =
      extractMeta(html, /<meta[^>]+property=["']og:description["'][^>]+content=["']([^"']+)["']/i) ||
      extractMeta(html, /<meta[^>]+name=["']description["'][^>]+content=["']([^"']+)["']/i);
    const ogSite =
      extractMeta(html, /<meta[^>]+property=["']og:site_name["'][^>]+content=["']([^"']+)["']/i) ||
      finalUrl.hostname.replace(/^www\./, '');
    const ogImage = extractMeta(html, /<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']/i);

    return {
      ok: true,
      url: finalUrl.toString(),
      siteName: ogSite.slice(0, 80),
      title: ogTitle.slice(0, 140),
      description: ogDesc.slice(0, 260),
      image: /^https?:\/\//i.test(ogImage) ? ogImage : '',
    };
  } catch (err) {
    return { ok: false, error: err instanceof Error ? err.message : 'Preview unavailable' };
  } finally {
    clearTimeout(timer);
  }
}

async function requireUser(req, res) {
  if (!isSupabaseConfigured()) {
    sendJson(req, res, 503, { ok: false, error: 'Supabase environment variables not configured' });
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

await initWasmEngine();

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || '127.0.0.1'}`);
  if (req.method === 'OPTIONS') {
    res.writeHead(204, resolveCorsHeaders(req));
    res.end();
    return;
  }

  try {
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

    // ─── Dynamic Open Graph Preview Images (1200x630 PNG) ──────────────────────
    if (req.method === 'GET' && url.pathname === '/og/default.png') {
      return sendPng(res, renderDefaultOgPng());
    }
    if (req.method === 'GET' && url.pathname.startsWith('/og/post/')) {
      const id = decodeURIComponent(url.pathname.slice('/og/post/'.length)).replace(/\.png$/i, '');
      const post = await fetchPostForOg(id);
      return sendPng(res, await renderPostOgPng(post));
    }
    if (req.method === 'GET' && url.pathname.startsWith('/og/u/')) {
      const handle = decodeURIComponent(url.pathname.slice('/og/u/'.length)).replace(/\.png$/i, '');
      const profile = await fetchProfileForOg(handle);
      return sendPng(res, await renderProfileOgPng(profile));
    }
    if (req.method === 'GET' && url.pathname.startsWith('/og/k/')) {
      const slug = decodeURIComponent(url.pathname.slice('/og/k/'.length)).replace(/\.png$/i, '');
      const comm = await fetchCommunityForOg(slug);
      return sendPng(res, await renderCommunityOgPng(comm));
    }
    if (req.method === 'GET' && url.pathname.startsWith('/og/g/')) {
      const code = decodeURIComponent(url.pathname.slice('/og/g/'.length)).replace(/\.png$/i, '');
      const group = await fetchGroupForOg(code);
      return sendPng(res, await renderGroupOgPng(group));
    }

    // ─── Crawler-Aware Share HTML Routes ───────────────────────────────────────
    if (req.method === 'GET' && (url.pathname.startsWith('/share/post/') || url.pathname.startsWith('/share/p/'))) {
      const prefix = url.pathname.startsWith('/share/post/') ? '/share/post/' : '/share/p/';
      const id = decodeURIComponent(url.pathname.slice(prefix.length)).replace(/\/+$/, '');
      const post = await fetchPostForOg(id);
      if (!post) {
        return sendShareHtml(res, {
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
      const previewMedia = resolvePostPreviewMediaUrl(post);
      return sendShareHtml(res, {
        title: `${aName} (@${aHandle}) on Kruz`,
        description: desc,
        canonicalUrl: `${PUBLIC_APP_URL}/post/${encodeURIComponent(post.id)}`,
        imageUrl: previewMedia || author.avatar_url || `${PUBLIC_API_URL}/og/post/${encodeURIComponent(post.id)}.png`,
        ogType: 'article',
      });
    }

    if (req.method === 'GET' && url.pathname.startsWith('/share/u/')) {
      const handle = decodeURIComponent(url.pathname.slice('/share/u/'.length)).replace(/^@+/, '').replace(/\/+$/, '');
      const profile = await fetchProfileForOg(handle);
      if (!profile) {
        return sendShareHtml(res, {
          title: `@${handle} on Kruz`,
          description: 'View profile on Kruz.',
          canonicalUrl: `${PUBLIC_APP_URL}/u/${encodeURIComponent(handle)}`,
          imageUrl: `${PUBLIC_API_URL}/og/default.png`,
          ogType: 'profile',
        });
      }
      const pName = profile.display_name || profile.handle;
      return sendShareHtml(res, {
        title: `${pName} (@${profile.handle}) on Kruz`,
        description: String(profile.bio || `${pName} on Kruz · ${profile.followers_count || 0} followers`).slice(0, 200),
        canonicalUrl: `${PUBLIC_APP_URL}/u/${encodeURIComponent(profile.handle)}`,
        imageUrl: profile.avatar_url || profile.banner_url || `${PUBLIC_API_URL}/og/u/${encodeURIComponent(profile.handle)}.png`,
        ogType: 'profile',
      });
    }

    if (req.method === 'GET' && url.pathname.startsWith('/share/k/')) {
      const rawSlug = decodeURIComponent(url.pathname.slice('/share/k/'.length)).replace(/\/+$/, '');
      const comm = await fetchCommunityForOg(rawSlug);
      if (!comm) {
        return sendShareHtml(res, {
          title: `k/${rawSlug} on Kruz`,
          description: 'Join this community on Kruz Squads.',
          canonicalUrl: `${PUBLIC_APP_URL}/k/${encodeURIComponent(rawSlug)}`,
          imageUrl: `${PUBLIC_API_URL}/og/default.png`,
        });
      }
      const cleanSlug = String(comm.slug || '').replace(/^k\//i, '');
      const commMemberCount = Number(comm.members_count || 0);
      return sendShareHtml(res, {
        title: `${comm.name} (${comm.slug}) on Kruz`,
        description: String(comm.description || `Join ${comm.slug} · ${commMemberCount} ${commMemberCount === 1 ? 'member' : 'members'}`).slice(0, 200),
        canonicalUrl: `${PUBLIC_APP_URL}/k/${encodeURIComponent(cleanSlug)}`,
        imageUrl: comm.banner_url || comm.icon_url || `${PUBLIC_API_URL}/og/k/${encodeURIComponent(cleanSlug)}.png`,
      });
    }

    if (req.method === 'GET' && url.pathname.startsWith('/share/g/')) {
      const code = decodeURIComponent(url.pathname.slice('/share/g/'.length)).replace(/\/+$/, '');
      const group = await fetchGroupForOg(code);
      if (!group) {
        return sendShareHtml(res, {
          title: 'Join group chat on Kruz',
          description: 'Accept this invite to join a group chat on Kruz.',
          canonicalUrl: `${PUBLIC_APP_URL}/g/${encodeURIComponent(code)}`,
          imageUrl: `${PUBLIC_API_URL}/og/default.png`,
        });
      }
      const ref = group.invite_code || group.id;
      const groupMemberCount = Number(group.members_count || 0);
      return sendShareHtml(res, {
        title: `${group.title} on Kruz`,
        description: String(group.description || `Join this group chat · ${groupMemberCount} ${groupMemberCount === 1 ? 'member' : 'members'}`).slice(0, 200),
        canonicalUrl: `${PUBLIC_APP_URL}/g/${encodeURIComponent(ref)}`,
        imageUrl: group.banner_url || group.avatar_url || `${PUBLIC_API_URL}/og/g/${encodeURIComponent(ref)}.png`,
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
      const rpc = await callSupabaseRpc(
        'admin_update_user',
        {
          p_user_id: body.userId || body.p_user_id,
          p_account_tier: body.accountTier ?? body.p_account_tier ?? 'free',
          p_affiliated_org: body.clearAffiliation ? null : (body.affiliatedOrg ?? body.p_affiliated_org ?? null),
          p_clear_affiliation: Boolean(body.clearAffiliation ?? body.p_clear_affiliation),
          p_is_banned: Boolean(body.isBanned ?? body.p_is_banned),
          p_ban_reason: String(body.banReason ?? body.p_ban_reason ?? ''),
          p_kz_delta: Number(body.kzDelta ?? body.p_kz_delta ?? 0) || 0,
        },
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

    if (req.method === 'DELETE' && url.pathname.startsWith('/v1/posts/')) {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const postId = decodeURIComponent(url.pathname.slice('/v1/posts/'.length)).trim();
      const rpc = await callSupabaseRpc('delete_own_post', { p_post_id: postId }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/analytics') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const range = url.searchParams.get('range') || '28D';
      const rpc = await callSupabaseRpc('fetch_my_analytics', { p_range: range }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
        const rows = await fetchSupabaseTable('posts', 'kind=eq.pulse&order=created_at.desc&limit=40');
        items = rows.map((r) => ({
          id: r.id,
          authorKey: r.author_id,
          likes: r.likes_count || 0,
          replies: r.replies_count || 0,
          authorReplies: 0,
          reposts: r.reposts_count || 0,
          quotes: 0,
          bookmarks: r.bookmarks_count || 0,
          views: r.views_count || 0,
          dwellSecs: 10,
          kzVolume: 0,
          ageHours: Math.max(0.1, (Date.now() - Date.parse(r.created_at || '')) / 3_600_000 || 1),
          affinity: 1,
          negSignals: 0,
        }));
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/claim-daily') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('claim_daily_kz_reward', {}, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/polls/vote') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('toggle_poll_vote', { p_post_id: body.postId, p_option_id: body.optionId }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/vibe/join') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc(
        'join_vibe_queue',
        { p_mode: body.mode || 'video', p_campus: body.campus || 'ALL', p_topic: body.topic || 'Any' },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/chat/dm') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('start_or_get_dm', { p_other_user_id: body.otherUserId }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/join') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('join_community', { p_slug: body.slug }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/leave') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('leave_community', { p_slug: body.slug }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/groups/leave') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('leave_group_chat', { p_conversation_id: body.conversationId }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/communities/members') {
      const slug = url.searchParams.get('slug') || '';
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 60)));
      const token = (req.headers.authorization || '').startsWith('Bearer ') ? (req.headers.authorization || '').slice(7).trim() : '';
      const rpc = await callSupabaseRpc('list_community_members', { p_slug: slug, p_limit: limit }, token || undefined);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/groups/members') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const conversationId = url.searchParams.get('conversationId') || url.searchParams.get('id') || '';
      const limit = Math.min(200, Math.max(1, Number(url.searchParams.get('limit') || 60)));
      const rpc = await callSupabaseRpc('list_group_members', { p_conversation_id: conversationId, p_limit: limit }, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
          ai_preferences: body.aiPreferences ?? body.ai_preferences,
          notification_preferences: body.notificationPreferences ?? body.notification_preferences,
          data_saver: body.dataSaver ?? body.data_saver,
          theme_mode: body.themeMode ?? body.theme_mode,
        },
        userBearerToken: auth.token,
      });
      return sendJson(req, res, updated.ok ? 200 : updated.status || 400, updated);
    }

    if (req.method === 'GET' && url.pathname === '/v1/auth/check-handle') {
      const rawHandle = url.searchParams.get('handle') || '';
      const rpc = await callSupabaseRpc('check_handle_availability', { p_handle: rawHandle });
      if (!rpc.ok || !rpc.data) {
        return sendJson(req, res, rpc.status || 502, { ok: false, error: 'Could not check username availability' });
      }
      return sendJson(req, res, 200, { ok: true, ...rpc.data });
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
        userBearerToken: auth.token,
      });
      return sendJson(req, res, synced.ok ? 200 : synced.status || 400, synced);
    }

    if (req.method === 'GET' && url.pathname === '/v1/friends/mutual') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('list_mutual_friends', {}, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/calls') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('list_my_calls', {}, auth.token);
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
        },
        auth.token,
      );
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(req, res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    return sendJson(req, res, 404, { ok: false, error: 'Not found' });
  } catch (err) {
    return sendJson(req, res, 400, { ok: false, error: err instanceof Error ? err.message : 'Bad request' });
  }
});

startPushOutboxWorker();
startExpiredStoriesCleanupWorker();

server.listen(PORT, '0.0.0.0', () => {
  console.log(`kruz-backend listening on http://0.0.0.0:${PORT} (wasm v${getEngineVersion()}, app=${PUBLIC_APP_URL}, supabase=${isSupabaseConfigured()})`);
});
