import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { Resvg } from '@resvg/resvg-js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ASSETS_DIR = path.resolve(__dirname, '../assets');
const FONTS_DIR = path.resolve(__dirname, '../fonts');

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

const MAX_CACHE_ENTRIES = 200;
const CACHE_TTL_MS = 120_000;
const pngCache = new Map();

function getCached(key) {
  const entry = pngCache.get(key);
  if (!entry) return null;
  if (Date.now() > entry.exp) {
    pngCache.delete(key);
    return null;
  }
  return entry.buf;
}

function setCached(key, buf) {
  if (pngCache.size >= MAX_CACHE_ENTRIES) {
    const oldestKey = pngCache.keys().next().value;
    if (oldestKey !== undefined) pngCache.delete(oldestKey);
  }
  pngCache.set(key, { buf, exp: Date.now() + CACHE_TTL_MS });
  return buf;
}

function isPrivateHost(hostname) {
  const h = String(hostname || '').toLowerCase().replace(/^\[|\]$/g, '');
  if (!h) return true;
  if (h === 'localhost' || h.endsWith('.localhost') || h.endsWith('.local') || h === '::1') return true;
  if (/^127\./.test(h) || /^10\./.test(h) || /^0\./.test(h) || /^169\.254\./.test(h)) return true;
  if (/^192\.168\./.test(h)) return true;
  const m172 = h.match(/^172\.(\d+)\./);
  if (m172 && Number(m172[1]) >= 16 && Number(m172[1]) <= 31) return true;
  if (/^(fc|fd|fe80)/i.test(h)) return true;
  return false;
}

function cleanText(raw) {
  let s = String(raw || '');
  // Strip control chars and unpaired surrogates so SVG/resvg never fails
  s = s.replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]/g, ' ');
  s = s.replace(/[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/g, '');
  s = s.replace(/\s+/g, ' ').trim();
  // Replace em-dash if present for consistent brand style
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
  let parsed;
  try {
    parsed = new URL(urlStr);
  } catch {
    return null;
  }
  if (parsed.protocol !== 'http:' && parsed.protocol !== 'https:') return null;
  if (isPrivateHost(parsed.hostname)) return null;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 2500);
  try {
    const res = await fetch(parsed.toString(), {
      signal: controller.signal,
      redirect: 'follow',
      headers: { 'User-Agent': 'KruzOgRenderer/1.0 (+https://app.kruzsocial.xyz)' },
    });
    if (!res.ok) return null;
    const finalUrl = new URL(res.url || parsed.toString());
    if (isPrivateHost(finalUrl.hostname)) return null;
    const ct = (res.headers.get('content-type') || '').split(';')[0].trim().toLowerCase();
    if (!['image/jpeg', 'image/png', 'image/webp'].includes(ct)) return null;
    const ab = await res.arrayBuffer();
    if (!ab || ab.byteLength === 0 || ab.byteLength > 2.5 * 1024 * 1024) return null;
    return `data:${ct};base64,${Buffer.from(ab).toString('base64')}`;
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

function renderSvgToPng(svg) {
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

export function renderDefaultOgPng() {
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
  cachedDefaultOg = renderSvgToPng(svg);
  return cachedDefaultOg;
}

export async function renderPostOgPng(post) {
  if (!post || !post.id) return renderDefaultOgPng();
  const cacheKey = `post:${post.id}`;
  const hit = getCached(cacheKey);
  if (hit) return hit;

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
        isSquare: isOrg,
        dataUri: avatarUri,
        initials: initialsOf(displayName),
        bgHex: '#2E323B',
      })}
      <text x="186" y="116" font-family="Inter" font-size="31" font-weight="800" fill="#F4F4F6">${escXml(displayName)}</text>
      ${renderSealSvg(tier, badgeX, 92, 28)}
      ${affUri ? renderAffiliateBadgeSvg('post-aff', affUri, affX, 92, 28) : ''}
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
  return setCached(cacheKey, renderSvgToPng(svg));
}

export async function renderProfileOgPng(profile) {
  if (!profile || !profile.handle) return renderDefaultOgPng();
  const cacheKey = `profile:${String(profile.handle).toLowerCase()}`;
  const hit = getCached(cacheKey);
  if (hit) return hit;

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
        isSquare: isOrg,
        dataUri: avatarUri,
        initials: initialsOf(displayName),
        bgHex: '#2E323B',
      })}
      <rect x="978" y="268" width="136" height="40" rx="20" fill="#231612" />
      <text x="1046" y="295" text-anchor="middle" font-family="Inter" font-size="18" font-weight="700" fill="#FF6E33">${escXml(campus)}</text>
      <text x="84" y="368" font-family="Inter" font-size="44" font-weight="800" fill="#F4F4F6">${escXml(displayName)}</text>
      ${renderSealSvg(tier, badgeX, 336, 36)}
      ${affUri ? renderAffiliateBadgeSvg('prof-aff', affUri, affX, 336, 36) : ''}
      <text x="84" y="408" font-family="Inter" font-size="25" font-weight="500" fill="#8C8C9A">@${escXml(handle)}</text>
      ${bioLines.map((line, i) => `
        <text x="84" y="${456 + i * 36}" font-family="Inter" font-size="26" font-weight="500" fill="#D4D4DC">${escXml(line)}</text>
      `).join('')}
      <line x1="84" y1="530" x2="1116" y2="530" stroke="#23232C" stroke-width="1.5" />
      <text x="84" y="574" font-family="Inter" font-size="22" font-weight="700" fill="#F4F4F6">${escXml(stats)}</text>
      ${footerBrand(`app.kruzsocial.xyz/u/${handle}`)}
    </svg>
  `;
  return setCached(cacheKey, renderSvgToPng(svg));
}

export async function renderCommunityOgPng(comm) {
  if (!comm || !comm.slug) return renderDefaultOgPng();
  const cacheKey = `comm:${comm.slug}`;
  const hit = getCached(cacheKey);
  if (hit) return hit;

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
  return setCached(cacheKey, renderSvgToPng(svg));
}

export async function renderGroupOgPng(group) {
  if (!group || !group.id) return renderDefaultOgPng();
  const cacheKey = `group:${group.id}`;
  const hit = getCached(cacheKey);
  if (hit) return hit;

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
  return setCached(cacheKey, renderSvgToPng(svg));
}
