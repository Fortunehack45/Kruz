import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const wasmPath = path.resolve(__dirname, '..', 'wasm', 'kruz_core.wasm');

let exportsObj = null;
let scratchPtr = 0;

export async function initWasmEngine() {
  if (exportsObj) return true;
  const bytes = fs.readFileSync(wasmPath);
  const { instance } = await WebAssembly.instantiate(bytes, {});
  exportsObj = instance.exports;
  scratchPtr = exportsObj.kruz_scratch_f64_ptr();
  return true;
}

function getScratch() {
  return new Float64Array(exportsObj.memory.buffer, scratchPtr, 256);
}

export function isWasmLoaded() {
  return exportsObj !== null;
}

export function getEngineVersion() {
  return exportsObj ? exportsObj.kruz_engine_version() : 140;
}

export function quoteBundle({ supply = 10, buyBudgetKz = 25, sellShares = 0, holdShares = 0, avgEntryKz = 0 }) {
  exportsObj.kruz_kz_quote_bundle(supply, buyBudgetKz, sellShares, holdShares, avgEntryKz);
  const v = getScratch();
  return {
    spot: v[0],
    buyShares: v[1],
    newSpotAfterBuy: v[2],
    sellProceeds: v[3],
    positionValue: v[4],
    unrealizedPnl: v[5],
    roiPct: v[6],
    marketCap: v[7],
  };
}

export function rankForYou(items) {
  const arr = Array.isArray(items) ? items : [];
  if (arr.length === 0) return [];
  const scores = new Array(arr.length);
  const scratch = getScratch();
  let offset = 0;
  while (offset < arr.length) {
    const chunk = Math.min(21, arr.length - offset);
    for (let i = 0; i < chunk; i++) {
      const it = arr[offset + i];
      const b = i * 12;
      scratch[b] = Number(it.likes ?? 0);
      scratch[b + 1] = Number(it.replies ?? 0);
      scratch[b + 2] = Number(it.authorReplies ?? 0);
      scratch[b + 3] = Number(it.reposts ?? 0);
      scratch[b + 4] = Number(it.quotes ?? 0);
      scratch[b + 5] = Number(it.bookmarks ?? 0);
      scratch[b + 6] = Number(it.views ?? 1);
      scratch[b + 7] = Number(it.dwellSecs ?? 6);
      scratch[b + 8] = Number(it.kzVolume ?? 0);
      scratch[b + 9] = Number(it.ageHours ?? 1);
      scratch[b + 10] = Number(it.affinity ?? 1);
      scratch[b + 11] = Number(it.negSignals ?? 0);
    }
    exportsObj.kruz_rank_for_you_batch(chunk);
    for (let i = 0; i < chunk; i++) scores[offset + i] = scratch[i];
    offset += chunk;
  }

  // Author diversity decay
  const order = arr.map((_, i) => i).sort((a, b) => scores[b] - scores[a] || a - b);
  const seen = new Map();
  const adjusted = order.map((idx) => {
    const key = String(arr[idx].authorHandle ?? arr[idx].authorId ?? idx);
    const count = seen.get(key) ?? 0;
    seen.set(key, count + 1);
    const mult = Math.max(0.25, Math.pow(0.62, count));
    return { item: arr[idx], score: Number((scores[idx] * mult).toFixed(6)), idx };
  });
  return adjusted.sort((a, b) => b.score - a.score || a.idx - b.idx);
}

export function rankReels(items) {
  return (Array.isArray(items) ? items : [])
    .map((it, idx) => ({
      item: it,
      idx,
      score: Number(
        exportsObj.kruz_rank_reel_v14(
          Number(it.watchRatio ?? 1),
          Number(it.rewatches ?? 0),
          Number(it.likes ?? 0),
          Number(it.comments ?? 0),
          Number(it.shares ?? 0),
          Number(it.saves ?? 0),
          Number(it.skips ?? 0),
          Number(it.ageHours ?? 1),
        ).toFixed(6),
      ),
    }))
    .sort((a, b) => b.score - a.score || a.idx - b.idx);
}

export function rankStories(items) {
  return (Array.isArray(items) ? items : [])
    .map((it, idx) => ({
      item: it,
      idx,
      score: Number(
        exportsObj.kruz_rank_story_closeness_v14(
          Number(it.dmRecencyHours ?? 24),
          Number(it.mutualInteractions ?? 0),
          it.closeFriends ? 1 : 0,
          it.unseen ? 1 : 0,
          Number(it.ageHours ?? 1),
        ).toFixed(6),
      ),
    }))
    .sort((a, b) => b.score - a.score || a.idx - b.idx);
}

export function rankSquads(items) {
  return (Array.isArray(items) ? items : [])
    .map((it, idx) => ({
      item: it,
      idx,
      score: Number(
        exportsObj.kruz_rank_squad_hot_v14(
          Number(it.upvotes ?? it.score ?? 0),
          Number(it.downvotes ?? 0),
          Number(it.comments ?? it.commentCount ?? 0),
          Number(it.ageHours ?? 1),
        ).toFixed(6),
      ),
    }))
    .sort((a, b) => b.score - a.score || a.idx - b.idx);
}
