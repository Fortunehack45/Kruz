#ifndef KRUZ_CORE_H
#define KRUZ_CORE_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

uint32_t kruz_engine_version(void);
uint64_t kruz_kz_spot_price_cents(uint64_t supply_x100, uint32_t heat_score, uint32_t hours_x10);
uint64_t kruz_kz_buy_shares_x100(
    uint64_t supply_x100,
    uint64_t spend_cents,
    uint32_t heat_score,
    uint32_t hours_x10,
    uint64_t fee_bps
);
uint64_t kruz_kz_sell_proceeds_cents(
    uint64_t supply_x100,
    uint64_t sell_shares_x100,
    uint32_t heat_score,
    uint32_t hours_x10,
    uint64_t fee_bps
);
uint64_t kruz_kz_fee_cents(uint64_t amount_cents, uint64_t fee_bps);
double kruz_rank_pulse_score(
    uint32_t likes,
    uint32_t reposts,
    uint32_t replies,
    uint32_t views,
    uint32_t age_mins,
    uint32_t boost_tier
);
uint32_t kruz_wilson_score_x1000(uint32_t upvotes, uint32_t downvotes);
uint32_t kruz_engagement_rate_bps(uint32_t likes, uint32_t replies, uint32_t reposts, uint32_t views);

/* v1.3 zero-BigInt f64 & scratch-buffer batch exports */
double* kruz_scratch_f64_ptr(void);
double kruz_kz_spot_price_f64(double supply, double heat_score, double age_hours);
double kruz_kz_buy_shares_f64(double supply, double spend_kz, double heat_score, double age_hours, double fee_frac);
double kruz_kz_sell_proceeds_f64(double supply, double sell_shares, double heat_score, double age_hours, double fee_frac);
uint32_t kruz_kz_quote_bundle(double supply, double buy_budget_kz, double sell_shares, double hold_shares, double avg_entry_kz);
uint32_t kruz_rank_pulse_batch(uint32_t count);

/* v1.4 / v1.5 ranking engines & 1024-slot batch exports */
double kruz_rank_for_you_v14(
    double likes, double replies, double author_replies, double reposts,
    double quotes, double bookmarks, double views, double dwell_secs,
    double kz_volume, double age_hours, double affinity, double neg_signals
);
uint32_t kruz_rank_for_you_batch(uint32_t count);
double kruz_rank_reel_v14(
    double watch_ratio, double rewatches, double likes, double comments,
    double shares, double saves, double skips, double age_hours
);
uint32_t kruz_rank_reels_batch(uint32_t count);
double kruz_rank_story_closeness_v14(
    double dm_recency_hours, double mutual_interactions,
    double close_friends_flag, double unseen_flag, double age_hours
);
uint32_t kruz_rank_stories_batch(uint32_t count);
double kruz_rank_squad_hot_v14(
    double upvotes, double downvotes, double comments, double age_hours
);
uint32_t kruz_rank_squads_batch(uint32_t count);

/* v1.6 closed-loop affinity, dwell/skip ranking & zero-alloc diversity (4096-slot scratch) */
double kruz_compute_affinity_v16(
    double is_following, double campus_match, double interest_overlap,
    double author_dwell_secs, double author_skips, double author_engagements, double topic_weight
);
double kruz_rank_for_you_v16(
    double likes, double replies, double author_replies, double reposts,
    double quotes, double bookmarks, double views, double dwell_secs,
    double kz_volume, double age_hours, double affinity, double neg_signals,
    double skips, double is_fresh_explore
);
uint32_t kruz_rank_for_you_v16_batch(uint32_t count);
double kruz_rank_reel_v16(
    double watch_ratio, double rewatches, double avg_watch_secs, double likes,
    double comments, double shares, double saves, double skips, double affinity, double age_hours
);
uint32_t kruz_rank_reels_v16_batch(uint32_t count);
double kruz_rank_squad_hot_v16(
    double upvotes, double downvotes, double comments, double dwell_secs,
    double interest_match, double age_hours
);
uint32_t kruz_rank_squads_v16_batch(uint32_t count);
uint32_t kruz_apply_author_diversity_indices(uint32_t count, double decay, double floor);

/* v1.7/v1.8 scratch capacity helper (16384 slots = 128 KB) + O(n log n) 1024-item diversity */
uint32_t kruz_scratch_capacity(void);

/* v1.8 exact linear Exes quote bundle, fused affinity+ranking batches & media prefetch scheduler */
uint32_t kruz_kz_linear_quote_bundle(
    double supply, double buy_budget_kz, double sell_shares,
    double hold_shares, double avg_entry_kz, double fee_frac
);
uint32_t kruz_compute_affinity_v16_batch(uint32_t count);
uint32_t kruz_rank_for_you_v18_fused_batch(uint32_t count);
uint32_t kruz_rank_reels_v18_fused_batch(uint32_t count);
uint32_t kruz_score_prefetch_priority_batch(uint32_t count);

#ifdef __cplusplus
}
#endif

#endif // KRUZ_CORE_H
