import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, '../..');

const tsCore = await import(pathToFileURL(path.join(rootDir, 'web/src/engine/rustCore.ts')).href);
const wasmBytes = fs.readFileSync(path.join(rootDir, 'web/public/wasm/kruz_core.wasm'));
const { instance } = await WebAssembly.instantiate(wasmBytes, {});
const w = instance.exports;

test('rustCore.ts JS fallback matches WASM on dwell boundary and finite inputs', () => {
  for (const dw of [0, 1.4, 1.49, 1.5, 1.51, 1.6, 12.0]) {
    for (const sk of [0, 1, 5]) {
      const wasmVal = w.kruz_rank_for_you_v16(5, 1, 0, 2, 1, 1, 100, dw, 10, 2.5, 1.15, 0, sk, 0);
      const jsVal = tsCore.rankForYouV16({
        likes: 5, replies: 1, authorReplies: 0, reposts: 2, quotes: 1, bookmarks: 1,
        views: 100, dwellSecs: dw, kzVolume: 10, ageHours: 2.5, affinity: 1.15,
        negSignals: 0, skips: sk, isFreshExplore: false,
      });
      assert.ok(Math.abs(wasmVal - jsVal) <= 1e-9, `dwell=${dw} skips=${sk}: wasm=${wasmVal} js=${jsVal}`);
    }
  }
});

test('REGRESSION: rustCore.ts JS fallback matches WASM on NaN/Infinity/negative sanitization', () => {
  for (const bad of [Number.NaN, Number.POSITIVE_INFINITY, Number.NEGATIVE_INFINITY, -10]) {
    const wasmAff = w.kruz_compute_affinity_v16(1, 1, bad, bad, bad, bad, bad);
    const jsAff = tsCore.computeAffinityV16(1, 1, bad, bad, bad, bad, bad);
    assert.ok(
      Number.isFinite(jsAff) && Math.abs(wasmAff - jsAff) <= 1e-9,
      `computeAffinityV16(${bad}): wasm=${wasmAff} js=${jsAff}`,
    );

    const wasmSquad = w.kruz_rank_squad_hot_v16(bad, bad, bad, bad, bad, bad);
    const jsSquad = tsCore.rankSquadHotV16({
      upvotes: bad, downvotes: bad, comments: bad, dwellSecs: bad, interestMatch: bad, ageHours: bad,
    });
    assert.ok(
      Number.isFinite(jsSquad) && Math.abs(wasmSquad - jsSquad) <= 1e-9,
      `rankSquadHotV16(${bad}): wasm=${wasmSquad} js=${jsSquad}`,
    );

    const ptr = w.kruz_scratch_f64_ptr();
    const view = new Float64Array(w.memory.buffer, ptr, 4096);
    view.set([bad, bad, bad, bad, 1, 1]);
    w.kruz_rank_pulse_batch(1);
    const wasmPulse = view[0];
    const jsPulse = tsCore.rankPulseBatch([
      { likes: bad, replies: bad, reposts: bad, ageHours: bad, verified: true, campusMatch: true },
    ])[0];
    assert.ok(
      Number.isFinite(jsPulse) && Math.abs(wasmPulse - jsPulse) <= 1e-9,
      `rankPulseBatch(${bad}): wasm=${wasmPulse} js=${jsPulse}`,
    );
  }
});
