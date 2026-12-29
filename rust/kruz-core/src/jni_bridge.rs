//! Raw JNI C-ABI bridge (zero external crates) for `com.kruz.app.core.KruzRustEngine`.

use core::ffi::c_void;

type JniEnv = *mut c_void;
type JClass = *mut c_void;

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeEngineVersion(
    _env: JniEnv,
    _cls: JClass,
) -> i32 {
    crate::kruz_engine_version() as i32
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzSpotPriceCents(
    _env: JniEnv,
    _cls: JClass,
    supply_x100: i64,
    heat_score: i32,
    hours_x10: i32,
) -> i64 {
    crate::kruz_kz_spot_price_cents(
        supply_x100.max(0) as u64,
        heat_score.max(0) as u32,
        hours_x10.max(0) as u32,
    ) as i64
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzBuySharesX100(
    _env: JniEnv,
    _cls: JClass,
    supply_x100: i64,
    spend_cents: i64,
    heat_score: i32,
    hours_x10: i32,
    fee_bps: i64,
) -> i64 {
    crate::kruz_kz_buy_shares_x100(
        supply_x100.max(0) as u64,
        spend_cents.max(0) as u64,
        heat_score.max(0) as u32,
        hours_x10.max(0) as u32,
        fee_bps.max(0) as u64,
    ) as i64
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzSellProceedsCents(
    _env: JniEnv,
    _cls: JClass,
    supply_x100: i64,
    sell_shares_x100: i64,
    heat_score: i32,
    hours_x10: i32,
    fee_bps: i64,
) -> i64 {
    crate::kruz_kz_sell_proceeds_cents(
        supply_x100.max(0) as u64,
        sell_shares_x100.max(0) as u64,
        heat_score.max(0) as u32,
        hours_x10.max(0) as u32,
        fee_bps.max(0) as u64,
    ) as i64
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzFeeCents(
    _env: JniEnv,
    _cls: JClass,
    amount_cents: i64,
    fee_bps: i64,
) -> i64 {
    crate::kruz_kz_fee_cents(amount_cents.max(0) as u64, fee_bps.max(0) as u64) as i64
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankPulseScore(
    _env: JniEnv,
    _cls: JClass,
    likes: i32,
    reposts: i32,
    replies: i32,
    views: i32,
    age_mins: i32,
    boost_tier: i32,
) -> f64 {
    crate::kruz_rank_pulse_score(
        likes.max(0) as u32,
        reposts.max(0) as u32,
        replies.max(0) as u32,
        views.max(0) as u32,
        age_mins.max(0) as u32,
        boost_tier.max(0) as u32,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeWilsonScoreX1000(
    _env: JniEnv,
    _cls: JClass,
    upvotes: i32,
    downvotes: i32,
) -> i32 {
    crate::kruz_wilson_score_x1000(upvotes.max(0) as u32, downvotes.max(0) as u32) as i32
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeEngagementRateBps(
    _env: JniEnv,
    _cls: JClass,
    likes: i32,
    replies: i32,
    reposts: i32,
    views: i32,
) -> i32 {
    crate::kruz_engagement_rate_bps(
        likes.max(0) as u32,
        replies.max(0) as u32,
        reposts.max(0) as u32,
        views.max(0) as u32,
    ) as i32
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzSpotPriceF64(
    _env: JniEnv,
    _cls: JClass,
    supply: f64,
    heat_score: f64,
    age_hours: f64,
) -> f64 {
    crate::kruz_kz_spot_price_f64(supply, heat_score, age_hours)
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzBuySharesF64(
    _env: JniEnv,
    _cls: JClass,
    supply: f64,
    spend_kz: f64,
    heat_score: f64,
    age_hours: f64,
    fee_frac: f64,
) -> f64 {
    crate::kruz_kz_buy_shares_f64(supply, spend_kz, heat_score, age_hours, fee_frac)
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzSellProceedsF64(
    _env: JniEnv,
    _cls: JClass,
    supply: f64,
    sell_shares: f64,
    heat_score: f64,
    age_hours: f64,
    fee_frac: f64,
) -> f64 {
    crate::kruz_kz_sell_proceeds_f64(supply, sell_shares, heat_score, age_hours, fee_frac)
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzQuoteBundle(
    _env: JniEnv,
    _cls: JClass,
    supply: f64,
    buy_budget_kz: f64,
    sell_shares: f64,
    hold_shares: f64,
    avg_entry_kz: f64,
) -> i32 {
    crate::kruz_kz_quote_bundle(supply, buy_budget_kz, sell_shares, hold_shares, avg_entry_kz) as i32
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankForYouV14(
    _env: JniEnv,
    _cls: JClass,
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
    crate::kruz_rank_for_you_v14(
        likes,
        replies,
        author_replies,
        reposts,
        quotes,
        bookmarks,
        views,
        dwell_secs,
        kz_volume,
        age_hours,
        affinity,
        neg_signals,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankReelV14(
    _env: JniEnv,
    _cls: JClass,
    watch_ratio: f64,
    rewatches: f64,
    likes: f64,
    comments: f64,
    shares: f64,
    saves: f64,
    skips: f64,
    age_hours: f64,
) -> f64 {
    crate::kruz_rank_reel_v14(watch_ratio, rewatches, likes, comments, shares, saves, skips, age_hours)
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankStoryClosenessV14(
    _env: JniEnv,
    _cls: JClass,
    dm_recency_hours: f64,
    mutual_interactions: f64,
    close_friends_flag: f64,
    unseen_flag: f64,
    age_hours: f64,
) -> f64 {
    crate::kruz_rank_story_closeness_v14(
        dm_recency_hours,
        mutual_interactions,
        close_friends_flag,
        unseen_flag,
        age_hours,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankSquadHotV14(
    _env: JniEnv,
    _cls: JClass,
    upvotes: f64,
    downvotes: f64,
    comments: f64,
    age_hours: f64,
) -> f64 {
    crate::kruz_rank_squad_hot_v14(upvotes, downvotes, comments, age_hours)
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeComputeAffinityV16(
    _env: JniEnv,
    _cls: JClass,
    is_following: f64,
    campus_match: f64,
    interest_overlap: f64,
    author_dwell_secs: f64,
    author_skips: f64,
    author_engagements: f64,
    topic_weight: f64,
) -> f64 {
    crate::kruz_compute_affinity_v16(
        is_following,
        campus_match,
        interest_overlap,
        author_dwell_secs,
        author_skips,
        author_engagements,
        topic_weight,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankForYouV16(
    _env: JniEnv,
    _cls: JClass,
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
    crate::kruz_rank_for_you_v16(
        likes,
        replies,
        author_replies,
        reposts,
        quotes,
        bookmarks,
        views,
        dwell_secs,
        kz_volume,
        age_hours,
        affinity,
        neg_signals,
        skips,
        is_fresh_explore,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankReelV16(
    _env: JniEnv,
    _cls: JClass,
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
    crate::kruz_rank_reel_v16(
        watch_ratio,
        rewatches,
        avg_watch_secs,
        likes,
        comments,
        shares,
        saves,
        skips,
        affinity,
        age_hours,
    )
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankSquadHotV16(
    _env: JniEnv,
    _cls: JClass,
    upvotes: f64,
    downvotes: f64,
    comments: f64,
    dwell_secs: f64,
    interest_match: f64,
    age_hours: f64,
) -> f64 {
    crate::kruz_rank_squad_hot_v16(upvotes, downvotes, comments, dwell_secs, interest_match, age_hours)
}
