export interface NotabilityDetectionResult {
  reserved: boolean;
  handle: string;
  category?: 'public_figure' | 'brand' | 'official' | 'policy';
  entity_name?: string;
  entity_source?: 'wikidata' | 'system' | 'admin';
  entity_id?: string | null;
  confidence?: number;
  sitelinks_count?: number;
  match_reason?: string;
  uncertain?: boolean;
  skipped?: boolean;
}

interface WikidataEntity {
  missing?: unknown;
  labels?: { en?: { value?: string } };
  aliases?: { en?: Array<{ value?: string }> };
  sitelinks?: Record<string, { title?: string }>;
  claims?: Record<string, Array<{ mainsnak?: { datavalue?: { value?: { id?: string } | string } } }>>;
}

const USER_AGENT = 'KruzNotabilityCheck/1.0 (https://kruzsocial.xyz)';
const DEFAULT_TIMEOUT_MS = 2400;
const LRU_MAX = 2000;
const POSITIVE_TTL_MS = 1000 * 60 * 60 * 24;
const NEGATIVE_TTL_MS = 1000 * 60 * 60 * 6;

const NOISE_P31 = new Set([
  'Q202444', 'Q11879590', 'Q12308941', 'Q101352',
  'Q4167410', 'Q4167836', 'Q13406463',
  'Q482994', 'Q7366', 'Q11424', 'Q571',
]);

// Business, enterprise, company, public company, brand, musical group, sports club,
// university, record label, NGO, TV network. Explicitly excludes generic Q7397 software/CLI tools.
const BRAND_P31 = new Set([
  'Q4830453', 'Q6881511', 'Q783794', 'Q891723', 'Q431289',
  'Q215380', 'Q476028', 'Q3918', 'Q18127', 'Q167270', 'Q163740', 'Q1616075',
]);

const ENTERPRISE_P31 = new Set(['Q6881511', 'Q4830453', 'Q783794', 'Q891723']);

const OFFICIAL_PATTERN_1 = /^kruz_?(official|hq|admin|support|team|help|verify|verified|staff|mod|pay|wallet|bot|app|news|press|security)$/;
const OFFICIAL_PATTERN_2 = /^(official|real|the)_?kruz$/;

const memoryCache = new Map<string, { value: NotabilityDetectionResult; exp: number }>();

export function normalizeForCompare(str: string): string {
  return String(str || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]/g, '');
}

export function cleanHandle(raw: string): string {
  return String(raw || '')
    .trim()
    .replace(/^@+/, '')
    .toLowerCase()
    .replace(/[^a-z0-9_]/g, '');
}

export function isOfficialImpersonationPattern(raw: string): boolean {
  const c = cleanHandle(raw);
  return OFFICIAL_PATTERN_1.test(c) || OFFICIAL_PATTERN_2.test(c);
}

function getClaimIds(ent: WikidataEntity, prop: string): string[] {
  return (ent.claims?.[prop] || [])
    .map((c) => {
      const val = c?.mainsnak?.datavalue?.value;
      return typeof val === 'object' && val && 'id' in val ? String(val.id || '') : '';
    })
    .filter(Boolean);
}

function getClaimStrings(ent: WikidataEntity, prop: string): string[] {
  return (ent.claims?.[prop] || [])
    .map((c) => {
      const val = c?.mainsnak?.datavalue?.value;
      return typeof val === 'string' ? val.trim() : '';
    })
    .filter(Boolean);
}

function hasCommonNameSignal(cleanNoSep: string, entities: Record<string, WikidataEntity>): boolean {
  for (const ent of Object.values(entities || {})) {
    const p31 = getClaimIds(ent, 'P31');
    const isName =
      p31.includes('Q202444') || p31.includes('Q11879590') || p31.includes('Q12308941') || p31.includes('Q101352');
    if (!isName) continue;
    if (normalizeForCompare(ent.labels?.en?.value || '') === cleanNoSep) return true;
  }
  return false;
}

export function scoreWikidataEntities(
  rawHandle: string,
  entities: Record<string, WikidataEntity>,
): NotabilityDetectionResult {
  const clean = cleanHandle(rawHandle);
  const cleanNoSep = clean.replace(/_/g, '');
  if (!clean || clean.length < 4) return { reserved: false, handle: clean };

  const commonNameCollision = hasCommonNameSignal(cleanNoSep, entities);
  let best: NotabilityDetectionResult | null = null;

  for (const [qid, ent] of Object.entries(entities || {})) {
    if (!ent || ent.missing !== undefined) continue;
    const p31 = getClaimIds(ent, 'P31');
    if (p31.length === 0 || p31.every((id) => NOISE_P31.has(id))) continue;

    const isHuman = p31.includes('Q5');
    const isBrand = p31.some((id) => BRAND_P31.has(id));
    if (!isHuman && !isBrand) continue;

    if (isHuman) {
      let deathYear: number | null = null;
      for (const c of ent.claims?.P570 || []) {
        const val = c?.mainsnak?.datavalue?.value as { time?: string } | undefined;
        const m = String(val?.time || '').match(/^([+-]?\d{4})/);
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
      ...getClaimStrings(ent, 'P2002'),
      ...getClaimStrings(ent, 'P2003'),
      ...getClaimStrings(ent, 'P7085'),
    ].map((s) => s.toLowerCase().replace(/^@+/, ''));

    const socialMatch = socials.some((s) => s === clean || normalizeForCompare(s) === cleanNoSep);
    const exactMatchName = [enLabel, enWikiTitle, ...aliases].find((c) => normalizeForCompare(c) === cleanNoSep);
    const isMultiWord = Boolean(exactMatchName && /\s/.test(exactMatchName.trim()));

    let confidence = 0;
    let matchReason = '';

    if (socialMatch && ((isHuman && sl >= 5) || (isBrand && sl >= 3))) {
      confidence = 0.99;
      matchReason = 'social_match';
    } else if (isHuman && exactMatchName) {
      if (isMultiWord && sl >= 10) {
        confidence = 0.94;
        matchReason = 'human_fullname';
      } else if (!isMultiWord && sl >= 15 && (socials.length > 0 || sl >= 25)) {
        confidence = 0.92;
        matchReason = 'human_mononym';
      }
    } else if (isBrand && exactMatchName) {
      const hasEnterpriseType = p31.some((id) => ENTERPRISE_P31.has(id));
      if (sl >= 15 && (socials.length > 0 || sl >= 25) && !commonNameCollision) {
        confidence = 0.93;
        matchReason = 'brand_notable';
      } else if (hasEnterpriseType && sl >= 1 && cleanNoSep.length >= 6 && !commonNameCollision) {
        confidence = 0.85;
        matchReason = 'brand_enterprise';
      }
    }

    if (
      confidence > 0 &&
      (!best || confidence > (best.confidence ?? 0) || (confidence === best.confidence && sl > (best.sitelinks_count ?? 0)))
    ) {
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

export async function detectNotableHandle(
  rawHandle: string,
  opts?: { timeoutMs?: number; bypassCache?: boolean; fetchImpl?: typeof fetch },
): Promise<NotabilityDetectionResult> {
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
      confidence: 1,
      sitelinks_count: 0,
      match_reason: 'official_pattern',
    };
  }

  if (!opts?.bypassCache) {
    const hit = memoryCache.get(clean);
    if (hit && Date.now() < hit.exp) return hit.value;
    if (hit) memoryCache.delete(clean);
  }

  const fetchImpl = opts?.fetchImpl || globalThis.fetch;
  if (typeof fetchImpl !== 'function') {
    return { reserved: false, handle: clean, uncertain: true };
  }

  const timeoutMs = Math.max(500, opts?.timeoutMs ?? DEFAULT_TIMEOUT_MS);
  const spaced = clean.replace(/_/g, ' ');
  const sparqlSafe = clean.replace(/[^a-z0-9_]/g, '');
  const sparqlQuery =
    `SELECT ?item WHERE { { ?item wdt:P2002 "${sparqlSafe}" } UNION { ?item wdt:P2003 "${sparqlSafe}" } UNION { ?item wdt:P7085 "${sparqlSafe}" } } LIMIT 3`;

  try {
    const [wdSettled, wikiSettled, sparqlSettled] = await Promise.allSettled([
      fetchImpl(
        `https://www.wikidata.org/w/api.php?action=wbsearchentities&search=${encodeURIComponent(spaced)}&language=en&format=json&limit=5`,
        { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(timeoutMs) },
      ).then((r) => (r.ok ? r.json() : null)),
      fetchImpl(
        `https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(spaced)}&gsrlimit=4&prop=pageprops&ppprop=wikibase_item&format=json`,
        { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(timeoutMs) },
      ).then((r) => (r.ok ? r.json() : null)),
      fetchImpl(
        `https://query.wikidata.org/sparql?format=json&query=${encodeURIComponent(sparqlQuery)}`,
        {
          headers: { 'User-Agent': USER_AGENT, Accept: 'application/sparql-results+json' },
          signal: AbortSignal.timeout(timeoutMs),
        },
      ).then((r) => (r.ok ? r.json() : null)),
    ]);

    const qids = new Set<string>();
    let anySucceeded = false;

    if (wdSettled.status === 'fulfilled' && wdSettled.value) {
      anySucceeded = true;
      for (const item of wdSettled.value.search || []) {
        if (item?.id && /^Q\d+$/.test(item.id)) qids.add(item.id);
      }
    }
    if (wikiSettled.status === 'fulfilled' && wikiSettled.value) {
      anySucceeded = true;
      for (const page of Object.values(wikiSettled.value.query?.pages || {}) as Array<{ pageprops?: { wikibase_item?: string } }>) {
        const qid = page?.pageprops?.wikibase_item;
        if (qid && /^Q\d+$/.test(qid)) qids.add(qid);
      }
    }
    if (sparqlSettled.status === 'fulfilled' && sparqlSettled.value) {
      anySucceeded = true;
      for (const row of sparqlSettled.value.results?.bindings || []) {
        const qid = String(row?.item?.value || '').split('/').pop() || '';
        if (/^Q\d+$/.test(qid)) qids.add(qid);
      }
    }

    if (!anySucceeded) {
      return { reserved: false, handle: clean, uncertain: true };
    }

    let result: NotabilityDetectionResult = { reserved: false, handle: clean };
    if (qids.size > 0) {
      const ids = [...qids].slice(0, 10).join('|');
      const entRes = await fetchImpl(
        `https://www.wikidata.org/w/api.php?action=wbgetentities&ids=${ids}&languages=en&props=labels|aliases|descriptions|sitelinks|claims&format=json`,
        { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(timeoutMs) },
      );
      if (!entRes.ok) return { reserved: false, handle: clean, uncertain: true };
      const entJson = (await entRes.json()) as { entities?: Record<string, WikidataEntity> };
      result = scoreWikidataEntities(clean, entJson?.entities || {});
    }

    if (memoryCache.size >= LRU_MAX) {
      const oldest = memoryCache.keys().next().value;
      if (oldest !== undefined) memoryCache.delete(oldest);
    }
    memoryCache.set(clean, { value: result, exp: Date.now() + (result.reserved ? POSITIVE_TTL_MS : NEGATIVE_TTL_MS) });
    return result;
  } catch {
    return { reserved: false, handle: clean, uncertain: true };
  }
}
