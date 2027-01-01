/**
 * Kruz Rust Core v1.6 — zero-BigInt WebAssembly bridge (`web/public/wasm/kruz_core.wasm`).
 * Newton-Raphson bonding curve solver + 4096-slot static scratch buffer for single-call
 * batch ranking across Pulse, Reels, Stories, and Squads with dwell/skip/onboarding affinity
 * and zero-allocation author-diversity re-ranking.
 */

interface KruzWasmExports {
  memory: WebAssembly.Memory;
  kruz_engine_version: () => number;
  kruz_scratch_capacity?: () => number;
  kruz_scratch_f64_ptr: () => number;
  kruz_kz_spot_price_f64: (supply: number, heatScore: number, ageHours: number) => number;
  kruz_kz_buy_shares_f64: (supply: number, spendKz: number, heatScore: number, ageHours: number, feeFrac: number) => number;
  kruz_kz_sell_proceeds_f64: (supply: number, sellShares: number, heatScore: number, ageHours: number, feeFrac: number) => number;
  kruz_kz_linear_quote_bundle?: (supply: number, buyBudgetKz: number, sellShares: number, holdShares: number, avgEntryKz: number, feeFrac: number) => number;
  kruz_kz_quote_bundle: (supply: number, buyBudgetKz: number, sellShares: number, holdShares: number, avgEntryKz: number) => number;
  kruz_rank_pulse_batch: (count: number) => number;
  kruz_rank_for_you_v14: (
    likes: number, replies: number, authorReplies: number, reposts: number,
    quotes: number, bookmarks: number, views: number, dwellSecs: number,
    kzVolume: number, ageHours: number, affinity: number, negSignals: number,
  ) => number;
  kruz_rank_for_you_batch: (count: number) => number;
  kruz_rank_reel_v14: (
    watchRatio: number, rewatches: number, likes: number, comments: number,
    shares: number, saves: number, skips: number, ageHours: number,
  ) => number;
  kruz_rank_reels_batch: (count: number) => number;
  kruz_rank_story_closeness_v14: (
    dmRecencyHours: number, mutualInteractions: number, closeFriendsFlag: number,
    unseenFlag: number, ageHours: number,
  ) => number;
  kruz_rank_stories_batch: (count: number) => number;
  kruz_rank_squad_hot_v14: (upvotes: number, downvotes: number, comments: number, ageHours: number) => number;
  kruz_rank_squads_batch: (count: number) => number;
  kruz_compute_affinity_v16: (
    isFollowing: number, campusMatch: number, interestOverlap: number,
    authorDwellSecs: number, authorSkips: number, authorEngagements: number, topicWeight: number,
  ) => number;
  kruz_compute_affinity_v16_batch?: (count: number) => number;
  kruz_rank_for_you_v18_fused_batch?: (count: number) => number;
  kruz_rank_reels_v18_fused_batch?: (count: number) => number;
  kruz_score_prefetch_priority_batch?: (count: number) => number;
  kruz_rank_for_you_v16: (
    likes: number, replies: number, authorReplies: number, reposts: number,
    quotes: number, bookmarks: number, views: number, dwellSecs: number,
    kzVolume: number, ageHours: number, affinity: number, negSignals: number,
    skips: number, isFreshExplore: number,
  ) => number;
  kruz_rank_for_you_v16_batch: (count: number) => number;
  kruz_rank_reel_v16: (
    watchRatio: number, rewatches: number, avgWatchSecs: number, likes: number,
    comments: number, shares: number, saves: number, skips: number,
    affinity: number, ageHours: number,
  ) => number;
  kruz_rank_reels_v16_batch: (count: number) => number;
  kruz_rank_squad_hot_v16: (
    upvotes: number, downvotes: number, comments: number, dwellSecs: number,
    interestMatch: number, ageHours: number,
  ) => number;
  kruz_rank_squads_v16_batch: (count: number) => number;
  kruz_apply_author_diversity_indices: (count: number, decay: number, floor: number) => number;
  kruz_kz_fee_cents: (amountCents: bigint, feeBps: bigint) => bigint;
  kruz_wilson_score_x1000: (upvotes: number, downvotes: number) => number;
  kruz_engagement_rate_bps: (likes: number, replies: number, reposts: number, views: number) => number;
}

export interface KzQuoteBundle {
  spot: number;
  buyShares: number;
  newSpotAfterBuy: number;
  sellProceeds: number;
  positionValue: number;
  unrealizedPnl: number;
  roiPct: number;
  marketCap: number;
}

export interface PulseRankInput {
  likes: number;
  replies: number;
  reposts: number;
  ageHours: number;
  verified: boolean;
  campusMatch: boolean;
}

export interface ForYouRankInput {
  likes: number;
  replies: number;
  authorReplies?: number;
  reposts: number;
  quotes?: number;
  bookmarks?: number;
  views: number;
  dwellSecs?: number;
  kzVolume?: number;
  ageHours: number;
  affinity?: number;
  negSignals?: number;
}

export interface ForYouRankInputV16 extends ForYouRankInput {
  skips?: number;
  isFreshExplore?: boolean;
}

export interface ReelRankInputV16 {
  watchRatio: number;
  rewatches: number;
  avgWatchSecs: number;
  likes: number;
  comments: number;
  shares: number;
  saves: number;
  skips: number;
  affinity: number;
  ageHours: number;
}

export interface SquadRankInputV16 {
  upvotes: number;
  downvotes: number;
  comments: number;
  dwellSecs: number;
  interestMatch: number;
  ageHours: number;
}

const KZ_BASE = 1.0;
const KZ_K = 0.045;
const KZ_K_DIV_21 = KZ_K / 2.1;
const KZ_FLOOR = 0.1;
const NEG_LN2_DIV_24 = -Math.LN2 / 24;
const WASM_URL = '/wasm/kruz_core.wasm?v=180';
const SCRATCH_SLOTS = 16384;

function sanitizeFinite(x: number): number {
  return Number.isFinite(x) ? x : 0;
}
function clamp(x: number, lo: number, hi: number): number {
  const s = sanitizeFinite(x);
  return s < lo ? lo : s > hi ? hi : s;
}
function nonNeg(x: number): number {
  return Number.isFinite(x) && x > 0 ? x : 0;
}
function hashAuthorString(s: string): number {
  let h = 2166136261;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

function curvePrice(s: number): number {
  return KZ_BASE + KZ_K * Math.pow(nonNeg(s), 1.1);
}
function curveIntegral(s: number): number {
  const x = nonNeg(s);
  if (x === 0) return 0;
  const x11 = Math.pow(x, 1.1);
  return KZ_BASE * x + KZ_K_DIV_21 * (x * x11);
}
function heatMult(heatScore: number, ageHours: number): number {
  const decay = Math.exp(nonNeg(ageHours) * NEG_LN2_DIV_24);
  return clamp(1 + Math.log(1 + nonNeg(heatScore)) * 0.2 * decay, 0.25, 4.0);
}
function buySharesNewton(supply: number, netSpend: number, hm: number): number {
  if (!Number.isFinite(netSpend) || netSpend <= 0) return 0;
  const s0 = nonNeg(supply);
  const h = Math.max(0.25, nonNeg(hm));
  const targetDelta = netSpend / h;
  const target = curveIntegral(s0) + targetDelta;
  let x = Math.max(s0, s0 + targetDelta / curvePrice(s0));
  const tol = 1e-11 * Math.max(1, target);
  for (let i = 0; i < 10; i++) {
    const x11 = x > 0 ? Math.pow(x, 1.1) : 0;
    const fx = KZ_BASE * x + KZ_K_DIV_21 * (x * x11);
    const err = fx - target;
    if (!Number.isFinite(err) || Math.abs(err) <= tol) break;
    const dfx = KZ_BASE + KZ_K * x11;
    const next = Math.max(s0, x - err / dfx);
    if (!Number.isFinite(next) || Math.abs(next - x) <= 1e-12 * Math.max(1, next)) {
      if (Number.isFinite(next)) x = next;
      break;
    }
    x = next;
  }
  return Math.min(nonNeg(x - s0), netSpend / KZ_FLOOR);
}

let wasmExports: KruzWasmExports | null = null;
let scratchPtr = 0;
let scratchCapacity = 0;
let scratchView: Float64Array | null = null;
let lastBuffer: ArrayBufferLike | null = null;
let loadPromise: Promise<boolean> | null = null;

function getScratch(): Float64Array | null {
  if (!wasmExports || !wasmExports.memory || scratchPtr <= 0 || scratchPtr % 8 !== 0) return null;
  const buf = wasmExports.memory.buffer;
  if (!scratchView || lastBuffer !== buf) {
    lastBuffer = buf;
    const availSlots = buf.byteLength > scratchPtr ? Math.floor((buf.byteLength - scratchPtr) / 8) : 0;
    const exportedCap = typeof wasmExports.kruz_scratch_capacity === 'function' ? Number(wasmExports.kruz_scratch_capacity()) : 0;
    const safeSlots = Math.min(SCRATCH_SLOTS, scratchCapacity > 0 ? scratchCapacity : (exportedCap > 0 ? exportedCap : 4096), availSlots);
    if (safeSlots < 16) {
      scratchView = null;
      return null;
    }
    try {
      scratchView = new Float64Array(buf, scratchPtr, safeSlots);
    } catch {
      scratchView = null;
      return null;
    }
  }
  return scratchView;
}

export function isRustWasmReady(): boolean {
  return wasmExports !== null;
}

export function initRustCore(): Promise<boolean> {
  if (wasmExports) return Promise.resolve(true);
  if (loadPromise) return loadPromise;
  if (typeof fetch !== 'function' || typeof WebAssembly === 'undefined') return Promise.resolve(false);

  loadPromise = (async () => {
    try {
      const res = await fetch(WASM_URL);
      let instance: WebAssembly.Instance;
      try {
        instance = (await WebAssembly.instantiateStreaming(res.clone(), {})).instance;
      } catch {
        instance = (await WebAssembly.instantiate(await res.arrayBuffer(), {})).instance;
      }
      wasmExports = instance.exports as unknown as KruzWasmExports;
      if (typeof wasmExports.kruz_scratch_f64_ptr === 'function') {
        scratchPtr = wasmExports.kruz_scratch_f64_ptr();
      }
      const exportedCap = typeof wasmExports.kruz_scratch_capacity === 'function' ? Number(wasmExports.kruz_scratch_capacity()) : 0;
      const byteLen = wasmExports.memory?.buffer?.byteLength ?? 0;
      const availSlots = scratchPtr > 0 && scratchPtr % 8 === 0 && byteLen > scratchPtr ? Math.floor((byteLen - scratchPtr) / 8) : 0;
      scratchCapacity = Math.min(SCRATCH_SLOTS, exportedCap > 0 ? exportedCap : 4096, availSlots);
      scratchView = null;
      lastBuffer = null;
      return true;
    } catch {
      return false;
    }
  })();
  return loadPromise;
}

// Eagerly compile WASM on module import so first feed render hits native speed (<5ms).
if (typeof window !== 'undefined') {
  void initRustCore();
}

export function kzSpotPrice(sharesSupply: number, _heatScore: number, _ageHours: number): number {
  const s = nonNeg(sharesSupply);
  return Math.max(KZ_FLOOR, Math.round((1.0 + 0.04 * s) * 100) / 100);
}

export function kzBuyShares(sharesSupply: number, spendKz: number, _heatScore: number, _ageHours: number, feeBps = 300): number {
  const feeFrac = clamp(feeBps / 10_000, 0, 1);
  const s = nonNeg(sharesSupply);
  const net = nonNeg(spendKz) * (1 - feeFrac);
  if (net <= 0) return 0;
  const b = 1.0 + 0.04 * s;
  const shares = (-b + Math.sqrt(b * b + 0.08 * net)) / 0.04;
  return Math.max(0, Math.floor(shares * 100) / 100);
}

export function kzSellProceeds(sharesSupply: number, sellShares: number, _heatScore: number, _ageHours: number, feeBps = 300): number {
  const feeFrac = clamp(feeBps / 10_000, 0, 1);
  const s0 = nonNeg(sharesSupply);
  const d = Math.min(nonNeg(sellShares), s0);
  if (d <= 0) return 0;
  const nextS = Math.max(0, s0 - d);
  const gross = d * (1.0 + 0.04 * nextS) + 0.02 * d * d;
  return Math.round(gross * (1 - feeFrac) * 100) / 100;
}

export function kzQuoteBundle(supply: number, buyBudgetKz: number, sellShares: number, holdShares: number, avgEntryKz: number): KzQuoteBundle {
  const view = getScratch();
  if (wasmExports && view && view.length >= 8 && typeof wasmExports.kruz_kz_quote_bundle === 'function') {
    wasmExports.kruz_kz_quote_bundle(supply, buyBudgetKz, sellShares, holdShares, avgEntryKz);
    return {
      spot: view[0], buyShares: view[1], newSpotAfterBuy: view[2], sellProceeds: view[3],
      positionValue: view[4], unrealizedPnl: view[5], roiPct: view[6], marketCap: view[7],
    };
  }
  const s0 = nonNeg(supply);
  const hm = heatMult(20, 4);
  const spot = Math.max(KZ_FLOOR, curvePrice(s0) * hm);
  const buyShares = buySharesNewton(s0, nonNeg(buyBudgetKz) * 0.97, hm);
  const newSpotAfterBuy = Math.max(KZ_FLOOR, curvePrice(s0 + buyShares) * hm);
  const qty = Math.min(nonNeg(sellShares), s0);
  const sellProceeds = qty > 0 ? Math.max(qty * KZ_FLOOR, (curveIntegral(s0) - curveIntegral(s0 - qty)) * hm) * 0.97 : 0;
  const hs = nonNeg(holdShares);
  const positionValue = hs * spot;
  const basis = hs * nonNeg(avgEntryKz);
  const unrealizedPnl = positionValue - basis;
  const roiPct = basis > 1e-6 ? (unrealizedPnl / basis) * 100 : 0;
  return { spot, buyShares, newSpotAfterBuy, sellProceeds, positionValue, unrealizedPnl, roiPct, marketCap: s0 * spot };
}

export function rankPulseBatch(items: PulseRankInput[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 6)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_pulse_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const base = i * 6;
      view[base] = it.likes; view[base + 1] = it.replies; view[base + 2] = it.reposts;
      view[base + 3] = it.ageHours; view[base + 4] = it.verified ? 1 : 0; view[base + 5] = it.campusMatch ? 1 : 0;
    }
    wasmExports.kruz_rank_pulse_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) {
      const it = items[i];
      const l = nonNeg(it.likes);
      const rl = nonNeg(it.replies);
      const rp = nonNeg(it.reposts);
      const age = nonNeg(it.ageHours);
      const eng = l * 1.5 + rp * 3 + rl * 2.4;
      const views = Math.max(100, l * 18 + rl * 30 + rp * 24);
      const base = (eng + Math.log(views) * 2) / Math.pow(age + 2, 1.35);
      const mult = it.verified && it.campusMatch ? 1.55 : it.verified || it.campusMatch ? 1.25 : 1;
      out[i] = base * mult * (0.65 + 0.35 * Math.exp(age * NEG_LN2_DIV_24));
    }
    return out;
  }
  return items.map((it) => {
    const l = nonNeg(it.likes);
    const rl = nonNeg(it.replies);
    const rp = nonNeg(it.reposts);
    const age = nonNeg(it.ageHours);
    const eng = l * 1.5 + rp * 3 + rl * 2.4;
    const views = Math.max(100, l * 18 + rl * 30 + rp * 24);
    const base = (eng + Math.log(views) * 2) / Math.pow(age + 2, 1.35);
    const mult = it.verified && it.campusMatch ? 1.55 : it.verified || it.campusMatch ? 1.25 : 1;
    return base * mult * (0.65 + 0.35 * Math.exp(age * NEG_LN2_DIV_24));
  });
}

export function kzFee(amountKz: number, feeBps = 300): number {
  if (wasmExports) {
    return Number(wasmExports.kruz_kz_fee_cents(BigInt(Math.max(0, Math.round(amountKz * 100))), BigInt(feeBps))) / 100;
  }
  return Math.round(nonNeg(amountKz) * (feeBps / 10_000) * 100) / 100;
}

export function rustEngagementRatePct(likes: number, replies: number, reposts: number, views: number): number {
  if (wasmExports) return wasmExports.kruz_engagement_rate_bps(likes, replies, reposts, views) / 100;
  return Math.min(100, ((likes + replies * 2 + reposts * 2) / Math.max(1, views)) * 100);
}

export function rustWilsonScoreX1000(upvotes: number, downvotes: number): number {
  if (wasmExports) return wasmExports.kruz_wilson_score_x1000(upvotes, downvotes);
  const n = upvotes + downvotes;
  if (n <= 0) return 0;
  const z = 1.96;
  const z2 = z * z;
  const phat = upvotes / n;
  const num = phat + z2 / (2 * n) - z * Math.sqrt((phat * (1 - phat) + z2 / (4 * n)) / n);
  return Math.round(clamp(num / (1 + z2 / n), 0, 1) * 1000);
}

export function formatKz(n: number): string {
  return Number(n || 0).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function benchmarkRustCore(iterations = 1000): { engine: 'WASM' | 'JS'; elapsedUs: number; version: number } {
  const t0 = performance.now();
  let sink = 0;
  for (let i = 0; i < iterations; i++) sink += kzSpotPrice(10 + (i % 40), 25, 4);
  void sink;
  return {
    engine: wasmExports ? 'WASM' : 'JS',
    elapsedUs: Math.max(1, Math.round((performance.now() - t0) * 1000)),
    version: wasmExports ? wasmExports.kruz_engine_version() : 180,
  };
}

// ---------------------------------------------------------------------------
// v1.4 Backwards-Compatible Ranking Functions
// ---------------------------------------------------------------------------

export function rankForYouV14(x: ForYouRankInput): number {
  const ar = x.authorReplies ?? 0;
  const q = x.quotes ?? 0;
  const bm = x.bookmarks ?? 0;
  const dw = x.dwellSecs ?? 6;
  const kz = x.kzVolume ?? 0;
  const aff = x.affinity ?? 1;
  const neg = x.negSignals ?? 0;
  if (wasmExports && typeof wasmExports.kruz_rank_for_you_v14 === 'function') {
    return wasmExports.kruz_rank_for_you_v14(x.likes, x.replies, ar, x.reposts, q, bm, x.views, dw, kz, x.ageHours, aff, neg);
  }
  const pos = nonNeg(x.likes) + nonNeg(x.replies) * 6.5 + nonNeg(ar) * 15 + nonNeg(x.reposts) * 4.5 +
    nonNeg(q) * 6 + nonNeg(bm) * 5 + Math.min(8, nonNeg(dw) / 10) * 2.2 + Math.log(1 + nonNeg(kz)) * 3.8;
  const prior = Math.log(1 + nonNeg(x.views)) * 0.9;
  const negAtten = Math.max(0.05, Math.exp(-nonNeg(neg) * 0.45));
  const affMult = clamp(0.65 + clamp(aff, 0, 2) * 0.65, 0.65, 1.95);
  return ((pos + prior) * affMult * negAtten) / Math.pow(nonNeg(x.ageHours) + 1.8, 1.32);
}

export function rankForYouBatch(items: ForYouRankInput[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 12)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_for_you_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 12;
      view[b] = it.likes; view[b + 1] = it.replies; view[b + 2] = it.authorReplies ?? 0;
      view[b + 3] = it.reposts; view[b + 4] = it.quotes ?? 0; view[b + 5] = it.bookmarks ?? 0;
      view[b + 6] = it.views; view[b + 7] = it.dwellSecs ?? 6; view[b + 8] = it.kzVolume ?? 0;
      view[b + 9] = it.ageHours; view[b + 10] = it.affinity ?? 1; view[b + 11] = it.negSignals ?? 0;
    }
    wasmExports.kruz_rank_for_you_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) out[i] = rankForYouV14(items[i]);
    return out;
  }
  return items.map(rankForYouV14);
}

// ---------------------------------------------------------------------------
// v1.6 Closed-Loop Affinity, Dwell/Skip & Zero-Alloc Diversity Rankers
// ---------------------------------------------------------------------------

export function computeAffinityV16(
  isFollowing: boolean | number,
  campusMatch: boolean | number,
  interestOverlap: number,
  authorDwellSecs: number,
  authorSkips: number,
  authorEngagements: number,
  topicWeight: number,
): number {
  const f = typeof isFollowing === 'boolean' ? (isFollowing ? 1 : 0) : clamp(isFollowing, 0, 1);
  const c = typeof campusMatch === 'boolean' ? (campusMatch ? 1 : 0) : clamp(campusMatch, 0, 1);
  if (wasmExports && typeof wasmExports.kruz_compute_affinity_v16 === 'function') {
    return wasmExports.kruz_compute_affinity_v16(f, c, interestOverlap, authorDwellSecs, authorSkips, authorEngagements, topicWeight);
  }
  const raw = 0.70 + 0.45 * f + 0.25 * c + 0.36 * clamp(interestOverlap, 0, 2.5) +
    Math.log(1 + nonNeg(authorDwellSecs) / 6) * 0.28 +
    Math.log(1 + nonNeg(authorEngagements)) * 0.22 +
    clamp(topicWeight, -1.5, 2.5) * 0.28 -
    Math.min(0.65, nonNeg(authorSkips) * 0.14);
  return clamp(raw, 0.15, 2.20);
}

export function rankForYouV16(x: ForYouRankInputV16): number {
  const ar = x.authorReplies ?? 0;
  const q = x.quotes ?? 0;
  const bm = x.bookmarks ?? 0;
  const dw = x.dwellSecs ?? 3.0;
  const kz = x.kzVolume ?? 0;
  const aff = x.affinity ?? 1.0;
  const neg = x.negSignals ?? 0;
  const sk = x.skips ?? 0;
  const exp = x.isFreshExplore ? 1 : 0;
  if (wasmExports && typeof wasmExports.kruz_rank_for_you_v16 === 'function') {
    return wasmExports.kruz_rank_for_you_v16(x.likes, x.replies, ar, x.reposts, q, bm, x.views, dw, kz, x.ageHours, aff, neg, sk, exp);
  }
  const l = nonNeg(x.likes);
  const rl = nonNeg(x.replies);
  const rp = nonNeg(x.reposts);
  const v = nonNeg(x.views);
  const d = nonNeg(dw);
  const s = nonNeg(sk);
  const age = nonNeg(x.ageHours);
  const pos = l + rl * 6.5 + nonNeg(ar) * 15 + rp * 4.5 + nonNeg(q) * 6 + nonNeg(bm) * 5 + Math.log(1 + nonNeg(kz)) * 3.8;
  const dwellBoost = d >= 1.5
    ? Math.min(10, (d - 1.5) / 8) * 3.2
    : (s > 0 ? -Math.min(6, s * 2.2 * ((1.5 - d) / 1.5)) : 0);
  const engRateBonus = Math.min(0.45, (l + rl * 2 + rp * 2 + nonNeg(bm) * 2) / Math.max(25, v)) * 18;
  const exploreLift = exp > 0.5 && v < 50 && age < 6 ? 4.5 * (1 - v / 50) : 0;
  const prior = Math.log(1 + v) * 0.85;
  const affMult = clamp(0.40 + clamp(aff, 0.15, 2.20) * 0.78, 0.35, 2.15);
  const negAtten = Math.max(0.04, Math.exp(-(nonNeg(neg) * 0.45 + s * 0.22)));
  return (Math.max(0.01, pos + dwellBoost + engRateBonus + exploreLift + prior) * affMult * negAtten) / Math.pow(age + 1.6, 1.30);
}

export function rankForYouV16Batch(items: ForYouRankInputV16[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 14)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_for_you_v16_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 14;
      view[b] = it.likes; view[b + 1] = it.replies; view[b + 2] = it.authorReplies ?? 0;
      view[b + 3] = it.reposts; view[b + 4] = it.quotes ?? 0; view[b + 5] = it.bookmarks ?? 0;
      view[b + 6] = it.views; view[b + 7] = it.dwellSecs ?? 3.0; view[b + 8] = it.kzVolume ?? 0;
      view[b + 9] = it.ageHours; view[b + 10] = it.affinity ?? 1.0; view[b + 11] = it.negSignals ?? 0;
      view[b + 12] = it.skips ?? 0; view[b + 13] = it.isFreshExplore ? 1 : 0;
    }
    wasmExports.kruz_rank_for_you_v16_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) out[i] = rankForYouV16(items[i]);
    return out;
  }
  return items.map(rankForYouV16);
}

export function rankReelV14(watchRatio: number, rewatches: number, likes: number, comments: number, shares: number, saves: number, skips: number, ageHours: number): number {
  if (wasmExports && typeof wasmExports.kruz_rank_reel_v14 === 'function') {
    return wasmExports.kruz_rank_reel_v14(watchRatio, rewatches, likes, comments, shares, saves, skips, ageHours);
  }
  const completion = clamp(watchRatio, 0, 3) * 42 + nonNeg(rewatches) * 18;
  const social = nonNeg(likes) * 1.1 + nonNeg(comments) * 4.5 + nonNeg(shares) * 7.5 + nonNeg(saves) * 5.8;
  return Math.max(0.05, completion + social - nonNeg(skips) * 9) / Math.pow(nonNeg(ageHours) + 2, 1.18);
}

export function rankReelV16(x: ReelRankInputV16): number {
  if (wasmExports && typeof wasmExports.kruz_rank_reel_v16 === 'function') {
    return wasmExports.kruz_rank_reel_v16(x.watchRatio, x.rewatches, x.avgWatchSecs, x.likes, x.comments, x.shares, x.saves, x.skips, x.affinity, x.ageHours);
  }
  const completion = clamp(x.watchRatio, 0, 3) * 44 + nonNeg(x.rewatches) * 20 + Math.log(1 + nonNeg(x.avgWatchSecs)) * 6.5;
  const social = nonNeg(x.likes) * 1.1 + nonNeg(x.comments) * 4.5 + nonNeg(x.shares) * 8 + nonNeg(x.saves) * 6;
  const affMult = clamp(0.45 + clamp(x.affinity, 0.15, 2.2) * 0.72, 0.45, 2.05);
  return (Math.max(0.05, completion + social - nonNeg(x.skips) * 10.5) * affMult) / Math.pow(nonNeg(x.ageHours) + 1.8, 1.16);
}

export function rankReelsV16Batch(items: ReelRankInputV16[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 10)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_reels_v16_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 10;
      view[b] = it.watchRatio; view[b + 1] = it.rewatches; view[b + 2] = it.avgWatchSecs;
      view[b + 3] = it.likes; view[b + 4] = it.comments; view[b + 5] = it.shares;
      view[b + 6] = it.saves; view[b + 7] = it.skips; view[b + 8] = it.affinity; view[b + 9] = it.ageHours;
    }
    wasmExports.kruz_rank_reels_v16_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) out[i] = rankReelV16(items[i]);
    return out;
  }
  return items.map(rankReelV16);
}

export function rankStoryClosenessV14(dmRecencyHours: number, mutualInteractions: number, closeFriends: boolean, unseen: boolean, ageHours: number): number {
  if (wasmExports && typeof wasmExports.kruz_rank_story_closeness_v14 === 'function') {
    return wasmExports.kruz_rank_story_closeness_v14(dmRecencyHours, mutualInteractions, closeFriends ? 1 : 0, unseen ? 1 : 0, ageHours);
  }
  return (unseen ? 100 : 0) + (closeFriends ? 18 : 0) + 32 * Math.exp(-nonNeg(dmRecencyHours) / 36) +
    Math.log(1 + nonNeg(mutualInteractions)) * 9 + 14 * Math.exp(-nonNeg(ageHours) / 12);
}

export function rankStoriesBatch(items: Array<{ dmRecencyHours: number; mutualInteractions: number; closeFriends: boolean; unseen: boolean; ageHours: number }>): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 5)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_stories_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 5;
      view[b] = it.dmRecencyHours; view[b + 1] = it.mutualInteractions;
      view[b + 2] = it.closeFriends ? 1 : 0; view[b + 3] = it.unseen ? 1 : 0; view[b + 4] = it.ageHours;
    }
    wasmExports.kruz_rank_stories_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) {
      const it = items[i];
      out[i] = rankStoryClosenessV14(it.dmRecencyHours, it.mutualInteractions, it.closeFriends, it.unseen, it.ageHours);
    }
    return out;
  }
  return items.map((it) => rankStoryClosenessV14(it.dmRecencyHours, it.mutualInteractions, it.closeFriends, it.unseen, it.ageHours));
}

export function rankSquadHotV14(upvotes: number, downvotes: number, comments: number, ageHours: number): number {
  if (wasmExports && typeof wasmExports.kruz_rank_squad_hot_v14 === 'function') {
    return wasmExports.kruz_rank_squad_hot_v14(upvotes, downvotes, comments, ageHours);
  }
  const up = nonNeg(upvotes);
  const down = nonNeg(downvotes);
  const net = up - down;
  const order = Math.log10(Math.max(1, Math.abs(net)));
  const sign = net > 0 ? 1 : net < 0 ? -1 : 0;
  const n = up + down;
  let wilson = 0;
  if (n > 0) {
    const z = 1.96;
    const z2 = z * z;
    const p = up / n;
    wilson = clamp((p + z2 / (2 * n) - z * Math.sqrt((p * (1 - p) + z2 / (4 * n)) / n)) / (1 + z2 / n), 0, 1);
  }
  return sign * order * 3 + wilson * 4.5 + Math.log(1 + nonNeg(comments)) * 0.85 - (nonNeg(ageHours) / 12.5) * 2.2;
}

export function rankSquadHotV16(x: SquadRankInputV16): number {
  if (wasmExports && typeof wasmExports.kruz_rank_squad_hot_v16 === 'function') {
    return wasmExports.kruz_rank_squad_hot_v16(x.upvotes, x.downvotes, x.comments, x.dwellSecs, x.interestMatch, x.ageHours);
  }
  return sanitizeFinite(
    rankSquadHotV14(x.upvotes, x.downvotes, x.comments, x.ageHours) +
      Math.min(4, nonNeg(x.dwellSecs) / 12) * 0.75 +
      clamp(x.interestMatch, -1, 2) * 1.45,
  );
}

export function rankSquadsV16Batch(items: SquadRankInputV16[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 6)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_squads_v16_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 6;
      view[b] = it.upvotes; view[b + 1] = it.downvotes; view[b + 2] = it.comments;
      view[b + 3] = it.dwellSecs; view[b + 4] = it.interestMatch; view[b + 5] = it.ageHours;
    }
    wasmExports.kruz_rank_squads_v16_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) out[i] = rankSquadHotV16(items[i]);
    return out;
  }
  return items.map(rankSquadHotV16);
}

export function applyAuthorDiversity<T>(
  items: T[],
  scores: number[],
  authorKey: (item: T) => string,
  decayFactor = 0.62,
  floor = 0.25,
): T[] {
  const seen = new Map<string, number>();
  const order = items.map((_, i) => i).sort((a, b) => (scores[b] ?? 0) - (scores[a] ?? 0) || a - b);
  const adjusted = order.map((idx) => {
    const key = authorKey(items[idx]);
    const c = seen.get(key) ?? 0;
    seen.set(key, c + 1);
    return { idx, score: (scores[idx] ?? 0) * Math.max(floor, Math.pow(decayFactor, c)) };
  });
  return adjusted.sort((a, b) => b.score - a.score || a.idx - b.idx).map((x) => items[x.idx]);
}

export interface ForYouFusedInputV18 {
  likes: number;
  replies: number;
  authorReplies?: number;
  reposts: number;
  quotes?: number;
  bookmarks?: number;
  views: number;
  dwellSecs?: number;
  kzVolume?: number;
  ageHours: number;
  negSignals?: number;
  skips?: number;
  isFreshExplore?: boolean;
  isFollowing?: boolean;
  campusMatch?: boolean;
  interestOverlap?: number;
  authorDwellSecs?: number;
  authorSkips?: number;
  authorEngagements?: number;
  topicWeight?: number;
}

export interface ReelFusedInputV18 {
  watchRatio: number;
  rewatches: number;
  avgWatchSecs: number;
  likes: number;
  comments: number;
  shares: number;
  saves: number;
  skips: number;
  ageHours: number;
  isFollowing?: boolean;
  campusMatch?: boolean;
  interestOverlap?: number;
  authorDwellSecs?: number;
  authorSkips?: number;
  authorEngagements?: number;
  topicWeight?: number;
}

export interface PrefetchItemInput {
  distanceFromCurrent: number;
  isVideo: boolean;
  cachedRatio?: number;
  watchAffinity?: number;
  dataSaver?: boolean;
}

export function kzLinearQuoteBundle(
  supply: number,
  buyBudgetKz: number,
  sellShares: number,
  holdShares: number,
  avgEntryKz: number,
  feeFrac = 0.03,
): KzQuoteBundle {
  const view = getScratch();
  if (wasmExports && view && view.length >= 8 && typeof wasmExports.kruz_kz_linear_quote_bundle === 'function') {
    wasmExports.kruz_kz_linear_quote_bundle(supply, buyBudgetKz, sellShares, holdShares, avgEntryKz, feeFrac);
    return {
      spot: view[0], buyShares: view[1], newSpotAfterBuy: view[2], sellProceeds: view[3],
      positionValue: view[4], unrealizedPnl: view[5], roiPct: view[6], marketCap: view[7],
    };
  }
  const s0 = nonNeg(supply);
  const fee = clamp(feeFrac, 0, 1);
  const spot = Math.max(KZ_FLOOR, 1.0 + 0.04 * s0);
  const net = nonNeg(buyBudgetKz) * (1 - fee);
  const b = 1.0 + 0.04 * s0;
  const buyShares = net > 0 ? Math.max(0, (-b + Math.sqrt(b * b + 0.08 * net)) / 0.04) : 0;
  const newSpotAfterBuy = Math.max(KZ_FLOOR, 1.0 + 0.04 * (s0 + buyShares));
  const qty = Math.min(nonNeg(sellShares), s0);
  const nextS = Math.max(0, s0 - qty);
  const sellProceeds = Math.max(0, (qty * (1.0 + 0.04 * nextS) + 0.02 * qty * qty) * (1 - fee));
  const hs = nonNeg(holdShares);
  const positionValue = hs * spot;
  const basis = hs * nonNeg(avgEntryKz);
  const unrealizedPnl = positionValue - basis;
  const roiPct = basis > 1e-6 ? (unrealizedPnl / basis) * 100 : 0;
  return { spot, buyShares, newSpotAfterBuy, sellProceeds, positionValue, unrealizedPnl, roiPct, marketCap: s0 * spot };
}

export function rankForYouV18FusedBatch(items: ForYouFusedInputV18[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 20)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_for_you_v18_fused_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 20;
      view[b] = it.likes; view[b + 1] = it.replies; view[b + 2] = it.authorReplies ?? 0;
      view[b + 3] = it.reposts; view[b + 4] = it.quotes ?? 0; view[b + 5] = it.bookmarks ?? 0;
      view[b + 6] = it.views; view[b + 7] = it.dwellSecs ?? 3.0; view[b + 8] = it.kzVolume ?? 0;
      view[b + 9] = it.ageHours; view[b + 10] = it.negSignals ?? 0; view[b + 11] = it.skips ?? 0;
      view[b + 12] = it.isFreshExplore ? 1 : 0; view[b + 13] = it.isFollowing ? 1 : 0;
      view[b + 14] = it.campusMatch ? 1 : 0; view[b + 15] = it.interestOverlap ?? 0;
      view[b + 16] = it.authorDwellSecs ?? 0; view[b + 17] = it.authorSkips ?? 0;
      view[b + 18] = it.authorEngagements ?? 0; view[b + 19] = it.topicWeight ?? 0;
    }
    wasmExports.kruz_rank_for_you_v18_fused_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) {
      const it = items[i];
      const aff = computeAffinityV16(!!it.isFollowing, !!it.campusMatch, it.interestOverlap ?? 0, it.authorDwellSecs ?? 0, it.authorSkips ?? 0, it.authorEngagements ?? 0, it.topicWeight ?? 0);
      out[i] = rankForYouV16({ ...it, affinity: aff });
    }
    return out;
  }
  return items.map((it) => {
    const aff = computeAffinityV16(!!it.isFollowing, !!it.campusMatch, it.interestOverlap ?? 0, it.authorDwellSecs ?? 0, it.authorSkips ?? 0, it.authorEngagements ?? 0, it.topicWeight ?? 0);
    return rankForYouV16({ ...it, affinity: aff });
  });
}

export function rankReelsV18FusedBatch(items: ReelFusedInputV18[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 16)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_rank_reels_v18_fused_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 16;
      view[b] = it.watchRatio; view[b + 1] = it.rewatches; view[b + 2] = it.avgWatchSecs;
      view[b + 3] = it.likes; view[b + 4] = it.comments; view[b + 5] = it.shares;
      view[b + 6] = it.saves; view[b + 7] = it.skips; view[b + 8] = it.ageHours;
      view[b + 9] = it.isFollowing ? 1 : 0; view[b + 10] = it.campusMatch ? 1 : 0;
      view[b + 11] = it.interestOverlap ?? 0; view[b + 12] = it.authorDwellSecs ?? 0;
      view[b + 13] = it.authorSkips ?? 0; view[b + 14] = it.authorEngagements ?? 0;
      view[b + 15] = it.topicWeight ?? 0;
    }
    wasmExports.kruz_rank_reels_v18_fused_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) {
      const it = items[i];
      const aff = computeAffinityV16(!!it.isFollowing, !!it.campusMatch, it.interestOverlap ?? 0, it.authorDwellSecs ?? 0, it.authorSkips ?? 0, it.authorEngagements ?? 0, it.topicWeight ?? 0);
      out[i] = rankReelV16({ ...it, affinity: aff });
    }
    return out;
  }
  return items.map((it) => {
    const aff = computeAffinityV16(!!it.isFollowing, !!it.campusMatch, it.interestOverlap ?? 0, it.authorDwellSecs ?? 0, it.authorSkips ?? 0, it.authorEngagements ?? 0, it.topicWeight ?? 0);
    return rankReelV16({ ...it, affinity: aff });
  });
}

export function scorePrefetchPriorityBatch(items: PrefetchItemInput[]): number[] {
  const view = getScratch();
  const n = view ? Math.min(items.length, Math.floor(view.length / 5)) : 0;
  if (wasmExports && view && typeof wasmExports.kruz_score_prefetch_priority_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 5;
      view[b] = it.distanceFromCurrent;
      view[b + 1] = it.isVideo ? 1 : 0;
      view[b + 2] = it.cachedRatio ?? 0;
      view[b + 3] = it.watchAffinity ?? 1;
      view[b + 4] = it.dataSaver ? 1 : 0;
    }
    wasmExports.kruz_score_prefetch_priority_batch(n);
    const out = new Array<number>(items.length);
    for (let i = 0; i < n; i++) out[i] = view[i];
    for (let i = n; i < items.length; i++) {
      const it = items[i];
      const c = clamp(it.cachedRatio ?? 0, 0, 1);
      out[i] = c >= 0.99 ? 0 : (100 / (1 + nonNeg(it.distanceFromCurrent) * 1.65)) * (it.isVideo ? 1.45 : 0.85) * (1 - c) * (it.dataSaver && it.distanceFromCurrent > 1.5 ? 0.25 : 1) * (0.7 + clamp(it.watchAffinity ?? 1, 0.15, 2.2) * 0.3);
    }
    return out;
  }
  return items.map((it) => {
    const c = clamp(it.cachedRatio ?? 0, 0, 1);
    return c >= 0.99 ? 0 : (100 / (1 + nonNeg(it.distanceFromCurrent) * 1.65)) * (it.isVideo ? 1.45 : 0.85) * (1 - c) * (it.dataSaver && it.distanceFromCurrent > 1.5 ? 0.25 : 1) * (0.7 + clamp(it.watchAffinity ?? 1, 0.15, 2.2) * 0.3);
  });
}

/** Zero-allocation WASM-accelerated author diversity re-ranker for feeds up to 1024 items. */
export function applyAuthorDiversityFast<T>(
  items: T[],
  scores: number[],
  authorKey: (item: T) => string,
  decayFactor = 0.62,
  floor = 0.25,
): T[] {
  const n = items.length;
  const view = getScratch();
  if (wasmExports && view && typeof wasmExports.kruz_apply_author_diversity_indices === 'function' && n > 0 && n <= Math.min(1024, Math.floor(view.length / 2))) {
    for (let i = 0; i < n; i++) {
      const b = i * 2;
      view[b] = Number.isFinite(scores[i]) ? scores[i] : 0;
      view[b + 1] = hashAuthorString(authorKey(items[i]) || '');
    }
    wasmExports.kruz_apply_author_diversity_indices(n, decayFactor, floor);
    const out = new Array<T>(n);
    for (let i = 0; i < n; i++) out[i] = items[view[i] | 0];
    return out;
  }
  return applyAuthorDiversity(items, scores, authorKey, decayFactor, floor);
}
