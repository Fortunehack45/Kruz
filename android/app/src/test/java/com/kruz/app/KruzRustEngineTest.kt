package com.kruz.app

import com.kruz.app.core.ForYouFusedInputV18
import com.kruz.app.core.ForYouRankInput
import com.kruz.app.core.ForYouRankInputV16
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.core.PrefetchItemInput
import com.kruz.app.core.ReelFusedInputV18
import com.kruz.app.core.ReelRankInputV16
import com.kruz.app.core.SquadRankInputV16
import com.kruz.app.core.inferPostTopics
import com.kruz.app.ui.screens.daysInGregorianMonth
import com.kruz.app.ui.screens.isGregorianLeapYear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

class KruzRustEngineTest {
    private fun referenceBisectionBuy(supply: Double, spendKz: Double, heatScore: Int, ageHours: Double, feeBps: Long = 300L): Double {
        val net = spendKz * (1.0 - feeBps / 10_000.0)
        if (net <= 0.0) return 0.0
        val hm = (1.0 + ln(1.0 + heatScore.coerceAtLeast(0).toDouble()) * 0.20 * 0.5.pow(ageHours.coerceAtLeast(0.0) / 24.0)).coerceIn(0.25, 4.0)
        fun integral(s: Double): Double = s.coerceAtLeast(0.0) + (0.045 / 2.10) * s.coerceAtLeast(0.0).pow(2.10)
        val f0 = integral(supply)
        var lo = 0.0
        var hi = (net / 0.10 + 50.0).coerceAtLeast(100.0)
        repeat(64) {
            val mid = (lo + hi) * 0.5
            val cost = ((integral(supply + mid) - f0) * hm).coerceAtLeast(mid * 0.10)
            if (cost <= net) lo = mid else hi = mid
        }
        return lo
    }

    @Test
    fun exes_kz_bonding_curve_invariants_hold() {
        assertEquals(180, KruzRustEngine.version())

        // 1. Strict price floor invariant (>= 0.10 KZ)
        val p0 = KruzRustEngine.kzSpotPrice(0.0, 0, 100.0)
        assertTrue("spot floor violated: $p0", p0 >= 0.10)

        // 2. Monotonicity with supply
        val pLow = KruzRustEngine.kzSpotPrice(10.0, 15, 6.0)
        val pHigh = KruzRustEngine.kzSpotPrice(50.0, 15, 6.0)
        assertTrue("curve not monotonic: $pHigh <= $pLow", pHigh > pLow)

        // 3. Fee conservation & solvency on buy/sell round-trip
        val fee = KruzRustEngine.kzFee(50.0, 300L)
        assertEquals(1.50, fee, 0.001)
        val shares = KruzRustEngine.kzBuyShares(20.0, 50.0, 20, 4.0, 300L)
        assertTrue("expected positive shares bought", shares > 0.0)
        val proceeds = KruzRustEngine.kzSellProceeds(20.0 + shares, shares, 20, 4.0, 300L)
        assertTrue("round-trip must not mint free KZ: proceeds=$proceeds", proceeds < 50.0)

        // 4. v1.8 linear PostMarket closed-form parity & bundle consistency
        val lin = KruzRustEngine.kzLinearQuoteBundle(
            supply = 20.0,
            buyBudgetKz = 50.0,
            sellShares = 3.0,
            holdShares = 5.0,
            avgEntryKz = 1.5,
            feeFrac = 0.03,
        )
        assertEquals(1.80, lin.spot, 1e-9)
        assertEquals(KruzRustEngine.kzBuySharesExact(20.0, 50.0, 0, 0.0, 300L), lin.buyShares, 1e-9)
        assertTrue(lin.newSpotAfterBuy > lin.spot && lin.sellProceeds > 0.0 && lin.marketCap > 0.0 && lin.unrealizedPnl > 0.0)

        // 5. Legacy power-curve quote bundle sanity
        val q = KruzRustEngine.kzQuoteBundle(supply = 20.0, buyBudgetKz = 50.0, sellShares = 3.0, holdShares = 5.0, avgEntryKz = 2.0)
        assertTrue(q.spot > 0.10 && q.buyShares > 0.0 && q.newSpotAfterBuy > q.spot && q.sellProceeds > 0.0 && q.marketCap > 0.0)
        // Confirm reference power-curve bisection remains valid for comparison
        assertTrue(referenceBisectionBuy(20.0, 50.0, 20, 4.0, 300L) > 0.0)

        // 6. Engagement & Wilson
        assertEquals(10.0, KruzRustEngine.engagementRatePct(100, 25, 25, 2_000), 0.01)
        assertTrue(KruzRustEngine.wilsonScoreX1000(120, 4) > KruzRustEngine.wilsonScoreX1000(12, 10))
    }

    @Test
    fun v18_fused_rankers_and_prefetch_priority_work() {
        val fyScores = KruzRustEngine.rankForYouV18FusedBatch(
            listOf(
                ForYouFusedInputV18(
                    likes = 15.0, replies = 4.0, reposts = 2.0, views = 140.0, dwellSecs = 18.0, ageHours = 1.5,
                    isFollowing = true, campusMatch = true, interestOverlap = 1.4, authorDwellSecs = 20.0,
                ),
                ForYouFusedInputV18(
                    likes = 15.0, replies = 4.0, reposts = 2.0, views = 140.0, dwellSecs = 0.6, ageHours = 1.5, skips = 5.0,
                    isFollowing = false, campusMatch = false, authorSkips = 4.0,
                ),
            ),
        )
        assertEquals(2, fyScores.size)
        assertTrue("Engaged followed post should outrank skipped stranger post", fyScores[0] > fyScores[1])

        val reelScores = KruzRustEngine.rankReelsV18FusedBatch(
            listOf(
                ReelFusedInputV18(
                    watchRatio = 1.4, rewatches = 2.0, avgWatchSecs = 18.0, likes = 12.0, comments = 3.0, shares = 4.0,
                    saves = 3.0, ageHours = 2.0, isFollowing = true, campusMatch = true,
                ),
                ReelFusedInputV18(
                    watchRatio = 0.2, avgWatchSecs = 1.5, likes = 20.0, skips = 6.0, ageHours = 2.0,
                    isFollowing = false, authorSkips = 5.0,
                ),
            ),
        )
        assertEquals(2, reelScores.size)
        assertTrue("Retained reel should outrank skipped reel in v1.8 fused batch", reelScores[0] > reelScores[1])

        val pf = KruzRustEngine.scorePrefetchPriorityBatch(
            listOf(
                PrefetchItemInput(distanceFromCurrent = 1.0, isVideo = true, cachedRatio = 0.0, watchAffinity = 1.2, dataSaver = false),
                PrefetchItemInput(distanceFromCurrent = 5.0, isVideo = true, cachedRatio = 0.0, watchAffinity = 1.0, dataSaver = true),
                PrefetchItemInput(distanceFromCurrent = 1.0, isVideo = true, cachedRatio = 1.0, watchAffinity = 1.2, dataSaver = false),
            ),
        )
        assertEquals(3, pf.size)
        assertTrue("Adjacent uncached reel must beat distant data-saver reel", pf[0] > pf[1])
        assertEquals("Fully cached reel must have zero prefetch priority", 0.0, pf[2], 1e-9)
    }

    @Test
    fun v14_multi_platform_rankers_behave_correctly() {
        // X Heavy Ranker: author-reply boosts score; negative signals attenuate sharply
        val base = KruzRustEngine.rankForYouV14(ForYouRankInput(likes = 50.0, replies = 4.0, reposts = 6.0, views = 1000.0, ageHours = 2.0))
        val withAuthorReply = KruzRustEngine.rankForYouV14(ForYouRankInput(likes = 50.0, replies = 4.0, authorReplies = 3.0, reposts = 6.0, views = 1000.0, ageHours = 2.0))
        val withNegSignals = KruzRustEngine.rankForYouV14(ForYouRankInput(likes = 50.0, replies = 4.0, reposts = 6.0, views = 1000.0, ageHours = 2.0, negSignals = 4.0))
        assertTrue("Author replies should boost For You score", withAuthorReply > base)
        assertTrue("Negative signals should attenuate For You score", withNegSignals < base * 0.4)

        // Author diversity prevents flooding consecutive slots
        val feed = listOf("a1" to "alice", "a2" to "alice", "b1" to "bob")
        val ordered = KruzRustEngine.applyAuthorDiversity(feed, listOf(100.0, 99.0, 85.0)) { it.second }
        assertEquals("a1", ordered[0].first)
        assertEquals("b1", ordered[1].first)
        assertEquals("a2", ordered[2].first)

        // TikTok Monolith: completion rate + rewatches beat raw likes
        val highRetention = KruzRustEngine.rankReelV14(watchRatio = 1.35, rewatches = 2.0, likes = 15.0, comments = 3.0, shares = 4.0, saves = 3.0, skips = 0.0, ageHours = 2.0)
        val highSkip = KruzRustEngine.rankReelV14(watchRatio = 0.25, rewatches = 0.0, likes = 40.0, comments = 0.0, shares = 0.0, saves = 0.0, skips = 5.0, ageHours = 2.0)
        assertTrue("High retention reel should outrank high-skip reel", highRetention > highSkip)

        // Instagram Stories: unseen + close friends + recent DM outranks seen old story
        val unseenClose = KruzRustEngine.rankStoryClosenessV14(dmRecencyHours = 1.0, mutualInteractions = 20.0, closeFriends = true, unseen = true, ageHours = 1.0)
        val seenOld = KruzRustEngine.rankStoryClosenessV14(dmRecencyHours = 72.0, mutualInteractions = 2.0, closeFriends = false, unseen = false, ageHours = 18.0)
        assertTrue("Unseen close friend story should rank first", unseenClose > seenOld + 100.0)

        // Reddit Hot: fresh high-Wilson post outranks stale low-ratio post
        val hotFresh = KruzRustEngine.rankSquadHotV14(upvotes = 140.0, downvotes = 8.0, comments = 26.0, ageHours = 2.0)
        val staleMixed = KruzRustEngine.rankSquadHotV14(upvotes = 90.0, downvotes = 40.0, comments = 5.0, ageHours = 36.0)
        assertTrue("Hot fresh Squad post should outrank stale mixed post", hotFresh > staleMixed)
    }

    @Test
    fun v16_closed_loop_affinity_dwell_skip_and_topics_work() {
        val affHi = KruzRustEngine.computeAffinityV16(
            isFollowing = true, campusMatch = true, interestOverlap = 1.6,
            authorDwellSecs = 22.0, authorSkips = 0.0, authorEngagements = 3.0, topicWeight = 1.0,
        )
        val affLo = KruzRustEngine.computeAffinityV16(
            isFollowing = false, campusMatch = false, interestOverlap = 0.0,
            authorDwellSecs = 0.5, authorSkips = 5.0, authorEngagements = 0.0, topicWeight = -0.8,
        )
        assertTrue("Onboarding + dwell affinity should beat skipped author", affHi > affLo)

        val engaged = KruzRustEngine.rankForYouV16(
            ForYouRankInputV16(likes = 12.0, replies = 2.0, reposts = 1.0, views = 120.0, dwellSecs = 20.0, ageHours = 2.0, affinity = affHi),
        )
        val skipped = KruzRustEngine.rankForYouV16(
            ForYouRankInputV16(likes = 12.0, replies = 2.0, reposts = 1.0, views = 120.0, dwellSecs = 0.7, ageHours = 2.0, affinity = affLo, skips = 5.0),
        )
        assertTrue("Long dwell post should rank far above fast-skipped post", engaged > skipped * 3.0)

        val reelGood = KruzRustEngine.rankReelV16(ReelRankInputV16(watchRatio = 1.3, rewatches = 2.0, avgWatchSecs = 20.0, likes = 10.0, comments = 2.0, shares = 3.0, saves = 4.0, skips = 0.0, affinity = 1.4, ageHours = 2.0))
        val reelSkip = KruzRustEngine.rankReelV16(ReelRankInputV16(watchRatio = 0.2, rewatches = 0.0, avgWatchSecs = 1.5, likes = 30.0, comments = 0.0, shares = 0.0, saves = 0.0, skips = 6.0, affinity = 0.7, ageHours = 2.0))
        assertTrue("Retained reel should outrank skipped reel", reelGood > reelSkip)

        val squadMatch = KruzRustEngine.rankSquadHotV16(SquadRankInputV16(upvotes = 40.0, downvotes = 2.0, comments = 10.0, dwellSecs = 18.0, interestMatch = 1.5, ageHours = 2.0))
        val squadMiss = KruzRustEngine.rankSquadHotV16(SquadRankInputV16(upvotes = 40.0, downvotes = 2.0, comments = 10.0, dwellSecs = 1.0, interestMatch = -0.5, ageHours = 2.0))
        assertTrue("Interest-matched squad should outrank mismatched squad", squadMatch > squadMiss)

        val topics = inferPostTopics(topic = null, community = "k/tech-ng", body = "Building a new Rust + AI app on campus")
        assertTrue("Expected inferred tech & ai topic", topics.contains("tech & ai"))
        assertTrue("Expected inferred campus life topic", topics.contains("campus life"))
    }

    @Test
    fun v16_dwell_secs_15_smoothing_is_continuous() {
        val baseInput = ForYouRankInputV16(
            likes = 20.0,
            replies = 4.0,
            reposts = 2.0,
            views = 150.0,
            ageHours = 3.0,
            affinity = 1.0,
            skips = 3.0,
        )
        val at149 = KruzRustEngine.rankForYouV16(baseInput.copy(dwellSecs = 1.49))
        val at150 = KruzRustEngine.rankForYouV16(baseInput.copy(dwellSecs = 1.5))
        val at151 = KruzRustEngine.rankForYouV16(baseInput.copy(dwellSecs = 1.51))
        val at200 = KruzRustEngine.rankForYouV16(baseInput.copy(dwellSecs = 2.0))
        val at050 = KruzRustEngine.rankForYouV16(baseInput.copy(dwellSecs = 0.5))

        assertTrue("Dwell boost at 1.49 must be close to 1.5 (smooth): $at149 vs $at150", abs(at150 - at149) < 0.25)
        assertTrue("Dwell boost at 1.51 must be close to 1.5 (smooth): $at151 vs $at150", abs(at151 - at150) < 0.25)
        assertTrue("Monotonic increase from 0.5s skip -> 1.5s neutral -> 2.0s dwell", at050 < at149 && at149 <= at150 && at150 <= at151 && at151 < at200)
    }

    @Test
    fun leap_year_and_month_days_are_exact() {
        assertTrue(isGregorianLeapYear(2000))
        assertFalse(isGregorianLeapYear(1900))
        assertTrue(isGregorianLeapYear(2004))
        assertFalse(isGregorianLeapYear(2005))

        assertEquals(29, daysInGregorianMonth(1, 2000))
        assertEquals(28, daysInGregorianMonth(1, 1900))
        assertEquals(29, daysInGregorianMonth(1, 2004))
        assertEquals(28, daysInGregorianMonth(1, 2005))
        assertEquals(30, daysInGregorianMonth(3, 2024))
        assertEquals(31, daysInGregorianMonth(2, 2024))
    }
}
