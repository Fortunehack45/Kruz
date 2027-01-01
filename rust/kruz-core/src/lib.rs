//! Kruz Core Engine v1.6 — pure Rust, zero external dependencies.
//!
//! Upgrades from v1.5:
//! - `kruz_engine_version() == 160` (100% ABI backwards compatible with v1.2–v1.5)
//! - Expanded 4096-slot (32 KB) static `f64` scratch buffer for single-call batch ranking
//! - Closed-loop affinity & dwell-aware rankers:
//!   - `kruz_compute_affinity_v16` (follows, campus, onboarding interests, author dwell/skips/engagements, topic weights)
//!   - `kruz_rank_for_you_v16` & `kruz_rank_for_you_v16_batch` (dwell boost vs fast-skip penalty, engagement rate, cold-start explore)
//!   - `kruz_rank_reel_v16` & `kruz_rank_reels_v16_batch` (TikTok watch ratio, rewatches, avg watch secs, affinity)
//!   - `kruz_rank_squad_hot_v16` & `kruz_rank_squads_v16_batch` (Reddit Hot + Wilson + dwell + interest match)
//!   - `kruz_apply_author_diversity_indices` (zero-allocation author-diversity re-ranking in WASM/FFI)
//! - Comprehensive unit test suite covering numeric safety, Newton-Raphson parity, v1.6 ranking separation, and diversity
//!
//! Targets:
//! - WebAssembly (`wasm32-unknown-unknown`) -> `web/src/engine/rustCore.ts`
//! - Android JNI (`cdylib`) -> `android/app/src/main/java/com/kruz/app/core/KruzRustEngine.kt`
//! - iOS C-FFI (`staticlib`) -> `ios/Kruz/Core/KruzRustEngine.swift`

#[cfg(not(target_arch = "wasm32"))]
mod jni_bridge;

const KZ_BASE_PRICE: f64 = 1.0; // 1.00 KZ
const KZ_CURVE_K: f64 = 0.045; // gentle depth curve
const KZ_CURVE_K_DIV_21: f64 = KZ_CURVE_K / 2.10;
const KZ_PRICE_FLOOR: f64 = 0.10; // 0.10 KZ strict positive floor
const NEG_LN2_DIV_24: f64 = -core::f64::consts::LN_2 / 24.0;
const DEFAULT_FEE_FRAC: f64 = 0.03;
const SCRATCH_LEN: usize = 16384;

#[cfg(target_arch = "wasm32")]
/// Static 4096-slot (32 KB) f64 scratch buffer for zero-allocation WASM batch I/O.
static mut SCRATCH_F64: [f64; SCRATCH_LEN] = [0.0; SCRATCH_LEN];

#[cfg(not(target_arch = "wasm32"))]
std::thread_local! {
    static TLS_SCRATCH_F64: core::cell::RefCell<[f64; SCRATCH_LEN]> =
        const { core::cell::RefCell::new([0.0; SCRATCH_LEN]) };
}

#[inline]
fn with_scratch_mut<R>(f: impl FnOnce(&mut [f64; SCRATCH_LEN]) -> R) -> R {
    #[cfg(target_arch = "wasm32")]
    unsafe {
        f(&mut *core::ptr::addr_of_mut!(SCRATCH_F64))
    }
    #[cfg(not(target_arch = "wasm32"))]
    {
        TLS_SCRATCH_F64.with(|cell| {
            let mut guard = cell.borrow_mut();
            f(&mut *guard)
        })
    }
}

#[inline(always)]
fn sanitize_nonneg(x: f64) -> f64 {
    if x.is_finite() && x > 0.0 { x } else { 0.0 }
}

#[inline(always)]
fn sanitize_finite(x: f64) -> f64 {
    if x.is_finite() { x } else { 0.0 }
}

/// Engine ABI version (180 = v1.8.0 with 16384-slot scratch buffer, fused ranking batches, linear quote bundle, prefetch priority, 1024-item O(n log n) diversity).
#[no_mangle]
pub extern "C" fn kruz_engine_version() -> u32 {
    180
}

/// Returns the f64 scratch buffer capacity (16384 slots = 128 KB).
#[no_mangle]
pub extern "C" fn kruz_scratch_capacity() -> u32 {
    SCRATCH_LEN as u32
}

/// Returns pointer to the 4096-element `f64` scratch buffer (thread-local on native C-FFI/JNI, static on wasm32).
#[no_mangle]
pub extern "C" fn kruz_scratch_f64_ptr() -> *mut f64 {
    #[cfg(target_arch = "wasm32")]
    {
        core::ptr::addr_of_mut!(SCRATCH_F64) as *mut f64
    }
    #[cfg(not(target_arch = "wasm32"))]
    {
        TLS_SCRATCH_F64.with(|cell| cell.borrow_mut().as_mut_ptr())
    }
}

#[inline(always)]
fn kz_curve_price(supply: f64) -> f64 {
    let s = sanitize_nonneg(supply);
    KZ_BASE_PRICE + KZ_CURVE_K * s.powf(1.10)
}

#[inline(always)]
fn kz_curve_integral(supply: f64) -> f64 {
    let s = sanitize_nonneg(supply);
    if s == 0.0 {
        return 0.0;
    }
    let s11 = s.powf(1.10);
    KZ_BASE_PRICE * s + KZ_CURVE_K_DIV_21 * (s * s11)
}

#[inline(always)]
fn kz_heat_multiplier_f64(heat_score: f64, age_hours: f64) -> f64 {
    let h = sanitize_nonneg(age_hours);
    let hs = sanitize_nonneg(heat_score);
    let decay = (h * NEG_LN2_DIV_24).exp();
    let raw = 1.0 + (1.0 + hs).ln() * 0.20 * decay;
    raw.clamp(0.25, 4.0)
}

#[inline(always)]
fn kz_heat_multiplier(heat_score: u32, hours_x10: u32) -> f64 {
    kz_heat_multiplier_f64(heat_score as f64, (hours_x10 as f64) * 0.1)
}

/// Exact floor-guarded Newton-Raphson solver for `(F(s0 + d) - F(s0)) * heat_mult = net_spend`.
/// Since `F` is strictly increasing and convex, Newton-Raphson converges quadratically in 4-5 steps
/// using a single `powf(1.10)` per iteration (`x^2.10 = x * x^1.10`).
#[inline(always)]
fn buy_shares_core(supply: f64, net_spend: f64, heat_mult: f64) -> f64 {
    let ns = sanitize_nonneg(net_spend);
    if ns <= 0.0 {
        return 0.0;
    }
    let s0 = sanitize_nonneg(supply);
    let hm = sanitize_nonneg(heat_mult).max(0.25);
    let target_delta = ns / hm;
    let f0 = kz_curve_integral(s0);
    let target = f0 + target_delta;
    let slope0 = kz_curve_price(s0);
    let mut x = (s0 + target_delta / slope0).max(s0);
    let tol = 1e-11 * target.max(1.0);

    for _ in 0..10 {
        let x11 = if x > 0.0 { x.powf(1.10) } else { 0.0 };
        let fx = KZ_BASE_PRICE * x + KZ_CURVE_K_DIV_21 * (x * x11);
        let err = fx - target;
        if !err.is_finite() || err.abs() <= tol {
            break;
        }
        let dfx = KZ_BASE_PRICE + KZ_CURVE_K * x11;
        let next = (x - err / dfx).max(s0);
        if !next.is_finite() || (next - x).abs() <= 1e-12 * next.max(1.0) {
            if next.is_finite() {
                x = next;
            }
            break;
        }
        x = next;
    }

    let d_raw = sanitize_nonneg(x - s0);
    let d_floor = ns / KZ_PRICE_FLOOR;
    if d_raw < d_floor { d_raw } else { d_floor }
}

#[inline(always)]
fn sell_proceeds_core(supply: f64, sell_shares: f64, heat_mult: f64, fee_frac: f64) -> f64 {
    let s0 = sanitize_nonneg(supply);
    let qty = sanitize_nonneg(sell_shares).min(s0);
    if qty <= 0.0 {
        return 0.0;
    }
    let hm = sanitize_nonneg(heat_mult).max(0.25);
    let fee = sanitize_finite(fee_frac).clamp(0.0, 1.0);
    let gross = ((kz_curve_integral(s0) - kz_curve_integral(s0 - qty)) * hm)
        .max(qty * KZ_PRICE_FLOOR);
    sanitize_nonneg(gross * (1.0 - fee))
}

#[inline(always)]
fn rank_pulse_core(
    likes: f64,
    reposts: f64,
    replies: f64,
    views: f64,
    age_mins: f64,
    boost_tier: u32,
) -> f64 {
    let l = sanitize_nonneg(likes);
    let rp = sanitize_nonneg(reposts);
    let rl = sanitize_nonneg(replies);
    let v = sanitize_nonneg(views);
    let am = sanitize_nonneg(age_mins);
    let engagement = l * 1.5 + rp * 3.0 + rl * 2.4;
    let view_norm = v.max(10.0).ln();
    let base = (engagement + view_norm * 2.0) / ((am / 60.0) + 2.0).powf(1.35);
    let mult = match boost_tier {
        1 => 1.25,
        2 => 1.55,
        3 => 1.80,
        _ => 1.00,
    };
    sanitize_nonneg(base * mult)
}

// ---------------------------------------------------------------------------
// Zero-BigInt f64 exports (v1.3/v1.5 fast path for JS/WASM & Kotlin/Swift)
// ---------------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn kruz_kz_spot_price_f64(supply: f64, heat_score: f64, age_hours: f64) -> f64 {
    let p = kz_curve_price(supply) * kz_heat_multiplier_f64(heat_score, age_hours);
    sanitize_nonneg(p).max(KZ_PRICE_FLOOR)
}

#[no_mangle]
pub extern "C" fn kruz_kz_buy_shares_f64(
    supply: f64,
    spend_kz: f64,
    heat_score: f64,
    age_hours: f64,
    fee_frac: f64,
) -> f64 {
    let fee = sanitize_finite(fee_frac).clamp(0.0, 1.0);
    let net_spend = sanitize_nonneg(spend_kz) * (1.0 - fee);
    let hm = kz_heat_multiplier_f64(heat_score, age_hours);
    buy_shares_core(supply, net_spend, hm)
}

#[no_mangle]
pub extern "C" fn kruz_kz_sell_proceeds_f64(
    supply: f64,
    sell_shares: f64,
    heat_score: f64,
    age_hours: f64,
    fee_frac: f64,
) -> f64 {
    let hm = kz_heat_multiplier_f64(heat_score, age_hours);
    sell_proceeds_core(supply, sell_shares, hm, fee_frac)
}

/// Computes an entire Post Market quote bundle in ONE WASM/FFI call and writes 8 `f64` values
/// into `SCRATCH_F64[0..8]`:
/// `[spot, buyShares, newSpotAfterBuy, sellProceeds, positionValue, unrealizedPnl, roiPct, marketCap]`.
#[no_mangle]
pub extern "C" fn kruz_kz_quote_bundle(
    supply: f64,
    buy_budget_kz: f64,
    sell_shares: f64,
    hold_shares: f64,
    avg_entry_kz: f64,
) -> u32 {
    let s0 = sanitize_nonneg(supply);
    let hm = kz_heat_multiplier_f64(20.0, 4.0);
    let spot = (kz_curve_price(s0) * hm).max(KZ_PRICE_FLOOR);
    let net_spend = sanitize_nonneg(buy_budget_kz) * (1.0 - DEFAULT_FEE_FRAC);
    let buy_shares = buy_shares_core(s0, net_spend, hm);
    let new_spot = (kz_curve_price(s0 + buy_shares) * hm).max(KZ_PRICE_FLOOR);
    let sell_proceeds = sell_proceeds_core(s0, sell_shares, hm, DEFAULT_FEE_FRAC);
    let hs = sanitize_nonneg(hold_shares);
    let pos_val = hs * spot;
    let cost_basis = hs * sanitize_nonneg(avg_entry_kz);
    let pnl = pos_val - cost_basis;
    let roi_pct = if cost_basis > 1e-6 { (pnl / cost_basis) * 100.0 } else { 0.0 };
    let mcap = s0 * spot;

    with_scratch_mut(|scratch| {
        scratch[0] = spot;
        scratch[1] = buy_shares;
        scratch[2] = new_spot;
        scratch[3] = sell_proceeds;
        scratch[4] = pos_val;
        scratch[5] = pnl;
        scratch[6] = roi_pct;
        scratch[7] = mcap;
    });
    8
}

/// Batch Pulse ranking via `SCRATCH_F64`.
/// Caller packs `n = min(count, 682)` items × 6 floats at `SCRATCH_F64[0..6*n]`:
/// `[likes, replies, reposts, age_hours, verified_flag, campus_match_flag]`.
/// Writes `n` scores back to `SCRATCH_F64[0..n]` and returns `n`.
#[no_mangle]
pub extern "C" fn kruz_rank_pulse_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 6);
    let mut out = [0.0_f64; SCRATCH_LEN / 6];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let base = i * 6;
            let likes = sanitize_nonneg(scratch[base]);
            let replies = sanitize_nonneg(scratch[base + 1]);
            let reposts = sanitize_nonneg(scratch[base + 2]);
            let age_hours = sanitize_nonneg(scratch[base + 3]);
            let verified_flag = sanitize_finite(scratch[base + 4]);
            let campus_flag = sanitize_finite(scratch[base + 5]);
            let boost_tier = if verified_flag > 0.5 && campus_flag > 0.5 {
                2
            } else if verified_flag > 0.5 || campus_flag > 0.5 {
                1
            } else {
                0
            };
            let est_views = (likes * 18.0 + replies * 30.0 + reposts * 24.0).max(100.0);
            let decay = (age_hours * NEG_LN2_DIV_24).exp();
            out[i] = rank_pulse_core(likes, reposts, replies, est_views, age_hours * 60.0, boost_tier)
                * (0.65 + 0.35 * decay);
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

// ---------------------------------------------------------------------------
// v1.2 ABI-compatible integer exports (preserved verbatim for existing callers)
// ---------------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn kruz_kz_spot_price_cents(supply_x100: u64, heat_score: u32, hours_x10: u32) -> u64 {
    let supply = (supply_x100 as f64) * 0.01;
    let raw = kz_curve_price(supply) * kz_heat_multiplier(heat_score, hours_x10);
    let floored = raw.max(KZ_PRICE_FLOOR);
    (floored * 100.0).round() as u64
}

#[no_mangle]
pub extern "C" fn kruz_kz_buy_shares_x100(
    supply_x100: u64,
    spend_cents: u64,
    heat_score: u32,
    hours_x10: u32,
    fee_bps: u64,
) -> u64 {
    if spend_cents == 0 {
        return 0;
    }
    let clamped_bps = fee_bps.min(10_000);
    let fee_cents = spend_cents.saturating_mul(clamped_bps) / 10_000;
    let net_spend = ((spend_cents - fee_cents) as f64) * 0.01;
    if net_spend <= 0.0 {
        return 0;
    }
    let s0 = (supply_x100 as f64) * 0.01;
    let heat_mult = kz_heat_multiplier(heat_score, hours_x10);
    let shares = buy_shares_core(s0, net_spend, heat_mult);
    (shares * 100.0).floor().max(0.0) as u64
}

#[no_mangle]
pub extern "C" fn kruz_kz_sell_proceeds_cents(
    supply_x100: u64,
    sell_shares_x100: u64,
    heat_score: u32,
    hours_x10: u32,
    fee_bps: u64,
) -> u64 {
    let qty_x100 = sell_shares_x100.min(supply_x100);
    if qty_x100 == 0 {
        return 0;
    }
    let s0 = (supply_x100 as f64) * 0.01;
    let qty = (qty_x100 as f64) * 0.01;
    let heat_mult = kz_heat_multiplier(heat_score, hours_x10);
    let gross_kz = ((kz_curve_integral(s0) - kz_curve_integral(s0 - qty)) * heat_mult)
        .max(qty * KZ_PRICE_FLOOR);
    let gross_cents = (gross_kz * 100.0).round() as u64;
    let clamped_bps = fee_bps.min(10_000);
    let fee_cents = gross_cents.saturating_mul(clamped_bps) / 10_000;
    gross_cents.saturating_sub(fee_cents)
}

#[no_mangle]
pub extern "C" fn kruz_kz_fee_cents(amount_cents: u64, fee_bps: u64) -> u64 {
    amount_cents.saturating_mul(fee_bps.min(10_000)) / 10_000
}

#[no_mangle]
pub extern "C" fn kruz_rank_pulse_score(
    likes: u32,
    reposts: u32,
    replies: u32,
    views: u32,
    age_mins: u32,
    boost_tier: u32,
) -> f64 {
    rank_pulse_core(
        likes as f64,
        reposts as f64,
        replies as f64,
        views as f64,
        age_mins as f64,
        boost_tier,
    )
}

#[no_mangle]
pub extern "C" fn kruz_wilson_score_x1000(upvotes: u32, downvotes: u32) -> u32 {
    let n = (upvotes.saturating_add(downvotes)) as f64;
    if n <= 0.0 {
        return 0;
    }
    let z = 1.96_f64;
    let z2 = z * z;
    let phat = (upvotes as f64) / n;
    let num = phat + z2 / (2.0 * n) - z * ((phat * (1.0 - phat) + z2 / (4.0 * n)) / n).sqrt();
    let den = 1.0 + z2 / n;
    (num / den).clamp(0.0, 1.0).mul_add(1000.0, 0.0).round() as u32
}

#[no_mangle]
pub extern "C" fn kruz_engagement_rate_bps(likes: u32, replies: u32, reposts: u32, views: u32) -> u32 {
    let weighted = (likes as u64)
        .saturating_add((replies as u64).saturating_mul(2))
        .saturating_add((reposts as u64).saturating_mul(2));
    let denom = (views.max(1)) as u64;
    weighted.saturating_mul(10_000).div_euclid(denom).min(10_000) as u32
}

// ---------------------------------------------------------------------------
// Kruz Rank Engine v1.4 / v1.5 — Multi-platform social ranking algorithms
// ---------------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn kruz_rank_for_you_v14(
    likes: f64,
    replies: f64,
    author_replies: f64,
    reposts: f64,
    quotes: f64,
    bookmarks: f64,
    views: f64,
    dwell_secs: f64,
    kz_volume: f64,
    age_hours: f64,
    affinity: f64,
    neg_signals: f64,
) -> f64 {
    let pos_engagement = sanitize_nonneg(likes) * 1.0
        + sanitize_nonneg(replies) * 6.5
        + sanitize_nonneg(author_replies) * 15.0
        + sanitize_nonneg(reposts) * 4.5
        + sanitize_nonneg(quotes) * 6.0
        + sanitize_nonneg(bookmarks) * 5.0
        + (sanitize_nonneg(dwell_secs) / 10.0).min(8.0) * 2.2
        + (1.0 + sanitize_nonneg(kz_volume)).ln() * 3.8;
    let impression_prior = (1.0 + sanitize_nonneg(views)).ln() * 0.9;
    let neg_atten = (-sanitize_nonneg(neg_signals) * 0.45).exp().max(0.05);
    let affinity_mult = (0.65 + sanitize_finite(affinity).clamp(0.0, 2.0) * 0.65).clamp(0.65, 1.95);
    let gravity = (sanitize_nonneg(age_hours) + 1.8).powf(1.32);
    sanitize_nonneg(((pos_engagement + impression_prior) * affinity_mult * neg_atten) / gravity)
}

/// Batch X Heavy Ranker v1.4/v1.5 via `SCRATCH_F64`.
/// Packs `n = min(count, 341)` items × 12 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_for_you_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 12);
    let mut out = [0.0_f64; SCRATCH_LEN / 12];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 12;
            out[i] = kruz_rank_for_you_v14(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
                scratch[b + 6],
                scratch[b + 7],
                scratch[b + 8],
                scratch[b + 9],
                scratch[b + 10],
                scratch[b + 11],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

#[no_mangle]
pub extern "C" fn kruz_rank_reel_v14(
    watch_ratio: f64,
    rewatches: f64,
    likes: f64,
    comments: f64,
    shares: f64,
    saves: f64,
    skips: f64,
    age_hours: f64,
) -> f64 {
    let completion = sanitize_nonneg(watch_ratio).clamp(0.0, 3.0) * 42.0
        + sanitize_nonneg(rewatches) * 18.0;
    let social = sanitize_nonneg(likes) * 1.1
        + sanitize_nonneg(comments) * 4.5
        + sanitize_nonneg(shares) * 7.5
        + sanitize_nonneg(saves) * 5.8;
    let skip_pen = sanitize_nonneg(skips) * 9.0;
    let base = (completion + social - skip_pen).max(0.05);
    sanitize_nonneg(base / (sanitize_nonneg(age_hours) + 2.0).powf(1.18))
}

/// Batch TikTok Monolith Reel ranker via `SCRATCH_F64`.
/// Packs `n = min(count, 512)` items × 8 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_reels_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 8);
    let mut out = [0.0_f64; SCRATCH_LEN / 8];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 8;
            out[i] = kruz_rank_reel_v14(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
                scratch[b + 6],
                scratch[b + 7],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

#[no_mangle]
pub extern "C" fn kruz_rank_story_closeness_v14(
    dm_recency_hours: f64,
    mutual_interactions: f64,
    close_friends_flag: f64,
    unseen_flag: f64,
    age_hours: f64,
) -> f64 {
    let unseen_boost = if sanitize_finite(unseen_flag) > 0.5 { 100.0 } else { 0.0 };
    let cf_boost = if sanitize_finite(close_friends_flag) > 0.5 { 18.0 } else { 0.0 };
    let dm_score = 32.0 * (-sanitize_nonneg(dm_recency_hours) / 36.0).exp();
    let mutual_score = (1.0 + sanitize_nonneg(mutual_interactions)).ln() * 9.0;
    let freshness = 14.0 * (-sanitize_nonneg(age_hours) / 12.0).exp();
    sanitize_nonneg(unseen_boost + cf_boost + dm_score + mutual_score + freshness)
}

/// Batch Instagram Stories closeness ranker via `SCRATCH_F64`.
/// Packs `n = min(count, 819)` items × 5 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_stories_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 5);
    let mut out = [0.0_f64; SCRATCH_LEN / 5];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 5;
            out[i] = kruz_rank_story_closeness_v14(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

#[no_mangle]
pub extern "C" fn kruz_rank_squad_hot_v14(
    upvotes: f64,
    downvotes: f64,
    comments: f64,
    age_hours: f64,
) -> f64 {
    let up = sanitize_nonneg(upvotes);
    let down = sanitize_nonneg(downvotes);
    let net = up - down;
    let order = net.abs().max(1.0).log10();
    let sign = if net > 0.0 {
        1.0
    } else if net < 0.0 {
        -1.0
    } else {
        0.0
    };
    let n = up + down;
    let wilson = if n > 0.0 {
        let z = 1.96_f64;
        let z2 = z * z;
        let phat = up / n;
        let num = phat + z2 / (2.0 * n) - z * ((phat * (1.0 - phat) + z2 / (4.0 * n)) / n).sqrt();
        let den = 1.0 + z2 / n;
        (num / den).clamp(0.0, 1.0)
    } else {
        0.0
    };
    let velocity = (1.0 + sanitize_nonneg(comments)).ln() * 0.85;
    let age_penalty = (sanitize_nonneg(age_hours) / 12.5) * 2.2;
    sanitize_finite((sign * order * 3.0) + (wilson * 4.5) + velocity - age_penalty)
}

/// Batch Reddit Hot + Wilson Squad ranker via `SCRATCH_F64`.
/// Packs `n = min(count, 1024)` items × 4 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_squads_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 4);
    let mut out = [0.0_f64; SCRATCH_LEN / 4];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 4;
            out[i] = kruz_rank_squad_hot_v14(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

// ---------------------------------------------------------------------------
// Kruz Rank Engine v1.6 — Closed-loop affinity, dwell/skip & zero-alloc diversity
// ---------------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn kruz_compute_affinity_v16(
    is_following: f64,
    campus_match: f64,
    interest_overlap: f64,
    author_dwell_secs: f64,
    author_skips: f64,
    author_engagements: f64,
    topic_weight: f64,
) -> f64 {
    let follow = sanitize_finite(is_following).clamp(0.0, 1.0);
    let campus = sanitize_finite(campus_match).clamp(0.0, 1.0);
    let overlap = sanitize_finite(interest_overlap).clamp(0.0, 2.5);
    let dwell = sanitize_nonneg(author_dwell_secs);
    let skips = sanitize_nonneg(author_skips);
    let engs = sanitize_nonneg(author_engagements);
    let tw = sanitize_finite(topic_weight).clamp(-1.5, 2.5);

    let raw = 0.70
        + 0.45 * follow
        + 0.25 * campus
        + 0.36 * overlap
        + (1.0 + dwell / 6.0).ln() * 0.28
        + (1.0 + engs).ln() * 0.22
        + tw * 0.28
        - (skips * 0.14).min(0.65);
    sanitize_finite(raw).clamp(0.15, 2.20)
}

#[no_mangle]
pub extern "C" fn kruz_rank_for_you_v16(
    likes: f64,
    replies: f64,
    author_replies: f64,
    reposts: f64,
    quotes: f64,
    bookmarks: f64,
    views: f64,
    dwell_secs: f64,
    kz_volume: f64,
    age_hours: f64,
    affinity: f64,
    neg_signals: f64,
    skips: f64,
    is_fresh_explore: f64,
) -> f64 {
    let l = sanitize_nonneg(likes);
    let rl = sanitize_nonneg(replies);
    let ar = sanitize_nonneg(author_replies);
    let rp = sanitize_nonneg(reposts);
    let q = sanitize_nonneg(quotes);
    let bm = sanitize_nonneg(bookmarks);
    let v = sanitize_nonneg(views);
    let dw = sanitize_nonneg(dwell_secs);
    let kz = sanitize_nonneg(kz_volume);
    let age = sanitize_nonneg(age_hours);
    let aff = sanitize_finite(affinity).clamp(0.15, 2.20);
    let neg = sanitize_nonneg(neg_signals);
    let sk = sanitize_nonneg(skips);

    let pos_engagement = l * 1.0
        + rl * 6.5
        + ar * 15.0
        + rp * 4.5
        + q * 6.0
        + bm * 5.0
        + (1.0 + kz).ln() * 3.8;

    let dwell_boost = if dw >= 1.5 {
        ((dw - 1.5) / 8.0).min(10.0) * 3.2
    } else if sk > 0.0 {
        -(sk * 2.2 * ((1.5 - dw) / 1.5)).min(6.0)
    } else {
        0.0
    };

    let eng_rate = (l + rl * 2.0 + rp * 2.0 + bm * 2.0) / v.max(25.0);
    let eng_rate_bonus = eng_rate.min(0.45) * 18.0;

    let explore_lift = if sanitize_finite(is_fresh_explore) > 0.5 && v < 50.0 && age < 6.0 {
        4.5 * (1.0 - v / 50.0)
    } else {
        0.0
    };

    let impression_prior = (1.0 + v).ln() * 0.85;
    let affinity_mult = (0.40 + aff * 0.78).clamp(0.35, 2.15);
    let neg_atten = (-(neg * 0.45 + sk * 0.22)).exp().max(0.04);
    let gravity = (age + 1.6).powf(1.30);

    let numerator = (pos_engagement + dwell_boost + eng_rate_bonus + explore_lift + impression_prior).max(0.01);
    sanitize_nonneg((numerator * affinity_mult * neg_atten) / gravity)
}

/// Batch For You v1.6 scorer via `SCRATCH_F64`.
/// Packs `n = min(count, 292)` items × 14 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_for_you_v16_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 14);
    let mut out = [0.0_f64; SCRATCH_LEN / 14];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 14;
            out[i] = kruz_rank_for_you_v16(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
                scratch[b + 6],
                scratch[b + 7],
                scratch[b + 8],
                scratch[b + 9],
                scratch[b + 10],
                scratch[b + 11],
                scratch[b + 12],
                scratch[b + 13],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

#[no_mangle]
pub extern "C" fn kruz_rank_reel_v16(
    watch_ratio: f64,
    rewatches: f64,
    avg_watch_secs: f64,
    likes: f64,
    comments: f64,
    shares: f64,
    saves: f64,
    skips: f64,
    affinity: f64,
    age_hours: f64,
) -> f64 {
    let completion = sanitize_nonneg(watch_ratio).clamp(0.0, 3.0) * 44.0
        + sanitize_nonneg(rewatches) * 20.0
        + (1.0 + sanitize_nonneg(avg_watch_secs)).ln() * 6.5;
    let social = sanitize_nonneg(likes) * 1.1
        + sanitize_nonneg(comments) * 4.5
        + sanitize_nonneg(shares) * 8.0
        + sanitize_nonneg(saves) * 6.0;
    let skip_pen = sanitize_nonneg(skips) * 10.5;
    let aff_mult = (0.45 + sanitize_finite(affinity).clamp(0.15, 2.20) * 0.72).clamp(0.45, 2.05);
    let base = (completion + social - skip_pen).max(0.05);
    sanitize_nonneg((base * aff_mult) / (sanitize_nonneg(age_hours) + 1.8).powf(1.16))
}

/// Batch TikTok-style Reel v1.6 scorer via `SCRATCH_F64`.
/// Packs `n = min(count, 409)` items × 10 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_reels_v16_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 10);
    let mut out = [0.0_f64; SCRATCH_LEN / 10];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 10;
            out[i] = kruz_rank_reel_v16(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
                scratch[b + 6],
                scratch[b + 7],
                scratch[b + 8],
                scratch[b + 9],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

#[no_mangle]
pub extern "C" fn kruz_rank_squad_hot_v16(
    upvotes: f64,
    downvotes: f64,
    comments: f64,
    dwell_secs: f64,
    interest_match: f64,
    age_hours: f64,
) -> f64 {
    let base = kruz_rank_squad_hot_v14(upvotes, downvotes, comments, age_hours);
    let dwell_bonus = (sanitize_nonneg(dwell_secs) / 12.0).min(4.0) * 0.75;
    let interest_bonus = sanitize_finite(interest_match).clamp(-1.0, 2.0) * 1.45;
    sanitize_finite(base + dwell_bonus + interest_bonus)
}

/// Batch Reddit-style Squad Hot v1.6 scorer via `SCRATCH_F64`.
/// Packs `n = min(count, 682)` items × 6 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_squads_v16_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 6);
    let mut out = [0.0_f64; SCRATCH_LEN / 6];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 6;
            out[i] = kruz_rank_squad_hot_v16(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

/// Zero-allocation O(n log n) author-diversity re-ranker via `SCRATCH_F64`.
/// Caller packs `n = min(count, 512)` pairs `[score_i, author_hash_i]` at `SCRATCH_F64[0..2*n]`.
/// Writes sorted original indices (as `f64`) back into `SCRATCH_F64[0..n]`.
/// Uses iterative heapsort (deterministic tie-break by ascending original index) + stack open-addressed hash table.
#[no_mangle]
pub extern "C" fn kruz_apply_author_diversity_indices(count: u32, decay: f64, floor: f64) -> u32 {
    const MAX_N: usize = 1024;
    const TABLE_SIZE: usize = 2048;
    const TABLE_MASK: usize = TABLE_SIZE - 1;
    let n = (count as usize).min(MAX_N);
    if n == 0 {
        return 0;
    }
    let d = sanitize_finite(decay).clamp(0.05, 1.0);
    let fl = sanitize_finite(floor).clamp(0.05, 1.0);

    let mut scores = [0.0_f64; MAX_N];
    let mut hashes = [0_u64; MAX_N];
    let mut order = [0_usize; MAX_N];
    let mut adjusted = [0.0_f64; MAX_N];

    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 2;
            scores[i] = sanitize_finite(scratch[b]);
            hashes[i] = sanitize_finite(scratch[b + 1]).to_bits();
            order[i] = i;
        }
    });

    // Helper: does index `a` rank BEFORE index `b`? (Higher score wins; lower original index breaks ties)
    #[inline(always)]
    fn comes_before(scores: &[f64; MAX_N], a: usize, b: usize) -> bool {
        scores[a] > scores[b] || (scores[a] == scores[b] && a < b)
    }

    // In-place iterative heapsort producing descending order (min-heap with `comes_before` inverted:
    // keep the WORST element at the root so popping puts worst elements at the tail).
    #[inline]
    fn heapsort_desc(order: &mut [usize; MAX_N], n: usize, scores: &[f64; MAX_N]) {
        if n <= 1 {
            return;
        }
        // Build heap where parent is worse than children
        let mut start = n / 2;
        while start > 0 {
            start -= 1;
            let mut root = start;
            loop {
                let left = root * 2 + 1;
                if left >= n {
                    break;
                }
                let mut worst = root;
                if comes_before(scores, order[worst], order[left]) {
                    worst = left;
                }
                let right = left + 1;
                if right < n && comes_before(scores, order[worst], order[right]) {
                    worst = right;
                }
                if worst == root {
                    break;
                }
                order.swap(root, worst);
                root = worst;
            }
        }
        let mut end = n;
        while end > 1 {
            end -= 1;
            order.swap(0, end);
            let mut root = 0;
            loop {
                let left = root * 2 + 1;
                if left >= end {
                    break;
                }
                let mut worst = root;
                if comes_before(scores, order[worst], order[left]) {
                    worst = left;
                }
                let right = left + 1;
                if right < end && comes_before(scores, order[worst], order[right]) {
                    worst = right;
                }
                if worst == root {
                    break;
                }
                order.swap(root, worst);
                root = worst;
            }
        }
    }

    heapsort_desc(&mut order, n, &scores);

    // O(1) open-addressed stack hash table to count prior occurrences per author hash (load factor <= 0.5)
    let mut tbl_keys = [0_u64; TABLE_SIZE];
    let mut tbl_used = [false; TABLE_SIZE];
    let mut tbl_counts = [0_i32; TABLE_SIZE];

    for pos in 0..n {
        let idx = order[pos];
        let h = hashes[idx];
        // Normalize -0.0 and +0.0 bit representations to match float equality
        let canon = if h == (-0.0_f64).to_bits() { 0_u64 } else { h };
        let mut slot = (((canon ^ (canon >> 32)).wrapping_mul(0x9E37_79B9_7F4A_7C15)) as usize) & TABLE_MASK;
        let seen = loop {
            if !tbl_used[slot] {
                tbl_used[slot] = true;
                tbl_keys[slot] = canon;
                tbl_counts[slot] = 1;
                break 0;
            }
            if tbl_keys[slot] == canon {
                let c = tbl_counts[slot];
                tbl_counts[slot] = c + 1;
                break c;
            }
            slot = (slot + 1) & TABLE_MASK;
        };
        let mult = d.powi(seen).max(fl);
        adjusted[idx] = scores[idx] * mult;
    }

    heapsort_desc(&mut order, n, &adjusted);

    with_scratch_mut(|scratch| {
        for i in 0..n {
            scratch[i] = order[i] as f64;
        }
    });
    n as u32
}

// ---------------------------------------------------------------------------
// Kruz Engine v1.8 — Exact linear quote bundle, fused ranking & prefetch priority
// ---------------------------------------------------------------------------

/// Exact Exes-style linear bonding curve quote bundle in ONE call.
/// Writes 8 `f64` values into `SCRATCH_F64[0..8]`:
/// `[spot, buy_shares, new_spot, sell_proceeds, pos_val, pnl, roi_pct, mcap]`.
#[no_mangle]
pub extern "C" fn kruz_kz_linear_quote_bundle(
    supply: f64,
    buy_budget_kz: f64,
    sell_shares: f64,
    hold_shares: f64,
    avg_entry_kz: f64,
    fee_frac: f64,
) -> u32 {
    let s0 = sanitize_nonneg(supply);
    let fee = sanitize_finite(fee_frac).clamp(0.0, 1.0);
    let spot = (1.0 + 0.04 * s0).max(KZ_PRICE_FLOOR);
    let net_spend = sanitize_nonneg(buy_budget_kz) * (1.0 - fee);
    let b = 1.0 + 0.04 * s0;
    let buy_shares = if net_spend > 0.0 {
        sanitize_nonneg((-b + (b * b + 0.08 * net_spend).sqrt()) / 0.04)
    } else {
        0.0
    };
    let new_spot = (1.0 + 0.04 * (s0 + buy_shares)).max(KZ_PRICE_FLOOR);
    let qty = sanitize_nonneg(sell_shares).min(s0);
    let next_s = (s0 - qty).max(0.0);
    let gross_sell = qty * (1.0 + 0.04 * next_s) + 0.02 * qty * qty;
    let sell_proceeds = sanitize_nonneg(gross_sell * (1.0 - fee));
    let hs = sanitize_nonneg(hold_shares);
    let pos_val = hs * spot;
    let cost_basis = hs * sanitize_nonneg(avg_entry_kz);
    let pnl = pos_val - cost_basis;
    let roi_pct = if cost_basis > 1e-6 { (pnl / cost_basis) * 100.0 } else { 0.0 };
    let mcap = s0 * spot;

    with_scratch_mut(|scratch| {
        scratch[0] = spot;
        scratch[1] = buy_shares;
        scratch[2] = new_spot;
        scratch[3] = sell_proceeds;
        scratch[4] = pos_val;
        scratch[5] = pnl;
        scratch[6] = roi_pct;
        scratch[7] = mcap;
    });
    8
}

/// Batch v1.6 affinity scorer via `SCRATCH_F64`.
/// Packs `n = min(count, SCRATCH_LEN / 7)` items × 7 `f64` floats:
/// `[is_following, campus_match, interest_overlap, author_dwell_secs, author_skips, author_engagements, topic_weight]`.
#[no_mangle]
pub extern "C" fn kruz_compute_affinity_v16_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 7);
    let mut out = [0.0_f64; SCRATCH_LEN / 7];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 7;
            out[i] = kruz_compute_affinity_v16(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
                scratch[b + 6],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

/// Single-pass fused affinity + For You v1.6 scorer via `SCRATCH_F64`.
/// Packs `n = min(count, SCRATCH_LEN / 20)` items × 20 `f64` floats:
/// `[likes, replies, author_replies, reposts, quotes, bookmarks, views, dwell_secs, kz_volume, age_hours, neg_signals, skips, is_fresh_explore, is_following, campus_match, interest_overlap, author_dwell_secs, author_skips, author_engagements, topic_weight]`.
#[no_mangle]
pub extern "C" fn kruz_rank_for_you_v18_fused_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 20);
    let mut out = [0.0_f64; SCRATCH_LEN / 20];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 20;
            let aff = kruz_compute_affinity_v16(
                scratch[b + 13],
                scratch[b + 14],
                scratch[b + 15],
                scratch[b + 16],
                scratch[b + 17],
                scratch[b + 18],
                scratch[b + 19],
            );
            out[i] = kruz_rank_for_you_v16(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
                scratch[b + 6],
                scratch[b + 7],
                scratch[b + 8],
                scratch[b + 9],
                aff,
                scratch[b + 10],
                scratch[b + 11],
                scratch[b + 12],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

/// Single-pass fused affinity + Reel v1.6 scorer via `SCRATCH_F64`.
/// Packs `n = min(count, SCRATCH_LEN / 16)` items × 16 `f64` floats:
/// `[watch_ratio, rewatches, avg_watch_secs, likes, comments, shares, saves, skips, age_hours, is_following, campus_match, interest_overlap, author_dwell_secs, author_skips, author_engagements, topic_weight]`.
#[no_mangle]
pub extern "C" fn kruz_rank_reels_v18_fused_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 16);
    let mut out = [0.0_f64; SCRATCH_LEN / 16];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 16;
            let aff = kruz_compute_affinity_v16(
                scratch[b + 9],
                scratch[b + 10],
                scratch[b + 11],
                scratch[b + 12],
                scratch[b + 13],
                scratch[b + 14],
                scratch[b + 15],
            );
            out[i] = kruz_rank_reel_v16(
                scratch[b],
                scratch[b + 1],
                scratch[b + 2],
                scratch[b + 3],
                scratch[b + 4],
                scratch[b + 5],
                scratch[b + 6],
                scratch[b + 7],
                aff,
                scratch[b + 8],
            );
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

/// Deterministic media prefetch priority scheduler via `SCRATCH_F64`.
/// Packs `n = min(count, SCRATCH_LEN / 5)` items × 5 `f64` floats:
/// `[distance_from_current, is_video_flag, cached_ratio_0_1, watch_affinity, data_saver_flag]`.
#[no_mangle]
pub extern "C" fn kruz_score_prefetch_priority_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 5);
    let mut out = [0.0_f64; SCRATCH_LEN / 5];
    with_scratch_mut(|scratch| {
        for i in 0..n {
            let b = i * 5;
            let dist = sanitize_nonneg(scratch[b]);
            let is_video = sanitize_finite(scratch[b + 1]);
            let cached_ratio = sanitize_finite(scratch[b + 2]).clamp(0.0, 1.0);
            let aff = sanitize_finite(scratch[b + 3]).clamp(0.15, 2.2);
            let data_saver = sanitize_finite(scratch[b + 4]);
            if cached_ratio >= 0.99 {
                out[i] = 0.0;
            } else {
                let dist_weight = 100.0 / (1.0 + dist * 1.65);
                let video_boost = if is_video > 0.5 { 1.45 } else { 0.85 };
                let uncached = (1.0 - cached_ratio).clamp(0.0, 1.0);
                let saver_mult = if data_saver > 0.5 && dist > 1.5 { 0.25 } else { 1.0 };
                let aff_mult = 0.7 + aff * 0.3;
                out[i] = sanitize_nonneg(dist_weight * video_boost * uncached * saver_mult * aff_mult);
            }
        }
        scratch[..n].copy_from_slice(&out[..n]);
    });
    n as u32
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_is_180() {
        assert_eq!(kruz_engine_version(), 180);
        assert_eq!(kruz_scratch_capacity(), 16384);
    }

    #[test]
    fn v18_linear_quote_bundle_and_fused_batches_work() {
        // Linear curve solvency & exactness
        assert_eq!(kruz_kz_linear_quote_bundle(20.0, 50.0, 3.0, 5.0, 2.0, 0.03), 8);
        let (spot, buy_shares, new_spot, sell_proceeds, pos_val, pnl, roi, mcap) = with_scratch_mut(|s| {
            (s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7])
        });
        assert!((spot - 1.80).abs() < 1e-9);
        assert!(buy_shares > 0.0 && new_spot > spot && sell_proceeds > 0.0);
        assert!((pos_val - 5.0 * spot).abs() < 1e-9);
        assert!((pnl - (pos_val - 10.0)).abs() < 1e-9);
        assert!((roi - (pnl / 10.0) * 100.0).abs() < 1e-9);
        assert!((mcap - 20.0 * spot).abs() < 1e-9);
        // Round-trip cannot mint free KZ
        let rt_shares = buy_shares;
        assert_eq!(kruz_kz_linear_quote_bundle(20.0 + rt_shares, 0.0, rt_shares, 0.0, 0.0, 0.03), 8);
        let rt_proceeds = with_scratch_mut(|s| s[3]);
        assert!(rt_proceeds < 50.0, "linear round-trip minted free KZ: {rt_proceeds}");

        // Fused affinity batch
        with_scratch_mut(|s| {
            s[..14].copy_from_slice(&[
                1.0, 1.0, 1.5, 25.0, 0.0, 4.0, 1.2,
                0.0, 0.0, 0.0, 0.5, 5.0, 0.0, -0.8,
            ]);
        });
        assert_eq!(kruz_compute_affinity_v16_batch(2), 2);
        let (aff_a, aff_b) = with_scratch_mut(|s| (s[0], s[1]));
        assert!((aff_a - kruz_compute_affinity_v16(1.0, 1.0, 1.5, 25.0, 0.0, 4.0, 1.2)).abs() < 1e-12);
        assert!((aff_b - kruz_compute_affinity_v16(0.0, 0.0, 0.0, 0.5, 5.0, 0.0, -0.8)).abs() < 1e-12);

        // Fused For You v18 batch parity
        with_scratch_mut(|s| {
            s[..40].copy_from_slice(&[
                20.0, 3.0, 1.0, 4.0, 1.0, 2.0, 150.0, 18.0, 0.0, 1.5, 0.0, 0.0, 0.0,
                1.0, 1.0, 1.5, 25.0, 0.0, 4.0, 1.2,
                5.0, 0.0, 0.0, 0.0, 0.0, 0.0, 300.0, 0.7, 0.0, 6.0, 1.0, 5.0, 0.0,
                0.0, 0.0, 0.0, 0.5, 5.0, 0.0, -0.8,
            ]);
        });
        assert_eq!(kruz_rank_for_you_v18_fused_batch(2), 2);
        let (fy0, fy1) = with_scratch_mut(|s| (s[0], s[1]));
        let exp_fy0 = kruz_rank_for_you_v16(20.0, 3.0, 1.0, 4.0, 1.0, 2.0, 150.0, 18.0, 0.0, 1.5, aff_a, 0.0, 0.0, 0.0);
        let exp_fy1 = kruz_rank_for_you_v16(5.0, 0.0, 0.0, 0.0, 0.0, 0.0, 300.0, 0.7, 0.0, 6.0, aff_b, 1.0, 5.0, 0.0);
        assert!((fy0 - exp_fy0).abs() < 1e-12 && (fy1 - exp_fy1).abs() < 1e-12);
        assert!(fy0 > fy1 * 3.0);

        // Fused Reels v18 batch parity
        with_scratch_mut(|s| {
            s[..32].copy_from_slice(&[
                1.35, 2.0, 22.0, 15.0, 3.0, 4.0, 3.0, 0.0, 1.5,
                1.0, 1.0, 1.5, 25.0, 0.0, 4.0, 1.2,
                0.2, 0.0, 1.2, 35.0, 0.0, 0.0, 0.0, 6.0, 1.5,
                0.0, 0.0, 0.0, 0.5, 5.0, 0.0, -0.8,
            ]);
        });
        assert_eq!(kruz_rank_reels_v18_fused_batch(2), 2);
        let (rl0, rl1) = with_scratch_mut(|s| (s[0], s[1]));
        let exp_rl0 = kruz_rank_reel_v16(1.35, 2.0, 22.0, 15.0, 3.0, 4.0, 3.0, 0.0, aff_a, 1.5);
        let exp_rl1 = kruz_rank_reel_v16(0.2, 0.0, 1.2, 35.0, 0.0, 0.0, 0.0, 6.0, aff_b, 1.5);
        assert!((rl0 - exp_rl0).abs() < 1e-12 && (rl1 - exp_rl1).abs() < 1e-12);
        assert!(rl0 > rl1);

        // Prefetch priority scheduler
        with_scratch_mut(|s| {
            s[..20].copy_from_slice(&[
                1.0, 1.0, 0.0, 1.4, 0.0,   // next video uncached
                1.0, 1.0, 0.99, 1.4, 0.0,  // already cached => 0
                2.0, 1.0, 0.0, 1.0, 1.0,   // further + data saver => low
                2.0, 1.0, 0.0, 1.0, 0.0,   // further no data saver
            ]);
        });
        assert_eq!(kruz_score_prefetch_priority_batch(4), 4);
        let (pf0, pf1, pf2, pf3) = with_scratch_mut(|s| (s[0], s[1], s[2], s[3]));
        assert_eq!(pf1, 0.0);
        assert!(pf0 > pf3 && pf3 > pf2 && pf2 > 0.0);
    }

    #[test]
    fn diversity_1024_is_deterministic_and_handles_edges() {
        with_scratch_mut(|s| {
            for i in 0..1024 {
                s[i * 2] = 100.0;
                s[i * 2 + 1] = ((i % 32) + 1) as f64;
            }
        });
        assert_eq!(kruz_apply_author_diversity_indices(1024, 0.62, 0.25), 1024);
        with_scratch_mut(|s| {
            let mut seen_authors = [false; 33];
            for i in 0..32 {
                let idx = s[i] as usize;
                let a = (idx % 32) + 1;
                assert!(!seen_authors[a], "duplicate author in top 32 slot {i}");
                seen_authors[a] = true;
            }
            let mut present = [false; 1024];
            for i in 0..1024 {
                let idx = s[i] as usize;
                assert!(idx < 1024 && !present[idx]);
                present[idx] = true;
            }
        });
    }

    #[test]
    fn diversity_512_is_deterministic_and_handles_edges() {
        assert_eq!(kruz_apply_author_diversity_indices(0, 0.62, 0.25), 0);
        with_scratch_mut(|s| s[0..2].copy_from_slice(&[42.0, 99.0]));
        assert_eq!(kruz_apply_author_diversity_indices(1, 0.62, 0.25), 1);
        with_scratch_mut(|s| assert_eq!(s[0] as usize, 0));

        // 512 items across 16 authors with identical base scores => first 16 outputs must be 16 distinct authors
        with_scratch_mut(|s| {
            for i in 0..512 {
                s[i * 2] = 100.0;
                s[i * 2 + 1] = ((i % 16) + 1) as f64;
            }
        });
        assert_eq!(kruz_apply_author_diversity_indices(512, 0.62, 0.25), 512);
        with_scratch_mut(|s| {
            let mut seen_authors = [false; 17];
            for i in 0..16 {
                let idx = s[i] as usize;
                let a = (idx % 16) + 1;
                assert!(!seen_authors[a], "duplicate author in top 16 slot {i}");
                seen_authors[a] = true;
            }
            // Verify permutation completeness
            let mut present = [false; 512];
            for i in 0..512 {
                let idx = s[i] as usize;
                assert!(idx < 512 && !present[idx]);
                present[idx] = true;
            }
        });
    }

    #[test]
    fn nan_and_inf_inputs_never_poison_outputs() {
        assert!(kruz_kz_spot_price_f64(f64::NAN, f64::INFINITY, -5.0).is_finite());
        assert!(kruz_kz_spot_price_f64(f64::NAN, f64::INFINITY, -5.0) >= KZ_PRICE_FLOOR);
        assert_eq!(kruz_kz_buy_shares_f64(10.0, f64::NAN, 10.0, 2.0, f64::INFINITY), 0.0);
        assert_eq!(kruz_kz_sell_proceeds_f64(10.0, f64::INFINITY, 10.0, 2.0, f64::NAN), 0.0);
        assert!(kruz_rank_for_you_v14(f64::NAN, f64::INFINITY, 0.0, -1.0, 0.0, 0.0, 0.0, 0.0, 0.0, f64::NAN, f64::INFINITY, f64::NAN).is_finite());
        assert!(kruz_rank_reel_v14(f64::NAN, f64::INFINITY, -2.0, 0.0, 0.0, 0.0, f64::NAN, -1.0).is_finite());
        assert!(kruz_rank_story_closeness_v14(f64::NAN, -3.0, f64::INFINITY, f64::NAN, -2.0).is_finite());
        assert!(kruz_rank_squad_hot_v14(f64::NAN, f64::INFINITY, -1.0, f64::NAN).is_finite());
        assert!(kruz_compute_affinity_v16(f64::NAN, f64::INFINITY, -1.0, f64::NAN, f64::INFINITY, -5.0, f64::NAN).is_finite());
        assert!(kruz_rank_for_you_v16(f64::NAN, f64::INFINITY, 0.0, -1.0, 0.0, 0.0, 0.0, f64::NAN, 0.0, f64::NAN, f64::INFINITY, f64::NAN, f64::INFINITY, 1.0).is_finite());
        assert!(kruz_rank_reel_v16(f64::NAN, -1.0, f64::INFINITY, 0.0, 0.0, 0.0, 0.0, f64::NAN, f64::INFINITY, -1.0).is_finite());
        assert!(kruz_rank_squad_hot_v16(f64::NAN, f64::INFINITY, -1.0, f64::NAN, f64::INFINITY, -1.0).is_finite());
    }

    #[test]
    fn v16_affinity_dwell_skip_and_diversity_behave_correctly() {
        let base_aff = kruz_compute_affinity_v16(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
        let onboard_aff = kruz_compute_affinity_v16(1.0, 1.0, 1.5, 25.0, 0.0, 4.0, 1.2);
        let skip_aff = kruz_compute_affinity_v16(0.0, 0.0, 0.0, 0.5, 5.0, 0.0, -0.8);
        assert!(onboard_aff > base_aff);
        assert!(skip_aff < base_aff);
        assert!((0.15..=2.20).contains(&onboard_aff));
        assert!((0.15..=2.20).contains(&skip_aff));

        let long_dwell = kruz_rank_for_you_v16(10.0, 2.0, 0.0, 1.0, 0.0, 1.0, 120.0, 24.0, 0.0, 2.0, onboard_aff, 0.0, 0.0, 0.0);
        let fast_skip = kruz_rank_for_you_v16(10.0, 2.0, 0.0, 1.0, 0.0, 1.0, 120.0, 0.8, 0.0, 2.0, skip_aff, 0.0, 4.0, 0.0);
        assert!(long_dwell > fast_skip * 3.0);

        let cold_fresh = kruz_rank_for_you_v16(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 5.0, 3.0, 0.0, 0.5, 1.0, 0.0, 0.0, 1.0);
        let cold_seen = kruz_rank_for_you_v16(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 200.0, 3.0, 0.0, 0.5, 1.0, 0.0, 0.0, 0.0);
        assert!(cold_fresh > cold_seen);

        let reel_retained = kruz_rank_reel_v16(1.4, 2.0, 22.0, 20.0, 4.0, 6.0, 5.0, 0.0, 1.4, 2.0);
        let reel_skipped = kruz_rank_reel_v16(0.2, 0.0, 1.5, 35.0, 0.0, 0.0, 0.0, 6.0, 0.8, 2.0);
        assert!(reel_retained > reel_skipped);

        let squad_match = kruz_rank_squad_hot_v16(40.0, 2.0, 10.0, 18.0, 1.5, 2.0);
        let squad_miss = kruz_rank_squad_hot_v16(40.0, 2.0, 10.0, 1.0, -0.5, 2.0);
        assert!(squad_match > squad_miss);

        let s149 = kruz_rank_for_you_v16(5.0, 1.0, 0.0, 0.0, 0.0, 0.0, 100.0, 1.49, 0.0, 2.0, 1.0, 0.0, 1.0, 0.0);
        let s150 = kruz_rank_for_you_v16(5.0, 1.0, 0.0, 0.0, 0.0, 0.0, 100.0, 1.50, 0.0, 2.0, 1.0, 0.0, 1.0, 0.0);
        let s160 = kruz_rank_for_you_v16(5.0, 1.0, 0.0, 0.0, 0.0, 0.0, 100.0, 1.60, 0.0, 2.0, 1.0, 0.0, 1.0, 0.0);
        assert!(s160 >= s150 && s150 > s149, "dwell continuity failed: {s149}, {s150}, {s160}");
        assert!((s150 - s149).abs() < 0.05, "dwell jump at 1.5s boundary: {s149} -> {s150}");

        with_scratch_mut(|scratch| {
            // [score, author_hash]: two posts by author 101 (100, 99) and one by author 202 (85)
            scratch[0..6].copy_from_slice(&[100.0, 101.0, 99.0, 101.0, 85.0, 202.0]);
        });
        assert_eq!(kruz_apply_author_diversity_indices(3, 0.62, 0.25), 3);
        with_scratch_mut(|scratch| {
            assert_eq!(scratch[0] as usize, 0);
            assert_eq!(scratch[1] as usize, 2);
            assert_eq!(scratch[2] as usize, 1);

            // Batch v16 smoke tests
            scratch[..28].copy_from_slice(&[
                20.0, 3.0, 1.0, 4.0, 1.0, 2.0, 150.0, 18.0, 0.0, 1.5, 1.5, 0.0, 0.0, 0.0,
                5.0, 0.0, 0.0, 0.0, 0.0, 0.0, 300.0, 0.7, 0.0, 6.0, 0.6, 1.0, 5.0, 0.0,
            ]);
        });
        assert_eq!(kruz_rank_for_you_v16_batch(2), 2);
        with_scratch_mut(|scratch| {
            assert!(scratch[0] > scratch[1]);

            scratch[..20].copy_from_slice(&[
                1.3, 1.0, 20.0, 15.0, 3.0, 4.0, 3.0, 0.0, 1.4, 1.5,
                0.2, 0.0, 1.0, 5.0, 0.0, 0.0, 0.0, 4.0, 0.7, 8.0,
            ]);
        });
        assert_eq!(kruz_rank_reels_v16_batch(2), 2);
        with_scratch_mut(|scratch| {
            assert!(scratch[0] > scratch[1]);

            scratch[..12].copy_from_slice(&[
                80.0, 4.0, 20.0, 20.0, 1.4, 1.0,
                10.0, 8.0, 1.0, 1.0, -0.5, 12.0,
            ]);
        });
        assert_eq!(kruz_rank_squads_v16_batch(2), 2);
        with_scratch_mut(|scratch| {
            assert!(scratch[0] > scratch[1]);
        });
    }

    #[test]
    fn bonding_curve_monotonic_and_no_free_kz() {
        let p_low = kruz_kz_spot_price_cents(1000, 15, 60);
        let p_high = kruz_kz_spot_price_cents(5000, 15, 60);
        assert!(p_high > p_low);
        let shares = kruz_kz_buy_shares_x100(2000, 5000, 20, 40, 300);
        assert!(shares > 0);
        let proceeds = kruz_kz_sell_proceeds_cents(2000 + shares, shares, 20, 40, 300);
        assert!(proceeds < 5000, "round-trip minted free KZ: {proceeds}");
        assert_eq!(kruz_kz_fee_cents(5000, 300), 150);
    }

    #[test]
    fn wilson_and_engagement_rate_bounds() {
        assert_eq!(kruz_wilson_score_x1000(0, 0), 0);
        assert!(kruz_wilson_score_x1000(120, 4) > kruz_wilson_score_x1000(12, 10));
        assert!(kruz_wilson_score_x1000(u32::MAX, 0) <= 1000);
        assert_eq!(kruz_engagement_rate_bps(100, 25, 25, 2000), 1000);
    }

    #[test]
    fn batch_rankers_execute_cleanly() {
        // Reels: 2 items (8 floats each)
        let reels: [f64; 16] = [
            1.4, 2.0, 50.0, 10.0, 8.0, 12.0, 0.0, 1.0,
            0.2, 0.0, 1.0, 0.0, 0.0, 0.0, 5.0, 12.0,
        ];
        with_scratch_mut(|scratch| scratch[..16].copy_from_slice(&reels));
        assert_eq!(kruz_rank_reels_batch(2), 2);
        with_scratch_mut(|scratch| assert!(scratch[0] > scratch[1]));

        // Stories: 250 items (5 floats each — exceeds legacy 200 cap)
        with_scratch_mut(|scratch| {
            for i in 0..250 {
                let b = i * 5;
                scratch[b] = (i as f64) * 0.1;
                scratch[b + 1] = 10.0;
                scratch[b + 2] = if i == 0 { 1.0 } else { 0.0 };
                scratch[b + 3] = if i < 10 { 1.0 } else { 0.0 };
                scratch[b + 4] = 0.5;
            }
        });
        assert_eq!(kruz_rank_stories_batch(250), 250);
        with_scratch_mut(|scratch| assert!(scratch[0] > scratch[249]));

        // Squads: 2 items (4 floats each)
        let squads: [f64; 8] = [
            120.0, 4.0, 30.0, 1.0,
            2.0, 10.0, 0.0, 24.0,
        ];
        with_scratch_mut(|scratch| scratch[..8].copy_from_slice(&squads));
        assert_eq!(kruz_rank_squads_batch(2), 2);
        with_scratch_mut(|scratch| assert!(scratch[0] > scratch[1]));
    }
}
