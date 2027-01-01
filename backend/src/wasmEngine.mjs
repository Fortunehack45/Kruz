import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const wasmPath = path.resolve(__dirname, '..', 'wasm', 'kruz_core.wasm');

const SCRATCH_SLOTS = 16384;

let exportsObj = null;
let scratchPtr = 0;
let scratchView = null;
let lastBuffer = null;

export async function initWasmEngine() {
  if (exportsObj) return true;
  const bytes = fs.readFileSync(wasmPath);
  const { instance } = await WebAssembly.instantiate(bytes, {});
  exportsObj = instance.exports;
  scratchPtr = exportsObj.kruz_scratch_f64_ptr();
  scratchView = new Float64Array(exportsObj.memory.buffer, scratchPtr, SCRATCH_SLOTS);
  lastBuffer = exportsObj.memory.buffer;
  return true;
}

function getScratch() {
  if (!scratchView || lastBuffer !== exportsObj.memory.buffer) {
    lastBuffer = exportsObj.memory.buffer;
    scratchView = new Float64Array(lastBuffer, scratchPtr, SCRATCH_SLOTS);
  }
  return scratchView;
}

function hashAuthorString(s) {
  let h = 2166136261;
  for (let i = 0; i < s.length; i += 1) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

function resolveAuthorKey(it, idx) {
  return String(it?.authorHandle ?? it?.authorKey ?? it?.authorId ?? it?.author_id ?? idx);
}

export function isWasmLoaded() {
  return exportsObj !== null;
}

export function getEngineVersion() {
  return exportsObj ? exportsObj.kruz_engine_version() : 180;
}

export function computeAffinityV16({
  isFollowing = 0,
  campusMatch = 0,
  interestOverlap = 0,
  authorDwellSecs = 0,
  authorSkips = 0,
  authorEngagements = 0,
  topicWeight = 0,
} = {}) {
  return exportsObj.kruz_compute_affinity_v16(
    Number(isFollowing ? 1 : 0),
    Number(campusMatch ? 1 : 0),
    Number(interestOverlap ?? 0),
    Number(authorDwellSecs ?? 0),
    Number(authorSkips ?? 0),
    Number(authorEngagements ?? 0),
    Number(topicWeight ?? 0),
  );
}

export function quoteLinearBundle({ supply = 10, buyBudgetKz = 25, sellShares = 0, holdShares = 0, avgEntryKz = 0, feeFrac = 0.03 }) {
  exportsObj.kruz_kz_linear_quote_bundle(supply, buyBudgetKz, sellShares, holdShares, avgEntryKz, feeFrac);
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

export function rankReelsFused(items) {
  const arr = Array.isArray(items) ? items : [];
  if (arr.length === 0) return [];
  const scratch = getScratch();
  const maxBatch = Math.floor(SCRATCH_SLOTS / 16);
  const out = new Array(arr.length);
  let offset = 0;
  while (offset < arr.length) {
    const chunk = Math.min(maxBatch, arr.length - offset);
    for (let i = 0; i < chunk; i += 1) {
      const it = arr[offset + i];
      const b = i * 16;
      scratch[b] = Number(it.watchRatio ?? 1);
      scratch[b + 1] = Number(it.rewatches ?? 0);
      scratch[b + 2] = Number(it.avgWatchSecs ?? it.dwellSecs ?? 10);
      scratch[b + 3] = Number(it.likes ?? 0);
      scratch[b + 4] = Number(it.comments ?? 0);
      scratch[b + 5] = Number(it.shares ?? 0);
      scratch[b + 6] = Number(it.saves ?? 0);
      scratch[b + 7] = Number(it.skips ?? 0);
      scratch[b + 8] = Number(it.ageHours ?? 1);
      scratch[b + 9] = it.isFollowing ? 1 : 0;
      scratch[b + 10] = it.campusMatch ? 1 : 0;
      scratch[b + 11] = Number(it.interestOverlap ?? 0);
      scratch[b + 12] = Number(it.authorDwellSecs ?? 0);
      scratch[b + 13] = Number(it.authorSkips ?? 0);
      scratch[b + 14] = Number(it.authorEngagements ?? 0);
      scratch[b + 15] = Number(it.topicWeight ?? 0);
    }
    exportsObj.kruz_rank_reels_v18_fused_batch(chunk);
    for (let i = 0; i < chunk; i += 1) {
      const idx = offset + i;
      out[idx] = { item: arr[idx], idx, score: Number(scratch[i].toFixed(6)) };
    }
    offset += chunk;
  }
  return out.sort((a, b) => b.score - a.score || a.idx - b.idx);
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
  const maxBatch = Math.floor(SCRATCH_SLOTS / 14); // 292
  let offset = 0;
  while (offset < arr.length) {
    const chunk = Math.min(maxBatch, arr.length - offset);
    for (let i = 0; i < chunk; i += 1) {
      const it = arr[offset + i];
      const b = i * 14;
      scratch[b] = Number(it.likes ?? 0);
      scratch[b + 1] = Number(it.replies ?? 0);
      scratch[b + 2] = Number(it.authorReplies ?? 0);
      scratch[b + 3] = Number(it.reposts ?? 0);
      scratch[b + 4] = Number(it.quotes ?? 0);
      scratch[b + 5] = Number(it.bookmarks ?? 0);
      scratch[b + 6] = Number(it.views ?? 1);
      scratch[b + 7] = Number(it.dwellSecs ?? 3.0);
      scratch[b + 8] = Number(it.kzVolume ?? 0);
      scratch[b + 9] = Number(it.ageHours ?? 1);
      scratch[b + 10] = Number(it.affinity ?? 1.0);
      scratch[b + 11] = Number(it.negSignals ?? 0);
      scratch[b + 12] = Number(it.skips ?? 0);
      scratch[b + 13] = it.isFreshExplore ? 1 : 0;
    }
    exportsObj.kruz_rank_for_you_v16_batch(chunk);
    for (let i = 0; i < chunk; i += 1) scores[offset + i] = scratch[i];
    offset += chunk;
  }

  // Author diversity decay via WASM zero-alloc index sorter (up to 1024 items)
  if (arr.length <= 1024 && typeof exportsObj.kruz_apply_author_diversity_indices === 'function') {
    for (let i = 0; i < arr.length; i += 1) {
      const b = i * 2;
      scratch[b] = Number.isFinite(scores[i]) ? scores[i] : 0;
      scratch[b + 1] = hashAuthorString(resolveAuthorKey(arr[i], i));
    }
    exportsObj.kruz_apply_author_diversity_indices(arr.length, 0.62, 0.25);

    // Compute per-author decay scores matching the pre-diversity order
    const rawOrder = arr.map((_, i) => i).sort((a, b) => scores[b] - scores[a] || a - b);
    const seen = new Map();
    const decayedScores = new Array(arr.length);
    for (const idx of rawOrder) {
      const key = resolveAuthorKey(arr[idx], idx);
      const count = seen.get(key) ?? 0;
      seen.set(key, count + 1);
      const mult = Math.max(0.25, Math.pow(0.62, count));
      decayedScores[idx] = Number((scores[idx] * mult).toFixed(6));
    }

    const out = new Array(arr.length);
    for (let i = 0; i < arr.length; i += 1) {
      const idx = scratch[i] | 0;
      out[i] = { item: arr[idx], score: decayedScores[idx], idx };
    }
    return out;
  }

  const order = arr.map((_, i) => i).sort((a, b) => scores[b] - scores[a] || a - b);
  const seen = new Map();
  const adjusted = order.map((idx) => {
    const key = resolveAuthorKey(arr[idx], idx);
    const count = seen.get(key) ?? 0;
    seen.set(key, count + 1);
    const mult = Math.max(0.25, Math.pow(0.62, count));
    return { item: arr[idx], score: Number((scores[idx] * mult).toFixed(6)), idx };
  });
  return adjusted.sort((a, b) => b.score - a.score || a.idx - b.idx);
}

export function rankReels(items) {
  const arr = Array.isArray(items) ? items : [];
  if (arr.length === 0) return [];
  const scratch = getScratch();
  const maxBatch = Math.floor(SCRATCH_SLOTS / 10); // 409
  const out = new Array(arr.length);
  let offset = 0;
  while (offset < arr.length) {
    const chunk = Math.min(maxBatch, arr.length - offset);
    for (let i = 0; i < chunk; i += 1) {
      const it = arr[offset + i];
      const b = i * 10;
      scratch[b] = Number(it.watchRatio ?? 1);
      scratch[b + 1] = Number(it.rewatches ?? 0);
      scratch[b + 2] = Number(it.avgWatchSecs ?? it.dwellSecs ?? 10);
      scratch[b + 3] = Number(it.likes ?? 0);
      scratch[b + 4] = Number(it.comments ?? 0);
      scratch[b + 5] = Number(it.shares ?? 0);
      scratch[b + 6] = Number(it.saves ?? 0);
      scratch[b + 7] = Number(it.skips ?? 0);
      scratch[b + 8] = Number(it.affinity ?? 1.0);
      scratch[b + 9] = Number(it.ageHours ?? 1);
    }
    exportsObj.kruz_rank_reels_v16_batch(chunk);
    for (let i = 0; i < chunk; i += 1) {
      const idx = offset + i;
      out[idx] = { item: arr[idx], idx, score: Number(scratch[i].toFixed(6)) };
    }
    offset += chunk;
  }
  return out.sort((a, b) => b.score - a.score || a.idx - b.idx);
}

export function rankStories(items) {
  const arr = Array.isArray(items) ? items : [];
  if (arr.length === 0) return [];
  const scratch = getScratch();
  const maxBatch = Math.floor(SCRATCH_SLOTS / 5); // 819
  const out = new Array(arr.length);
  let offset = 0;
  while (offset < arr.length) {
    const chunk = Math.min(maxBatch, arr.length - offset);
    for (let i = 0; i < chunk; i += 1) {
      const it = arr[offset + i];
      const b = i * 5;
      scratch[b] = Number(it.dmRecencyHours ?? 24);
      scratch[b + 1] = Number(it.mutualInteractions ?? 0);
      scratch[b + 2] = it.closeFriends ? 1 : 0;
      scratch[b + 3] = it.unseen ? 1 : 0;
      scratch[b + 4] = Number(it.ageHours ?? 1);
    }
    exportsObj.kruz_rank_stories_batch(chunk);
    for (let i = 0; i < chunk; i += 1) {
      const idx = offset + i;
      out[idx] = { item: arr[idx], idx, score: Number(scratch[i].toFixed(6)) };
    }
    offset += chunk;
  }
  return out.sort((a, b) => b.score - a.score || a.idx - b.idx);
}

export function rankSquads(items) {
  const arr = Array.isArray(items) ? items : [];
  if (arr.length === 0) return [];
  const scratch = getScratch();
  const maxBatch = Math.floor(SCRATCH_SLOTS / 6); // 682
  const out = new Array(arr.length);
  let offset = 0;
  while (offset < arr.length) {
    const chunk = Math.min(maxBatch, arr.length - offset);
    for (let i = 0; i < chunk; i += 1) {
      const it = arr[offset + i];
      const b = i * 6;
      scratch[b] = Number(it.upvotes ?? it.score ?? 0);
      scratch[b + 1] = Number(it.downvotes ?? 0);
      scratch[b + 2] = Number(it.comments ?? it.commentCount ?? 0);
      scratch[b + 3] = Number(it.dwellSecs ?? 3.0);
      scratch[b + 4] = Number(it.interestMatch ?? 0);
      scratch[b + 5] = Number(it.ageHours ?? 1);
    }
    exportsObj.kruz_rank_squads_v16_batch(chunk);
    for (let i = 0; i < chunk; i += 1) {
      const idx = offset + i;
      out[idx] = { item: arr[idx], idx, score: Number(scratch[i].toFixed(6)) };
    }
    offset += chunk;
  }
  return out.sort((a, b) => b.score - a.score || a.idx - b.idx);
}
