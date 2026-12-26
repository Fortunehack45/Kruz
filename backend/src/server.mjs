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
  fetchSupabaseTable,
  isSupabaseConfigured,
  updateProfile,
  upsertProfile,
  verifyBearerUser,
} from './supabaseClient.mjs';

const PORT = Number(process.env.PORT || 8080);
const CORS_ORIGIN = process.env.CORS_ORIGIN || '*';
const MAX_BODY_BYTES = 1024 * 1024;

function sendJson(res, status, payload) {
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': CORS_ORIGIN,
    'Access-Control-Allow-Methods': 'GET, POST, PATCH, DELETE, OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type, Authorization',
  });
  res.end(JSON.stringify(payload));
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
      headers: { 'User-Agent': 'KruzLinkPreview/1.0 (+https://kruz.ng)' },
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
    sendJson(res, 503, { ok: false, error: 'Supabase environment variables not configured' });
    return null;
  }
  const user = await verifyBearerUser(req.headers.authorization || '');
  if (!user) {
    sendJson(res, 401, { ok: false, error: 'Unauthorized' });
    return null;
  }
  const token = (req.headers.authorization || '').slice(7).trim();
  return { user, token };
}

await initWasmEngine();

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url || '/', `http://${req.headers.host || '127.0.0.1'}`);
  if (req.method === 'OPTIONS') {
    res.writeHead(204, {
      'Access-Control-Allow-Origin': CORS_ORIGIN,
      'Access-Control-Allow-Methods': 'GET, POST, PATCH, DELETE, OPTIONS',
      'Access-Control-Allow-Headers': 'Content-Type, Authorization',
    });
    res.end();
    return;
  }

  try {
    if (req.method === 'GET' && url.pathname === '/') {
      return sendJson(res, 200, {
        ok: true,
        service: 'kruz-backend',
        status: 'live',
        engineVersion: getEngineVersion(),
        wasmLoaded: isWasmLoaded(),
        supabaseConfigured: isSupabaseConfigured(),
        health: '/health',
      });
    }

    if (req.method === 'GET' && url.pathname === '/health') {
      return sendJson(res, 200, {
        ok: true,
        service: 'kruz-backend',
        engineVersion: getEngineVersion(),
        wasmLoaded: isWasmLoaded(),
        supabaseConfigured: isSupabaseConfigured(),
      });
    }

    if (req.method === 'GET' && url.pathname === '/v1/link-preview') {
      const target = url.searchParams.get('url') || '';
      const preview = await fetchLinkPreview(target);
      return sendJson(res, preview.ok ? 200 : 400, preview);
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
      return sendJson(res, 200, {
        engineVersion: getEngineVersion(),
        ranked: rankForYou(items || []),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/feed/reels') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, {
        engineVersion: getEngineVersion(),
        ranked: rankReels(body.items || []),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/feed/stories') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, {
        engineVersion: getEngineVersion(),
        ranked: rankStories(body.items || []),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/feed/squads') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, {
        engineVersion: getEngineVersion(),
        ranked: rankSquads(body.items || []),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/market/quote') {
      const body = await readJsonBody(req);
      return sendJson(res, 200, {
        engineVersion: getEngineVersion(),
        quote: quoteBundle(body),
      });
    }

    if (req.method === 'POST' && url.pathname === '/v1/market/trade') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const q = quoteBundle({
        supply: Number(body.supply ?? 1),
        buyBudgetKz: body.side === 'buy' ? Number(body.kzAmount ?? 0) : 0,
        sellShares: body.side === 'sell' ? Number(body.shares ?? 0) : 0,
      });
      const rpc = await callSupabaseRpc(
        'execute_kz_trade',
        {
          p_post_id: body.postId,
          p_ticker: body.ticker || 'KRUZ',
          p_side: body.side,
          p_shares: body.side === 'buy' ? Number(q.buyShares.toFixed(4)) : Number(body.shares ?? 0),
          p_kz_amount: body.side === 'buy' ? Number(body.kzAmount ?? 0) : Number(q.sellProceeds.toFixed(2)),
          p_fee_kz: Number((Number(body.kzAmount ?? q.sellProceeds) * 0.03).toFixed(2)),
          p_spot_after_kz: Number((body.side === 'buy' ? q.newSpotAfterBuy : q.spot).toFixed(4)),
        },
        auth.token,
      );
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/wallet/claim-daily') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const rpc = await callSupabaseRpc('claim_daily_kz_reward', {}, auth.token);
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/polls/vote') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('toggle_poll_vote', { p_post_id: body.postId, p_option_id: body.optionId }, auth.token);
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/chat/dm') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('start_or_get_dm', { p_other_user_id: body.otherUserId }, auth.token);
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'GET' && url.pathname === '/v1/communities') {
      const q = (url.searchParams.get('q') || '').trim().toLowerCase();
      const rows = await fetchSupabaseTable('communities', 'order=members_count.desc&limit=50');
      const filtered = q
        ? rows.filter((c) => `${c.slug} ${c.name} ${c.description}`.toLowerCase().includes(q))
        : rows;
      return sendJson(res, 200, { ok: true, communities: filtered });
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
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/join') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('join_community', { p_slug: body.slug }, auth.token);
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/communities/leave') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('leave_community', { p_slug: body.slug }, auth.token);
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(res, 200, { ok: true, groups: filtered });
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
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
    }

    if (req.method === 'POST' && url.pathname === '/v1/groups/leave') {
      const auth = await requireUser(req, res);
      if (!auth) return;
      const body = await readJsonBody(req);
      const rpc = await callSupabaseRpc('leave_group_chat', { p_conversation_id: body.conversationId }, auth.token);
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
      return sendJson(res, rpc.ok ? 200 : rpc.status || 400, rpc);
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
          avatar_url: body.avatarUrl ?? body.avatar_url,
          banner_url: body.bannerUrl ?? body.banner_url,
          avatar_shape: body.avatarShape ?? body.avatar_shape,
        },
        userBearerToken: auth.token,
      });
      return sendJson(res, updated.ok ? 200 : updated.status || 400, updated);
    }

    if (req.method === 'GET' && url.pathname === '/v1/auth/check-handle') {
      const rawHandle = url.searchParams.get('handle') || '';
      const rpc = await callSupabaseRpc('check_handle_availability', { p_handle: rawHandle });
      if (!rpc.ok || !rpc.data) {
        return sendJson(res, rpc.status || 502, { ok: false, error: 'Could not check username availability' });
      }
      return sendJson(res, 200, { ok: true, ...rpc.data });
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
        return sendJson(res, rpc.status || 502, { ok: false, error: 'Could not suggest usernames', suggestions: [] });
      }
      return sendJson(res, 200, { ok: true, suggestions: rpc.data });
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
        interests: body.interests,
        avatarUrl: body.avatarUrl,
        userBearerToken: auth.token,
      });
      return sendJson(res, synced.ok ? 200 : synced.status || 400, synced);
    }

    return sendJson(res, 404, { ok: false, error: 'Not found' });
  } catch (err) {
    return sendJson(res, 400, { ok: false, error: err instanceof Error ? err.message : 'Bad request' });
  }
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`kruz-backend listening on http://0.0.0.0:${PORT} (wasm v${getEngineVersion()}, supabase=${isSupabaseConfigured()})`);
});
