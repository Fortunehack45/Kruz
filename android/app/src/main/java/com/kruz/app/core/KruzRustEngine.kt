package com.kruz.app.core

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt

@Immutable
data class KzQuoteBundle(
    val spot: Double,
    val buyShares: Double,
    val newSpotAfterBuy: Double,
    val sellProceeds: Double,
    val positionValue: Double,
    val unrealizedPnl: Double,
    val roiPct: Double,
    val marketCap: Double,
)

@Immutable
data class ForYouRankInput(
    val likes: Double,
    val replies: Double,
    val authorReplies: Double = 0.0,
    val reposts: Double,
    val quotes: Double = 0.0,
    val bookmarks: Double = 0.0,
    val views: Double,
    val dwellSecs: Double = 6.0,
    val kzVolume: Double = 0.0,
    val ageHours: Double,
    val affinity: Double = 1.0,
    val negSignals: Double = 0.0,
)

@Immutable
data class ForYouRankInputV16(
    val likes: Double,
    val replies: Double,
    val authorReplies: Double = 0.0,
    val reposts: Double,
    val quotes: Double = 0.0,
    val bookmarks: Double = 0.0,
    val views: Double,
    val dwellSecs: Double = 3.0,
    val kzVolume: Double = 0.0,
    val ageHours: Double,
    val affinity: Double = 1.0,
    val negSignals: Double = 0.0,
    val skips: Double = 0.0,
    val isFreshExplore: Boolean = false,
)

@Immutable
data class ReelRankInputV16(
    val watchRatio: Double,
    val rewatches: Double = 0.0,
    val avgWatchSecs: Double = 0.0,
    val likes: Double = 0.0,
    val comments: Double = 0.0,
    val shares: Double = 0.0,
    val saves: Double = 0.0,
    val skips: Double = 0.0,
    val affinity: Double = 1.0,
    val ageHours: Double = 1.0,
)

@Immutable
data class SquadRankInputV16(
    val upvotes: Double,
    val downvotes: Double,
    val comments: Double,
    val dwellSecs: Double = 0.0,
    val interestMatch: Double = 0.0,
    val ageHours: Double = 1.0,
)

@Immutable
data class ForYouFusedInputV18(
    val likes: Double,
    val replies: Double,
    val authorReplies: Double = 0.0,
    val reposts: Double,
    val quotes: Double = 0.0,
    val bookmarks: Double = 0.0,
    val views: Double,
    val dwellSecs: Double = 3.0,
    val kzVolume: Double = 0.0,
    val ageHours: Double,
    val negSignals: Double = 0.0,
    val skips: Double = 0.0,
    val isFreshExplore: Boolean = false,
    val isFollowing: Boolean = false,
    val campusMatch: Boolean = false,
    val interestOverlap: Double = 0.0,
    val authorDwellSecs: Double = 0.0,
    val authorSkips: Double = 0.0,
    val authorEngagements: Double = 0.0,
    val topicWeight: Double = 0.0,
)

@Immutable
data class ReelFusedInputV18(
    val watchRatio: Double,
    val rewatches: Double = 0.0,
    val avgWatchSecs: Double = 0.0,
    val likes: Double = 0.0,
    val comments: Double = 0.0,
    val shares: Double = 0.0,
    val saves: Double = 0.0,
    val skips: Double = 0.0,
    val ageHours: Double = 1.0,
    val isFollowing: Boolean = false,
    val campusMatch: Boolean = false,
    val interestOverlap: Double = 0.0,
    val authorDwellSecs: Double = 0.0,
    val authorSkips: Double = 0.0,
    val authorEngagements: Double = 0.0,
    val topicWeight: Double = 0.0,
)

@Immutable
data class PrefetchItemInput(
    val distanceFromCurrent: Double,
    val isVideo: Boolean,
    val cachedRatio: Double = 0.0,
    val watchAffinity: Double = 1.0,
    val dataSaver: Boolean = false,
)

/**
 * Native Rust Core Engine v1.6 bridge (`rust/kruz-core`).
 * Upgrades to NaN-safe Newton-Raphson bonding-curve solving, closed-loop affinity & dwell/skip
 * ranking across Pulse, Reels, Stories, and Squads, and JNI dispatch when `libkruz_core.so` is loaded.
 */
object KruzRustEngine {
    private const val KZ_BASE = 1.0
    private const val KZ_K = 0.045
    private const val KZ_K_DIV_21 = KZ_K / 2.10
    private const val KZ_FLOOR = 0.10
    private const val NEG_LN2_DIV_24 = -0.6931471805599453 / 24.0
    private const val DEFAULT_FEE_FRAC = 0.03

    val isNativeLoaded: Boolean = tryLoadNative()

    private fun tryLoadNative(): Boolean = try {
        System.loadLibrary("kruz_core")
        true
    } catch (_: Throwable) {
        try {
            val stream = KruzRustEngine::class.java.classLoader?.getResourceAsStream("native/kruz_core.dll")
            if (stream != null) {
                val tmp = kotlin.io.path.createTempFile("kruz_core_", ".dll").toFile()
                tmp.deleteOnExit()
                stream.use { input -> tmp.outputStream().use { out -> input.copyTo(out) } }
                System.load(tmp.absolutePath)
                true
            } else false
        } catch (_: Throwable) {
            false
        }
    }

    private external fun nativeEngineVersion(): Int
    private external fun nativeKzSpotPriceCents(supplyX100: Long, heatScore: Int, hoursX10: Int): Long
    private external fun nativeKzBuySharesX100(supplyX100: Long, spendCents: Long, heatScore: Int, hoursX10: Int, feeBps: Long): Long
    private external fun nativeKzSellProceedsCents(supplyX100: Long, sellSharesX100: Long, heatScore: Int, hoursX10: Int, feeBps: Long): Long
    private external fun nativeKzFeeCents(amountCents: Long, feeBps: Long): Long
    private external fun nativeRankPulseScore(likes: Int, reposts: Int, replies: Int, views: Int, ageMins: Int, boostTier: Int): Double
    private external fun nativeWilsonScoreX1000(upvotes: Int, downvotes: Int): Int
    private external fun nativeEngagementRateBps(likes: Int, replies: Int, reposts: Int, views: Int): Int
    private external fun nativeKzSpotPriceF64(supply: Double, heatScore: Double, ageHours: Double): Double
    private external fun nativeKzBuySharesF64(supply: Double, spendKz: Double, heatScore: Double, ageHours: Double, feeFrac: Double): Double
    private external fun nativeKzSellProceedsF64(supply: Double, sellShares: Double, heatScore: Double, ageHours: Double, feeFrac: Double): Double
    private external fun nativeRankForYouV14(
        likes: Double, replies: Double, authorReplies: Double, reposts: Double, quotes: Double,
        bookmarks: Double, views: Double, dwellSecs: Double, kzVolume: Double, ageHours: Double,
        affinity: Double, negSignals: Double,
    ): Double
    private external fun nativeRankReelV14(
        watchRatio: Double, rewatches: Double, likes: Double, comments: Double,
        shares: Double, saves: Double, skips: Double, ageHours: Double,
    ): Double
    private external fun nativeRankStoryClosenessV14(
        dmRecencyHours: Double, mutualInteractions: Double, closeFriendsFlag: Double,
        unseenFlag: Double, ageHours: Double,
    ): Double
    private external fun nativeRankSquadHotV14(upvotes: Double, downvotes: Double, comments: Double, ageHours: Double): Double
    private external fun nativeComputeAffinityV16(
        isFollowing: Double, campusMatch: Double, interestOverlap: Double,
        authorDwellSecs: Double, authorSkips: Double, authorEngagements: Double, topicWeight: Double,
    ): Double
    private external fun nativeRankForYouV16(
        likes: Double, replies: Double, authorReplies: Double, reposts: Double, quotes: Double,
        bookmarks: Double, views: Double, dwellSecs: Double, kzVolume: Double, ageHours: Double,
        affinity: Double, negSignals: Double, skips: Double, isFreshExplore: Double,
    ): Double
    private external fun nativeRankReelV16(
        watchRatio: Double, rewatches: Double, avgWatchSecs: Double, likes: Double,
        comments: Double, shares: Double, saves: Double, skips: Double, affinity: Double, ageHours: Double,
    ): Double
    private external fun nativeRankSquadHotV16(
        upvotes: Double, downvotes: Double, comments: Double, dwellSecs: Double,
        interestMatch: Double, ageHours: Double,
    ): Double
    private external fun nativeScratchCapacity(): Int
    private external fun nativeKzQuoteBundleArray(
        supply: Double, buyBudgetKz: Double, sellShares: Double, holdShares: Double, avgEntryKz: Double,
    ): DoubleArray
    private external fun nativeRankForYouV16Batch(flatInputs: DoubleArray, count: Int): DoubleArray
    private external fun nativeRankReelsV16Batch(flatInputs: DoubleArray, count: Int): DoubleArray
    private external fun nativeRankSquadsV16Batch(flatInputs: DoubleArray, count: Int): DoubleArray
    private external fun nativeRankStoriesBatch(flatInputs: DoubleArray, count: Int): DoubleArray
    private external fun nativeApplyAuthorDiversityIndices(
        scores: DoubleArray, authorHashes: LongArray, decay: Double, floor: Double,
    ): IntArray
    private external fun nativeKzLinearQuoteBundleArray(
        supply: Double, buyBudgetKz: Double, sellShares: Double, holdShares: Double, avgEntryKz: Double, feeFrac: Double,
    ): DoubleArray
    private external fun nativeRankForYouV18FusedBatch(flatInputs: DoubleArray, count: Int): DoubleArray
    private external fun nativeRankReelsV18FusedBatch(flatInputs: DoubleArray, count: Int): DoubleArray
    private external fun nativeScorePrefetchPriorityBatch(flatInputs: DoubleArray, count: Int): DoubleArray

    private fun hashAuthorFnv1a(s: String): Long {
        var h = 0xcbf29ce484222325uL
        for (ch in s) {
            h = h xor ch.code.toULong()
            h *= 0x100000001b3uL
        }
        return h.toLong()
    }

    private fun curvePrice(s: Double): Double {
        val x = if (s > 0.0) s else 0.0
        return KZ_BASE + KZ_K * x.pow(1.10)
    }

    private fun curveIntegral(s: Double): Double {
        val x = if (s > 0.0) s else 0.0
        if (x == 0.0) return 0.0
        val x11 = x.pow(1.10)
        return KZ_BASE * x + KZ_K_DIV_21 * (x * x11)
    }

    private fun heatMult(heatScore: Int, ageHours: Double): Double {
        val h = if (ageHours > 0.0) ageHours else 0.0
        val hs = if (heatScore > 0) heatScore.toDouble() else 0.0
        val decay = exp(h * NEG_LN2_DIV_24)
        return (1.0 + ln(1.0 + hs) * 0.20 * decay).coerceIn(0.25, 4.0)
    }

    private fun buySharesNewton(sharesSupply: Double, netSpend: Double, hm: Double): Double {
        if (netSpend <= 0.0) return 0.0
        val s0 = if (sharesSupply > 0.0) sharesSupply else 0.0
        val safeHm = if (hm > 0.25) hm else 0.25
        val targetDelta = netSpend / safeHm
        val target = curveIntegral(s0) + targetDelta
        var x = (s0 + targetDelta / curvePrice(s0)).coerceAtLeast(s0)
        val tol = 1e-11 * target.coerceAtLeast(1.0)
        repeat(10) {
            val x11 = if (x > 0.0) x.pow(1.10) else 0.0
            val fx = KZ_BASE * x + KZ_K_DIV_21 * (x * x11)
            val err = fx - target
            if (abs(err) <= tol) return@repeat
            val dfx = KZ_BASE + KZ_K * x11
            val next = (x - err / dfx).coerceAtLeast(s0)
            if (abs(next - x) <= 1e-12 * next.coerceAtLeast(1.0)) {
                x = next
                return@repeat
            }
            x = next
        }
        return (x - s0).coerceAtLeast(0.0).coerceAtMost(netSpend / KZ_FLOOR)
    }

    fun version(): Int = if (isNativeLoaded) nativeEngineVersion() else 180

    fun kzLinearQuoteBundle(
        supply: Double,
        buyBudgetKz: Double,
        sellShares: Double,
        holdShares: Double,
        avgEntryKz: Double,
        feeFrac: Double = DEFAULT_FEE_FRAC,
    ): KzQuoteBundle {
        if (isNativeLoaded) {
            val out = runCatching {
                nativeKzLinearQuoteBundleArray(supply, buyBudgetKz, sellShares, holdShares, avgEntryKz, feeFrac)
            }.getOrNull()
            if (out != null && out.size >= 8) {
                return KzQuoteBundle(
                    spot = out[0],
                    buyShares = out[1],
                    newSpotAfterBuy = out[2],
                    sellProceeds = out[3],
                    positionValue = out[4],
                    unrealizedPnl = out[5],
                    roiPct = out[6],
                    marketCap = out[7],
                )
            }
        }
        val s0 = if (supply.isFinite() && supply > 0.0) supply else 0.0
        val fee = (if (feeFrac.isFinite()) feeFrac else DEFAULT_FEE_FRAC).coerceIn(0.0, 1.0)
        val spot = (1.0 + 0.04 * s0).coerceAtLeast(KZ_FLOOR)
        val netSpend = (if (buyBudgetKz.isFinite() && buyBudgetKz > 0.0) buyBudgetKz else 0.0) * (1.0 - fee)
        val b = 1.0 + 0.04 * s0
        val buyShares = if (netSpend > 0.0) ((-b + sqrt(b * b + 0.08 * netSpend)) / 0.04).coerceAtLeast(0.0) else 0.0
        val newSpotAfterBuy = (1.0 + 0.04 * (s0 + buyShares)).coerceAtLeast(KZ_FLOOR)
        val qty = if (sellShares.isFinite()) sellShares.coerceIn(0.0, s0) else 0.0
        val nextS = (s0 - qty).coerceAtLeast(0.0)
        val grossSell = qty * (1.0 + 0.04 * nextS) + 0.02 * qty * qty
        val sellProceeds = (grossSell * (1.0 - fee)).coerceAtLeast(0.0)
        val hs = if (holdShares.isFinite() && holdShares > 0.0) holdShares else 0.0
        val avg = if (avgEntryKz.isFinite() && avgEntryKz > 0.0) avgEntryKz else 0.0
        val posVal = hs * spot
        val basis = hs * avg
        val pnl = posVal - basis
        val roiPct = if (basis > 1e-6) (pnl / basis) * 100.0 else 0.0
        return KzQuoteBundle(
            spot = spot,
            buyShares = buyShares,
            newSpotAfterBuy = newSpotAfterBuy,
            sellProceeds = sellProceeds,
            positionValue = posVal,
            unrealizedPnl = pnl,
            roiPct = roiPct,
            marketCap = s0 * spot,
        )
    }

    fun rankForYouV18FusedBatch(items: List<ForYouFusedInputV18>): List<Double> {
        if (items.isEmpty()) return emptyList()
        if (isNativeLoaded) {
            val n = items.size
            val flat = DoubleArray(n * 20)
            for (i in 0 until n) {
                val x = items[i]
                val b = i * 20
                flat[b] = x.likes
                flat[b + 1] = x.replies
                flat[b + 2] = x.authorReplies
                flat[b + 3] = x.reposts
                flat[b + 4] = x.quotes
                flat[b + 5] = x.bookmarks
                flat[b + 6] = x.views
                flat[b + 7] = x.dwellSecs
                flat[b + 8] = x.kzVolume
                flat[b + 9] = x.ageHours
                flat[b + 10] = x.negSignals
                flat[b + 11] = x.skips
                flat[b + 12] = if (x.isFreshExplore) 1.0 else 0.0
                flat[b + 13] = if (x.isFollowing) 1.0 else 0.0
                flat[b + 14] = if (x.campusMatch) 1.0 else 0.0
                flat[b + 15] = x.interestOverlap
                flat[b + 16] = x.authorDwellSecs
                flat[b + 17] = x.authorSkips
                flat[b + 18] = x.authorEngagements
                flat[b + 19] = x.topicWeight
            }
            val arr = runCatching { nativeRankForYouV18FusedBatch(flat, n) }.getOrNull()
            if (arr != null && arr.size == n) return arr.toList()
        }
        return items.map { x ->
            val aff = computeAffinityV16(
                isFollowing = x.isFollowing,
                campusMatch = x.campusMatch,
                interestOverlap = x.interestOverlap,
                authorDwellSecs = x.authorDwellSecs,
                authorSkips = x.authorSkips,
                authorEngagements = x.authorEngagements,
                topicWeight = x.topicWeight,
            )
            rankForYouV16(
                ForYouRankInputV16(
                    likes = x.likes,
                    replies = x.replies,
                    authorReplies = x.authorReplies,
                    reposts = x.reposts,
                    quotes = x.quotes,
                    bookmarks = x.bookmarks,
                    views = x.views,
                    dwellSecs = x.dwellSecs,
                    kzVolume = x.kzVolume,
                    ageHours = x.ageHours,
                    affinity = aff,
                    negSignals = x.negSignals,
                    skips = x.skips,
                    isFreshExplore = x.isFreshExplore,
                ),
            )
        }
    }

    fun rankReelsV18FusedBatch(items: List<ReelFusedInputV18>): List<Double> {
        if (items.isEmpty()) return emptyList()
        if (isNativeLoaded) {
            val n = items.size
            val flat = DoubleArray(n * 16)
            for (i in 0 until n) {
                val x = items[i]
                val b = i * 16
                flat[b] = x.watchRatio
                flat[b + 1] = x.rewatches
                flat[b + 2] = x.avgWatchSecs
                flat[b + 3] = x.likes
                flat[b + 4] = x.comments
                flat[b + 5] = x.shares
                flat[b + 6] = x.saves
                flat[b + 7] = x.skips
                flat[b + 8] = x.ageHours
                flat[b + 9] = if (x.isFollowing) 1.0 else 0.0
                flat[b + 10] = if (x.campusMatch) 1.0 else 0.0
                flat[b + 11] = x.interestOverlap
                flat[b + 12] = x.authorDwellSecs
                flat[b + 13] = x.authorSkips
                flat[b + 14] = x.authorEngagements
                flat[b + 15] = x.topicWeight
            }
            val arr = runCatching { nativeRankReelsV18FusedBatch(flat, n) }.getOrNull()
            if (arr != null && arr.size == n) return arr.toList()
        }
        return items.map { x ->
            val aff = computeAffinityV16(
                isFollowing = x.isFollowing,
                campusMatch = x.campusMatch,
                interestOverlap = x.interestOverlap,
                authorDwellSecs = x.authorDwellSecs,
                authorSkips = x.authorSkips,
                authorEngagements = x.authorEngagements,
                topicWeight = x.topicWeight,
            )
            rankReelV16(
                ReelRankInputV16(
                    watchRatio = x.watchRatio,
                    rewatches = x.rewatches,
                    avgWatchSecs = x.avgWatchSecs,
                    likes = x.likes,
                    comments = x.comments,
                    shares = x.shares,
                    saves = x.saves,
                    skips = x.skips,
                    affinity = aff,
                    ageHours = x.ageHours,
                ),
            )
        }
    }

    fun scorePrefetchPriorityBatch(items: List<PrefetchItemInput>): DoubleArray {
        if (items.isEmpty()) return DoubleArray(0)
        val n = items.size
        if (isNativeLoaded) {
            val flat = DoubleArray(n * 5)
            for (i in 0 until n) {
                val x = items[i]
                val b = i * 5
                flat[b] = x.distanceFromCurrent
                flat[b + 1] = if (x.isVideo) 1.0 else 0.0
                flat[b + 2] = x.cachedRatio
                flat[b + 3] = x.watchAffinity
                flat[b + 4] = if (x.dataSaver) 1.0 else 0.0
            }
            val arr = runCatching { nativeScorePrefetchPriorityBatch(flat, n) }.getOrNull()
            if (arr != null && arr.size == n) return arr
        }
        return DoubleArray(n) { i ->
            val x = items[i]
            val cached = if (x.cachedRatio.isFinite()) x.cachedRatio.coerceIn(0.0, 1.0) else 0.0
            if (cached >= 0.99) 0.0
            else {
                val dist = if (x.distanceFromCurrent.isFinite() && x.distanceFromCurrent > 0.0) x.distanceFromCurrent else 0.0
                val aff = (if (x.watchAffinity.isFinite()) x.watchAffinity else 1.0).coerceIn(0.15, 2.2)
                val distW = 100.0 / (1.0 + dist * 1.65)
                val videoBoost = if (x.isVideo) 1.45 else 0.85
                val saverMult = if (x.dataSaver && dist > 1.5) 0.25 else 1.0
                (distW * videoBoost * (1.0 - cached) * saverMult * (0.7 + aff * 0.3)).coerceAtLeast(0.0)
            }
        }
    }

    fun kzSpotPrice(sharesSupply: Double, heatScore: Int, ageHours: Double): Double {
        val s = if (sharesSupply.isFinite() && sharesSupply > 0.0) sharesSupply else 0.0
        val spot = (1.0 + 0.04 * s).coerceAtLeast(KZ_FLOOR)
        return (spot * 100.0).roundToLong() / 100.0
    }

    fun kzBuyShares(sharesSupply: Double, spendKz: Double, heatScore: Int, ageHours: Double, feeBps: Long = 300L): Double {
        return floor(kzBuySharesExact(sharesSupply, spendKz, heatScore, ageHours, feeBps) * 100.0) / 100.0
    }

    fun kzBuySharesExact(sharesSupply: Double, spendKz: Double, heatScore: Int, ageHours: Double, feeBps: Long = 300L): Double {
        val feeFrac = (feeBps.toDouble() / 10_000.0).coerceIn(0.0, 1.0)
        val s = if (sharesSupply.isFinite() && sharesSupply > 0.0) sharesSupply else 0.0
        val spend = if (spendKz.isFinite() && spendKz > 0.0) spendKz else 0.0
        val net = spend * (1.0 - feeFrac)
        if (net <= 0.0) return 0.0
        val b = 1.0 + 0.04 * s
        return ((-b + kotlin.math.sqrt(b * b + 0.08 * net)) / 0.04).coerceAtLeast(0.0)
    }

    fun kzSellProceeds(sharesSupply: Double, sellShares: Double, heatScore: Int, ageHours: Double, feeBps: Long = 300L): Double {
        val feeFrac = (feeBps.toDouble() / 10_000.0).coerceIn(0.0, 1.0)
        val s0 = if (sharesSupply.isFinite() && sharesSupply > 0.0) sharesSupply else 0.0
        val qty = if (sellShares.isFinite()) sellShares.coerceIn(0.0, s0) else 0.0
        if (qty <= 0.0) return 0.0
        val nextS = (s0 - qty).coerceAtLeast(0.0)
        val gross = qty * (1.0 + 0.04 * nextS) + 0.02 * qty * qty
        return (gross * (1.0 - feeFrac) * 100.0).roundToLong() / 100.0
    }

    fun kzQuoteBundle(
        supply: Double,
        buyBudgetKz: Double,
        sellShares: Double,
        holdShares: Double,
        avgEntryKz: Double,
    ): KzQuoteBundle {
        if (isNativeLoaded) {
            val out = runCatching {
                nativeKzQuoteBundleArray(supply, buyBudgetKz, sellShares, holdShares, avgEntryKz)
            }.getOrNull()
            if (out != null && out.size >= 8) {
                return KzQuoteBundle(
                    spot = out[0],
                    buyShares = out[1],
                    newSpotAfterBuy = out[2],
                    sellProceeds = out[3],
                    positionValue = out[4],
                    unrealizedPnl = out[5],
                    roiPct = out[6],
                    marketCap = out[7],
                )
            }
        }
        val s0 = supply.coerceAtLeast(0.0)
        val hm = heatMult(20, 4.0)
        val spot = (curvePrice(s0) * hm).coerceAtLeast(KZ_FLOOR)
        val buyShares = buySharesNewton(s0, buyBudgetKz.coerceAtLeast(0.0) * (1.0 - DEFAULT_FEE_FRAC), hm)
        val newSpotAfterBuy = (curvePrice(s0 + buyShares) * hm).coerceAtLeast(KZ_FLOOR)
        val qty = sellShares.coerceIn(0.0, s0)
        val sellProceeds = if (qty > 0.0) {
            ((curveIntegral(s0) - curveIntegral(s0 - qty)) * hm).coerceAtLeast(qty * KZ_FLOOR) * (1.0 - DEFAULT_FEE_FRAC)
        } else 0.0
        val posVal = holdShares.coerceAtLeast(0.0) * spot
        val basis = holdShares.coerceAtLeast(0.0) * avgEntryKz.coerceAtLeast(0.0)
        val pnl = posVal - basis
        val roiPct = if (basis > 1e-6) (pnl / basis) * 100.0 else 0.0
        return KzQuoteBundle(
            spot = spot,
            buyShares = buyShares,
            newSpotAfterBuy = newSpotAfterBuy,
            sellProceeds = sellProceeds,
            positionValue = posVal,
            unrealizedPnl = pnl,
            roiPct = roiPct,
            marketCap = s0 * spot,
        )
    }

    fun kzFee(amountKz: Double, feeBps: Long = 300L): Double {
        if (isNativeLoaded) return nativeKzFeeCents((amountKz * 100.0).roundToLong().coerceAtLeast(0L), feeBps) / 100.0
        return ((amountKz.coerceAtLeast(0.0) * feeBps / 10_000.0) * 100.0).roundToLong() / 100.0
    }

    fun engagementRatePct(likes: Int, replies: Int, reposts: Int, views: Int): Double {
        val bps = if (isNativeLoaded) {
            nativeEngagementRateBps(likes, replies, reposts, views)
        } else {
            val weighted = likes.toLong() + replies.toLong() * 2L + reposts.toLong() * 2L
            ((weighted * 10_000L) / views.coerceAtLeast(1).toLong()).coerceIn(0L, 10_000L).toInt()
        }
        return bps / 100.0
    }

    fun wilsonScoreX1000(upvotes: Int, downvotes: Int): Int {
        if (isNativeLoaded) return nativeWilsonScoreX1000(upvotes, downvotes)
        val n = (upvotes + downvotes).toDouble()
        if (n <= 0.0) return 0
        val z = 1.96
        val z2 = z * z
        val phat = upvotes / n
        val num = phat + z2 / (2.0 * n) - z * sqrt((phat * (1.0 - phat) + z2 / (4.0 * n)) / n)
        val den = 1.0 + z2 / n
        return ((num / den).coerceIn(0.0, 1.0) * 1000.0).roundToInt()
    }

    fun formatKz(v: Double): String = String.format("%,.2f", v)

    /** X Heavy Ranker inspired "For You" Pulse scorer (v1.4). */
    fun rankForYouV14(x: ForYouRankInput): Double {
        if (isNativeLoaded) {
            return nativeRankForYouV14(
                x.likes, x.replies, x.authorReplies, x.reposts, x.quotes, x.bookmarks,
                x.views, x.dwellSecs, x.kzVolume, x.ageHours, x.affinity, x.negSignals,
            )
        }
        val pos = x.likes.coerceAtLeast(0.0) * 1.0 +
            x.replies.coerceAtLeast(0.0) * 6.5 +
            x.authorReplies.coerceAtLeast(0.0) * 15.0 +
            x.reposts.coerceAtLeast(0.0) * 4.5 +
            x.quotes.coerceAtLeast(0.0) * 6.0 +
            x.bookmarks.coerceAtLeast(0.0) * 5.0 +
            (x.dwellSecs.coerceAtLeast(0.0) / 10.0).coerceAtMost(8.0) * 2.2 +
            ln(1.0 + x.kzVolume.coerceAtLeast(0.0)) * 3.8
        val prior = ln(1.0 + x.views.coerceAtLeast(0.0)) * 0.9
        val negAtten = exp(-x.negSignals.coerceAtLeast(0.0) * 0.45).coerceAtLeast(0.05)
        val affMult = (0.65 + x.affinity.coerceIn(0.0, 2.0) * 0.65).coerceIn(0.65, 1.95)
        val gravity = (x.ageHours.coerceAtLeast(0.0) + 1.8).pow(1.32)
        return ((pos + prior) * affMult * negAtten) / gravity
    }

    fun rankForYouBatch(items: List<ForYouRankInput>): List<Double> = items.map(::rankForYouV14)

    /** v1.6 closed-loop affinity scorer combining follows, campus, onboarding interests, dwell, skips & topic weights. */
    fun computeAffinityV16(
        isFollowing: Boolean,
        campusMatch: Boolean,
        interestOverlap: Double,
        authorDwellSecs: Double,
        authorSkips: Double,
        authorEngagements: Double,
        topicWeight: Double,
    ): Double {
        val f = if (isFollowing) 1.0 else 0.0
        val c = if (campusMatch) 1.0 else 0.0
        if (isNativeLoaded) {
            return nativeComputeAffinityV16(f, c, interestOverlap, authorDwellSecs, authorSkips, authorEngagements, topicWeight)
        }
        val raw = 0.70 +
            0.45 * f +
            0.25 * c +
            0.36 * (if (interestOverlap.isFinite()) interestOverlap else 0.0).coerceIn(0.0, 2.5) +
            ln(1.0 + (if (authorDwellSecs.isFinite() && authorDwellSecs > 0.0) authorDwellSecs else 0.0) / 6.0) * 0.28 +
            ln(1.0 + (if (authorEngagements.isFinite() && authorEngagements > 0.0) authorEngagements else 0.0)) * 0.22 +
            (if (topicWeight.isFinite()) topicWeight else 0.0).coerceIn(-1.5, 2.5) * 0.28 -
            ((if (authorSkips.isFinite() && authorSkips > 0.0) authorSkips else 0.0) * 0.14).coerceAtMost(0.65)
        return (if (raw.isFinite()) raw else 0.70).coerceIn(0.15, 2.20)
    }

    /** v1.6 For You Pulse scorer (dwell boost vs fast-skip penalty, engagement rate, cold-start lift). */
    fun rankForYouV16(x: ForYouRankInputV16): Double {
        val expFlag = if (x.isFreshExplore) 1.0 else 0.0
        if (isNativeLoaded) {
            return nativeRankForYouV16(
                x.likes, x.replies, x.authorReplies, x.reposts, x.quotes, x.bookmarks,
                x.views, x.dwellSecs, x.kzVolume, x.ageHours, x.affinity, x.negSignals, x.skips, expFlag,
            )
        }
        val l = if (x.likes.isFinite() && x.likes > 0.0) x.likes else 0.0
        val rl = if (x.replies.isFinite() && x.replies > 0.0) x.replies else 0.0
        val ar = if (x.authorReplies.isFinite() && x.authorReplies > 0.0) x.authorReplies else 0.0
        val rp = if (x.reposts.isFinite() && x.reposts > 0.0) x.reposts else 0.0
        val q = if (x.quotes.isFinite() && x.quotes > 0.0) x.quotes else 0.0
        val bm = if (x.bookmarks.isFinite() && x.bookmarks > 0.0) x.bookmarks else 0.0
        val v = if (x.views.isFinite() && x.views > 0.0) x.views else 0.0
        val dw = if (x.dwellSecs.isFinite() && x.dwellSecs > 0.0) x.dwellSecs else 0.0
        val kz = if (x.kzVolume.isFinite() && x.kzVolume > 0.0) x.kzVolume else 0.0
        val age = if (x.ageHours.isFinite() && x.ageHours > 0.0) x.ageHours else 0.0
        val aff = (if (x.affinity.isFinite()) x.affinity else 0.0).coerceIn(0.15, 2.20)
        val neg = if (x.negSignals.isFinite() && x.negSignals > 0.0) x.negSignals else 0.0
        val sk = if (x.skips.isFinite() && x.skips > 0.0) x.skips else 0.0

        val pos = l + rl * 6.5 + ar * 15.0 + rp * 4.5 + q * 6.0 + bm * 5.0 + ln(1.0 + kz) * 3.8
        val dwellBoost = when {
            dw >= 1.5 -> ((dw - 1.5) / 8.0).coerceAtMost(10.0) * 3.2
            dw < 1.5 && sk > 0.0 -> -(sk * 2.2 * ((1.5 - dw) / 1.5)).coerceAtMost(6.0)
            else -> 0.0
        }
        val engRate = (l + rl * 2.0 + rp * 2.0 + bm * 2.0) / v.coerceAtLeast(25.0)
        val engRateBonus = engRate.coerceAtMost(0.45) * 18.0
        val exploreLift = if (x.isFreshExplore && v < 50.0 && age < 6.0) 4.5 * (1.0 - v / 50.0) else 0.0
        val prior = ln(1.0 + v) * 0.85
        val affMult = (0.40 + aff * 0.78).coerceIn(0.35, 2.15)
        val negAtten = exp(-(neg * 0.45 + sk * 0.22)).coerceAtLeast(0.04)
        val gravity = (age + 1.6).pow(1.30)
        val num = (pos + dwellBoost + engRateBonus + exploreLift + prior).coerceAtLeast(0.01)
        return ((num * affMult * negAtten) / gravity).coerceAtLeast(0.0)
    }

    fun rankForYouV16Batch(items: List<ForYouRankInputV16>): List<Double> {
        if (items.isEmpty()) return emptyList()
        if (isNativeLoaded) {
            val n = items.size
            val flat = DoubleArray(n * 14)
            for (i in 0 until n) {
                val x = items[i]
                val b = i * 14
                flat[b] = x.likes
                flat[b + 1] = x.replies
                flat[b + 2] = x.authorReplies
                flat[b + 3] = x.reposts
                flat[b + 4] = x.quotes
                flat[b + 5] = x.bookmarks
                flat[b + 6] = x.views
                flat[b + 7] = x.dwellSecs
                flat[b + 8] = x.kzVolume
                flat[b + 9] = x.ageHours
                flat[b + 10] = x.affinity
                flat[b + 11] = x.negSignals
                flat[b + 12] = x.skips
                flat[b + 13] = if (x.isFreshExplore) 1.0 else 0.0
            }
            val arr = runCatching { nativeRankForYouV16Batch(flat, n) }.getOrNull()
            if (arr != null && arr.size == n) return arr.toList()
        }
        return items.map(::rankForYouV16)
    }

    fun rankReelsV16Batch(items: List<ReelRankInputV16>): List<Double> {
        if (items.isEmpty()) return emptyList()
        if (isNativeLoaded) {
            val n = items.size
            val flat = DoubleArray(n * 10)
            for (i in 0 until n) {
                val x = items[i]
                val b = i * 10
                flat[b] = x.watchRatio
                flat[b + 1] = x.rewatches
                flat[b + 2] = x.avgWatchSecs
                flat[b + 3] = x.likes
                flat[b + 4] = x.comments
                flat[b + 5] = x.shares
                flat[b + 6] = x.saves
                flat[b + 7] = x.skips
                flat[b + 8] = x.affinity
                flat[b + 9] = x.ageHours
            }
            val arr = runCatching { nativeRankReelsV16Batch(flat, n) }.getOrNull()
            if (arr != null && arr.size == n) return arr.toList()
        }
        return items.map(::rankReelV16)
    }

    fun rankSquadsV16Batch(items: List<SquadRankInputV16>): List<Double> {
        if (items.isEmpty()) return emptyList()
        if (isNativeLoaded) {
            val n = items.size
            val flat = DoubleArray(n * 6)
            for (i in 0 until n) {
                val x = items[i]
                val b = i * 6
                flat[b] = x.upvotes
                flat[b + 1] = x.downvotes
                flat[b + 2] = x.comments
                flat[b + 3] = x.dwellSecs
                flat[b + 4] = x.interestMatch
                flat[b + 5] = x.ageHours
            }
            val arr = runCatching { nativeRankSquadsV16Batch(flat, n) }.getOrNull()
            if (arr != null && arr.size == n) return arr.toList()
        }
        return items.map(::rankSquadHotV16)
    }

    fun rankStoriesBatch(
        dmRecencyHours: DoubleArray,
        mutualInteractions: DoubleArray,
        closeFriends: BooleanArray,
        unseen: BooleanArray,
        ageHours: DoubleArray,
    ): DoubleArray {
        val n = minOf(dmRecencyHours.size, mutualInteractions.size, closeFriends.size, unseen.size, ageHours.size)
        if (n == 0) return DoubleArray(0)
        if (isNativeLoaded) {
            val flat = DoubleArray(n * 5)
            for (i in 0 until n) {
                val b = i * 5
                flat[b] = dmRecencyHours[i]
                flat[b + 1] = mutualInteractions[i]
                flat[b + 2] = if (closeFriends[i]) 1.0 else 0.0
                flat[b + 3] = if (unseen[i]) 1.0 else 0.0
                flat[b + 4] = ageHours[i]
            }
            val arr = runCatching { nativeRankStoriesBatch(flat, n) }.getOrNull()
            if (arr != null && arr.size == n) return arr
        }
        return DoubleArray(n) { i ->
            rankStoryClosenessV14(dmRecencyHours[i], mutualInteractions[i], closeFriends[i], unseen[i], ageHours[i])
        }
    }

    /** v1.6 TikTok-style Reel scorer (watch ratio, rewatches, avg watch secs, affinity - skips). */
    fun rankReelV16(x: ReelRankInputV16): Double {
        if (isNativeLoaded) {
            return nativeRankReelV16(
                x.watchRatio, x.rewatches, x.avgWatchSecs, x.likes,
                x.comments, x.shares, x.saves, x.skips, x.affinity, x.ageHours,
            )
        }
        val wr = (if (x.watchRatio.isFinite() && x.watchRatio > 0.0) x.watchRatio else 0.0).coerceIn(0.0, 3.0)
        val rw = if (x.rewatches.isFinite() && x.rewatches > 0.0) x.rewatches else 0.0
        val aw = if (x.avgWatchSecs.isFinite() && x.avgWatchSecs > 0.0) x.avgWatchSecs else 0.0
        val l = if (x.likes.isFinite() && x.likes > 0.0) x.likes else 0.0
        val c = if (x.comments.isFinite() && x.comments > 0.0) x.comments else 0.0
        val sh = if (x.shares.isFinite() && x.shares > 0.0) x.shares else 0.0
        val sv = if (x.saves.isFinite() && x.saves > 0.0) x.saves else 0.0
        val sk = if (x.skips.isFinite() && x.skips > 0.0) x.skips else 0.0
        val aff = (if (x.affinity.isFinite()) x.affinity else 0.0).coerceIn(0.15, 2.20)
        val age = if (x.ageHours.isFinite() && x.ageHours > 0.0) x.ageHours else 0.0
        val completion = wr * 44.0 + rw * 20.0 + ln(1.0 + aw) * 6.5
        val social = l * 1.1 + c * 4.5 + sh * 8.0 + sv * 6.0
        val affMult = (0.45 + aff * 0.72).coerceIn(0.45, 2.05)
        val base = (completion + social - sk * 10.5).coerceAtLeast(0.05)
        return ((base * affMult) / (age + 1.8).pow(1.16)).coerceAtLeast(0.0)
    }

    /** v1.6 Reddit-style Squad Hot scorer (+ dwell & interest match). */
    fun rankSquadHotV16(x: SquadRankInputV16): Double {
        if (isNativeLoaded) {
            return nativeRankSquadHotV16(x.upvotes, x.downvotes, x.comments, x.dwellSecs, x.interestMatch, x.ageHours)
        }
        val base = rankSquadHotV14(x.upvotes, x.downvotes, x.comments, x.ageHours)
        val dw = if (x.dwellSecs.isFinite() && x.dwellSecs > 0.0) x.dwellSecs else 0.0
        val im = (if (x.interestMatch.isFinite()) x.interestMatch else 0.0).coerceIn(-1.0, 2.0)
        return base + (dw / 12.0).coerceAtMost(4.0) * 0.75 + im * 1.45
    }

    /** Author diversity decay so one author cannot monopolize consecutive feed slots (JNI O(n log n) accelerated). */
    fun <T> applyAuthorDiversity(
        items: List<T>,
        scores: List<Double>,
        decayFactor: Double = 0.62,
        floor: Double = 0.25,
        authorKey: (T) -> String,
    ): List<T> {
        val n = items.size
        if (n <= 1) return items
        if (isNativeLoaded && n <= 1024) {
            val sArr = DoubleArray(n) { scores.getOrElse(it) { 0.0 } }
            val hArr = LongArray(n) { hashAuthorFnv1a(authorKey(items[it])) }
            val idxs = runCatching { nativeApplyAuthorDiversityIndices(sArr, hArr, decayFactor, floor) }.getOrNull()
            if (idxs != null && idxs.size == n) {
                return List(n) { items[idxs[it]] }
            }
        }
        val seen = HashMap<String, Int>(n * 2)
        val order = items.indices.sortedWith(compareByDescending<Int> { scores.getOrElse(it) { 0.0 } }.thenBy { it })
        val adjusted = DoubleArray(n)
        for (idx in order) {
            val key = authorKey(items[idx])
            val count = seen[key] ?: 0
            seen[key] = count + 1
            val mult = decayFactor.pow(count).coerceAtLeast(floor)
            adjusted[idx] = scores.getOrElse(idx) { 0.0 } * mult
        }
        return items.indices
            .sortedWith(compareByDescending<Int> { adjusted[it] }.thenBy { it })
            .map { items[it] }
    }

    /** TikTok Monolith inspired Reel scorer (completion & rewatches dominate). */
    fun rankReelV14(
        watchRatio: Double,
        rewatches: Double,
        likes: Double,
        comments: Double,
        shares: Double,
        saves: Double,
        skips: Double,
        ageHours: Double,
    ): Double {
        val completion = watchRatio.coerceIn(0.0, 3.0) * 42.0 + rewatches.coerceAtLeast(0.0) * 18.0
        val social = likes.coerceAtLeast(0.0) * 1.1 +
            comments.coerceAtLeast(0.0) * 4.5 +
            shares.coerceAtLeast(0.0) * 7.5 +
            saves.coerceAtLeast(0.0) * 5.8
        val base = (completion + social - skips.coerceAtLeast(0.0) * 9.0).coerceAtLeast(0.05)
        return base / (ageHours.coerceAtLeast(0.0) + 2.0).pow(1.18)
    }

    /** Instagram Stories closeness scorer (unseen + close friends + DM recency). */
    fun rankStoryClosenessV14(
        dmRecencyHours: Double,
        mutualInteractions: Double,
        closeFriends: Boolean,
        unseen: Boolean,
        ageHours: Double,
    ): Double {
        val unseenBoost = if (unseen) 100.0 else 0.0
        val cfBoost = if (closeFriends) 18.0 else 0.0
        val dmScore = 32.0 * exp(-dmRecencyHours.coerceAtLeast(0.0) / 36.0)
        val mutualScore = ln(1.0 + mutualInteractions.coerceAtLeast(0.0)) * 9.0
        val freshness = 14.0 * exp(-ageHours.coerceAtLeast(0.0) / 12.0)
        return unseenBoost + cfBoost + dmScore + mutualScore + freshness
    }

    /** Reddit Hot + Wilson 95% lower-bound hybrid scorer for Squad communities. */
    fun rankSquadHotV14(upvotes: Double, downvotes: Double, comments: Double, ageHours: Double): Double {
        val net = upvotes - downvotes
        val order = kotlin.math.log10(abs(net).coerceAtLeast(1.0))
        val sign = when {
            net > 0.0 -> 1.0
            net < 0.0 -> -1.0
            else -> 0.0
        }
        val n = (upvotes.coerceAtLeast(0.0) + downvotes.coerceAtLeast(0.0)).coerceAtLeast(0.0)
        val wilson = if (n > 0.0) {
            val z = 1.96
            val z2 = z * z
            val phat = upvotes.coerceAtLeast(0.0) / n
            val num = phat + z2 / (2.0 * n) - z * sqrt((phat * (1.0 - phat) + z2 / (4.0 * n)) / n)
            val den = 1.0 + z2 / n
            (num / den).coerceIn(0.0, 1.0)
        } else 0.0
        return (sign * order * 3.0) + (wilson * 4.5) + ln(1.0 + comments.coerceAtLeast(0.0)) * 0.85 - (ageHours.coerceAtLeast(0.0) / 12.5) * 2.2
    }
}
