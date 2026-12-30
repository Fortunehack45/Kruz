const USER_AGENT = 'KruzNotabilityCheck/1.0 (https://kruzsocial.xyz)';
const DEFAULT_TIMEOUT_MS = 2400;
const LRU_MAX = 5000;
const POSITIVE_TTL_MS = 1000 * 60 * 60 * 24; // 24h in-process
const NEGATIVE_TTL_MS = 1000 * 60 * 60 * 6;  // 6h in-process

const NOISE_P31 = new Set([
  'Q202444',   // given name
  'Q11879590', // female given name
  'Q12308941', // male given name
  'Q101352',   // family name
  'Q4167410',  // disambiguation page
  'Q4167836',  // Wikimedia category
  'Q13406463', // Wikimedia list
  'Q482994',   // album
  'Q7366',     // song
  'Q11424',    // film
  'Q571',      // book
]);

// Business, enterprise, company, public company, brand, musical group, sports club,
// university, record label, NGO, TV network. Explicitly excludes generic Q7397 software/CLI tools.
const BRAND_P31 = new Set([
  'Q4830453', // business
  'Q6881511', // enterprise
  'Q783794',  // company
  'Q891723',  // public company
  'Q431289',  // brand
  'Q215380',  // musical group
  'Q476028',  // association football club
  'Q3918',    // university
  'Q18127',   // record label
  'Q167270',  // trademark
  'Q163740',  // nonprofit organization
  'Q1616075', // television network
]);

const ENTERPRISE_P31 = new Set(['Q6881511', 'Q4830453', 'Q783794', 'Q891723']);

const OFFICIAL_PATTERN_1 = /^kruz_?(official|hq|admin|support|team|help|verify|verified|staff|mod|pay|wallet|bot|app|news|press|security)$/;
const OFFICIAL_PATTERN_2 = /^(official|real|the)_?kruz$/;

/** @type {Map<string, { value: any, exp: number }>} */
const memoryCache = new Map();

export function normalizeForCompare(str) {
  return String(str || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]/g, '');
}

export function cleanHandle(raw) {
  return String(raw || '')
    .trim()
    .replace(/^@+/, '')
    .toLowerCase()
    .replace(/[^a-z0-9_]/g, '');
}

export function isOfficialImpersonationPattern(raw) {
  const c = cleanHandle(raw);
  return OFFICIAL_PATTERN_1.test(c) || OFFICIAL_PATTERN_2.test(c);
}

function getCached(key) {
  const hit = memoryCache.get(key);
  if (!hit) return null;
  if (Date.now() > hit.exp) {
    memoryCache.delete(key);
    return null;
  }
  memoryCache.delete(key);
  memoryCache.set(key, hit);
  return hit.value;
}

function setCached(key, value, ttlMs) {
  if (memoryCache.has(key)) memoryCache.delete(key);
  else if (memoryCache.size >= LRU_MAX) {
    const oldest = memoryCache.keys().next().value;
    if (oldest !== undefined) memoryCache.delete(oldest);
  }
  memoryCache.set(key, { value, exp: Date.now() + ttlMs });
}

export function clearNotabilityCache() {
  memoryCache.clear();
}

function hasCommonNameSignal(cleanNoSep, entities) {
  for (const ent of Object.values(entities || {})) {
    const p31 = (ent?.claims?.P31 || []).map((c) => c?.mainsnak?.datavalue?.value?.id).filter(Boolean);
    const isNameEntry =
      p31.includes('Q202444') ||
      p31.includes('Q11879590') ||
      p31.includes('Q12308941') ||
      p31.includes('Q101352');
    if (!isNameEntry) continue;
    const label = ent?.labels?.en?.value || '';
    if (normalizeForCompare(label) === cleanNoSep) return true;
  }
  return false;
}

export function scoreWikidataEntities(rawHandle, entities, _searchContext = {}) {
  const clean = cleanHandle(rawHandle);
  const cleanNoSep = clean.replace(/_/g, '');
  if (!clean || clean.length < 4 || !entities || typeof entities !== 'object') {
    return { reserved: false, handle: clean };
  }

  const commonNameCollision = hasCommonNameSignal(cleanNoSep, entities);
  let best = null;

  for (const [qid, ent] of Object.entries(entities)) {
    if (!ent || ent.missing !== undefined) continue;
    const p31 = (ent.claims?.P31 || [])
      .map((c) => c?.mainsnak?.datavalue?.value?.id)
      .filter(Boolean);
    if (p31.length === 0) continue;
    if (p31.every((id) => NOISE_P31.has(id))) continue;

    const isHuman = p31.includes('Q5');
    const isBrand = p31.some((id) => BRAND_P31.has(id));
    if (!isHuman && !isBrand) continue;

    // Exclude historical humans who passed away before 1970 (keeps contemporary public figures protected)
    if (isHuman) {
      const diedTimes = (ent.claims?.P570 || []).map((c) => String(c?.mainsnak?.datavalue?.value?.time || ''));
      let deathYear = null;
      for (const t of diedTimes) {
        const m = t.match(/^([+-]?\d{4})/);
        if (m) deathYear = parseInt(m[1], 10);
      }
      if (deathYear !== null && deathYear < 1970) continue;
    }

    const sl = Object.keys(ent.sitelinks || {}).length;
    const enLabel = ent.labels?.en?.value || '';
    const enWikiTitle = String(ent.sitelinks?.enwiki?.title || '').replace(/\s*\([^)]*\)$/, '').trim();
    const displayName = enLabel || enWikiTitle || qid;
    const aliases = (ent.aliases?.en || []).map((a) => String(a?.value || '')).filter(Boolean);
    const socials = [
      ...(ent.claims?.P2002 || []),
      ...(ent.claims?.P2003 || []),
      ...(ent.claims?.P7085 || []),
    ]
      .map((c) => String(c?.mainsnak?.datavalue?.value || '').trim().toLowerCase().replace(/^@+/, ''))
      .filter(Boolean);

    const socialMatch = socials.some((s) => s === clean || normalizeForCompare(s) === cleanNoSep);
    const candidates = [enLabel, enWikiTitle, ...aliases].filter(Boolean);
    const exactMatchName = candidates.find((c) => normalizeForCompare(c) === cleanNoSep);
    const isMultiWord = Boolean(exactMatchName && /\s/.test(exactMatchName.trim()));

    let confidence = 0;
    let matchReason = '';

    // Rule 1: Direct verified social handle match (X/Twitter P2002, Instagram P2003, TikTok P7085)
    if (socialMatch && ((isHuman && sl >= 5) || (isBrand && sl >= 3))) {
      confidence = 0.99;
      matchReason = 'social_match';
    } else if (isHuman && exactMatchName) {
      // Rule 2: Notable living/contemporary public figure by full name or strong mononym
      if (isMultiWord && sl >= 10) {
        confidence = 0.94;
        matchReason = 'human_fullname';
      } else if (!isMultiWord && sl >= 15 && (socials.length > 0 || sl >= 25)) {
        confidence = 0.92;
        matchReason = 'human_mononym';
      }
    } else if (isBrand && exactMatchName) {
      // Rule 3: Notable global brand/org OR regional enterprise (guard against common given/family names like "fortune")
      const hasEnterpriseType = p31.some((id) => ENTERPRISE_P31.has(id));
      if (sl >= 15 && (socials.length > 0 || sl >= 25) && !commonNameCollision) {
        confidence = 0.93;
        matchReason = 'brand_notable';
      } else if (hasEnterpriseType && sl >= 1 && cleanNoSep.length >= 6 && !commonNameCollision) {
        confidence = 0.85;
        matchReason = 'brand_enterprise';
      }
    }

    if (confidence > 0 && (!best || confidence > best.confidence || (confidence === best.confidence && sl > best.sitelinks_count))) {
      best = {
        reserved: true,
        handle: clean,
        category: isHuman ? 'public_figure' : 'brand',
        entity_name: displayName,
        entity_id: qid,
        entity_source: 'wikidata',
        confidence,
        sitelinks_count: sl,
        match_reason: matchReason,
      };
    }
  }

  return best || { reserved: false, handle: clean };
}

export async function detectNotableHandle(rawHandle, opts = {}) {
  const clean = cleanHandle(rawHandle);
  if (clean.length < 4 || clean.length > 15) {
    return { reserved: false, handle: clean, skipped: true };
  }

  if (isOfficialImpersonationPattern(clean)) {
    return {
      reserved: true,
      handle: clean,
      category: 'official',
      entity_name: 'Kruz Official',
      entity_source: 'system',
      entity_id: null,
      confidence: 1.0,
      sitelinks_count: 0,
      match_reason: 'official_pattern',
    };
  }

  const bypassCache = Boolean(opts.bypassCache);
  if (!bypassCache) {
    const cached = getCached(clean);
    if (cached) return cached;
  }

  const fetchImpl = opts.fetchImpl || globalThis.fetch;
  if (typeof fetchImpl !== 'function') {
    return { reserved: false, handle: clean, uncertain: true };
  }

  const timeoutMs = Math.max(500, Number(opts.timeoutMs || DEFAULT_TIMEOUT_MS));
  const spaced = clean.replace(/_/g, ' ');
  const sparqlSafe = clean.replace(/[^a-z0-9_]/g, '');
  const sparqlQuery =
    `SELECT ?item WHERE { { ?item wdt:P2002 "${sparqlSafe}" } UNION { ?item wdt:P2003 "${sparqlSafe}" } UNION { ?item wdt:P7085 "${sparqlSafe}" } } LIMIT 3`;

  const wdSearchUrl =
    `https://www.wikidata.org/w/api.php?action=wbsearchentities&search=${encodeURIComponent(spaced)}&language=en&format=json&limit=5`;
  const wikiSearchUrl =
    `https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(spaced)}&gsrlimit=4&prop=pageprops&ppprop=wikibase_item&format=json`;
  const sparqlUrl =
    `https://query.wikidata.org/sparql?format=json&query=${encodeURIComponent(sparqlQuery)}`;

  try {
    const [wdSettled, wikiSettled, sparqlSettled] = await Promise.allSettled([
      fetchImpl(wdSearchUrl, { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(timeoutMs) }).then((r) => (r.ok ? r.json() : null)),
      fetchImpl(wikiSearchUrl, { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(timeoutMs) }).then((r) => (r.ok ? r.json() : null)),
      fetchImpl(sparqlUrl, {
        headers: { 'User-Agent': USER_AGENT, Accept: 'application/sparql-results+json' },
        signal: AbortSignal.timeout(timeoutMs),
      }).then((r) => (r.ok ? r.json() : null)),
    ]);

    const qids = new Set();
    let anySucceeded = false;

    if (wdSettled.status === 'fulfilled' && wdSettled.value) {
      anySucceeded = true;
      for (const item of wdSettled.value.search || []) {
        if (item?.id && /^Q\d+$/.test(item.id)) qids.add(item.id);
      }
    }
    if (wikiSettled.status === 'fulfilled' && wikiSettled.value) {
      anySucceeded = true;
      for (const page of Object.values(wikiSettled.value.query?.pages || {})) {
        const qid = page?.pageprops?.wikibase_item;
        if (qid && /^Q\d+$/.test(qid)) qids.add(qid);
      }
    }
    if (sparqlSettled.status === 'fulfilled' && sparqlSettled.value) {
      anySucceeded = true;
      for (const row of sparqlSettled.value.results?.bindings || []) {
        const uri = String(row?.item?.value || '');
        const qid = uri.split('/').pop();
        if (qid && /^Q\d+$/.test(qid)) qids.add(qid);
      }
    }

    if (!anySucceeded) {
      return { reserved: false, handle: clean, uncertain: true };
    }

    if (qids.size === 0) {
      const clearResult = { reserved: false, handle: clean };
      setCached(clean, clearResult, NEGATIVE_TTL_MS);
      return clearResult;
    }

    const idsList = [...qids].slice(0, 10);
    const entitiesUrl =
      `https://www.wikidata.org/w/api.php?action=wbgetentities&ids=${idsList.join('|')}&languages=en&props=labels|aliases|descriptions|sitelinks|claims&format=json`;
    const entRes = await fetchImpl(entitiesUrl, {
      headers: { 'User-Agent': USER_AGENT },
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (!entRes.ok) {
      return { reserved: false, handle: clean, uncertain: true };
    }
    const entJson = await entRes.json();
    const scored = scoreWikidataEntities(clean, entJson?.entities || {});
    setCached(clean, scored, scored.reserved ? POSITIVE_TTL_MS : NEGATIVE_TTL_MS);
    return scored;
  } catch {
    return { reserved: false, handle: clean, uncertain: true };
  }
}
