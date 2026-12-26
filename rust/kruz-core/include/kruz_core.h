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

#ifdef __cplusplus
}
#endif

#endif // KRUZ_CORE_H
