//! Kruz Core Engine v1.3 — pure Rust, zero external dependencies.
//!
//! Upgrades from v1.2:
//! - `opt-level = 3`, `lto = "fat"` release compilation
//! - Newton-Raphson solver (~4-5 iterations vs 40-step bisection, ~8x faster)
//! - Single `exp(-age_h * LN_2 / 24)` heat decay (~2x faster than `0.5.powf(...)`)
//! - Zero-BigInt `f64` exports for JS/WASM hot paths
//! - Static 256-slot `f64` scratch buffer for single-call quote bundles & batch feed ranking
//! - Full ABI backwards compatibility for all v1.2 `u64` (`_x100` / `_cents`) exports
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

/// Static 256-slot f64 scratch buffer for zero-allocation WASM batch I/O.
static mut SCRATCH_F64: [f64; 256] = [0.0; 256];

/// Engine ABI version (140 = v1.4.0 with 4 multi-platform ranking engines).
#[no_mangle]
pub extern "C" fn kruz_engine_version() -> u32 {
    140
}

/// Returns pointer to the 256-element static `f64` scratch buffer.
#[no_mangle]
pub extern "C" fn kruz_scratch_f64_ptr() -> *mut f64 {
    core::ptr::addr_of_mut!(SCRATCH_F64) as *mut f64
}

#[inline(always)]
fn kz_curve_price(supply: f64) -> f64 {
    let s = if supply > 0.0 { supply } else { 0.0 };
    KZ_BASE_PRICE + KZ_CURVE_K * s.powf(1.10)
}

#[inline(always)]
fn kz_curve_integral(supply: f64) -> f64 {
    let s = if supply > 0.0 { supply } else { 0.0 };
    if s == 0.0 {
        return 0.0;
    }
    let s11 = s.powf(1.10);
    KZ_BASE_PRICE * s + KZ_CURVE_K_DIV_21 * (s * s11)
}

#[inline(always)]
fn kz_heat_multiplier_f64(heat_score: f64, age_hours: f64) -> f64 {
    let h = if age_hours > 0.0 { age_hours } else { 0.0 };
    let hs = if heat_score > 0.0 { heat_score } else { 0.0 };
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
    if net_spend <= 0.0 {
        return 0.0;
    }
    let s0 = if supply > 0.0 { supply } else { 0.0 };
    let hm = if heat_mult > 0.25 { heat_mult } else { 0.25 };
    let target_delta = net_spend / hm;
    let f0 = kz_curve_integral(s0);
    let target = f0 + target_delta;
    let slope0 = kz_curve_price(s0);
    let mut x = (s0 + target_delta / slope0).max(s0);
    let tol = 1e-11 * target.max(1.0);

    for _ in 0..10 {
        let x11 = if x > 0.0 { x.powf(1.10) } else { 0.0 };
        let fx = KZ_BASE_PRICE * x + KZ_CURVE_K_DIV_21 * (x * x11);
        let err = fx - target;
        if err.abs() <= tol {
            break;
        }
        let dfx = KZ_BASE_PRICE + KZ_CURVE_K * x11;
        let next = (x - err / dfx).max(s0);
        if (next - x).abs() <= 1e-12 * next.max(1.0) {
            x = next;
            break;
        }
        x = next;
    }

    let d_raw = (x - s0).max(0.0);
    let d_floor = net_spend / KZ_PRICE_FLOOR;
    if d_raw < d_floor { d_raw } else { d_floor }
}

#[inline(always)]
fn sell_proceeds_core(supply: f64, sell_shares: f64, heat_mult: f64, fee_frac: f64) -> f64 {
    let s0 = if supply > 0.0 { supply } else { 0.0 };
    let qty = sell_shares.max(0.0).min(s0);
    if qty <= 0.0 {
        return 0.0;
    }
    let gross = ((kz_curve_integral(s0) - kz_curve_integral(s0 - qty)) * heat_mult)
        .max(qty * KZ_PRICE_FLOOR);
    gross * (1.0 - fee_frac.clamp(0.0, 1.0))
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
    let engagement = likes * 1.5 + reposts * 3.0 + replies * 2.4;
    let view_norm = views.max(10.0).ln();
    let base = (engagement + view_norm * 2.0) / ((age_mins.max(0.0) / 60.0) + 2.0).powf(1.35);
    let mult = match boost_tier {
        1 => 1.25,
        2 => 1.55,
        3 => 1.80,
        _ => 1.00,
    };
    base * mult
}

// ---------------------------------------------------------------------------
// Zero-BigInt f64 exports (v1.3 fast path for JS/WASM & Kotlin/Swift)
// ---------------------------------------------------------------------------

#[no_mangle]
pub extern "C" fn kruz_kz_spot_price_f64(supply: f64, heat_score: f64, age_hours: f64) -> f64 {
    (kz_curve_price(supply) * kz_heat_multiplier_f64(heat_score, age_hours)).max(KZ_PRICE_FLOOR)
}

#[no_mangle]
pub extern "C" fn kruz_kz_buy_shares_f64(
    supply: f64,
    spend_kz: f64,
    heat_score: f64,
    age_hours: f64,
    fee_frac: f64,
) -> f64 {
    let net_spend = spend_kz.max(0.0) * (1.0 - fee_frac.clamp(0.0, 1.0));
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

/// Computes an entire Post Market quote bundle in ONE WASM call and writes 8 `f64` values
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
    let s0 = supply.max(0.0);
    let hm = kz_heat_multiplier_f64(20.0, 4.0);
    let spot = (kz_curve_price(s0) * hm).max(KZ_PRICE_FLOOR);
    let net_spend = buy_budget_kz.max(0.0) * (1.0 - DEFAULT_FEE_FRAC);
    let buy_shares = buy_shares_core(s0, net_spend, hm);
    let new_spot = (kz_curve_price(s0 + buy_shares) * hm).max(KZ_PRICE_FLOOR);
    let sell_proceeds = sell_proceeds_core(s0, sell_shares, hm, DEFAULT_FEE_FRAC);
    let pos_val = hold_shares.max(0.0) * spot;
    let cost_basis = hold_shares.max(0.0) * avg_entry_kz.max(0.0);
    let pnl = pos_val - cost_basis;
    let roi_pct = if cost_basis > 1e-6 { (pnl / cost_basis) * 100.0 } else { 0.0 };
    let mcap = s0 * spot;

    unsafe {
        SCRATCH_F64[0] = spot;
        SCRATCH_F64[1] = buy_shares;
        SCRATCH_F64[2] = new_spot;
        SCRATCH_F64[3] = sell_proceeds;
        SCRATCH_F64[4] = pos_val;
        SCRATCH_F64[5] = pnl;
        SCRATCH_F64[6] = roi_pct;
        SCRATCH_F64[7] = mcap;
    }
    8
}

/// Batch Pulse ranking via `SCRATCH_F64`.
/// Caller packs `n = min(count, 42)` items × 6 floats at `SCRATCH_F64[0..6*n]`:
/// `[likes, replies, reposts, age_hours, verified_flag, campus_match_flag]`.
/// Writes `n` scores back to `SCRATCH_F64[0..n]` and returns `n`.
#[no_mangle]
pub extern "C" fn kruz_rank_pulse_batch(count: u32) -> u32 {
    let n = (count as usize).min(42);
    let mut out = [0.0_f64; 42];
    unsafe {
        for i in 0..n {
            let base = i * 6;
            let likes = SCRATCH_F64[base];
            let replies = SCRATCH_F64[base + 1];
            let reposts = SCRATCH_F64[base + 2];
            let age_hours = SCRATCH_F64[base + 3].max(0.0);
            let verified_flag = SCRATCH_F64[base + 4];
            let campus_flag = SCRATCH_F64[base + 5];
            let boost_tier = if verified_flag > 0.5 && campus_flag > 0.5 {
                2
            } else if verified_flag > 0.5 || campus_flag > 0.5 {
                1
            } else {
                0
            };
            let est_views = (likes * 18.0 + replies * 30.0 + reposts * 24.0).max(100.0);
            let decay = (-age_hours * (core::f64::consts::LN_2 / 24.0)).exp();
            out[i] = rank_pulse_core(likes, reposts, replies, est_views, age_hours * 60.0, boost_tier)
                * (0.65 + 0.35 * decay);
        }
        SCRATCH_F64[..n].copy_from_slice(&out[..n]);
    }
    n as u32
}

// ---------------------------------------------------------------------------
// v1.2 ABI-compatible integer exports (preserved verbatim for existing callers)
// ---------------------------------------------------------------------------

/// Exes-style non-cash KZ spot price in integer cents (100 = 1.00 KZ, floor = 10 = 0.10 KZ).
#[no_mangle]
pub extern "C" fn kruz_kz_spot_price_cents(supply_x100: u64, heat_score: u32, hours_x10: u32) -> u64 {
    let supply = (supply_x100 as f64) * 0.01;
    let raw = kz_curve_price(supply) * kz_heat_multiplier(heat_score, hours_x10);
    let floored = raw.max(KZ_PRICE_FLOOR);
    (floored * 100.0).round() as u64
}

/// Exes-style deterministic buy quote via Newton-Raphson solver.
/// Returns purchased shares scaled x100 (e.g., 425 = 4.25 shares).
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

/// Exes-style deterministic sell quote: integrates exact curve down by `sell_shares_x100`,
/// applies floor guard, and deducts creator fee `fee_bps`. Returns net KZ cents.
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

/// Fee helper conserving `net + fee = amount`.
#[no_mangle]
pub extern "C" fn kruz_kz_fee_cents(amount_cents: u64, fee_bps: u64) -> u64 {
    amount_cents.saturating_mul(fee_bps.min(10_000)) / 10_000
}

/// X / Reddit hybrid feed ranker with time decay & verification tier boost.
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

/// Reddit exact Wilson score lower-bound (z = 1.96, 95% confidence) scaled 0..1000.
#[no_mangle]
pub extern "C" fn kruz_wilson_score_x1000(upvotes: u32, downvotes: u32) -> u32 {
    let n = (upvotes + downvotes) as f64;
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

/// Engagement rate in basis points: `((likes + replies*2 + reposts*2) * 10_000) / max(views, 1)`.
#[no_mangle]
pub extern "C" fn kruz_engagement_rate_bps(likes: u32, replies: u32, reposts: u32, views: u32) -> u32 {
    let weighted = (likes as u64)
        .saturating_add((replies as u64).saturating_mul(2))
        .saturating_add((reposts as u64).saturating_mul(2));
    let denom = (views.max(1)) as u64;
    weighted.saturating_mul(10_000).div_euclid(denom).min(10_000) as u32
}

// ---------------------------------------------------------------------------
// Kruz Rank Engine v1.4 — Multi-platform social ranking algorithms
// ---------------------------------------------------------------------------

/// X Heavy Ranker inspired "For You" Pulse scorer with Kruz KZ market conviction,
/// dwell engagement, author-reply amplification, affinity scaling, and negative feedback attenuation.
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
    let pos_engagement = likes.max(0.0) * 1.0
        + replies.max(0.0) * 6.5
        + author_replies.max(0.0) * 15.0
        + reposts.max(0.0) * 4.5
        + quotes.max(0.0) * 6.0
        + bookmarks.max(0.0) * 5.0
        + (dwell_secs.max(0.0) / 10.0).min(8.0) * 2.2
        + (1.0 + kz_volume.max(0.0)).ln() * 3.8;
    let impression_prior = (1.0 + views.max(0.0)).ln() * 0.9;
    let neg_atten = (-(neg_signals.max(0.0)) * 0.45).exp().max(0.05);
    let affinity_mult = (0.65 + affinity.clamp(0.0, 2.0) * 0.65).clamp(0.65, 1.95);
    let gravity = (age_hours.max(0.0) + 1.8).powf(1.32);
    ((pos_engagement + impression_prior) * affinity_mult * neg_atten) / gravity
}

/// Batch X Heavy Ranker v1.4 via `SCRATCH_F64`.
/// Packs `n = min(count, 21)` items × 12 `f64` floats (`252 <= 256`):
/// `[likes, replies, author_replies, reposts, quotes, bookmarks, views, dwell_secs, kz_volume, age_hours, affinity, neg_signals]`.
/// Writes `n` scores back into `SCRATCH_F64[0..n]` and returns `n`.
#[no_mangle]
pub extern "C" fn kruz_rank_for_you_batch(count: u32) -> u32 {
    let n = (count as usize).min(21);
    let mut out = [0.0_f64; 21];
    unsafe {
        for i in 0..n {
            let b = i * 12;
            out[i] = kruz_rank_for_you_v14(
                SCRATCH_F64[b],
                SCRATCH_F64[b + 1],
                SCRATCH_F64[b + 2],
                SCRATCH_F64[b + 3],
                SCRATCH_F64[b + 4],
                SCRATCH_F64[b + 5],
                SCRATCH_F64[b + 6],
                SCRATCH_F64[b + 7],
                SCRATCH_F64[b + 8],
                SCRATCH_F64[b + 9],
                SCRATCH_F64[b + 10],
                SCRATCH_F64[b + 11],
            );
        }
        SCRATCH_F64[..n].copy_from_slice(&out[..n]);
    }
    n as u32
}

/// TikTok Monolith inspired Reel scorer where completion rate & rewatches dominate.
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
    let completion = watch_ratio.clamp(0.0, 3.0) * 42.0 + rewatches.max(0.0) * 18.0;
    let social = likes.max(0.0) * 1.1
        + comments.max(0.0) * 4.5
        + shares.max(0.0) * 7.5
        + saves.max(0.0) * 5.8;
    let skip_pen = skips.max(0.0) * 9.0;
    let base = (completion + social - skip_pen).max(0.05);
    base / (age_hours.max(0.0) + 2.0).powf(1.18)
}

/// Instagram Stories closeness ranker prioritizing unseen slides, close friends, and DM recency.
#[no_mangle]
pub extern "C" fn kruz_rank_story_closeness_v14(
    dm_recency_hours: f64,
    mutual_interactions: f64,
    close_friends_flag: f64,
    unseen_flag: f64,
    age_hours: f64,
) -> f64 {
    let unseen_boost = if unseen_flag > 0.5 { 100.0 } else { 0.0 };
    let cf_boost = if close_friends_flag > 0.5 { 18.0 } else { 0.0 };
    let dm_score = 32.0 * (-(dm_recency_hours.max(0.0)) / 36.0).exp();
    let mutual_score = (1.0 + mutual_interactions.max(0.0)).ln() * 9.0;
    let freshness = 14.0 * (-(age_hours.max(0.0)) / 12.0).exp();
    unseen_boost + cf_boost + dm_score + mutual_score + freshness
}

/// Reddit Hot + Wilson 95% lower-bound hybrid scorer for Squad communities.
#[no_mangle]
pub extern "C" fn kruz_rank_squad_hot_v14(
    upvotes: f64,
    downvotes: f64,
    comments: f64,
    age_hours: f64,
) -> f64 {
    let net = upvotes - downvotes;
    let order = net.abs().max(1.0).log10();
    let sign = if net > 0.0 {
        1.0
    } else if net < 0.0 {
        -1.0
    } else {
        0.0
    };
    let n = (upvotes.max(0.0) + downvotes.max(0.0)).max(0.0);
    let wilson = if n > 0.0 {
        let z = 1.96_f64;
        let z2 = z * z;
        let phat = upvotes.max(0.0) / n;
        let num = phat + z2 / (2.0 * n) - z * ((phat * (1.0 - phat) + z2 / (4.0 * n)) / n).sqrt();
        let den = 1.0 + z2 / n;
        (num / den).clamp(0.0, 1.0)
    } else {
        0.0
    };
    let velocity = (1.0 + comments.max(0.0)).ln() * 0.85;
    let age_penalty = (age_hours.max(0.0) / 12.5) * 2.2;
    (sign * order * 3.0) + (wilson * 4.5) + velocity - age_penalty
}
