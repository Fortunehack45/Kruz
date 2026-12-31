import dns from 'node:dns/promises';
import fs from 'node:fs';
import net from 'node:net';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { Worker } from 'node:worker_threads';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ASSETS_DIR = path.resolve(__dirname, '../assets');
const FONTS_DIR = path.resolve(__dirname, '../fonts');
const OG_WORKER_URL = new URL('./ogWorker.mjs', import.meta.url);

const FONT_FILES = [
  path.join(FONTS_DIR, 'inter_regular.ttf'),
  path.join(FONTS_DIR, 'inter_medium.ttf'),
  path.join(FONTS_DIR, 'inter_semibold.ttf'),
  path.join(FONTS_DIR, 'inter_bold.ttf'),
  path.join(FONTS_DIR, 'inter_extrabold.ttf'),
].filter((p) => fs.existsSync(p));

const MASCOT_PATH = path.join(ASSETS_DIR, 'kruz-mascot.png');
const DEFAULT_OG_PATH = path.join(ASSETS_DIR, 'og-default.png');

const MASCOT_DATA_URI = fs.existsSync(MASCOT_PATH)
  ? `data:image/png;base64,${fs.readFileSync(MASCOT_PATH).toString('base64')}`
  : '';

let cachedDefaultOg = fs.existsSync(DEFAULT_OG_PATH) ? fs.readFileSync(DEFAULT_OG_PATH) : null;

const MAX_CACHE_BYTES = 30 * 1024 * 1024; // 30 MB byte-capped LRU
const CACHE_TTL_MS = 120_000;
const MAX_REMOTE_IMAGE_BYTES = Math.floor(2.5 * 1024 * 1024); // 2.5 MB stream cap
const OG_POOL_SIZE = 2;

const pngCache = new Map();
let pngCacheBytes = 0;
const inflightRenders = new Map();

function getCached(key) {
  const entry = pngCache.get(key);
  if (!entry) return null;
  if (Date.now() > entry.exp) {
    pngCache.delete(key);
    pngCacheBytes -= entry.buf.length;
    return null;
  }
  pngCache.delete(key);
  pngCache.set(key, entry);
  return entry.buf;
}

function setCached(key, buf) {
  if (!Buffer.isBuffer(buf) || buf.length === 0) return buf;
  if (buf.length > MAX_CACHE_BYTES) return buf;
  const existing = pngCache.get(key);
  if (existing) {
    pngCache.delete(key);
    pngCacheBytes -= existing.buf.length;
  }
  while (pngCacheBytes + buf.length > MAX_CACHE_BYTES && pngCache.size > 0) {
    const oldestKey = pngCache.keys().next().value;
    if (oldestKey === undefined) break;
    const oldEntry = pngCache.get(oldestKey);
    pngCache.delete(oldestKey);
    if (oldEntry) pngCacheBytes -= oldEntry.buf.length;
  }
  pngCache.set(key, { buf, exp: Date.now() + CACHE_TTL_MS });
  pngCacheBytes += buf.length;
  return buf;
}

function renderCoalesced(cacheKey, renderFn) {
  const hit = getCached(cacheKey);
  if (hit) return Promise.resolve(hit);
  const existing = inflightRenders.get(cacheKey);
  if (existing) return existing;
  const promise = (async () => {
    try {
      const buf = await renderFn();
      return setCached(cacheKey, buf);
    } finally {
      inflightRenders.delete(cacheKey);
    }
  })();
  inflightRenders.set(cacheKey, promise);
  return promise;
}

export function isPrivateIp(ipRaw) {
  const ip = String(ipRaw || '').trim().toLowerCase().replace(/^\[|\]$/g, '');
  if (!ip) return true;
  if (ip === '::1' || ip === '::') return true;
  if (ip.startsWith('::ffff:')) {
    return isPrivateIp(ip.slice(7));
  }
  if (/^(fc|fd|fe8|fe9|fea|feb)/i.test(ip)) return true;
  const v4 = ip.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (v4) {
    const a = Number(v4[1]);
    const b = Number(v4[2]);
    if (a === 0 || a === 10 || a === 127) return true;
    if (a === 169 && b === 254) return true;
    if (a === 172 && b >= 16 && b <= 31) return true;
    if (a === 192 && b === 168) return true;
    if (a === 100 && b >= 64 && b <= 127) return true;
    if (a >= 224) return true;
    return false;
  }
  return net.isIP(ip) === 0;
}

export function isPrivateHost(hostname) {
  const h = String(hostname || '').toLowerCase().replace(/^\[|\]$/g, '');
  if (!h) return true;
  if (h === 'localhost' || h.endsWith('.localhost') || h.endsWith('.local') || h.endsWith('.internal')) return true;
  if (net.isIP(h) !== 0) return isPrivateIp(h);
  return false;
}

export async function isSafePublicHostname(hostname) {
  const h = String(hostname || '').trim().replace(/^\[|\]$/g, '');
  if (isPrivateHost(h)) return false;
  if (net.isIP(h) !== 0) return !isPrivateIp(h);
  try {
    const records = await dns.lookup(h, { all: true, verbatim: true });
    if (!Array.isArray(records) || records.length === 0) return false;
    return records.every((rec) => rec?.address && !isPrivateIp(rec.address));
  } catch {
    return false;
  }
}

export async function fetchWithSafeRedirects(
  rawUrl,
  {
    signal,
    headers = {},
    maxHops = 4,
    fetchImpl = fetch,
    isSafeHostnameImpl = isSafePublicHostname,
  } = {},
) {
  let currentUrl;
  try {
    currentUrl = new URL(String(rawUrl || '').trim());
  } catch {
    return { ok: false, error: 'Invalid URL' };
  }
  if (currentUrl.protocol !== 'http:' && currentUrl.protocol !== 'https:') {
    return { ok: false, error: 'Only http and https URLs are supported' };
  }
  if (!(await isSafeHostnameImpl(currentUrl.hostname))) {
    return { ok: false, error: 'Host not permitted' };
  }

  for (let hop = 0; hop <= maxHops; hop += 1) {
    const res = await fetchImpl(currentUrl.toString(), {
      signal,
      redirect: 'manual',
      headers,
    });
    if (res.status >= 300 && res.status < 400) {
      res.body?.cancel?.().catch(() => {});
      if (hop === maxHops) {
        return { ok: false, error: 'Too many redirects' };
      }
      const location = res.headers.get('location');
      if (!location) {
        return { ok: false, error: 'Invalid redirect' };
      }
      let nextUrl;
      try {
        nextUrl = new URL(location, currentUrl);
      } catch {
        return { ok: false, error: 'Invalid redirect URL' };
      }
      if (nextUrl.protocol !== 'http:' && nextUrl.protocol !== 'https:') {
        return { ok: false, error: 'Redirect protocol not permitted' };
      }
      if (!(await isSafeHostnameImpl(nextUrl.hostname))) {
        return { ok: false, error: 'Redirect host not permitted' };
      }
      currentUrl = nextUrl;
      continue;
    }
    return { ok: true, res, finalUrl: currentUrl };
  }
  return { ok: false, error: 'Too many redirects' };
}

// ─── 2-Worker Resvg Pool ────────────────────────────────────────────────────
let workerPool = [];
let workerPoolClosing = false;
let nextJobId = 1;
let rrIdx = 0;

function createPoolSlot() {
  const worker = new Worker(OG_WORKER_URL);
  if (typeof worker.unref === 'function') worker.unref();
  const slot = { worker, pending: new Map(), dead: false };
  worker.on('message', (msg) => {
    const entry = slot.pending.get(msg?.id);
    if (!entry) return;
    slot.pending.delete(msg.id);
    if (msg.error) {
      entry.reject(new Error(msg.error));
    } else {
      entry.resolve(Buffer.from(msg.png));
    }
  });
  const onFail = (err) => {
    slot.dead = true;
    for (const entry of slot.pending.values()) {
      entry.reject(err instanceof Error ? err : new Error('OG worker exited'));
    }
    slot.pending.clear();
  };
  worker.on('error', onFail);
  worker.on('exit', () => {
    onFail(new Error('OG worker exited'));
    if (!workerPoolClosing) {
      const idx = workerPool.indexOf(slot);
      if (idx !== -1) workerPool[idx] = createPoolSlot();
    }
  });
  return slot;
}

function getPoolSlot() {
  if (workerPoolClosing || process.env.KRUZ_OG_WORKERS === '0') return null;
  if (workerPool.length === 0) {
    for (let i = 0; i < OG_POOL_SIZE; i += 1) {
      workerPool.push(createPoolSlot());
    }
  }
  const slot = workerPool[rrIdx % workerPool.length];
  rrIdx = (rrIdx + 1) % workerPool.length;
  if (!slot || slot.dead) return null;
  return slot;
}

export async function shutdownOgWorkers() {
  workerPoolClosing = true;
  const slots = workerPool;
  workerPool = [];
  await Promise.allSettled(slots.map((s) => s.worker.terminate()));
}

function cleanText(raw) {
  let s = String(raw || '');
  s = s.replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, ' ');
  s = s.replace(/[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/g, '');
  s = s.replace(/\s+/g, ' ').trim();
  s = s.replace(/\u2014/g, '-');
  return s;
}

function escXml(raw) {
  return cleanText(raw)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');
}

function wrapLines(text, maxChars, maxLines) {
  const cleaned = cleanText(text);
  if (!cleaned) return [];
  const words = cleaned.split(' ');
  const lines = [];
  let current = '';
  for (let i = 0; i < words.length; i++) {
    const w = words[i];
    const candidate = current ? `${current} ${w}` : w;
    if (candidate.length <= maxChars) {
      current = candidate;
    } else {
      if (current) {
        lines.push(current);
        if (lines.length === maxLines) {
          const last = lines[maxLines - 1];
          lines[maxLines - 1] = last.length > maxChars - 3 ? `${last.slice(0, maxChars - 3)}...` : `${last}...`;
          return lines;
        }
      }
      current = w.length > maxChars ? `${w.slice(0, maxChars - 3)}...` : w;
    }
  }
  if (current && lines.length < maxLines) lines.push(current);
  return lines;
}

function fmtCount(n) {
  const v = Number(n || 0);
  if (v >= 1_000_000) return `${(v / 1_000_000).toFixed(1).replace(/\.0$/, '')}M`;
  if (v >= 1_000) return `${(v / 1_000).toFixed(1).replace(/\.0$/, '')}K`;
  return String(Math.max(0, Math.round(v)));
}

function initialsOf(name, fallback = 'K') {
  const parts = cleanText(name).split(' ').filter(Boolean);
  const init = parts.slice(0, 2).map((p) => p[0] || '').join('').toUpperCase();
  return escXml(init || fallback);
}

function safeAccent(hex) {
  const s = String(hex || '').trim();
  return /^#[0-9a-f]{6}$/i.test(s) ? s : '#FF4F04';
}

async function fetchRemoteImageAsDataUri(rawUrl) {
  const urlStr = String(rawUrl || '').trim();
  if (!urlStr || urlStr === 'null') return null;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 2500);
  try {
    const fetched = await fetchWithSafeRedirects(urlStr, {
      signal: controller.signal,
      headers: { 'User-Agent': 'KruzOgRenderer/1.0 (+https://app.kruzsocial.xyz)' },
    });
    if (!fetched.ok) return null;
    const { res } = fetched;
    if (!res.ok) return null;
    const ct = (res.headers.get('content-type') || '').split(';')[0].trim().toLowerCase();
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(ct)) return null;

    const declaredLen = Number(res.headers.get('content-length') || 0);
    if (declaredLen > MAX_REMOTE_IMAGE_BYTES) return null;

    const reader = res.body?.getReader();
    let buf;
    if (reader) {
      const chunks = [];
      let total = 0;
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        total += value.byteLength;
        if (total > MAX_REMOTE_IMAGE_BYTES) {
          reader.cancel().catch(() => {});
          return null;
        }
        chunks.push(Buffer.from(value));
      }
      buf = Buffer.concat(chunks, total);
    } else {
      const ab = await res.arrayBuffer();
      if (!ab || ab.byteLength === 0 || ab.byteLength > MAX_REMOTE_IMAGE_BYTES) return null;
      buf = Buffer.from(ab);
    }
    if (!buf || buf.length === 0 || buf.length > MAX_REMOTE_IMAGE_BYTES) return null;
    return `data:${ct};base64,${buf.toString('base64')}`;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function renderSvgToPngSync(svg) {
  const { Resvg } = await import('@resvg/resvg-js');
  const resvg = new Resvg(svg, {
    background: '#0C0C0E',
    fitTo: { mode: 'width', value: 1200 },
    font: {
      fontFiles: FONT_FILES,
      loadSystemFonts: false,
      defaultFontFamily: 'Inter',
    },
  });
  return Buffer.from(resvg.render().asPng());
}

async function renderSvgToPng(svg) {
  const slot = getPoolSlot();
  if (!slot) {
    return await renderSvgToPngSync(svg);
  }
  const id = nextJobId++;
  try {
    return await new Promise((resolve, reject) => {
      const timeout = setTimeout(() => {
        slot.pending.delete(id);
        reject(new Error('OG worker timeout'));
      }, 5000);
      slot.pending.set(id, {
        resolve: (buf) => {
          clearTimeout(timeout);
          resolve(buf);
        },
        reject: (err) => {
          clearTimeout(timeout);
          reject(err);
        },
      });
      slot.worker.postMessage({ id, svg });
    });
  } catch {
    return await renderSvgToPngSync(svg);
  }
}

function renderSealSvg(tier, x, y, size = 26) {
  const t = String(tier || 'free').toLowerCase();
  if (t === 'free' || !t) return '';
  const isOrg = t.startsWith('org_');
  const isGov = t === 'gov_school';
  const fill = isOrg
    ? 'url(#kruzOrgSeal)'
    : isGov
      ? 'url(#kruzGovSeal)'
      : '#FF4F04';
  const cx = x + size / 2;
  const cy = y + size / 2;
  const r = size / 2;
  return `
    <g>
      <circle cx="${cx}" cy="${cy}" r="${r}" fill="${fill}" />
      <path d="M ${cx - r * 0.42} ${cy + r * 0.02} L ${cx - r * 0.12} ${cy + r * 0.32} L ${cx + r * 0.44} ${cy - r * 0.28}"
            fill="none" stroke="#FFFFFF" stroke-width="${Math.max(2.2, size * 0.12)}" stroke-linecap="round" stroke-linejoin="round" />
    </g>
  `;
}

function pluralMembers(n) {
  const num = Number(n || 0);
  return `${fmtCount(num)} ${num === 1 ? 'member' : 'members'}`;
}

function renderAffiliateBadgeSvg(id, dataUri, x, y, size = 26) {
  if (!dataUri) return '';
  const rx = Math.max(4, Math.round(size * 0.24));
  const clipId = `aff-clip-${id}`;
  return `
    <g>
      <defs><clipPath id="${clipId}"><rect x="${x}" y="${y}" width="${size}" height="${size}" rx="${rx}" ry="${rx}" /></clipPath></defs>
      <image href="${dataUri}" x="${x}" y="${y}" width="${size}" height="${size}" clip-path="url(#${clipId})" preserveAspectRatio="xMidYMid slice" />
      <rect x="${x}" y="${y}" width="${size}" height="${size}" rx="${rx}" ry="${rx}" fill="none" stroke="rgba(255,255,255,0.12)" stroke-width="0.35" />
    </g>
  `;
}

function sharedDefs() {
  return `
    <defs>
      <linearGradient id="kruzOrgSeal" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop offset="0%" stop-color="#FF9A5C" />
        <stop offset="48%" stop-color="#FF4F04" />
        <stop offset="100%" stop-color="#FF7833" />
      </linearGradient>
      <linearGradient id="kruzGovSeal" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop offset="0%" stop-color="#E89A72" />
        <stop offset="52%" stop-color="#9E8278" />
        <stop offset="100%" stop-color="#6B7280" />
      </linearGradient>
      <linearGradient id="cardBgGrad" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop offset="0%" stop-color="#141419" />
        <stop offset="100%" stop-color="#0E0E12" />
      </linearGradient>
      <linearGradient id="bannerFallback" x1="0%" y1="0%" x2="100%" y2="100%">
        <stop offset="0%" stop-color="#2A140C" />
        <stop offset="55%" stop-color="#16161B" />
        <stop offset="100%" stop-color="#0C0C0E" />
      </linearGradient>
    </defs>
  `;
}

function footerBrand(label = 'app.kruzsocial.xyz') {
  const mascot = MASCOT_DATA_URI
    ? `<defs><clipPath id="footer-mascot-clip"><rect x="1084" y="544" width="44" height="44" rx="11" ry="11" /></clipPath></defs>
       <image href="${MASCOT_DATA_URI}" x="1084" y="544" width="44" height="44" clip-path="url(#footer-mascot-clip)" preserveAspectRatio="xMidYMid meet" />`
    : '';
  return `
    <g>
      ${mascot}
      <text x="1070" y="574" text-anchor="end" font-family="Inter" font-size="22" font-weight="700" fill="#8C8C9A">${escXml(label)}</text>
    </g>
  `;
}

function avatarBlock({ id, x, y, size, isSquare, dataUri, initials, bgHex = '#23232C' }) {
  const rx = isSquare ? Math.round(size * 0.24) : size / 2;
  const clipId = `av-clip-${id}`;
  if (dataUri) {
    return `
      <defs><clipPath id="${clipId}"><rect x="${x}" y="${y}" width="${size}" height="${size}" rx="${rx}" ry="${rx}" /></clipPath></defs>
      <rect x="${x - 4}" y="${y - 4}" width="${size + 8}" height="${size + 8}" rx="${rx + 4}" ry="${rx + 4}" fill="#0C0C0E" />
      <image href="${dataUri}" x="${x}" y="${y}" width="${size}" height="${size}" clip-path="url(#${clipId})" preserveAspectRatio="xMidYMid slice" />
    `;
  }
  return `
    <rect x="${x - 4}" y="${y - 4}" width="${size + 8}" height="${size + 8}" rx="${rx + 4}" ry="${rx + 4}" fill="#0C0C0E" />
    <rect x="${x}" y="${y}" width="${size}" height="${size}" rx="${rx}" ry="${rx}" fill="${safeAccent(bgHex)}" />
    <text x="${x + size / 2}" y="${y + size * 0.62}" text-anchor="middle" font-family="Inter" font-size="${Math.round(size * 0.36)}" font-weight="800" fill="#FFFFFF">${initials}</text>
  `;
}

export async function renderDefaultOgPng() {
  if (cachedDefaultOg) return cachedDefaultOg;
  const imgTag = MASCOT_DATA_URI
    ? `<image href="${MASCOT_DATA_URI}" x="380" y="95" width="440" height="440" preserveAspectRatio="xMidYMid meet" />`
    : `<text x="600" y="340" text-anchor="middle" font-family="Inter" font-size="96" font-weight="800" fill="#FF4F04">Kruz</text>`;
  const svg = `
    <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
      <rect width="1200" height="630" fill="#000000" />
      ${imgTag}
    </svg>
  `;
  cachedDefaultOg = await renderSvgToPng(svg);
  return cachedDefaultOg;
}

export async function renderPostOgPng(post) {
  if (!post || !post.id) return renderDefaultOgPng();
  const ver = String(post.edited_at || post.created_at || '');
  const cacheKey = `post:${post.id}:${ver}`;
  return renderCoalesced(cacheKey, async () => {
    const author = post.author || {};
    const displayName = cleanText(author.display_name || author.handle || 'Kruz User').slice(0, 28);
    const handle = cleanText(author.handle || 'kruz_user').replace(/^@+/, '').slice(0, 26);
    const tier = String(author.account_tier || 'free').toLowerCase();
    const isOrg = tier.startsWith('org_');
    const campus = cleanText(post.campus || 'ALL').slice(0, 14);
    const commSlug = cleanText(post.community_slug || '');
    const titleText = cleanText(post.title || '');
    const bodyText = cleanText(post.body || (titleText ? '' : 'Shared on Kruz'));

    const mediaArr = Array.isArray(post.media_json) ? post.media_json : [];
    const pickMediaThumb = (m) => {
      if (!m || typeof m !== 'object') return null;
      const url = String(m.url || '').trim();
      const isVid = String(m.type || '').toLowerCase() === 'video' || /\.(mp4|mov|webm|m4v)(\?|#|$)/i.test(url);
      const cover = String(m.thumbnail_url || m.poster_url || m.cover_url || '').trim();
      if (isVid) return /^https?:\/\//i.test(cover) ? cover : null;
      return /^https?:\/\//i.test(url) ? url : (/^https?:\/\//i.test(cover) ? cover : null);
    };
    let firstMediaUrl = mediaArr.length > 0 ? pickMediaThumb(mediaArr[0]) : null;
    if (!firstMediaUrl) {
      for (let i = 1; i < mediaArr.length; i += 1) {
        const candidate = pickMediaThumb(mediaArr[i]);
        if (candidate) { firstMediaUrl = candidate; break; }
      }
    }
    if (!firstMediaUrl) {
      const lpImg = String(post?.link_preview_json?.image || '').trim();
      if (/^https?:\/\//i.test(lpImg)) firstMediaUrl = lpImg;
    }
    const [avatarUri, mediaUri, affUri] = await Promise.all([
      author.avatar_url ? fetchRemoteImageAsDataUri(author.avatar_url) : Promise.resolve(null),
      firstMediaUrl ? fetchRemoteImageAsDataUri(firstMediaUrl) : Promise.resolve(null),
      author.affiliated_org_avatar_url ? fetchRemoteImageAsDataUri(author.affiliated_org_avatar_url) : Promise.resolve(null),
    ]);

    const hasMedia = Boolean(mediaUri);
    const maxChars = hasMedia ? 30 : 48;
    const maxLines = hasMedia ? 6 : 5;
    const combinedText = titleText ? `${titleText}: ${bodyText}` : bodyText;
    const lines = wrapLines(combinedText, maxChars, maxLines);
    const bodyFontSize = hasMedia ? 32 : 38;
    const bodyLineH = hasMedia ? 45 : 54;
    const textStartY = hasMedia ? 228 : 238;

    const nameWidthEst = Math.min(430, displayName.length * 17 + 16);
    const badgeX = 186 + nameWidthEst;
    const hasSeal = tier !== 'free' && tier !== '';
    const affX = hasSeal ? badgeX + 34 : badgeX;

    const statsY = 574;
    const statsText = `${fmtCount(post.likes_count)} likes  ·  ${fmtCount(post.replies_count)} replies  ·  ${fmtCount(post.reposts_count)} reposts`;

    const mediaPanel = hasMedia
      ? `
        <defs><clipPath id="post-media-clip"><rect x="708" y="64" width="428" height="444" rx="24" ry="24" /></clipPath></defs>
        <rect x="708" y="64" width="428" height="444" rx="24" ry="24" fill="#1C1C23" />
        <image href="${mediaUri}" x="708" y="64" width="428" height="444" clip-path="url(#post-media-clip)" preserveAspectRatio="xMidYMid slice" />
      `
      : (MASCOT_DATA_URI
        ? `<defs><clipPath id="post-mascot-clip"><rect x="1056" y="72" width="68" height="68" rx="16" ry="16" /></clipPath></defs>
           <image href="${MASCOT_DATA_URI}" x="1056" y="72" width="68" height="68" clip-path="url(#post-mascot-clip)" preserveAspectRatio="xMidYMid meet" />`
        : '');

    const pillText = commSlug ? commSlug : campus;
    const pillW = Math.max(82, pillText.length * 12 + 30);

    const svg = `
      <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
        ${sharedDefs()}
        <rect width="1200" height="630" fill="#0C0C0E" />
        <rect x="34" y="34" width="1132" height="562" rx="30" fill="url(#cardBgGrad)" stroke="#23232C" stroke-width="2" />
        ${avatarBlock({
          id: 'post-av',
          x: 78,
          y: 78,
          size: 86,
          isSquare: isOrg && String(author.avatar_shape || 'circle').toLowerCase() === 'square',
          dataUri: avatarUri,
          initials: initialsOf(displayName),
          bgHex: '#2E323B',
        })}
        <text x="186" y="116" font-family="Inter" font-size="31" font-weight="800" fill="#F4F4F6">${escXml(displayName)}</text>
        ${renderSealSvg(tier, badgeX, 92, 28)}
        ${hasSeal && affUri ? renderAffiliateBadgeSvg('post-aff', affUri, affX, 92, 28) : ''}
        <text x="186" y="150" font-family="Inter" font-size="23" font-weight="500" fill="#8C8C9A">@${escXml(handle)}</text>
        <rect x="78" y="182" width="${pillW}" height="32" rx="16" fill="#231612" />
        <text x="${78 + pillW / 2}" y="204" text-anchor="middle" font-family="Inter" font-size="16" font-weight="700" fill="#FF6E33">${escXml(pillText)}</text>
        ${lines.map((line, i) => `
          <text x="78" y="${textStartY + 34 + i * bodyLineH}" font-family="Inter" font-size="${bodyFontSize}" font-weight="600" fill="#F4F4F6">${escXml(line)}</text>
        `).join('')}
        ${mediaPanel}
        <line x1="78" y1="530" x2="1122" y2="530" stroke="#23232C" stroke-width="1.5" />
        <text x="78" y="${statsY}" font-family="Inter" font-size="21" font-weight="600" fill="#A1A1AE">${escXml(statsText)}</text>
        ${footerBrand('app.kruzsocial.xyz')}
      </svg>
    `;
    return renderSvgToPng(svg);
  });
}

export async function renderProfileOgPng(profile) {
  if (!profile || !profile.handle) return renderDefaultOgPng();
  const cacheKey = `profile:${String(profile.handle).toLowerCase()}`;
  return renderCoalesced(cacheKey, async () => {
    const displayName = cleanText(profile.display_name || profile.handle).slice(0, 28);
    const handle = cleanText(profile.handle).replace(/^@+/, '').slice(0, 26);
    const tier = String(profile.account_tier || 'free').toLowerCase();
    const isOrg = tier.startsWith('org_');
    const campus = cleanText(profile.campus || 'ALL').slice(0, 14);
    const bioLines = wrapLines(profile.bio || `${displayName} on Kruz`, 54, 2);

    const [avatarUri, bannerUri, affUri] = await Promise.all([
      profile.avatar_url ? fetchRemoteImageAsDataUri(profile.avatar_url) : Promise.resolve(null),
      profile.banner_url ? fetchRemoteImageAsDataUri(profile.banner_url) : Promise.resolve(null),
      profile.affiliated_org_avatar_url ? fetchRemoteImageAsDataUri(profile.affiliated_org_avatar_url) : Promise.resolve(null),
    ]);

    const nameWidthEst = Math.min(540, displayName.length * 24 + 20);
    const badgeX = 86 + nameWidthEst;
    const hasSeal = tier !== 'free' && tier !== '';
    const affX = hasSeal ? badgeX + 44 : badgeX;
    const stats = `${fmtCount(profile.followers_count)} Followers  ·  ${fmtCount(profile.following_count)} Following  ·  ${fmtCount(profile.karma_score)} Karma`;

    const bannerTag = bannerUri
      ? `
        <defs><clipPath id="prof-banner-clip"><rect x="34" y="34" width="1132" height="214" rx="28" ry="28" /></clipPath></defs>
        <image href="${bannerUri}" x="34" y="34" width="1132" height="214" clip-path="url(#prof-banner-clip)" preserveAspectRatio="xMidYMid slice" />
        <rect x="34" y="34" width="1132" height="214" rx="28" fill="#000000" fill-opacity="0.32" />
      `
      : `<rect x="34" y="34" width="1132" height="214" rx="28" fill="url(#bannerFallback)" />`;

    const svg = `
      <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
        ${sharedDefs()}
        <rect width="1200" height="630" fill="#0C0C0E" />
        <rect x="34" y="34" width="1132" height="562" rx="30" fill="#131317" stroke="#23232C" stroke-width="2" />
        ${bannerTag}
        <rect x="34" y="218" width="1132" height="36" fill="#131317" />
        ${avatarBlock({
          id: 'prof-av',
          x: 84,
          y: 162,
          size: 146,
          isSquare: isOrg && String(profile.avatar_shape || 'circle').toLowerCase() === 'square',
          dataUri: avatarUri,
          initials: initialsOf(displayName),
          bgHex: '#2E323B',
        })}
        <rect x="978" y="268" width="136" height="40" rx="20" fill="#231612" />
        <text x="1046" y="295" text-anchor="middle" font-family="Inter" font-size="18" font-weight="700" fill="#FF6E33">${escXml(campus)}</text>
        <text x="84" y="368" font-family="Inter" font-size="44" font-weight="800" fill="#F4F4F6">${escXml(displayName)}</text>
        ${renderSealSvg(tier, badgeX, 336, 36)}
        ${hasSeal && affUri ? renderAffiliateBadgeSvg('prof-aff', affUri, affX, 336, 36) : ''}
        <text x="84" y="408" font-family="Inter" font-size="25" font-weight="500" fill="#8C8C9A">@${escXml(handle)}</text>
        ${bioLines.map((line, i) => `
          <text x="84" y="${456 + i * 36}" font-family="Inter" font-size="26" font-weight="500" fill="#D4D4DC">${escXml(line)}</text>
        `).join('')}
        <line x1="84" y1="530" x2="1116" y2="530" stroke="#23232C" stroke-width="1.5" />
        <text x="84" y="574" font-family="Inter" font-size="22" font-weight="700" fill="#F4F4F6">${escXml(stats)}</text>
        ${footerBrand(`app.kruzsocial.xyz/u/${handle}`)}
      </svg>
    `;
    return renderSvgToPng(svg);
  });
}

export async function renderCommunityOgPng(comm) {
  if (!comm || !comm.slug) return renderDefaultOgPng();
  const ver = String(comm.updated_at || comm.created_at || comm.icon_url || '');
  const cacheKey = `comm:${comm.slug}:${ver}`;
  return renderCoalesced(cacheKey, async () => {
    const slug = cleanText(comm.slug);
    const name = cleanText(comm.name || slug.replace(/^k\//, '')).slice(0, 32);
    const descLines = wrapLines(comm.description || `Join ${slug} on Kruz Squads`, 52, 2);
    const campus = cleanText(comm.campus || 'ALL').slice(0, 14);
    const accent = safeAccent(comm.accent_color);
    const [iconUri, bannerUri] = await Promise.all([
      comm.icon_url ? fetchRemoteImageAsDataUri(comm.icon_url) : Promise.resolve(null),
      comm.banner_url ? fetchRemoteImageAsDataUri(comm.banner_url) : Promise.resolve(null),
    ]);

    const bannerTag = bannerUri
      ? `
        <defs><clipPath id="comm-banner-clip"><rect x="34" y="34" width="1132" height="214" rx="28" ry="28" /></clipPath></defs>
        <image href="${bannerUri}" x="34" y="34" width="1132" height="214" clip-path="url(#comm-banner-clip)" preserveAspectRatio="xMidYMid slice" />
        <rect x="34" y="34" width="1132" height="214" rx="28" fill="#000000" fill-opacity="0.32" />
      `
      : `<rect x="34" y="34" width="1132" height="214" rx="28" fill="url(#bannerFallback)" />`;

    const svg = `
      <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
        ${sharedDefs()}
        <rect width="1200" height="630" fill="#0C0C0E" />
        <rect x="34" y="34" width="1132" height="562" rx="30" fill="#131317" stroke="#23232C" stroke-width="2" />
        ${bannerTag}
        <rect x="34" y="218" width="1132" height="36" fill="#131317" />
        ${avatarBlock({
          id: 'comm-av',
          x: 84,
          y: 162,
          size: 140,
          isSquare: true,
          dataUri: iconUri,
          initials: initialsOf(name, 'KS'),
          bgHex: accent,
        })}
        <rect x="920" y="268" width="194" height="40" rx="20" fill="#231612" />
        <text x="1017" y="295" text-anchor="middle" font-family="Inter" font-size="18" font-weight="700" fill="#FF6E33">SQUAD COMMUNITY</text>
        <text x="84" y="366" font-family="Inter" font-size="44" font-weight="800" fill="#F4F4F6">${escXml(name)}</text>
        <text x="84" y="406" font-family="Inter" font-size="25" font-weight="700" fill="#FF6E33">${escXml(slug)}  ·  ${escXml(campus)}</text>
        ${descLines.map((line, i) => `
          <text x="84" y="${456 + i * 36}" font-family="Inter" font-size="26" font-weight="500" fill="#D4D4DC">${escXml(line)}</text>
        `).join('')}
        <line x1="84" y1="530" x2="1116" y2="530" stroke="#23232C" stroke-width="1.5" />
        <text x="84" y="574" font-family="Inter" font-size="22" font-weight="700" fill="#F4F4F6">${pluralMembers(comm.members_count)}</text>
        ${footerBrand(`app.kruzsocial.xyz/${slug}`)}
      </svg>
    `;
    return renderSvgToPng(svg);
  });
}

export async function renderGroupOgPng(group) {
  if (!group || !group.id) return renderDefaultOgPng();
  const ver = String(group.updated_at || group.created_at || group.avatar_url || '');
  const cacheKey = `group:${group.id}:${ver}`;
  return renderCoalesced(cacheKey, async () => {
    const title = cleanText(group.title || 'Kruz Group').slice(0, 32);
    const code = cleanText(group.invite_code || '').toUpperCase();
    const descLines = wrapLines(group.description || 'Join this group chat on Kruz', 52, 2);
    const accent = safeAccent(group.accent_color);
    const [avatarUri, bannerUri] = await Promise.all([
      group.avatar_url ? fetchRemoteImageAsDataUri(group.avatar_url) : Promise.resolve(null),
      group.banner_url ? fetchRemoteImageAsDataUri(group.banner_url) : Promise.resolve(null),
    ]);

    const bannerTag = bannerUri
      ? `
        <defs><clipPath id="grp-banner-clip"><rect x="34" y="34" width="1132" height="214" rx="28" ry="28" /></clipPath></defs>
        <image href="${bannerUri}" x="34" y="34" width="1132" height="214" clip-path="url(#grp-banner-clip)" preserveAspectRatio="xMidYMid slice" />
        <rect x="34" y="34" width="1132" height="214" rx="28" fill="#000000" fill-opacity="0.32" />
      `
      : `<rect x="34" y="34" width="1132" height="214" rx="28" fill="url(#bannerFallback)" />`;

    const svg = `
      <svg xmlns="http://www.w3.org/2000/svg" width="1200" height="630" viewBox="0 0 1200 630">
        ${sharedDefs()}
        <rect width="1200" height="630" fill="#0C0C0E" />
        <rect x="34" y="34" width="1132" height="562" rx="30" fill="#131317" stroke="#23232C" stroke-width="2" />
        ${bannerTag}
        <rect x="34" y="218" width="1132" height="36" fill="#131317" />
        ${avatarBlock({
          id: 'grp-av',
          x: 84,
          y: 162,
          size: 140,
          isSquare: true,
          dataUri: avatarUri,
          initials: initialsOf(title, 'GC'),
          bgHex: accent,
        })}
        <rect x="954" y="268" width="160" height="40" rx="20" fill="#231612" />
        <text x="1034" y="295" text-anchor="middle" font-family="Inter" font-size="18" font-weight="700" fill="#FF6E33">GROUP CHAT</text>
        <text x="84" y="366" font-family="Inter" font-size="44" font-weight="800" fill="#F4F4F6">${escXml(title)}</text>
        ${code ? `<text x="84" y="406" font-family="Inter" font-size="25" font-weight="700" fill="#FF6E33">Invite: ${escXml(code)}</text>` : ''}
        ${descLines.map((line, i) => `
          <text x="84" y="${(code ? 456 : 426) + i * 36}" font-family="Inter" font-size="26" font-weight="500" fill="#D4D4DC">${escXml(line)}</text>
        `).join('')}
        <line x1="84" y1="530" x2="1116" y2="530" stroke="#23232C" stroke-width="1.5" />
        <text x="84" y="574" font-family="Inter" font-size="22" font-weight="700" fill="#F4F4F6">${pluralMembers(group.members_count)}</text>
        ${footerBrand(`app.kruzsocial.xyz/g/${code || group.id}`)}
      </svg>
    `;
    return renderSvgToPng(svg);
  });
}
