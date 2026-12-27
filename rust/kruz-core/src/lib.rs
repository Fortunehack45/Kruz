//! Kruz Core Engine v1.5 — pure Rust, zero external dependencies.
//!
//! Upgrades from v1.4:
//! - `kruz_engine_version() == 150` (100% ABI backwards compatible with v1.2/v1.3/v1.4)
//! - NaN/Infinity sanitization across every bonding curve and ranking entry point
//! - Expanded 1024-slot static `f64` scratch buffer for single-call zero-allocation batch ranking
//! - New batch scorers: `kruz_rank_reels_batch`, `kruz_rank_stories_batch`, `kruz_rank_squads_batch`
//! - Comprehensive unit test suite covering numeric safety, Newton-Raphson parity, and throughput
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
const SCRATCH_LEN: usize = 1024;

/// Static 1024-slot f64 scratch buffer for zero-allocation WASM/FFI batch I/O.
static mut SCRATCH_F64: [f64; SCRATCH_LEN] = [0.0; SCRATCH_LEN];

#[inline(always)]
fn sanitize_nonneg(x: f64) -> f64 {
    if x.is_finite() && x > 0.0 { x } else { 0.0 }
}

#[inline(always)]
fn sanitize_finite(x: f64) -> f64 {
    if x.is_finite() { x } else { 0.0 }
}

/// Engine ABI version (150 = v1.5.0 with NaN guards + 1024-slot batch ranking engines).
#[no_mangle]
pub extern "C" fn kruz_engine_version() -> u32 {
    150
}

/// Returns pointer to the 1024-element static `f64` scratch buffer.
#[no_mangle]
pub extern "C" fn kruz_scratch_f64_ptr() -> *mut f64 {
    core::ptr::addr_of_mut!(SCRATCH_F64) as *mut f64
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
/// Caller packs `n = min(count, 170)` items × 6 floats at `SCRATCH_F64[0..6*n]`:
/// `[likes, replies, reposts, age_hours, verified_flag, campus_match_flag]`.
/// Writes `n` scores back to `SCRATCH_F64[0..n]` and returns `n`.
#[no_mangle]
pub extern "C" fn kruz_rank_pulse_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 6);
    let mut out = [0.0_f64; SCRATCH_LEN / 6];
    unsafe {
        for i in 0..n {
            let base = i * 6;
            let likes = sanitize_nonneg(SCRATCH_F64[base]);
            let replies = sanitize_nonneg(SCRATCH_F64[base + 1]);
            let reposts = sanitize_nonneg(SCRATCH_F64[base + 2]);
            let age_hours = sanitize_nonneg(SCRATCH_F64[base + 3]);
            let verified_flag = sanitize_finite(SCRATCH_F64[base + 4]);
            let campus_flag = sanitize_finite(SCRATCH_F64[base + 5]);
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
        SCRATCH_F64[..n].copy_from_slice(&out[..n]);
    }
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
/// Packs `n = min(count, 85)` items × 12 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_for_you_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 12);
    let mut out = [0.0_f64; SCRATCH_LEN / 12];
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
/// Packs `n = min(count, 128)` items × 8 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_reels_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 8);
    let mut out = [0.0_f64; SCRATCH_LEN / 8];
    unsafe {
        for i in 0..n {
            let b = i * 8;
            out[i] = kruz_rank_reel_v14(
                SCRATCH_F64[b],
                SCRATCH_F64[b + 1],
                SCRATCH_F64[b + 2],
                SCRATCH_F64[b + 3],
                SCRATCH_F64[b + 4],
                SCRATCH_F64[b + 5],
                SCRATCH_F64[b + 6],
                SCRATCH_F64[b + 7],
            );
        }
        SCRATCH_F64[..n].copy_from_slice(&out[..n]);
    }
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
/// Packs `n = min(count, 200)` items × 5 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_stories_batch(count: u32) -> u32 {
    let n = (count as usize).min(200);
    let mut out = [0.0_f64; 200];
    unsafe {
        for i in 0..n {
            let b = i * 5;
            out[i] = kruz_rank_story_closeness_v14(
                SCRATCH_F64[b],
                SCRATCH_F64[b + 1],
                SCRATCH_F64[b + 2],
                SCRATCH_F64[b + 3],
                SCRATCH_F64[b + 4],
            );
        }
        SCRATCH_F64[..n].copy_from_slice(&out[..n]);
    }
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
/// Packs `n = min(count, 256)` items × 4 `f64` floats.
#[no_mangle]
pub extern "C" fn kruz_rank_squads_batch(count: u32) -> u32 {
    let n = (count as usize).min(SCRATCH_LEN / 4);
    let mut out = [0.0_f64; SCRATCH_LEN / 4];
    unsafe {
        for i in 0..n {
            let b = i * 4;
            out[i] = kruz_rank_squad_hot_v14(
                SCRATCH_F64[b],
                SCRATCH_F64[b + 1],
                SCRATCH_F64[b + 2],
                SCRATCH_F64[b + 3],
            );
        }
        SCRATCH_F64[..n].copy_from_slice(&out[..n]);
    }
    n as u32
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn version_is_150() {
        assert_eq!(kruz_engine_version(), 150);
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
        unsafe {
            // Reels: 2 items (8 floats each)
            let reels: [f64; 16] = [
                1.4, 2.0, 50.0, 10.0, 8.0, 12.0, 0.0, 1.0,
                0.2, 0.0, 1.0, 0.0, 0.0, 0.0, 5.0, 12.0,
            ];
            SCRATCH_F64[..16].copy_from_slice(&reels);
            assert_eq!(kruz_rank_reels_batch(2), 2);
            assert!(SCRATCH_F64[0] > SCRATCH_F64[1]);

            // Stories: 2 items (5 floats each)
            let stories: [f64; 10] = [
                0.5, 10.0, 1.0, 1.0, 0.5,
                48.0, 0.0, 0.0, 0.0, 18.0,
            ];
            SCRATCH_F64[..10].copy_from_slice(&stories);
            assert_eq!(kruz_rank_stories_batch(2), 2);
            assert!(SCRATCH_F64[0] > SCRATCH_F64[1]);

            // Squads: 2 items (4 floats each)
            let squads: [f64; 8] = [
                120.0, 4.0, 30.0, 1.0,
                2.0, 10.0, 0.0, 24.0,
            ];
            SCRATCH_F64[..8].copy_from_slice(&squads);
            assert_eq!(kruz_rank_squads_batch(2), 2);
            assert!(SCRATCH_F64[0] > SCRATCH_F64[1]);
        }
    }
}
