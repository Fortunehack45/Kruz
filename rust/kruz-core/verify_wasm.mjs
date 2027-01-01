import fs from 'node:fs';

const REQUIRED_EXPORTS = [
  'memory',
  'kruz_apply_author_diversity_indices',
  'kruz_compute_affinity_v16',
  'kruz_compute_affinity_v16_batch',
  'kruz_engagement_rate_bps',
  'kruz_engine_version',
  'kruz_kz_buy_shares_f64',
  'kruz_kz_buy_shares_x100',
  'kruz_kz_fee_cents',
  'kruz_kz_linear_quote_bundle',
  'kruz_kz_quote_bundle',
  'kruz_kz_sell_proceeds_cents',
  'kruz_kz_sell_proceeds_f64',
  'kruz_kz_spot_price_cents',
  'kruz_kz_spot_price_f64',
  'kruz_rank_for_you_batch',
  'kruz_rank_for_you_v14',
  'kruz_rank_for_you_v16',
  'kruz_rank_for_you_v16_batch',
  'kruz_rank_for_you_v18_fused_batch',
  'kruz_rank_pulse_batch',
  'kruz_rank_pulse_score',
  'kruz_rank_reel_v14',
  'kruz_rank_reel_v16',
  'kruz_rank_reels_batch',
  'kruz_rank_reels_v16_batch',
  'kruz_rank_reels_v18_fused_batch',
  'kruz_rank_squad_hot_v14',
  'kruz_rank_squad_hot_v16',
  'kruz_rank_squads_batch',
  'kruz_rank_squads_v16_batch',
  'kruz_rank_stories_batch',
  'kruz_rank_story_closeness_v14',
  'kruz_score_prefetch_priority_batch',
  'kruz_scratch_capacity',
  'kruz_scratch_f64_ptr',
  'kruz_wilson_score_x1000',
];

const TARGETS = [
  { name: 'web', url: new URL('../../web/public/wasm/kruz_core.wasm', import.meta.url) },
  { name: 'backend', url: new URL('../../backend/wasm/kruz_core.wasm', import.meta.url) },
];

const assert = (cond, msg) => {
  if (!cond) throw new Error(msg);
};

// Reference 64-step bisection parity check against Newton-Raphson f64 solver (264 pairs)
const KZ_BASE = 1.0;
const KZ_K = 0.045;
const KZ_FLOOR = 0.10;
const integral = (s) => KZ_BASE * Math.max(0, s) + (KZ_K / 2.10) * Math.pow(Math.max(0, s), 2.10);
const heatMult = (h, hrs) => Math.max(0.25, Math.min(4.0, 1 + Math.log(1 + Math.max(0, h)) * 0.2 * Math.pow(0.5, Math.max(0, hrs) / 24)));
const refBisect = (s0, spend, h, hrs, feeFrac) => {
  const net = spend * (1 - feeFrac);
  if (net <= 0) return 0;
  const hm = heatMult(h, hrs);
  const f0 = integral(s0);
  let lo = 0;
  let hi = Math.max(100, net / KZ_FLOOR + 50);
  for (let i = 0; i < 64; i++) {
    const mid = (lo + hi) * 0.5;
    const cost = Math.max(mid * KZ_FLOOR, (integral(s0 + mid) - f0) * hm);
    if (cost <= net) lo = mid;
    else hi = mid;
  }
  return lo;
};

const bytesByTarget = new Map();

for (const target of TARGETS) {
  const bytes = fs.readFileSync(target.url);
  bytesByTarget.set(target.name, bytes);
  const { instance } = await WebAssembly.instantiate(bytes, {});
  const e = instance.exports;
  const exportKeys = Object.keys(e);

  if (target.name === 'web') {
    console.log('EXPORTS:', exportKeys.join(', '));
  }
  console.log(`TARGET=${target.name} WASM_BYTES=${bytes.length} EXPORT_COUNT=${exportKeys.length}`);

  assert(exportKeys.length === REQUIRED_EXPORTS.length, `[${target.name}] expected ${REQUIRED_EXPORTS.length} exports, got ${exportKeys.length}`);
  for (const expName of REQUIRED_EXPORTS) {
    assert(expName in e, `[${target.name}] missing required export: ${expName}`);
  }
  assert(e.kruz_engine_version() >= 180, `[${target.name}] version < 180 (${e.kruz_engine_version()})`);
  assert(e.kruz_scratch_capacity() === 16384, `[${target.name}] scratch capacity != 16384 (${e.kruz_scratch_capacity()})`);

  // v1.2 ABI compatibility checks
  const p0 = e.kruz_kz_spot_price_cents(0n, 0, 1000);
  assert(p0 >= 10n, `[${target.name}] floor violated: ${p0}`);
  const pLow = e.kruz_kz_spot_price_cents(1000n, 15, 60);
  const pHigh = e.kruz_kz_spot_price_cents(5000n, 15, 60);
  assert(pHigh > pLow, `[${target.name}] curve not monotonic: ${pHigh} <= ${pLow}`);
  const fee = e.kruz_kz_fee_cents(5000n, 300n);
  assert(fee === 150n, `[${target.name}] fee=${fee}`);
  const shares = e.kruz_kz_buy_shares_x100(2000n, 5000n, 20, 40, 300n);
  assert(shares > 0n, `[${target.name}] shares=${shares}`);
  const proceeds = e.kruz_kz_sell_proceeds_cents(2000n + shares, shares, 20, 40, 300n);
  assert(proceeds < 5000n, `[${target.name}] round-trip minted free KZ: ${proceeds}`);
  assert(e.kruz_engagement_rate_bps(100, 25, 25, 2000) === 1000, `[${target.name}] engagement bps mismatch`);
  assert(e.kruz_wilson_score_x1000(120, 4) > e.kruz_wilson_score_x1000(12, 10), `[${target.name}] wilson mismatch`);

  const supplies = [0, 0.25, 1, 5, 12.5, 25, 60, 120, 250, 500, 1000];
  const budgets = [0.05, 0.5, 2, 5, 10, 25, 50, 120, 250, 500, 1000, 2500];
  let maxErr = 0;
  let checked = 0;
  for (const s0 of supplies) {
    for (const b of budgets) {
      for (const [h, hrs] of [[0, 48], [25, 4]]) {
        const ref = refBisect(s0, b, h, hrs, 0.03);
        const got = e.kruz_kz_buy_shares_f64(s0, b, h, hrs, 0.03);
        const err = Math.abs(got - ref);
        if (err > maxErr) maxErr = err;
        assert(err < 1e-7, `[${target.name}] parity err=${err} at s0=${s0}, b=${b}, h=${h}, hrs=${hrs}: got=${got} ref=${ref}`);
        checked++;
      }
    }
  }

  // Scratch-buffer quote bundle check (16384-slot v1.8 scratch)
  const ptr = e.kruz_scratch_f64_ptr();
  const view = new Float64Array(e.memory.buffer, ptr, 16384);
  const written = e.kruz_kz_quote_bundle(20.0, 50.0, 3.0, 5.0, 2.1);
  assert(written === 8, `[${target.name}] quote bundle count=${written}`);
  assert(view[0] > 0 && view[1] > 0 && view[2] > view[0] && view[3] > 0 && view[7] > 0, `[${target.name}] invalid quote bundle output`);

  // Batch Pulse rank check
  const items = [
    [840, 3, 214, 0.1, 0, 1],
    [486, 1, 92, 0.2, 1, 1],
    [40, 0, 2, 18.0, 0, 0],
  ];
  for (let i = 0; i < items.length; i++) {
    for (let j = 0; j < 6; j++) view[i * 6 + j] = items[i][j];
  }
  const rankedN = e.kruz_rank_pulse_batch(items.length);
  assert(rankedN === 3, `[${target.name}] rankedN=${rankedN}`);
  assert(view[0] > view[2] && view[1] > view[2], `[${target.name}] ranking wrong`);

  // Stories batch > 200 items (verifies SCRATCH_LEN / 5 = 819 cap fix)
  for (let i = 0; i < 250; i++) {
    const b = i * 5;
    view[b] = i * 0.25;
    view[b + 1] = 10;
    view[b + 2] = i === 0 ? 1 : 0;
    view[b + 3] = i < 20 ? 1 : 0;
    view[b + 4] = 0.5;
  }
  const storiesN = e.kruz_rank_stories_batch(250);
  assert(storiesN === 250, `[${target.name}] expected stories batch 250, got ${storiesN}`);
  assert(view[0] > view[249], `[${target.name}] stories batch ordering invalid`);

  // Stories batch cap (16384 / 5 = 3276)
  for (let i = 0; i < 3276; i++) {
    const b = i * 5;
    view[b] = 1;
    view[b + 1] = 5;
    view[b + 2] = 0;
    view[b + 3] = 1;
    view[b + 4] = 1;
  }
  assert(e.kruz_rank_stories_batch(3400) === 3276, `[${target.name}] stories batch cap should be 3276`);

  // Dwell continuity check at 1.49 -> 1.50 -> 1.60 with zero discontinuity jump
  const s149 = e.kruz_rank_for_you_v16(5, 1, 0, 0, 0, 0, 100, 1.49, 0, 2, 1, 0, 1, 0);
  const s150 = e.kruz_rank_for_you_v16(5, 1, 0, 0, 0, 0, 100, 1.50, 0, 2, 1, 0, 1, 0);
  const s160 = e.kruz_rank_for_you_v16(5, 1, 0, 0, 0, 0, 100, 1.60, 0, 2, 1, 0, 1, 0);
  assert(s160 >= s150 && s150 > s149, `[${target.name}] dwell continuity ordering failed: ${s149}, ${s150}, ${s160}`);
  assert(Math.abs(s150 - s149) < 0.05, `[${target.name}] dwell discontinuity at 1.5s: ${s149} -> ${s150}`);

  // v1.6 affinity, dwell-vs-skip, reels, squads, and diversity checks
  const affHi = e.kruz_compute_affinity_v16(1, 1, 1.5, 25, 0, 4, 1.2);
  const affLo = e.kruz_compute_affinity_v16(0, 0, 0, 0.5, 5, 0, -0.8);
  assert(affHi > affLo && affHi <= 2.20 && affLo >= 0.15, `[${target.name}] v16 affinity bounds`);

  view.set([
    20, 3, 1, 4, 1, 2, 150, 18, 0, 1.5, affHi, 0, 0, 0,
    5, 0, 0, 0, 0, 0, 300, 0.7, 0, 6, affLo, 1, 5, 0,
  ], 0);
  assert(e.kruz_rank_for_you_v16_batch(2) === 2, `[${target.name}] for_you_v16_batch count mismatch`);
  assert(view[0] > view[1] * 3, `[${target.name}] for_you_v16_batch ordering`);

  view.set([
    1.35, 2, 22, 15, 3, 4, 3, 0, 1.4, 1.5,
    0.2, 0, 1.2, 35, 0, 0, 0, 6, 0.7, 1.5,
  ], 0);
  assert(e.kruz_rank_reels_v16_batch(2) === 2, `[${target.name}] reels_v16_batch count mismatch`);
  assert(view[0] > view[1], `[${target.name}] reels_v16_batch ordering`);

  view.set([
    80, 4, 20, 20, 1.4, 1.0,
    10, 8, 1, 1, -0.5, 12.0,
  ], 0);
  assert(e.kruz_rank_squads_v16_batch(2) === 2, `[${target.name}] squads_v16_batch count mismatch`);
  assert(view[0] > view[1], `[${target.name}] squads_v16_batch ordering`);

  view.set([100, 101, 99, 101, 85, 202], 0);
  assert(e.kruz_apply_author_diversity_indices(3, 0.62, 0.25) === 3, `[${target.name}] diversity count mismatch`);
  assert(view[0] === 0 && view[1] === 2 && view[2] === 1, `[${target.name}] diversity order`);

  // 512-item O(n log n) diversity spread & permutation completeness check
  for (let i = 0; i < 512; i++) {
    view[i * 2] = 100;
    view[i * 2 + 1] = (i % 16) + 1;
  }
  assert(e.kruz_apply_author_diversity_indices(512, 0.62, 0.25) === 512, `[${target.name}] diversity 512 count mismatch`);
  const topAuthors = new Set();
  const seenIdx = new Set();
  for (let i = 0; i < 512; i++) {
    const idx = view[i] | 0;
    assert(idx >= 0 && idx < 512 && !seenIdx.has(idx), `[${target.name}] diversity 512 invalid permutation`);
    seenIdx.add(idx);
    if (i < 16) topAuthors.add((idx % 16) + 1);
  }
  assert(topAuthors.size === 16, `[${target.name}] diversity 512 top 16 should span all 16 authors`);

  // v1.8 linear quote bundle, fused affinity/For You/Reels batches, prefetch priority & 1024-item diversity
  assert(e.kruz_kz_linear_quote_bundle(20.0, 50.0, 3.0, 5.0, 2.0, 0.03) === 8, `[${target.name}] linear quote bundle count`);
  assert(Math.abs(view[0] - 1.8) < 1e-9 && view[1] > 0 && view[2] > view[0] && view[3] > 0, `[${target.name}] linear quote bundle values`);
  const linBuyShares = view[1];
  assert(e.kruz_kz_linear_quote_bundle(20.0 + linBuyShares, 0.0, linBuyShares, 0.0, 0.0, 0.03) === 8);
  assert(view[3] < 50.0, `[${target.name}] linear round-trip minted free KZ: ${view[3]}`);

  view.set([1, 1, 1.5, 25, 0, 4, 1.2, 0, 0, 0, 0.5, 5, 0, -0.8], 0);
  assert(e.kruz_compute_affinity_v16_batch(2) === 2, `[${target.name}] affinity_v16_batch count`);
  const v18AffHi = view[0];
  const v18AffLo = view[1];
  assert(v18AffHi > v18AffLo, `[${target.name}] affinity_v16_batch order`);

  view.set([
    20, 3, 1, 4, 1, 2, 150, 18, 0, 1.5, 0, 0, 0, 1, 1, 1.5, 25, 0, 4, 1.2,
    5, 0, 0, 0, 0, 0, 300, 0.7, 0, 6, 1, 5, 0, 0, 0, 0, 0.5, 5, 0, -0.8,
  ], 0);
  assert(e.kruz_rank_for_you_v18_fused_batch(2) === 2, `[${target.name}] for_you_v18_fused_batch count`);
  assert(view[0] > view[1] * 3, `[${target.name}] for_you_v18_fused_batch order`);

  view.set([
    1.35, 2, 22, 15, 3, 4, 3, 0, 1.5, 1, 1, 1.5, 25, 0, 4, 1.2,
    0.2, 0, 1.2, 35, 0, 0, 0, 6, 1.5, 0, 0, 0, 0.5, 5, 0, -0.8,
  ], 0);
  assert(e.kruz_rank_reels_v18_fused_batch(2) === 2, `[${target.name}] reels_v18_fused_batch count`);
  assert(view[0] > view[1], `[${target.name}] reels_v18_fused_batch order`);

  view.set([
    1, 1, 0, 1.4, 0,
    1, 1, 0.99, 1.4, 0,
    2, 1, 0, 1.0, 1,
    2, 1, 0, 1.0, 0,
  ], 0);
  assert(e.kruz_score_prefetch_priority_batch(4) === 4, `[${target.name}] prefetch priority count`);
  assert(view[1] === 0 && view[0] > view[3] && view[3] > view[2], `[${target.name}] prefetch priority order`);

  for (let i = 0; i < 1024; i++) {
    view[i * 2] = 100;
    view[i * 2 + 1] = (i % 32) + 1;
  }
  assert(e.kruz_apply_author_diversity_indices(1024, 0.62, 0.25) === 1024, `[${target.name}] diversity 1024 count`);

  // 100K quote benchmark
  const t0 = performance.now();
  let sink = 0;
  for (let i = 0; i < 100_000; i++) {
    sink += e.kruz_kz_buy_shares_f64(10 + (i % 500), 15 + (i % 85), 25, 4, 0.03);
  }
  const ms100k = performance.now() - t0;
  const quotesPerMs = Math.round(100_000 / Math.max(ms100k, 0.01));

  console.log(
    `VERIFIED=${target.name} VERSION=${e.kruz_engine_version()} PARITY_PAIRS=${checked} MAX_ERR=${maxErr.toExponential(2)} ` +
      `BENCH_100K_MS=${ms100k.toFixed(2)} QUOTES_PER_MS=${quotesPerMs} SINK=${sink.toFixed(2)}`,
  );
}

assert(
  Buffer.compare(bytesByTarget.get('web'), bytesByTarget.get('backend')) === 0,
  'web/public/wasm/kruz_core.wasm and backend/wasm/kruz_core.wasm bytes differ',
);
console.log('ALL_WASM_V18_TESTS_PASSED=true SYNCED_TARGETS=web,backend');
