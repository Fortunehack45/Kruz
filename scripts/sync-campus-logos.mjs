#!/usr/bin/env node
/**
 * Deterministically syncs ONLY visually verified bundled Nigerian campus logo PNGs
 * from `backend/src/campus-logos/*.png` across Web, Website, Android, iOS,
 * `backend/src/campusLogoMap.json`, and `scripts/nigerian-campus-logos.json`.
 *
 * Unverified institutions always receive `logoUrl: ''` so clients render a clean
 * alphabet monogram instead of mismatched/generic/Wikimedia Commons icons.
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(__dirname, '..');

const LOGOS_DIR = path.join(ROOT, 'backend/src/campus-logos');
const ANDROID_ASSETS_LOGOS_DIR = path.join(ROOT, 'android/app/src/main/assets/campus-logos');
const WEB_LOGOS_DIR = path.join(ROOT, 'web/public/campus-logos');
const WEBSITE_LOGOS_DIR = path.join(ROOT, 'website/public/campus-logos');
const WEB_PATH = path.join(ROOT, 'web/src/data/nigerianUniversities.ts');
const WEBSITE_PATH = path.join(ROOT, 'website/src/data/nigerianUniversities.ts');
const ANDROID_PATH = path.join(ROOT, 'android/app/src/main/java/com/kruz/app/model/NigerianUniversities.kt');
const IOS_PATH = path.join(ROOT, 'ios/Sources/KruzApp/NigerianUniversities.swift');
const BACKEND_MAP_PATH = path.join(ROOT, 'backend/src/campusLogoMap.json');
const SCRIPTS_MAP_PATH = path.join(ROOT, 'scripts/nigerian-campus-logos.json');

const LOGO_VERSION = '20270102';
const API_BASE = 'https://kruz-production.up.railway.app/v1/campus-logo';

const escSingle = (s) => String(s || '').replace(/\\/g, '\\\\').replace(/'/g, "\\'");
const escDouble = (s) => String(s || '').replace(/\\/g, '\\\\').replace(/"/g, '\\"');

function mirrorLogosDir(srcDir, destDir, files) {
  fs.mkdirSync(destDir, { recursive: true });
  const keep = new Set(files);
  for (const existing of fs.readdirSync(destDir)) {
    if (existing.endsWith('.png') && !keep.has(existing)) {
      fs.unlinkSync(path.join(destDir, existing));
    }
  }
  for (const fn of files) {
    fs.copyFileSync(path.join(srcDir, fn), path.join(destDir, fn));
  }
}

function rewriteTsFile(content, verifiedCodes) {
  let matched = 0;
  let cleared = 0;
  const out = content.replace(
    /(\{\s*code:\s*'((?:\\'|[^'])*)'.*?logoUrl:\s*')((?:\\'|[^'])*)('\s*\})/g,
    (_full, prefix, codeEsc, _oldUrl, suffix) => {
      const code = codeEsc.replace(/\\'/g, "'").toUpperCase();
      if (verifiedCodes.has(code)) {
        matched += 1;
        return `${prefix}${escSingle(`/campus-logos/${code}.png?v=${LOGO_VERSION}`)}${suffix}`;
      }
      cleared += 1;
      return `${prefix}${suffix}`;
    },
  );
  return { out, matched, cleared };
}

function rewriteKtFile(content, verifiedCodes) {
  let matched = 0;
  let cleared = 0;
  const out = content.replace(
    /(CampusInfo\("((?:\\"|[^"])*)",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*"(?:\\"|[^"])*",\s*")((?:\\"|[^"])*)("\))/g,
    (_full, prefix, codeEsc, _oldUrl, suffix) => {
      const code = codeEsc.replace(/\\"/g, '"').toUpperCase();
      if (verifiedCodes.has(code)) {
        matched += 1;
        return `${prefix}${escDouble(`file:///android_asset/campus-logos/${code}.png`)}${suffix}`;
      }
      cleared += 1;
      return `${prefix}${suffix}`;
    },
  );
  return { out, matched, cleared };
}

function rewriteSwiftFile(content, verifiedCodes) {
  let matched = 0;
  let cleared = 0;
  const out = content.replace(
    /(NigerianCampusInfo\(code:\s*"((?:\\"|[^"])*)".*?logoUrl:\s*")((?:\\"|[^"])*)("\))/g,
    (_full, prefix, codeEsc, _oldUrl, suffix) => {
      const code = codeEsc.replace(/\\"/g, '"').toUpperCase();
      if (verifiedCodes.has(code)) {
        matched += 1;
        return `${prefix}${escDouble(`${API_BASE}/${code}?v=${LOGO_VERSION}`)}${suffix}`;
      }
      cleared += 1;
      return `${prefix}${suffix}`;
    },
  );
  return { out, matched, cleared };
}

function main() {
  const logoFiles = fs
    .readdirSync(LOGOS_DIR)
    .filter((fn) => fn.endsWith('.png'))
    .sort();
  const verifiedCodes = new Set(logoFiles.map((fn) => fn.slice(0, -4).toUpperCase()));

  mirrorLogosDir(LOGOS_DIR, ANDROID_ASSETS_LOGOS_DIR, logoFiles);
  mirrorLogosDir(LOGOS_DIR, WEB_LOGOS_DIR, logoFiles);
  mirrorLogosDir(LOGOS_DIR, WEBSITE_LOGOS_DIR, logoFiles);

  const webRes = rewriteTsFile(fs.readFileSync(WEB_PATH, 'utf8'), verifiedCodes);
  fs.writeFileSync(WEB_PATH, webRes.out);

  const websiteRes = rewriteTsFile(fs.readFileSync(WEBSITE_PATH, 'utf8'), verifiedCodes);
  fs.writeFileSync(WEBSITE_PATH, websiteRes.out);

  const androidRes = rewriteKtFile(fs.readFileSync(ANDROID_PATH, 'utf8'), verifiedCodes);
  fs.writeFileSync(ANDROID_PATH, androidRes.out);

  const iosRes = rewriteSwiftFile(fs.readFileSync(IOS_PATH, 'utf8'), verifiedCodes);
  fs.writeFileSync(IOS_PATH, iosRes.out);

  const backendMap = {};
  const scriptsMap = {};
  for (const code of [...verifiedCodes].sort()) {
    backendMap[code] = `/campus-logos/${code}.png?v=${LOGO_VERSION}`;
    scriptsMap[code] = `${API_BASE}/${code}?v=${LOGO_VERSION}`;
  }
  fs.writeFileSync(BACKEND_MAP_PATH, `${JSON.stringify(backendMap, null, 2)}\n`);
  fs.writeFileSync(SCRIPTS_MAP_PATH, `${JSON.stringify(scriptsMap, null, 2)}\n`);

  console.log(
    JSON.stringify({
      verifiedPngs: verifiedCodes.size,
      logoVersion: LOGO_VERSION,
      mirroredDirs: 3,
      web: { matched: webRes.matched, cleared: webRes.cleared },
      website: { matched: websiteRes.matched, cleared: websiteRes.cleared },
      android: { matched: androidRes.matched, cleared: androidRes.cleared },
      ios: { matched: iosRes.matched, cleared: iosRes.cleared },
    }),
  );
}

main();
