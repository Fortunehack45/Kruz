#!/usr/bin/env node
/**
 * Repairs & syncs Nigerian university logo URLs across Web, Website, Android, iOS,
 * and backend/src/campusLogoMap.json from a single canonical pass.
 *
 * Fixes:
 *  - Converts invalid `https://thumb.wikimedia.org/...` -> `https://upload.wikimedia.org/...`
 *  - Clears confirmed mismatched/non-logo URLs (PHOENIX, TRINITY Texas, ESCE-NIG, OSCEI, VUNA gate photo)
 *  - Attempts Wikipedia/Wikimedia API discovery for flagship missing universities (when online)
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');

const WEB_PATH = path.join(ROOT, 'web/src/data/nigerianUniversities.ts');
const WEBSITE_PATH = path.join(ROOT, 'website/src/data/nigerianUniversities.ts');
const ANDROID_PATH = path.join(ROOT, 'android/app/src/main/java/com/kruz/app/model/NigerianUniversities.kt');
const IOS_PATH = path.join(ROOT, 'ios/Sources/KruzApp/NigerianUniversities.swift');
const BACKEND_MAP_PATH = path.join(ROOT, 'backend/src/campusLogoMap.json');

const BAD_LOGO_CODES = new Set(['PHOENIX', 'TRINITY', 'ESCE-NIG', 'OSCEI', 'VUNA']);

const FLAGSHIP_WIKI_TITLES = {
  UNILAG: 'University of Lagos',
  OAU: 'Obafemi Awolowo University',
  UNN: 'University of Nigeria',
  CU: 'Covenant University',
  FUTA: 'Federal University of Technology, Akure',
  UNIBEN: 'University of Benin',
  UNILORIN: 'University of Ilorin',
  ABUAD: 'Afe Babalola University',
  RSU: 'Rivers State University',
  LAUTECH: 'Ladoke Akintola University of Technology',
  UNIPORT: 'University of Port Harcourt',
  UNICAL: 'University of Calabar',
  UNIUYO: 'University of Uyo',
  EKSU: 'Ekiti State University',
  OOU: 'Olabisi Onabanjo University',
  AAUA: 'Adekunle Ajasin University',
  AAU: 'Ambrose Alli University',
  AUN: 'American University of Nigeria',
  BELLSTECH: 'Bells University of Technology',
  BOWEN: 'Bowen University',
  BSU: 'Benue State University',
  EBSU: 'Ebonyi State University',
  ESUT: 'Enugu State University of Science and Technology',
  FUPRE: 'Federal University of Petroleum Resources',
  IMSU: 'Imo State University',
  KASU: 'Kaduna State University',
  KWASU: 'Kwara State University',
  MADONNA: 'Madonna University, Nigeria',
  NOUN: 'National Open University of Nigeria',
  TASUED: 'Tai Solarin University of Education',
  UNIOSUN: 'Osun State University',
  YABATECH: 'Yaba College of Technology',
  CUAB: 'Crescent University, Abeokuta',
  VERITAS: 'Veritas University',
  VUNA: 'Veritas University',
  TRINITY: 'Trinity University, Lagos',
};

function fixWikimediaUrl(rawUrl) {
  let u = String(rawUrl || '').trim();
  if (!u) return '';
  u = u.replace(/^https?:\/\/thumb\.wikimedia\.org\//i, 'https://upload.wikimedia.org/');
  return u;
}

function parseEntriesFromTs(tsContent) {
  const regex = /\{\s*code:\s*'((?:\\'|[^'])*)',\s*fullName:\s*'((?:\\'|[^'])*)',\s*city:\s*'((?:\\'|[^'])*)',\s*studentsCount:\s*'((?:\\'|[^'])*)',\s*category:\s*'((?:\\'|[^'])*)',\s*institutionType:\s*'((?:\\'|[^'])*)',\s*logoUrl:\s*'((?:\\'|[^'])*)'\s*\}/g;
  const entries = [];
  let m;
  const unesc = (s) => s.replace(/\\'/g, "'").replace(/\\\\/g, '\\');
  while ((m = regex.exec(tsContent)) !== null) {
    entries.push({
      code: unesc(m[1]),
      fullName: unesc(m[2]),
      city: unesc(m[3]),
      studentsCount: unesc(m[4]),
      category: unesc(m[5]),
      institutionType: unesc(m[6]),
      logoUrl: unesc(m[7]),
    });
  }
  return entries;
}

async function fetchWikipediaImage(title) {
  try {
    const api = `https://en.wikipedia.org/w/api.php?action=query&titles=${encodeURIComponent(title)}&prop=pageimages|images&piprop=thumbnail&pithumbsize=250&format=json`;
    const res = await fetch(api, {
      headers: { 'User-Agent': 'KruzApp/1.0 (+https://kruzsocial.xyz)' },
      signal: AbortSignal.timeout(4500),
    });
    if (!res.ok) return '';
    const data = await res.json();
    const pages = Object.values(data?.query?.pages || {});
    const page = pages[0];
    if (!page) return '';
    const thumb = page?.thumbnail?.source ? fixWikimediaUrl(page.thumbnail.source) : '';
    if (thumb && /logo|seal|crest|badge|emblem|arms/i.test(thumb)) return thumb;
    const imgs = (page.images || []).map((i) => i.title).filter((t) => /logo|seal|crest|badge|emblem|coat_of_arms/i.test(t) && !/gate|building|library|campus|hall/i.test(t));
    if (imgs.length > 0) {
      const infoApi = `https://en.wikipedia.org/w/api.php?action=query&titles=${encodeURIComponent(imgs[0])}&prop=imageinfo&iiprop=url&iiurlwidth=250&format=json`;
      const infoRes = await fetch(infoApi, {
        headers: { 'User-Agent': 'KruzApp/1.0 (+https://kruzsocial.xyz)' },
        signal: AbortSignal.timeout(4500),
      });
      if (infoRes.ok) {
        const infoData = await infoRes.json();
        const ipage = Object.values(infoData?.query?.pages || {})[0];
        const info = ipage?.imageinfo?.[0];
        const url = fixWikimediaUrl(info?.thumburl || info?.url || '');
        if (url) return url;
      }
    }
    return '';
  } catch {
    return '';
  }
}

const escSingle = (s) => String(s || '').replace(/\\/g, '\\\\').replace(/'/g, "\\'");
const escDouble = (s) => String(s || '').replace(/\\/g, '\\\\').replace(/"/g, '\\"');

function rewriteTsFile(content, byCode) {
  return content.replace(
    /(\{\s*code:\s*'((?:\\'|[^'])*)'.*?logoUrl:\s*')((?:\\'|[^'])*)('\s*\})/g,
    (full, prefix, codeEsc, _oldUrl, suffix) => {
      const code = codeEsc.replace(/\\'/g, "'");
      const nextUrl = byCode.get(code) ?? '';
      return `${prefix}${escSingle(nextUrl)}${suffix}`;
    },
  );
}

function rewriteKtFile(content, byCode) {
  return content.replace(
    /(CampusInfo\("((?:\\"|[^"])*)",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*")((?:\\"|[^"])*)("\))/g,
    (full, prefix, codeEsc, _oldUrl, suffix) => {
      const code = codeEsc.replace(/\\"/g, '"');
      const nextUrl = byCode.get(code) ?? '';
      return `${prefix}${escDouble(nextUrl)}${suffix}`;
    },
  );
}

function rewriteSwiftFile(content, byCode) {
  return content.replace(
    /(NigerianCampusInfo\(code:\s*"((?:\\"|[^"])*)".*?logoUrl:\s*")((?:\\"|[^"])*)("\))/g,
    (full, prefix, codeEsc, _oldUrl, suffix) => {
      const code = codeEsc.replace(/\\"/g, '"');
      const nextUrl = byCode.get(code) ?? '';
      return `${prefix}${escDouble(nextUrl)}${suffix}`;
    },
  );
}

async function main() {
  const webContent = fs.readFileSync(WEB_PATH, 'utf8');
  const entries = parseEntriesFromTs(webContent);
  const byCode = new Map();
  let fixedThumbCount = 0;
  let clearedBadCount = 0;
  let discoveredCount = 0;

  for (const e of entries) {
    let url = e.logoUrl || '';
    if (BAD_LOGO_CODES.has(e.code)) {
      if (url) clearedBadCount++;
      url = '';
    } else if (/thumb\.wikimedia\.org/i.test(url)) {
      url = fixWikimediaUrl(url);
      fixedThumbCount++;
    }
    byCode.set(e.code, url);
  }

  // Probe Wikipedia only if explicitly enabled or quick probe succeeds
  let wikiOnline = false;
  try {
    const probe = await fetch('https://en.wikipedia.org/w/api.php?action=query&meta=siteinfo&format=json', {
      headers: { 'User-Agent': 'KruzApp/1.0 (+https://kruzsocial.xyz)' },
      signal: AbortSignal.timeout(3000),
    });
    wikiOnline = probe.ok;
  } catch {
    wikiOnline = false;
  }

  if (wikiOnline) {
    const targets = Object.entries(FLAGSHIP_WIKI_TITLES).filter(([code]) => byCode.has(code) && !byCode.get(code));
    await Promise.all(
      targets.map(async ([code, title]) => {
        const found = await fetchWikipediaImage(title);
        if (found) {
          byCode.set(code, found);
          discoveredCount++;
        }
      }),
    );
  }

  // Write updated client files
  fs.writeFileSync(WEB_PATH, rewriteTsFile(webContent, byCode));
  const websiteContent = fs.readFileSync(WEBSITE_PATH, 'utf8');
  fs.writeFileSync(WEBSITE_PATH, rewriteTsFile(websiteContent, byCode));
  const androidContent = fs.readFileSync(ANDROID_PATH, 'utf8');
  fs.writeFileSync(ANDROID_PATH, rewriteKtFile(androidContent, byCode));
  const iosContent = fs.readFileSync(IOS_PATH, 'utf8');
  fs.writeFileSync(IOS_PATH, rewriteSwiftFile(iosContent, byCode));

  // Write backend logo map for GET /v1/campus-logo/:code proxy
  const logoMap = {};
  for (const [code, url] of byCode.entries()) {
    if (url) logoMap[code.toUpperCase()] = url;
  }
  fs.writeFileSync(BACKEND_MAP_PATH, `${JSON.stringify(logoMap, null, 2)}\n`);

  console.log(
    JSON.stringify({
      totalParsed: entries.length,
      fixedThumbCount,
      clearedBadCount,
      wikiOnline,
      discoveredCount,
      totalWithLogo: Object.keys(logoMap).length,
    }),
  );
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
