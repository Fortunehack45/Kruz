import fs from 'node:fs';

const bytes = fs.readFileSync('c:/Users/USER/Downloads/new social/web/public/wasm/kruz_core.wasm');
const { instance } = await WebAssembly.instantiate(bytes, {});
const e = instance.exports;
console.log('EXPORTS:', Object.keys(e).join(', '));
console.log('WASM_BYTES:', bytes.length);

const assert = (cond, msg) => {
  if (!cond) throw new Error(msg);
};

assert(e.kruz_engine_version() === 130, `version != 130 (${e.kruz_engine_version()})`);

// v1.2 ABI compatibility checks
const p0 = e.kruz_kz_spot_price_cents(0n, 0, 1000);
assert(p0 >= 10n, `floor violated: ${p0}`);
const pLow = e.kruz_kz_spot_price_cents(1000n, 15, 60);
const pHigh = e.kruz_kz_spot_price_cents(5000n, 15, 60);
assert(pHigh > pLow, `curve not monotonic: ${pHigh} <= ${pLow}`);
const fee = e.kruz_kz_fee_cents(5000n, 300n);
assert(fee === 150n, `fee=${fee}`);
const shares = e.kruz_kz_buy_shares_x100(2000n, 5000n, 20, 40, 300n);
assert(shares > 0n, `shares=${shares}`);
const proceeds = e.kruz_kz_sell_proceeds_cents(2000n + shares, shares, 20, 40, 300n);
assert(proceeds < 5000n, `round-trip minted free KZ: ${proceeds}`);
assert(e.kruz_engagement_rate_bps(100, 25, 25, 2000) === 1000, 'engagement bps mismatch');
assert(e.kruz_wilson_score_x1000(120, 4) > e.kruz_wilson_score_x1000(12, 10), 'wilson mismatch');

// Reference 40-step bisection parity check against Newton-Raphson f64 solver (200+ pairs)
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
      assert(err < 1e-7, `parity err=${err} at s0=${s0}, b=${b}, h=${h}, hrs=${hrs}: got=${got} ref=${ref}`);
      checked++;
    }
  }
}

// Scratch-buffer quote bundle check
const ptr = e.kruz_scratch_f64_ptr();
const view = new Float64Array(e.memory.buffer, ptr, 256);
const written = e.kruz_kz_quote_bundle(20.0, 50.0, 3.0, 5.0, 2.1);
assert(written === 8, `quote bundle count=${written}`);
assert(view[0] > 0 && view[1] > 0 && view[2] > view[0] && view[3] > 0 && view[7] > 0, 'invalid quote bundle output');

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
assert(rankedN === 3, `rankedN=${rankedN}`);
assert(view[0] > view[2] && view[1] > view[2], `ranking wrong: ${view[0]}, ${view[1]}, ${view[2]}`);

// 100K quote benchmark (zero-BigInt f64 Newton-Raphson)
const t0 = performance.now();
let sink = 0;
for (let i = 0; i < 100_000; i++) {
  sink += e.kruz_kz_buy_shares_f64(10 + (i % 500), 15 + (i % 85), 25, 4, 0.03);
}
const ms100k = performance.now() - t0;
const quotesPerMs = Math.round(100_000 / Math.max(ms100k, 0.01));

console.log(
  `ALL_WASM_V13_TESTS_PASSED=true VERSION=130 PARITY_PAIRS=${checked} MAX_ERR=${maxErr.toExponential(2)} ` +
    `BENCH_100K_MS=${ms100k.toFixed(2)} QUOTES_PER_MS=${quotesPerMs} SINK=${sink.toFixed(2)}`,
);
