/**
 * Kruz Rust Core v1.3 — zero-BigInt WebAssembly bridge (`web/public/wasm/kruz_core.wasm`).
 * Newton-Raphson bonding curve solver (~8x faster than v1.2 bisection) + static scratch buffer
 * for single-call quote bundles and batch feed ranking.
 */

interface KruzWasmExports {
  memory: WebAssembly.Memory;
  kruz_engine_version: () => number;
  kruz_scratch_f64_ptr: () => number;
  kruz_kz_spot_price_f64: (supply: number, heatScore: number, ageHours: number) => number;
  kruz_kz_buy_shares_f64: (
    supply: number,
    spendKz: number,
    heatScore: number,
    ageHours: number,
    feeFrac: number,
  ) => number;
  kruz_kz_sell_proceeds_f64: (
    supply: number,
    sellShares: number,
    heatScore: number,
    ageHours: number,
    feeFrac: number,
  ) => number;
  kruz_kz_quote_bundle: (
    supply: number,
    buyBudgetKz: number,
    sellShares: number,
    holdShares: number,
    avgEntryKz: number,
  ) => number;
  kruz_rank_pulse_batch: (count: number) => number;
  kruz_rank_for_you_v14: (
    likes: number,
    replies: number,
    authorReplies: number,
    reposts: number,
    quotes: number,
    bookmarks: number,
    views: number,
    dwellSecs: number,
    kzVolume: number,
    ageHours: number,
    affinity: number,
    negSignals: number,
  ) => number;
  kruz_rank_for_you_batch: (count: number) => number;
  kruz_rank_reel_v14: (
    watchRatio: number,
    rewatches: number,
    likes: number,
    comments: number,
    shares: number,
    saves: number,
    skips: number,
    ageHours: number,
  ) => number;
  kruz_rank_story_closeness_v14: (
    dmRecencyHours: number,
    mutualInteractions: number,
    closeFriendsFlag: number,
    unseenFlag: number,
    ageHours: number,
  ) => number;
  kruz_rank_squad_hot_v14: (upvotes: number, downvotes: number, comments: number, ageHours: number) => number;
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

const KZ_BASE = 1.0;
const KZ_K = 0.045;
const KZ_K_DIV_21 = KZ_K / 2.1;
const KZ_FLOOR = 0.1;
const NEG_LN2_DIV_24 = -Math.LN2 / 24;

function curvePrice(s: number): number {
  const x = s > 0 ? s : 0;
  return KZ_BASE + KZ_K * Math.pow(x, 1.1);
}
function curveIntegral(s: number): number {
  const x = s > 0 ? s : 0;
  if (x === 0) return 0;
  const x11 = Math.pow(x, 1.1);
  return KZ_BASE * x + KZ_K_DIV_21 * (x * x11);
}
function heatMult(heatScore: number, ageHours: number): number {
  const h = ageHours > 0 ? ageHours : 0;
  const hs = heatScore > 0 ? heatScore : 0;
  const decay = Math.exp(h * NEG_LN2_DIV_24);
  return Math.max(0.25, Math.min(4.0, 1 + Math.log(1 + hs) * 0.2 * decay));
}
function buySharesNewton(supply: number, netSpend: number, hm: number): number {
  if (netSpend <= 0) return 0;
  const s0 = supply > 0 ? supply : 0;
  const h = hm > 0.25 ? hm : 0.25;
  const targetDelta = netSpend / h;
  const target = curveIntegral(s0) + targetDelta;
  let x = Math.max(s0, s0 + targetDelta / curvePrice(s0));
  const tol = 1e-11 * Math.max(1, target);
  for (let i = 0; i < 10; i++) {
    const x11 = x > 0 ? Math.pow(x, 1.1) : 0;
    const fx = KZ_BASE * x + KZ_K_DIV_21 * (x * x11);
    const err = fx - target;
    if (Math.abs(err) <= tol) break;
    const dfx = KZ_BASE + KZ_K * x11;
    const next = Math.max(s0, x - err / dfx);
    if (Math.abs(next - x) <= 1e-12 * Math.max(1, next)) {
      x = next;
      break;
    }
    x = next;
  }
  return Math.min(Math.max(0, x - s0), netSpend / KZ_FLOOR);
}

let wasmExports: KruzWasmExports | null = null;
let scratchPtr = 0;
let scratchView: Float64Array | null = null;
let lastBuffer: ArrayBufferLike | null = null;
let loadPromise: Promise<boolean> | null = null;

function getScratch(): Float64Array | null {
  if (!wasmExports) return null;
  if (!scratchView || lastBuffer !== wasmExports.memory.buffer) {
    lastBuffer = wasmExports.memory.buffer;
    scratchView = new Float64Array(lastBuffer, scratchPtr, 256);
  }
  return scratchView;
}

export function isRustWasmReady(): boolean {
  return wasmExports !== null;
}

export function initRustCore(): Promise<boolean> {
  if (wasmExports) return Promise.resolve(true);
  if (loadPromise) return loadPromise;

  loadPromise = (async () => {
    try {
      const res = await fetch('/wasm/kruz_core.wasm');
      let instance: WebAssembly.Instance;
      try {
        instance = (await WebAssembly.instantiateStreaming(res, {})).instance;
      } catch {
        const res2 = await fetch('/wasm/kruz_core.wasm');
        instance = (await WebAssembly.instantiate(await res2.arrayBuffer(), {})).instance;
      }
      wasmExports = instance.exports as unknown as KruzWasmExports;
      if (typeof wasmExports.kruz_scratch_f64_ptr === 'function') {
        scratchPtr = wasmExports.kruz_scratch_f64_ptr();
      }
      return true;
    } catch {
      return false;
    }
  })();
  return loadPromise;
}

export function kzSpotPrice(sharesSupply: number, heatScore: number, ageHours: number): number {
  if (wasmExports && typeof wasmExports.kruz_kz_spot_price_f64 === 'function') {
    return Math.round(wasmExports.kruz_kz_spot_price_f64(sharesSupply, heatScore, ageHours) * 100) / 100;
  }
  return Math.max(KZ_FLOOR, Math.round(curvePrice(sharesSupply) * heatMult(heatScore, ageHours) * 100) / 100);
}

export function kzBuyShares(
  sharesSupply: number,
  spendKz: number,
  heatScore: number,
  ageHours: number,
  feeBps = 300,
): number {
  const feeFrac = Math.min(1, Math.max(0, feeBps / 10_000));
  if (wasmExports && typeof wasmExports.kruz_kz_buy_shares_f64 === 'function') {
    return Math.floor(wasmExports.kruz_kz_buy_shares_f64(sharesSupply, spendKz, heatScore, ageHours, feeFrac) * 100) / 100;
  }
  const net = spendKz * (1 - feeFrac);
  if (net <= 0) return 0;
  return Math.floor(buySharesNewton(sharesSupply, net, heatMult(heatScore, ageHours)) * 100) / 100;
}

export function kzSellProceeds(
  sharesSupply: number,
  sellShares: number,
  heatScore: number,
  ageHours: number,
  feeBps = 300,
): number {
  const feeFrac = Math.min(1, Math.max(0, feeBps / 10_000));
  if (wasmExports && typeof wasmExports.kruz_kz_sell_proceeds_f64 === 'function') {
    return Math.round(wasmExports.kruz_kz_sell_proceeds_f64(sharesSupply, sellShares, heatScore, ageHours, feeFrac) * 100) / 100;
  }
  const qty = Math.min(Math.max(0, sellShares), Math.max(0, sharesSupply));
  if (qty <= 0) return 0;
  const hm = heatMult(heatScore, ageHours);
  const gross = Math.max(qty * KZ_FLOOR, (curveIntegral(sharesSupply) - curveIntegral(sharesSupply - qty)) * hm);
  return Math.round(gross * (1 - feeFrac) * 100) / 100;
}

export function kzQuoteBundle(
  supply: number,
  buyBudgetKz: number,
  sellShares: number,
  holdShares: number,
  avgEntryKz: number,
): KzQuoteBundle {
  const view = getScratch();
  if (wasmExports && view && typeof wasmExports.kruz_kz_quote_bundle === 'function') {
    wasmExports.kruz_kz_quote_bundle(supply, buyBudgetKz, sellShares, holdShares, avgEntryKz);
    return {
      spot: view[0],
      buyShares: view[1],
      newSpotAfterBuy: view[2],
      sellProceeds: view[3],
      positionValue: view[4],
      unrealizedPnl: view[5],
      roiPct: view[6],
      marketCap: view[7],
    };
  }
  const s0 = Math.max(0, supply);
  const hm = heatMult(20, 4);
  const spot = Math.max(KZ_FLOOR, curvePrice(s0) * hm);
  const buyShares = buySharesNewton(s0, Math.max(0, buyBudgetKz) * 0.97, hm);
  const newSpotAfterBuy = Math.max(KZ_FLOOR, curvePrice(s0 + buyShares) * hm);
  const qty = Math.min(Math.max(0, sellShares), s0);
  const sellProceeds =
    qty > 0 ? Math.max(qty * KZ_FLOOR, (curveIntegral(s0) - curveIntegral(s0 - qty)) * hm) * 0.97 : 0;
  const positionValue = Math.max(0, holdShares) * spot;
  const basis = Math.max(0, holdShares) * Math.max(0, avgEntryKz);
  const unrealizedPnl = positionValue - basis;
  const roiPct = basis > 1e-6 ? (unrealizedPnl / basis) * 100 : 0;
  return {
    spot,
    buyShares,
    newSpotAfterBuy,
    sellProceeds,
    positionValue,
    unrealizedPnl,
    roiPct,
    marketCap: s0 * spot,
  };
}

export function rankPulseBatch(items: PulseRankInput[]): number[] {
  const n = Math.min(items.length, 42);
  const view = getScratch();
  if (wasmExports && view && typeof wasmExports.kruz_rank_pulse_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const base = i * 6;
      view[base] = it.likes;
      view[base + 1] = it.replies;
      view[base + 2] = it.reposts;
      view[base + 3] = it.ageHours;
      view[base + 4] = it.verified ? 1 : 0;
      view[base + 5] = it.campusMatch ? 1 : 0;
    }
    wasmExports.kruz_rank_pulse_batch(n);
    const out = new Array<number>(n);
    for (let i = 0; i < n; i++) out[i] = view[i];
    return out;
  }
  return items.map((it) => {
    const eng = it.likes * 1.5 + it.reposts * 3 + it.replies * 2.4;
    const views = Math.max(100, it.likes * 18 + it.replies * 30 + it.reposts * 24);
    const base = (eng + Math.log(views) * 2) / Math.pow(Math.max(0, it.ageHours) + 2, 1.35);
    const mult = it.verified && it.campusMatch ? 1.55 : it.verified || it.campusMatch ? 1.25 : 1;
    const decay = Math.exp(Math.max(0, it.ageHours) * NEG_LN2_DIV_24);
    return base * mult * (0.65 + 0.35 * decay);
  });
}

export function kzFee(amountKz: number, feeBps = 300): number {
  if (wasmExports) {
    return Number(wasmExports.kruz_kz_fee_cents(BigInt(Math.max(0, Math.round(amountKz * 100))), BigInt(feeBps))) / 100;
  }
  return Math.round(Math.max(0, amountKz) * (feeBps / 10_000) * 100) / 100;
}

export function rustEngagementRatePct(likes: number, replies: number, reposts: number, views: number): number {
  if (wasmExports) {
    return wasmExports.kruz_engagement_rate_bps(likes, replies, reposts, views) / 100;
  }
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
  const den = 1 + z2 / n;
  return Math.round(Math.max(0, Math.min(1, num / den)) * 1000);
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
    version: wasmExports ? wasmExports.kruz_engine_version() : 140,
  };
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
  const pos =
    Math.max(0, x.likes) +
    Math.max(0, x.replies) * 6.5 +
    Math.max(0, ar) * 15 +
    Math.max(0, x.reposts) * 4.5 +
    Math.max(0, q) * 6 +
    Math.max(0, bm) * 5 +
    Math.min(8, Math.max(0, dw) / 10) * 2.2 +
    Math.log(1 + Math.max(0, kz)) * 3.8;
  const prior = Math.log(1 + Math.max(0, x.views)) * 0.9;
  const negAtten = Math.max(0.05, Math.exp(-Math.max(0, neg) * 0.45));
  const affMult = Math.min(1.95, Math.max(0.65, 0.65 + Math.min(2, Math.max(0, aff)) * 0.65));
  return ((pos + prior) * affMult * negAtten) / Math.pow(Math.max(0, x.ageHours) + 1.8, 1.32);
}

export function rankForYouBatch(items: ForYouRankInput[]): number[] {
  const n = Math.min(items.length, 21);
  const view = getScratch();
  if (wasmExports && view && typeof wasmExports.kruz_rank_for_you_batch === 'function' && n > 0) {
    for (let i = 0; i < n; i++) {
      const it = items[i];
      const b = i * 12;
      view[b] = it.likes;
      view[b + 1] = it.replies;
      view[b + 2] = it.authorReplies ?? 0;
      view[b + 3] = it.reposts;
      view[b + 4] = it.quotes ?? 0;
      view[b + 5] = it.bookmarks ?? 0;
      view[b + 6] = it.views;
      view[b + 7] = it.dwellSecs ?? 6;
      view[b + 8] = it.kzVolume ?? 0;
      view[b + 9] = it.ageHours;
      view[b + 10] = it.affinity ?? 1;
      view[b + 11] = it.negSignals ?? 0;
    }
    wasmExports.kruz_rank_for_you_batch(n);
    const out = new Array<number>(n);
    for (let i = 0; i < n; i++) out[i] = view[i];
    if (items.length > n) {
      for (let i = n; i < items.length; i++) out.push(rankForYouV14(items[i]));
    }
    return out;
  }
  return items.map(rankForYouV14);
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

export function rankReelV14(
  watchRatio: number,
  rewatches: number,
  likes: number,
  comments: number,
  shares: number,
  saves: number,
  skips: number,
  ageHours: number,
): number {
  if (wasmExports && typeof wasmExports.kruz_rank_reel_v14 === 'function') {
    return wasmExports.kruz_rank_reel_v14(watchRatio, rewatches, likes, comments, shares, saves, skips, ageHours);
  }
  const completion = Math.min(3, Math.max(0, watchRatio)) * 42 + Math.max(0, rewatches) * 18;
  const social = Math.max(0, likes) * 1.1 + Math.max(0, comments) * 4.5 + Math.max(0, shares) * 7.5 + Math.max(0, saves) * 5.8;
  return Math.max(0.05, completion + social - Math.max(0, skips) * 9) / Math.pow(Math.max(0, ageHours) + 2, 1.18);
}

export function rankStoryClosenessV14(
  dmRecencyHours: number,
  mutualInteractions: number,
  closeFriends: boolean,
  unseen: boolean,
  ageHours: number,
): number {
  if (wasmExports && typeof wasmExports.kruz_rank_story_closeness_v14 === 'function') {
    return wasmExports.kruz_rank_story_closeness_v14(dmRecencyHours, mutualInteractions, closeFriends ? 1 : 0, unseen ? 1 : 0, ageHours);
  }
  return (
    (unseen ? 100 : 0) +
    (closeFriends ? 18 : 0) +
    32 * Math.exp(-Math.max(0, dmRecencyHours) / 36) +
    Math.log(1 + Math.max(0, mutualInteractions)) * 9 +
    14 * Math.exp(-Math.max(0, ageHours) / 12)
  );
}

export function rankSquadHotV14(upvotes: number, downvotes: number, comments: number, ageHours: number): number {
  if (wasmExports && typeof wasmExports.kruz_rank_squad_hot_v14 === 'function') {
    return wasmExports.kruz_rank_squad_hot_v14(upvotes, downvotes, comments, ageHours);
  }
  const net = upvotes - downvotes;
  const order = Math.log10(Math.max(1, Math.abs(net)));
  const sign = net > 0 ? 1 : net < 0 ? -1 : 0;
  const n = Math.max(0, upvotes) + Math.max(0, downvotes);
  let wilson = 0;
  if (n > 0) {
    const z = 1.96;
    const z2 = z * z;
    const p = Math.max(0, upvotes) / n;
    wilson = Math.max(0, Math.min(1, (p + z2 / (2 * n) - z * Math.sqrt((p * (1 - p) + z2 / (4 * n)) / n)) / (1 + z2 / n)));
  }
  return sign * order * 3 + wilson * 4.5 + Math.log(1 + Math.max(0, comments)) * 0.85 - (Math.max(0, ageHours) / 12.5) * 2.2;
}
