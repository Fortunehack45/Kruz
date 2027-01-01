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

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeScratchCapacity(
    _env: JniEnv,
    _cls: JClass,
) -> i32 {
    crate::kruz_scratch_capacity() as i32
}

// ---------------------------------------------------------------------------
// Zero-dependency raw JNI 1.6+ array helpers (indices verified from JDK jni.h)
// GetArrayLength=171, NewIntArray=179, NewDoubleArray=182,
// GetLongArrayRegion=204, GetDoubleArrayRegion=206,
// SetIntArrayRegion=211, SetDoubleArrayRegion=214
// ---------------------------------------------------------------------------
type JObject = *mut c_void;
type JSize = i32;
type JDoubleArray = *mut c_void;
type JLongArray = *mut c_void;
type JIntArray = *mut c_void;

#[inline]
unsafe fn jni_fn(env: JniEnv, index: usize) -> *const c_void {
    let vtable = *(env as *const *const *const c_void);
    *vtable.add(index)
}

#[inline]
unsafe fn jni_get_array_len(env: JniEnv, arr: JObject) -> JSize {
    if arr.is_null() {
        return 0;
    }
    let f: extern "system" fn(JniEnv, JObject) -> JSize =
        core::mem::transmute(jni_fn(env, 171));
    f(env, arr)
}

#[inline]
unsafe fn jni_new_double_array(env: JniEnv, len: JSize) -> JDoubleArray {
    let f: extern "system" fn(JniEnv, JSize) -> JDoubleArray =
        core::mem::transmute(jni_fn(env, 182));
    f(env, len)
}

#[inline]
unsafe fn jni_new_int_array(env: JniEnv, len: JSize) -> JIntArray {
    let f: extern "system" fn(JniEnv, JSize) -> JIntArray =
        core::mem::transmute(jni_fn(env, 179));
    f(env, len)
}

#[inline]
unsafe fn jni_get_double_region(env: JniEnv, arr: JDoubleArray, start: JSize, len: JSize, buf: *mut f64) {
    let f: extern "system" fn(JniEnv, JDoubleArray, JSize, JSize, *mut f64) =
        core::mem::transmute(jni_fn(env, 206));
    f(env, arr, start, len, buf);
}

#[inline]
unsafe fn jni_set_double_region(env: JniEnv, arr: JDoubleArray, start: JSize, len: JSize, buf: *const f64) {
    let f: extern "system" fn(JniEnv, JDoubleArray, JSize, JSize, *const f64) =
        core::mem::transmute(jni_fn(env, 214));
    f(env, arr, start, len, buf);
}

#[inline]
unsafe fn jni_get_long_region(env: JniEnv, arr: JLongArray, start: JSize, len: JSize, buf: *mut i64) {
    let f: extern "system" fn(JniEnv, JLongArray, JSize, JSize, *mut i64) =
        core::mem::transmute(jni_fn(env, 204));
    f(env, arr, start, len, buf);
}

#[inline]
unsafe fn jni_set_int_region(env: JniEnv, arr: JIntArray, start: JSize, len: JSize, buf: *const i32) {
    let f: extern "system" fn(JniEnv, JIntArray, JSize, JSize, *const i32) =
        core::mem::transmute(jni_fn(env, 211));
    f(env, arr, start, len, buf);
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzQuoteBundleArray(
    env: JniEnv,
    _cls: JClass,
    supply: f64,
    buy_budget_kz: f64,
    sell_shares: f64,
    hold_shares: f64,
    avg_entry_kz: f64,
) -> JDoubleArray {
    unsafe {
        if env.is_null() {
            return core::ptr::null_mut();
        }
        let n = crate::kruz_kz_quote_bundle(supply, buy_budget_kz, sell_shares, hold_shares, avg_entry_kz) as usize;
        let len = n.min(8);
        let mut buf = [0.0_f64; 8];
        crate::with_scratch_mut(|scratch| buf[..len].copy_from_slice(&scratch[..len]));
        let out = jni_new_double_array(env, len as JSize);
        if !out.is_null() && len > 0 {
            jni_set_double_region(env, out, 0, len as JSize, buf.as_ptr());
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankForYouV16Batch(
    env: JniEnv,
    _cls: JClass,
    flat_inputs: JDoubleArray,
    count: i32,
) -> JDoubleArray {
    unsafe {
        if env.is_null() || flat_inputs.is_null() || count <= 0 {
            return jni_new_double_array(env, 0);
        }
        let arr_len = jni_get_array_len(env, flat_inputs).max(0) as usize;
        let n = (count as usize).min(arr_len / 14);
        let out = jni_new_double_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let chunk_max = crate::SCRATCH_LEN / 14;
        let mut scores = [0.0_f64; crate::SCRATCH_LEN / 14];
        let mut offset = 0usize;
        while offset < n {
            let chunk = (n - offset).min(chunk_max);
            crate::with_scratch_mut(|scratch| {
                jni_get_double_region(env, flat_inputs, (offset * 14) as JSize, (chunk * 14) as JSize, scratch.as_mut_ptr());
            });
            crate::kruz_rank_for_you_v16_batch(chunk as u32);
            crate::with_scratch_mut(|scratch| {
                scores[..chunk].copy_from_slice(&scratch[..chunk]);
            });
            jni_set_double_region(env, out, offset as JSize, chunk as JSize, scores.as_ptr());
            offset += chunk;
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankReelsV16Batch(
    env: JniEnv,
    _cls: JClass,
    flat_inputs: JDoubleArray,
    count: i32,
) -> JDoubleArray {
    unsafe {
        if env.is_null() || flat_inputs.is_null() || count <= 0 {
            return jni_new_double_array(env, 0);
        }
        let arr_len = jni_get_array_len(env, flat_inputs).max(0) as usize;
        let n = (count as usize).min(arr_len / 10);
        let out = jni_new_double_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let chunk_max = crate::SCRATCH_LEN / 10;
        let mut scores = [0.0_f64; crate::SCRATCH_LEN / 10];
        let mut offset = 0usize;
        while offset < n {
            let chunk = (n - offset).min(chunk_max);
            crate::with_scratch_mut(|scratch| {
                jni_get_double_region(env, flat_inputs, (offset * 10) as JSize, (chunk * 10) as JSize, scratch.as_mut_ptr());
            });
            crate::kruz_rank_reels_v16_batch(chunk as u32);
            crate::with_scratch_mut(|scratch| {
                scores[..chunk].copy_from_slice(&scratch[..chunk]);
            });
            jni_set_double_region(env, out, offset as JSize, chunk as JSize, scores.as_ptr());
            offset += chunk;
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankSquadsV16Batch(
    env: JniEnv,
    _cls: JClass,
    flat_inputs: JDoubleArray,
    count: i32,
) -> JDoubleArray {
    unsafe {
        if env.is_null() || flat_inputs.is_null() || count <= 0 {
            return jni_new_double_array(env, 0);
        }
        let arr_len = jni_get_array_len(env, flat_inputs).max(0) as usize;
        let n = (count as usize).min(arr_len / 6);
        let out = jni_new_double_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let chunk_max = crate::SCRATCH_LEN / 6;
        let mut scores = [0.0_f64; crate::SCRATCH_LEN / 6];
        let mut offset = 0usize;
        while offset < n {
            let chunk = (n - offset).min(chunk_max);
            crate::with_scratch_mut(|scratch| {
                jni_get_double_region(env, flat_inputs, (offset * 6) as JSize, (chunk * 6) as JSize, scratch.as_mut_ptr());
            });
            crate::kruz_rank_squads_v16_batch(chunk as u32);
            crate::with_scratch_mut(|scratch| {
                scores[..chunk].copy_from_slice(&scratch[..chunk]);
            });
            jni_set_double_region(env, out, offset as JSize, chunk as JSize, scores.as_ptr());
            offset += chunk;
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankStoriesBatch(
    env: JniEnv,
    _cls: JClass,
    flat_inputs: JDoubleArray,
    count: i32,
) -> JDoubleArray {
    unsafe {
        if env.is_null() || flat_inputs.is_null() || count <= 0 {
            return jni_new_double_array(env, 0);
        }
        let arr_len = jni_get_array_len(env, flat_inputs).max(0) as usize;
        let n = (count as usize).min(arr_len / 5);
        let out = jni_new_double_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let chunk_max = crate::SCRATCH_LEN / 5;
        let mut scores = [0.0_f64; crate::SCRATCH_LEN / 5];
        let mut offset = 0usize;
        while offset < n {
            let chunk = (n - offset).min(chunk_max);
            crate::with_scratch_mut(|scratch| {
                jni_get_double_region(env, flat_inputs, (offset * 5) as JSize, (chunk * 5) as JSize, scratch.as_mut_ptr());
            });
            crate::kruz_rank_stories_batch(chunk as u32);
            crate::with_scratch_mut(|scratch| {
                scores[..chunk].copy_from_slice(&scratch[..chunk]);
            });
            jni_set_double_region(env, out, offset as JSize, chunk as JSize, scores.as_ptr());
            offset += chunk;
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeApplyAuthorDiversityIndices(
    env: JniEnv,
    _cls: JClass,
    scores: JDoubleArray,
    author_hashes: JLongArray,
    decay: f64,
    floor: f64,
) -> JIntArray {
    unsafe {
        if env.is_null() || scores.is_null() || author_hashes.is_null() {
            return jni_new_int_array(env, 0);
        }
        let s_len = jni_get_array_len(env, scores).max(0) as usize;
        let h_len = jni_get_array_len(env, author_hashes).max(0) as usize;
        let n = s_len.min(h_len).min(1024);
        let out = jni_new_int_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let mut s_buf = [0.0_f64; 1024];
        let mut h_buf = [0_i64; 1024];
        let mut idx_buf = [0_i32; 1024];
        jni_get_double_region(env, scores, 0, n as JSize, s_buf.as_mut_ptr());
        jni_get_long_region(env, author_hashes, 0, n as JSize, h_buf.as_mut_ptr());
        crate::with_scratch_mut(|scratch| {
            for i in 0..n {
                scratch[i * 2] = s_buf[i];
                // Fold 64-bit hash to exact 52-bit mantissa integer so f64 preserves uniqueness cleanly
                scratch[i * 2 + 1] = ((h_buf[i] as u64) & 0x001F_FFFF_FFFF_FFFF) as f64;
            }
        });
        let written = crate::kruz_apply_author_diversity_indices(n as u32, decay, floor) as usize;
        crate::with_scratch_mut(|scratch| {
            for i in 0..written.min(n) {
                idx_buf[i] = scratch[i] as i32;
            }
        });
        jni_set_int_region(env, out, 0, written.min(n) as JSize, idx_buf.as_ptr());
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeKzLinearQuoteBundleArray(
    env: JniEnv,
    _cls: JClass,
    supply: f64,
    buy_budget_kz: f64,
    sell_shares: f64,
    hold_shares: f64,
    avg_entry_kz: f64,
    fee_frac: f64,
) -> JDoubleArray {
    unsafe {
        if env.is_null() {
            return core::ptr::null_mut();
        }
        let n = crate::kruz_kz_linear_quote_bundle(supply, buy_budget_kz, sell_shares, hold_shares, avg_entry_kz, fee_frac) as usize;
        let len = n.min(8);
        let mut buf = [0.0_f64; 8];
        crate::with_scratch_mut(|scratch| buf[..len].copy_from_slice(&scratch[..len]));
        let out = jni_new_double_array(env, len as JSize);
        if !out.is_null() && len > 0 {
            jni_set_double_region(env, out, 0, len as JSize, buf.as_ptr());
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankForYouV18FusedBatch(
    env: JniEnv,
    _cls: JClass,
    flat_inputs: JDoubleArray,
    count: i32,
) -> JDoubleArray {
    unsafe {
        if env.is_null() || flat_inputs.is_null() || count <= 0 {
            return jni_new_double_array(env, 0);
        }
        let arr_len = jni_get_array_len(env, flat_inputs).max(0) as usize;
        let n = (count as usize).min(arr_len / 20);
        let out = jni_new_double_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let chunk_max = crate::SCRATCH_LEN / 20;
        let mut scores = [0.0_f64; crate::SCRATCH_LEN / 20];
        let mut offset = 0usize;
        while offset < n {
            let chunk = (n - offset).min(chunk_max);
            crate::with_scratch_mut(|scratch| {
                jni_get_double_region(env, flat_inputs, (offset * 20) as JSize, (chunk * 20) as JSize, scratch.as_mut_ptr());
            });
            crate::kruz_rank_for_you_v18_fused_batch(chunk as u32);
            crate::with_scratch_mut(|scratch| {
                scores[..chunk].copy_from_slice(&scratch[..chunk]);
            });
            jni_set_double_region(env, out, offset as JSize, chunk as JSize, scores.as_ptr());
            offset += chunk;
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeRankReelsV18FusedBatch(
    env: JniEnv,
    _cls: JClass,
    flat_inputs: JDoubleArray,
    count: i32,
) -> JDoubleArray {
    unsafe {
        if env.is_null() || flat_inputs.is_null() || count <= 0 {
            return jni_new_double_array(env, 0);
        }
        let arr_len = jni_get_array_len(env, flat_inputs).max(0) as usize;
        let n = (count as usize).min(arr_len / 16);
        let out = jni_new_double_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let chunk_max = crate::SCRATCH_LEN / 16;
        let mut scores = [0.0_f64; crate::SCRATCH_LEN / 16];
        let mut offset = 0usize;
        while offset < n {
            let chunk = (n - offset).min(chunk_max);
            crate::with_scratch_mut(|scratch| {
                jni_get_double_region(env, flat_inputs, (offset * 16) as JSize, (chunk * 16) as JSize, scratch.as_mut_ptr());
            });
            crate::kruz_rank_reels_v18_fused_batch(chunk as u32);
            crate::with_scratch_mut(|scratch| {
                scores[..chunk].copy_from_slice(&scratch[..chunk]);
            });
            jni_set_double_region(env, out, offset as JSize, chunk as JSize, scores.as_ptr());
            offset += chunk;
        }
        out
    }
}

#[no_mangle]
pub extern "system" fn Java_com_kruz_app_core_KruzRustEngine_nativeScorePrefetchPriorityBatch(
    env: JniEnv,
    _cls: JClass,
    flat_inputs: JDoubleArray,
    count: i32,
) -> JDoubleArray {
    unsafe {
        if env.is_null() || flat_inputs.is_null() || count <= 0 {
            return jni_new_double_array(env, 0);
        }
        let arr_len = jni_get_array_len(env, flat_inputs).max(0) as usize;
        let n = (count as usize).min(arr_len / 5);
        let out = jni_new_double_array(env, n as JSize);
        if out.is_null() || n == 0 {
            return out;
        }
        let chunk_max = crate::SCRATCH_LEN / 5;
        let mut scores = [0.0_f64; crate::SCRATCH_LEN / 5];
        let mut offset = 0usize;
        while offset < n {
            let chunk = (n - offset).min(chunk_max);
            crate::with_scratch_mut(|scratch| {
                jni_get_double_region(env, flat_inputs, (offset * 5) as JSize, (chunk * 5) as JSize, scratch.as_mut_ptr());
            });
            crate::kruz_score_prefetch_priority_batch(chunk as u32);
            crate::with_scratch_mut(|scratch| {
                scores[..chunk].copy_from_slice(&scratch[..chunk]);
            });
            jni_set_double_region(env, out, offset as JSize, chunk as JSize, scores.as_ptr());
            offset += chunk;
        }
        out
    }
}
