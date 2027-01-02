package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.InspirationTrendItem
import com.kruz.app.model.MonetizationStatusModel
import com.kruz.app.model.PostDraftItem
import com.kruz.app.model.PostMarketAssetItem
import com.kruz.app.model.PostMediaItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.ReelCardItem
import com.kruz.app.model.ScheduledPostItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAreaLineChart
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzPulsePostCard
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KruzScheduledPostCard
import com.kruz.app.ui.components.KruzThreadPreviewRail
import com.kruz.app.ui.components.KruzSquadPostCard
import com.kruz.app.ui.components.KruzTwoPaneLayout
import com.kruz.app.ui.components.KzCoinMark
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.PostMarketSheet
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.fmtCardCount
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch

private val ACADEMY_LESSONS = listOf(
    Triple(
        "hook",
        "Growth · 3 min",
        "Hook, Story & Payoff: Writing posts people bookmark" to
            "Strong first lines stop the scroll on mobile. Lead with one sharp claim or metric, keep spacing airy, and close with a takeaway.",
    ),
    Triple(
        "kz-market",
        "Post Market · 3 min",
        "How Kruz Points (KZ) Post Market pricing works" to
            "Every post runs on an Exes-style bonding curve with a 0.10 KZ strict floor. Demand and live engagement heat raise the spot price deterministically in Rust.",
    ),
    Triple(
        "analytics",
        "Analytics · 2 min",
        "Reading impressions vs. engagement rate" to
            "Reach tells you how far a post traveled; engagement rate and profile visits show whether readers actually trust your voice.",
    ),
)

@Composable
private fun MiniSparkline(points: List<Float>, positive: Boolean, modifier: Modifier = Modifier) {
    val p = LocalKruzPalette.current
    val strokeColor = if (positive) p.emerald else p.crimson
    Canvas(modifier = modifier.size(width = 56.dp, height = 22.dp)) {
        if (points.size < 2) return@Canvas
        val min = points.minOrNull() ?: 0f
        val max = points.maxOrNull() ?: 1f
        val span = (max - min).coerceAtLeast(0.05f)
        val path = Path()
        points.forEachIndexed { idx, v ->
            val x = (idx.toFloat() / (points.size - 1)) * size.width
            val y = size.height - ((v - min) / span) * (size.height - 4f) - 2f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path,
            color = strokeColor,
            style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun KruzBarChart(points: List<Float>, modifier: Modifier = Modifier) {
    val p = LocalKruzPalette.current
    Canvas(modifier = modifier.fillMaxWidth()) {
        if (points.isEmpty()) return@Canvas
        val rawMax = points.maxOrNull() ?: 0f
        val hasPositive = rawMax > 0f
        val max = if (hasPositive) rawMax else 1f
        val guideColor = p.borderHairline
        drawLine(guideColor, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1f)
        drawLine(guideColor, Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), strokeWidth = 1f)
        drawLine(guideColor, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1f)
        val slot = size.width / points.size
        val barW = (slot * 0.58f).coerceAtLeast(6f)
        points.forEachIndexed { idx, v ->
            val h = if (!hasPositive || v <= 0f) 4f else ((v / max) * (size.height - 8f)).coerceAtLeast(4f)
            val left = idx * slot + (slot - barW) / 2f
            val top = size.height - h
            val isPeak = hasPositive && v == rawMax
            val barColor = when {
                !hasPositive || v <= 0f -> p.inkMuted.copy(alpha = 0.25f)
                isPeak -> p.brand
                else -> p.emerald.copy(alpha = 0.78f)
            }
            drawRoundRect(
                color = barColor,
                topLeft = Offset(left, top),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 3f, barW / 3f),
            )
        }
    }
}

/**
 * Airy X × Exes × Kruz Breathe Creator Studio, Account Analytics & Non-Cash KZ Post Market.
 */
@Composable
fun CreatorStudioScreen(
    initialView: String = "home",
    currentTier: SubscriptionTier,
    currentUserName: String = "",
    currentUserHandle: String = "",
    currentUserCampus: String = "ALL",
    currentUserAvatarUrl: String? = null,
    currentUserIsSquare: Boolean = false,
    currentUserAffiliatedOrg: String? = null,
    currentUserAffiliatedOrgAvatarUrl: String? = null,
    posts: List<PulsePostItem> = emptyList(),
    squads: List<SquadThreadItem> = emptyList(),
    communities: List<CommunityItem> = emptyList(),
    reels: List<ReelCardItem> = emptyList(),
    followersCount: Int = 0,
    marketAssets: List<PostMarketAssetItem>,
    inspiration: List<InspirationTrendItem>,
    kzBalance: Double,
    monetizationStatus: MonetizationStatusModel? = null,
    onRefreshMonetization: () -> Unit = {},
    onTradeMarket: (String, String, Double, Double, Double) -> Unit,
    onSendTraderChat: (String, String) -> Unit,
    onOpenWallet: () -> Unit,
    onOpenPremium: () -> Unit,
    onOpenPostAnalytics: ((String) -> Unit)? = null,
    onOpenPost: ((String, String?) -> Unit)? = null,
    onUseIdea: (String) -> Unit,
    drafts: List<PostDraftItem> = emptyList(),
    scheduledPosts: List<ScheduledPostItem> = emptyList(),
    onOpenDraft: (PostDraftItem) -> Unit = {},
    onDeleteDraft: (String) -> Unit = {},
    onToggleDraftReminder: (PostDraftItem, String?) -> Unit = { _, _ -> },
    onEditScheduledPost: (ScheduledPostItem) -> Unit = {},
    onReschedulePost: (postId: String, scheduledForIso: String, whenLabel: String) -> Unit = { _, _, _ -> },
    onPublishScheduledNow: (String) -> Unit = {},
    onDeleteScheduledPost: (String) -> Unit = {},
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    LaunchedEffect(Unit) { onRefreshMonetization() }
    val p = LocalKruzPalette.current
    var view by remember(initialView) { mutableStateOf(initialView) }
    var draftsTab by remember { mutableIntStateOf(0) }
    var range by remember { mutableStateOf("28D") }
    var analyticsMetric by remember { mutableStateOf("impressions") }
    var chartMode by remember { mutableStateOf("line") }
    var marketFilter by remember { mutableStateOf("all") }
    var marketQuery by remember { mutableStateOf("") }
    var selectedAssetId by remember { mutableStateOf<String?>(null) }
    var rescheduleTarget by remember { mutableStateOf<ScheduledPostItem?>(null) }
    var completedLessons by remember { mutableStateOf(setOf<String>()) }

    BackHandler(enabled = view != "home" || selectedAssetId != null) {
        if (selectedAssetId != null) selectedAssetId = null else view = "home"
    }

    val cleanSelfHandle = remember(currentUserHandle) { currentUserHandle.trim().removePrefix("@") }
    val myPosts = remember(posts, cleanSelfHandle) {
        if (cleanSelfHandle.isBlank()) emptyList()
        else posts.filter { it.handle.equals(cleanSelfHandle, ignoreCase = true) }
    }
    val mySquads = remember(squads, cleanSelfHandle) {
        if (cleanSelfHandle.isBlank()) emptyList()
        else squads.filter { it.author.equals(cleanSelfHandle, ignoreCase = true) }
    }
    val myReels = remember(reels, cleanSelfHandle) {
        if (cleanSelfHandle.isBlank()) emptyList()
        else reels.filter { it.creatorHandle.equals(cleanSelfHandle, ignoreCase = true) }
    }
    val localViews = remember(myPosts, mySquads, myReels) {
        myPosts.sumOf { it.views } + mySquads.sumOf { it.views } + myReels.sumOf { it.views }
    }
    val localLikes = remember(myPosts, mySquads, myReels) {
        myPosts.sumOf { it.likes } + mySquads.sumOf { it.score.coerceAtLeast(0) } + myReels.sumOf { it.likes }
    }
    val localReplies = remember(myPosts, mySquads, myReels) {
        myPosts.sumOf { it.replies.size } + mySquads.sumOf { it.commentCount } + myReels.sumOf { it.commentCount }
    }
    val localReposts = remember(myPosts, mySquads, myReels) {
        myPosts.sumOf { it.reposts } + mySquads.sumOf { it.reposts } + myReels.sumOf { it.shares }
    }
    val localBookmarks = remember(myPosts) { myPosts.count { it.bookmarked } }

    var remoteTotals by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var remoteDeltas by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var remoteBreakdown by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var remoteTopPosts by remember { mutableStateOf<List<com.kruz.app.model.TopPostAnalyticsItem>>(emptyList()) }
    var remoteSeries by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var analyticsLoading by remember { mutableStateOf(false) }
    var analyticsError by remember { mutableStateOf<String?>(null) }
    var analyticsReloadTick by remember { mutableIntStateOf(0) }
    var scrubIndex by remember(range, analyticsMetric) { mutableStateOf<Int?>(null) }

    LaunchedEffect(range, myPosts.size, mySquads.size, myReels.size, analyticsReloadTick) {
        if (KruzSupabaseClient.isSignedIn) {
            analyticsLoading = true
            analyticsError = null
            KruzSupabaseClient.fetchMyAnalytics(range)
                .onSuccess { res ->
                    remoteTotals = res.optJSONObject("totals") ?: res
                    remoteDeltas = res.optJSONObject("deltas")
                    remoteBreakdown = res.optJSONObject("content_breakdown")
                    val arr = res.optJSONArray("series")
                    remoteSeries = buildList {
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { add(it) }
                            }
                        }
                    }
                    val tpArr = res.optJSONArray("top_posts")
                    val videoExt = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE)
                    remoteTopPosts = buildList {
                        if (tpArr != null) {
                            for (i in 0 until tpArr.length()) {
                                tpArr.optJSONObject(i)?.let { o ->
                                    val mediaArr = o.optJSONArray("media_json")
                                    val parsedMedia = buildList {
                                        if (mediaArr != null) {
                                            for (j in 0 until mediaArr.length()) {
                                                val mo = mediaArr.optJSONObject(j) ?: continue
                                                val mUrl = mo.optString("url").takeIf { it.isNotBlank() && it != "null" }
                                                    ?: mo.optString("thumbnail_url").takeIf { it.isNotBlank() && it != "null" }
                                                    ?: continue
                                                val isVid = mo.optString("type").equals("video", ignoreCase = true) ||
                                                    videoExt.containsMatchIn(mUrl)
                                                add(PostMediaItem(resId = null, url = mUrl, isVideo = isVid))
                                            }
                                        }
                                    }
                                    val fallbackMedia = o.optString("media_url").takeIf { it.isNotBlank() && it != "null" }
                                    add(
                                        com.kruz.app.model.TopPostAnalyticsItem(
                                            id = o.optString("id"),
                                            kind = o.optString("kind", "pulse").lowercase(),
                                            title = o.optString("title").takeIf { it.isNotBlank() && it != "null" },
                                            body = o.optString("body", ""),
                                            views = o.optInt("views", o.optInt("impressions", 0)),
                                            likes = o.optInt("likes", 0),
                                            replies = o.optInt("replies", 0),
                                            reposts = o.optInt("reposts", 0),
                                            bookmarks = o.optInt("bookmarks", 0),
                                            engagements = o.optInt("engagements", 0),
                                            engagementRate = o.optDouble("engagement_rate", 0.0),
                                            mediaUrl = fallbackMedia,
                                            createdAt = o.optString("created_at", ""),
                                            communitySlug = o.optString("community_slug").takeIf { it.isNotBlank() && it != "null" },
                                            communityIconUrl = o.optString("community_icon_url").takeIf { it.isNotBlank() && it != "null" },
                                            flair = o.optString("flair").takeIf { it.isNotBlank() && it != "null" },
                                            flairColor = o.optString("flair_color").takeIf { it.isNotBlank() && it != "null" },
                                            flairTextColor = o.optString("flair_text_color").takeIf { it.isNotBlank() && it != "null" },
                                            soundTitle = o.optString("sound_title").takeIf { it.isNotBlank() && it != "null" },
                                            campus = o.optString("campus").takeIf { it.isNotBlank() && it != "null" },
                                            anonymousMask = o.optBoolean("anonymous_mask", false),
                                            upvotes = o.optInt("upvotes_count", 0),
                                            downvotes = o.optInt("downvotes_count", 0),
                                            mediaItems = if (parsedMedia.isNotEmpty()) parsedMedia else fallbackMedia?.let { listOf(PostMediaItem(resId = null, url = it, isVideo = videoExt.containsMatchIn(it))) } ?: emptyList(),
                                            editedAt = o.optString("edited_at").takeIf { it.isNotBlank() && it != "null" },
                                            editCount = o.optInt("edit_count", 0),
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    analyticsError = com.kruz.app.util.KruzErrorFormatter.friendly(err, "Could not load analytics right now.")
                }
            analyticsLoading = false
        }
    }

    val views = remoteTotals?.optInt("impressions", remoteTotals?.optInt("views", localViews) ?: localViews) ?: localViews
    val likes = remoteTotals?.optInt("likes", localLikes) ?: localLikes
    val replies = remoteTotals?.optInt("replies", localReplies) ?: localReplies
    val reposts = remoteTotals?.optInt("reposts", localReposts) ?: localReposts
    val visits = remoteTotals?.optInt("profile_visits", 0) ?: 0
    val newFollowers = remoteTotals?.optInt("new_followers", 0) ?: 0
    val detailExpands = remoteTotals?.optInt("detail_expands", 0) ?: 0
    val linkClicks = remoteTotals?.optInt("link_clicks", 0) ?: 0
    val followers = remoteTotals?.optInt("followers", followersCount) ?: followersCount
    val bookmarks = remoteTotals?.optInt("bookmarks", localBookmarks) ?: localBookmarks
    val engTotal = remoteTotals?.optInt("engagements", likes + replies + reposts + bookmarks + detailExpands + linkClicks)
        ?: (likes + replies + reposts + bookmarks)
    val engPct = if (remoteTotals != null && remoteTotals!!.has("engagement_rate")) {
        remoteTotals!!.optDouble("engagement_rate", 0.0)
    } else if (views > 0) {
        KruzRustEngine.engagementRatePct(likes, replies, reposts, views)
    } else 0.0
    val viewsDeltaPct = remoteDeltas?.takeIf { !it.isNull("views_pct") }?.optDouble("views_pct")
    val engDeltaPct = remoteDeltas?.takeIf { !it.isNull("engagements_pct") }?.optDouble("engagements_pct")
    val visitsDeltaPct = remoteDeltas?.takeIf { !it.isNull("profile_visits_pct") }?.optDouble("profile_visits_pct")
    val newFolDeltaPct = remoteDeltas?.takeIf { !it.isNull("new_followers_pct") }?.optDouble("new_followers_pct")
    val verified = currentTier != SubscriptionTier.FREE

    val bucketCount = when (range) {
        "7D" -> 7
        "28D" -> 14
        "90D" -> 12
        else -> 12
    }

    val fallbackLabels = remember(range) {
        val cal = java.util.Calendar.getInstance()
        val fmt = java.text.SimpleDateFormat(if (range == "1Y") "MMM" else "MMM d", java.util.Locale.US)
        val endLabel = fmt.format(cal.time)
        val midCal = (cal.clone() as java.util.Calendar).apply {
            when (range) {
                "7D" -> add(java.util.Calendar.DAY_OF_YEAR, -3)
                "28D" -> add(java.util.Calendar.DAY_OF_YEAR, -14)
                "90D" -> add(java.util.Calendar.DAY_OF_YEAR, -45)
                else -> add(java.util.Calendar.MONTH, -6)
            }
        }
        val startCal = (cal.clone() as java.util.Calendar).apply {
            when (range) {
                "7D" -> add(java.util.Calendar.DAY_OF_YEAR, -6)
                "28D" -> add(java.util.Calendar.DAY_OF_YEAR, -27)
                "90D" -> add(java.util.Calendar.DAY_OF_YEAR, -89)
                else -> add(java.util.Calendar.MONTH, -11)
            }
        }
        Triple(fmt.format(startCal.time), fmt.format(midCal.time), endLabel)
    }

    val xLabels = remember(remoteSeries, fallbackLabels) {
        if (remoteSeries.size >= 3) {
            Triple(
                remoteSeries.first().optString("label", fallbackLabels.first),
                remoteSeries[remoteSeries.size / 2].optString("label", fallbackLabels.second),
                remoteSeries.last().optString("label", fallbackLabels.third),
            )
        } else {
            fallbackLabels
        }
    }

    val reachCurve = remember(remoteSeries, myPosts, mySquads, myReels, bucketCount, range) {
        if (remoteSeries.size >= 2) {
            remoteSeries.map { it.optDouble("views", 0.0).toFloat() }
        } else {
            val out = MutableList(bucketCount) { 0f }
            if (localViews > 0) {
                out[bucketCount - 1] = localViews.toFloat()
            }
            out
        }
    }

    val activeSeries = remember(remoteSeries, analyticsMetric, reachCurve, engTotal, visits, newFollowers, likes, replies, reposts, bookmarks, bucketCount) {
        if (remoteSeries.size >= 2) {
            when (analyticsMetric) {
                "engagements" -> remoteSeries.map { it.optDouble("engagements", 0.0).toFloat() }
                "visits" -> remoteSeries.map { it.optDouble("profile_visits", 0.0).toFloat() }
                "followers" -> remoteSeries.map { it.optDouble("new_followers", 0.0).toFloat() }
                "likes" -> remoteSeries.map { it.optDouble("likes", 0.0).toFloat() }
                "replies" -> remoteSeries.map { it.optDouble("replies", 0.0).toFloat() }
                "reposts" -> remoteSeries.map { it.optDouble("reposts", 0.0).toFloat() }
                "bookmarks" -> remoteSeries.map { it.optDouble("bookmarks", 0.0).toFloat() }
                else -> remoteSeries.map { it.optDouble("impressions", it.optDouble("views", 0.0)).toFloat() }
            }
        } else {
            when (analyticsMetric) {
                "engagements" -> MutableList(bucketCount) { 0f }.also { if (engTotal > 0) it[bucketCount - 1] = engTotal.toFloat() }
                "visits" -> MutableList(bucketCount) { 0f }.also { if (visits > 0) it[bucketCount - 1] = visits.toFloat() }
                "followers" -> MutableList(bucketCount) { 0f }.also { if (newFollowers > 0) it[bucketCount - 1] = newFollowers.toFloat() }
                "likes" -> MutableList(bucketCount) { 0f }.also { if (likes > 0) it[bucketCount - 1] = likes.toFloat() }
                "replies" -> MutableList(bucketCount) { 0f }.also { if (replies > 0) it[bucketCount - 1] = replies.toFloat() }
                "reposts" -> MutableList(bucketCount) { 0f }.also { if (reposts > 0) it[bucketCount - 1] = reposts.toFloat() }
                "bookmarks" -> MutableList(bucketCount) { 0f }.also { if (bookmarks > 0) it[bucketCount - 1] = bookmarks.toFloat() }
                else -> reachCurve
            }
        }
    }
    val activeHeadline = when (analyticsMetric) {
        "engagements" -> String.format("%,d", engTotal)
        "visits" -> String.format("%,d", visits)
        "followers" -> String.format("%,d", newFollowers)
        "likes" -> String.format("%,d", likes)
        "replies" -> String.format("%,d", replies)
        "reposts" -> String.format("%,d", reposts)
        "bookmarks" -> String.format("%,d", bookmarks)
        else -> when {
            views >= 1_000_000 -> String.format("%.2fM", views / 1_000_000.0)
            views >= 1_000 -> String.format("%.1fK", views / 1000.0)
            else -> String.format("%,d", views)
        }
    }
    val activeDeltaPct = when (analyticsMetric) {
        "engagements" -> engDeltaPct
        "visits" -> visitsDeltaPct
        "followers" -> newFolDeltaPct
        else -> viewsDeltaPct
    }
    val activeDelta = activeDeltaPct?.let { pct ->
        "${if (pct >= 0) "+" else ""}${String.format("%.1f%%", pct)} vs prev"
    } ?: if (views > 0 || engTotal > 0 || visits > 0) range else "No data yet"

    val title = when (view) {
        "analytics" -> "Account Analytics"
        "market" -> "Post Market"
        "inspiration" -> "Inspiration"
        "academy" -> "Creator Academy"
        "payouts" -> "Content Rewards"
        "subscriptions" -> "Subscriptions"
        "drafts" -> "Drafts & Scheduled"
        else -> "Creator Studio"
    }

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            // Clean borderless header
            Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable { if (view == "home") onClose() else view = "home" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                        }
                        Text(title, color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, CircleShape)
                            .clickable(onClick = onOpenWallet)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        KzCoinMark(size = 15.dp)
                        Text(KruzRustEngine.formatKz(kzBalance), color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

    val layout = LocalKruzLayoutInfo.current

    val studioHomeItems: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
                        // Airy Hero Impressions Overview Card
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                    .clickable { view = "analytics" }
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    val rangeTitle = when (range) {
                                        "7D" -> "7-day reach"
                                        "90D" -> "90-day reach"
                                        "1Y" -> "12-month reach"
                                        else -> "28-day reach"
                                    }
                                    Text(rangeTitle, color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text("Analytics →", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                val reachLabel = when {
                                    views >= 1_000_000 -> String.format("%.2fM", views / 1_000_000.0)
                                    views >= 1_000 -> String.format("%.1fK", views / 1000.0)
                                    else -> String.format("%,d", views)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(reachLabel, color = p.inkPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.9).sp)
                                    val totalMyPosts = remoteBreakdown?.let { it.optInt("total_posts_count", it.optInt("posts_count", 0)) }
                                        ?: (myPosts.size + mySquads.size + myReels.size)
                                    if (viewsDeltaPct != null) {
                                        val isNeg = viewsDeltaPct < 0
                                        Text(
                                            "${if (isNeg) "" else "+"}${String.format("%.1f%%", viewsDeltaPct)}",
                                            color = if (isNeg) p.crimson else p.emerald,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (isNeg) Color(0x1FEF4444) else Color(0x1F10B981))
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    } else if (totalMyPosts > 0) {
                                        Text(
                                            "$totalMyPosts ${if (totalMyPosts == 1) "post" else "posts"}",
                                            color = p.emerald,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color(0x1F10B981))
                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                                KruzAreaLineChart(reachCurve, positive = (viewsDeltaPct ?: 0.0) >= 0.0, modifier = Modifier.height(64.dp))
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Eng. rate", color = p.inkMuted, fontSize = 12.sp)
                                        Text(String.format("%.1f%%", engPct), color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Followers", color = p.inkMuted, fontSize = 12.sp)
                                        Text(String.format("%,d", followers), color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        // Spacious 2x2 Primary Hub Tiles
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    StudioHubTile(
                                        title = "Analytics",
                                        caption = "Reach & posts",
                                        icon = KruzIcons.ChartLineUp,
                                        modifier = Modifier.weight(1f),
                                        onClick = { view = "analytics" },
                                    )
                                    StudioKzHubTile(
                                        title = "Post Market",
                                        caption = "${marketAssets.size} active",
                                        badge = "Live",
                                        modifier = Modifier.weight(1f),
                                        onClick = { view = "market" },
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    StudioHubTile(
                                        title = "KZ Wallet",
                                        caption = "${KruzRustEngine.formatKz(kzBalance)} KZ",
                                        icon = KruzIcons.Wallet,
                                        modifier = Modifier.weight(1f),
                                        onClick = onOpenWallet,
                                    )
                                    StudioHubTile(
                                        title = "Inspiration",
                                        caption = "${inspiration.size} viral hooks",
                                        icon = KruzIcons.Lightbulb,
                                        modifier = Modifier.weight(1f),
                                        onClick = { view = "inspiration" },
                                    )
                                }
                            }
                        }

                        // Single Grouped Tools & Programs Card
                        item {
                            Text(
                                "TOOLS & PROGRAMS",
                                color = p.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp,
                                modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp)),
                            ) {
                                StudioCompactRow(
                                    icon = KruzIcons.CalendarBlank,
                                    title = "Drafts & Scheduled",
                                    badge = "${drafts.size + scheduledPosts.size}",
                                    onClick = { view = "drafts" },
                                )
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline, modifier = Modifier.padding(horizontal = 14.dp))
                                StudioCompactRow(
                                    icon = KruzIcons.BookOpen,
                                    title = "Creator Academy",
                                    badge = "${completedLessons.size}/${ACADEMY_LESSONS.size}",
                                    onClick = { view = "academy" },
                                )
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline, modifier = Modifier.padding(horizontal = 14.dp))
                                StudioCompactRow(
                                    icon = KruzIcons.Coins,
                                    title = "Content Rewards",
                                    badge = if (monetizationStatus?.rewardsEnabled == true) "Live" else "Enroll",
                                    onClick = { view = "payouts" },
                                )
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline, modifier = Modifier.padding(horizontal = 14.dp))
                                StudioCompactRow(
                                    icon = KruzIcons.Crown,
                                    title = "Subscriptions",
                                    badge = if (monetizationStatus?.subscriptionPlan?.enabled == true) "${monetizationStatus.subscriptionPlan.subscribersCount} subs" else "Set up",
                                    onClick = { view = "subscriptions" },
                                )
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline, modifier = Modifier.padding(horizontal = 14.dp))
                                StudioCompactRow(
                                    icon = KruzIcons.Headset,
                                    title = "Creator Support",
                                    onClick = { onToast("Creator Support opens in next release") },
                                )
                            }
                        }
    }

    val studioDetailItems: androidx.compose.foundation.lazy.LazyListScope.(String) -> Unit = { activeDetail ->
                when (activeDetail) {
                    "home" -> studioHomeItems()

                    "drafts" -> {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, CircleShape)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf("Drafts (${drafts.size})", "Scheduled (${scheduledPosts.size})").forEachIndexed { idx, label ->
                                    val active = draftsTab == idx
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else Color.Transparent)
                                            .clickable { draftsTab = idx },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            label,
                                            color = if (active) p.btnSolidInk else p.inkMuted,
                                            fontSize = 13.sp,
                                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                        if (draftsTab == 0) {
                            if (drafts.isEmpty()) {
                                item {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text("No saved drafts", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Text("Save a Pulse, Squad post, or Reel draft from the composer to resume it anytime.", color = p.inkMuted, fontSize = 12.5.sp)
                                    }
                                }
                            } else {
                                items(drafts, key = { it.id }) { d ->
                                    val hasReminder = d.reminderEnabled && !d.reminderAt.isNullOrBlank()
                                    val reminderIso2h = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                                    }.format(java.util.Date(System.currentTimeMillis() + 2 * 3_600_000L))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                            .clickable { onOpenDraft(d) }
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    d.kind.replaceFirstChar { it.uppercase() },
                                                    color = p.brand,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.clip(CircleShape).background(p.brand.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                                if (d.threadItems.size > 1) {
                                                    Text("${d.threadItems.size} posts", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                                if (!d.communitySlug.isNullOrBlank()) {
                                                    Text(d.communitySlug, color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            Text(
                                                if (hasReminder) "Reminder On" else "Set reminder",
                                                color = if (hasReminder) p.emerald else p.brand,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clickable {
                                                    onToggleDraftReminder(d, if (hasReminder) null else reminderIso2h)
                                                },
                                            )
                                        }
                                        if (d.kind.equals("pulse", ignoreCase = true)) {
                                            val railItems = if (d.threadItems.isNotEmpty()) {
                                                d.threadItems
                                            } else {
                                                listOf(com.kruz.app.model.DraftThreadItemPayload(body = d.body, mediaUrls = d.mediaUrls))
                                            }
                                            KruzThreadPreviewRail(
                                                items = railItems,
                                                authorName = currentUserName.ifBlank { "You" },
                                                authorHandle = currentUserHandle.ifBlank { "you" },
                                                authorAvatarUrl = currentUserAvatarUrl,
                                                authorIsSquare = currentUserIsSquare,
                                                authorVerified = currentTier != SubscriptionTier.FREE,
                                                authorIsOrg = currentTier.isOrg,
                                                authorIsGov = currentTier.isGov,
                                                authorAffiliatedOrg = currentUserAffiliatedOrg,
                                                authorAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                statusLabel = "Draft",
                                                pollJson = d.pollJson,
                                                linkPreview = d.linkPreview,
                                            )
                                        } else {
                                            if (!d.title.isNullOrBlank()) {
                                                Text(d.title, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(
                                                d.body.ifBlank { "(Media draft)" },
                                                color = p.inkSecondary,
                                                fontSize = 13.5.sp,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("Edit & Resume", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onOpenDraft(d) })
                                            Text("Delete", color = p.crimson, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onDeleteDraft(d.id) })
                                        }
                                    }
                                }
                            }
                        } else {
                            if (scheduledPosts.isEmpty()) {
                                item {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                            .padding(24.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text("No scheduled posts", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Text("Use the calendar icon in the composer to schedule posts ahead of time.", color = p.inkMuted, fontSize = 12.5.sp)
                                    }
                                }
                            } else {
                                items(scheduledPosts, key = { it.id }) { sp ->
                                    KruzScheduledPostCard(
                                        item = sp,
                                        authorName = currentUserName.ifBlank { "You" },
                                        authorHandle = currentUserHandle.ifBlank { "you" },
                                        authorAvatarUrl = currentUserAvatarUrl,
                                        authorIsSquare = currentUserIsSquare,
                                        authorVerified = currentTier != SubscriptionTier.FREE,
                                        authorIsOrg = currentTier.isOrg,
                                        authorIsGov = currentTier.isGov,
                                        authorAffiliatedOrg = currentUserAffiliatedOrg,
                                        authorAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                        communities = communities,
                                        onEdit = { onEditScheduledPost(sp) },
                                        onReschedule = { rescheduleTarget = sp },
                                        onPublishNow = { onPublishScheduledNow(sp.id) },
                                        onDelete = { onDeleteScheduledPost(sp.id) },
                                    )
                                }
                            }
                        }
                    }

                    "analytics" -> {
                        // Segmented Range Pill Bar
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, CircleShape)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf("7D", "28D", "90D", "1Y").forEach { r ->
                                    val active = range == r
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else Color.Transparent)
                                            .clickable { range = r },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            r,
                                            color = if (active) p.btnSolidInk else p.inkMuted,
                                            fontSize = 13.sp,
                                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }

                        if (analyticsError != null && remoteTotals == null) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.crimson.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(analyticsError!!, color = p.inkSecondary, fontSize = 12.5.sp, modifier = Modifier.weight(1f).padding(end = 10.dp))
                                    Text(
                                        "Retry",
                                        color = p.brand,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable { analyticsReloadTick++ },
                                    )
                                }
                            }
                        }

                        // Interactive Metric & Line/Bar Chart Card
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        listOf(
                                            "impressions" to "Impressions",
                                            "engagements" to "Engagements",
                                            "visits" to "Profile visits",
                                            "followers" to "New followers",
                                            "likes" to "Likes",
                                            "replies" to "Replies",
                                            "reposts" to "Reposts",
                                            "bookmarks" to "Saves",
                                        ).forEach { (id, lbl) ->
                                            val active = analyticsMetric == id
                                            Text(
                                                lbl,
                                                color = if (active) p.inkPrimary else p.inkMuted,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (active) p.bgCard else Color.Transparent)
                                                    .clickable { analyticsMetric = id }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .padding(start = 8.dp)
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .padding(2.dp),
                                    ) {
                                        listOf("line" to "Line", "bar" to "Bar").forEach { (m, lbl) ->
                                            val active = chartMode == m
                                            Text(
                                                lbl,
                                                color = if (active) p.inkPrimary else p.inkMuted,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (active) p.bgSubtle else Color.Transparent)
                                                    .clickable { chartMode = m }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        val scrubbedVal = scrubIndex?.let { idx -> activeSeries.getOrNull(idx) }
                                        val displayVal = if (scrubbedVal != null) String.format("%,d", scrubbedVal.toInt()) else activeHeadline
                                        val scrubbedLabel = scrubIndex?.let { idx -> remoteSeries.getOrNull(idx)?.optString("label") }
                                        Text(displayVal, color = p.inkPrimary, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
                                        if (!scrubbedLabel.isNullOrBlank()) {
                                            Text(
                                                scrubbedLabel,
                                                color = p.brand,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clip(CircleShape).background(p.brand.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        } else {
                                            val deltaFg = when {
                                                activeDeltaPct != null && activeDeltaPct < 0 -> p.crimson
                                                activeDeltaPct != null && activeDeltaPct >= 0 -> p.emerald
                                                else -> p.inkMuted
                                            }
                                            val deltaBg = when {
                                                activeDeltaPct != null && activeDeltaPct < 0 -> Color(0x1FEF4444)
                                                activeDeltaPct != null && activeDeltaPct >= 0 -> Color(0x1F10B981)
                                                else -> p.bgCard
                                            }
                                            Text(
                                                activeDelta,
                                                color = deltaFg,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.clip(CircleShape).background(deltaBg).padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                    if (analyticsLoading) {
                                        CircularProgressIndicator(color = p.brand, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                                    }
                                }

                                if (chartMode == "bar") {
                                    KruzBarChart(activeSeries, modifier = Modifier.height(124.dp))
                                } else {
                                    KruzAreaLineChart(
                                        activeSeries,
                                        positive = (activeDeltaPct ?: 0.0) >= 0.0,
                                        scrubIndex = scrubIndex,
                                        onScrub = { scrubIndex = it },
                                        modifier = Modifier.height(124.dp),
                                    )
                                }

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(xLabels.first, color = p.inkMuted, fontSize = 11.sp)
                                    Text(xLabels.second, color = p.inkMuted, fontSize = 11.sp)
                                    Text(xLabels.third, color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }

                        // Airy 2x2 Bento Metric Cards (zero spreadsheet borders)
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    BentoMetricCard("Engagement rate", String.format("%.1f%%", engPct), engDeltaPct?.let { "${if (it >= 0) "+" else ""}${String.format("%.1f%%", it)}" } ?: range, Modifier.weight(1f))
                                    BentoMetricCard("Engagements", String.format("%,d", engTotal), engDeltaPct?.let { "${if (it >= 0) "+" else ""}${String.format("%.1f%%", it)}" } ?: range, Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    BentoMetricCard("Profile visits", String.format("%,d", visits), visitsDeltaPct?.let { "${if (it >= 0) "+" else ""}${String.format("%.1f%%", it)}" } ?: range, Modifier.weight(1f))
                                    BentoMetricCard("New followers", String.format("%,d", newFollowers), newFolDeltaPct?.let { "${if (it >= 0) "+" else ""}${String.format("%.1f%%", it)}" } ?: range, Modifier.weight(1f))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    BentoMetricCard("Detail expands", String.format("%,d", detailExpands), range, Modifier.weight(1f))
                                    BentoMetricCard("Link clicks", String.format("%,d", linkClicks), range, Modifier.weight(1f))
                                }
                                // Engagement Breakdown Mini Bars
                                val maxEng = maxOf(1, likes, replies, reposts, bookmarks)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(9.dp),
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Engagement breakdown", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                                        val totalPostsPub = remoteBreakdown?.let { it.optInt("total_posts_count", it.optInt("posts_count", 0)) }
                                            ?: (myPosts.size + mySquads.size + myReels.size)
                                        Text("$totalPostsPub published", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    listOf(
                                        Triple("Likes & upvotes", likes, p.brand),
                                        Triple("Replies", replies, p.emerald),
                                        Triple("Reposts", reposts, Color(0xFF3B82F6)),
                                        Triple("Bookmarks", bookmarks, Color(0xFFA855F7)),
                                    ).forEach { (lbl, cnt, barColor) ->
                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(lbl, color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                                Text(String.format("%,d", cnt), color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Box(modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(p.bgCard)) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth((cnt.toFloat() / maxEng).coerceIn(if (cnt > 0) 0.04f else 0f, 1f))
                                                        .fillMaxHeight()
                                                        .clip(CircleShape)
                                                        .background(barColor),
                                                )
                                            }
                                        }
                                    }
                                    if (remoteBreakdown != null) {
                                        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline, modifier = Modifier.padding(top = 2.dp))
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            val pCnt = remoteBreakdown?.let { it.optInt("total_pulse_count", it.optInt("pulse_count", 0)) } ?: 0
                                            val sCnt = remoteBreakdown?.let { it.optInt("total_squad_count", it.optInt("squad_count", 0)) } ?: 0
                                            val rCnt = remoteBreakdown?.let { it.optInt("total_reel_count", it.optInt("reel_count", 0)) } ?: 0
                                            Text("Pulse: $pCnt", color = p.inkMuted, fontSize = 11.5.sp)
                                            Text("Squads: $sCnt", color = p.inkMuted, fontSize = 11.5.sp)
                                            Text("Reels: $rCnt", color = p.inkMuted, fontSize = 11.5.sp)
                                        }
                                    }
                                }
                            }
                        }

                        // Real Owner Top Performing Posts Cards (tap to open Post Analytics)
                        item {
                            Text(
                                "Top performing posts",
                                color = p.inkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(start = 2.dp, top = 4.dp),
                            )
                        }
                        if (remoteTopPosts.isEmpty()) {
                            item {
                                Text(
                                    "Publish posts in this period to see your top performers.",
                                    color = p.inkMuted,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
                                )
                            }
                        } else {
                            items(remoteTopPosts, key = { "top-${it.id}" }) { tp ->
                                val selfName = currentUserName.ifBlank { currentUserHandle.ifBlank { "You" } }
                                val selfInit = selfName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    when (tp.kind.lowercase()) {
                                        "squad" -> {
                                            val found = squads.firstOrNull { it.id == tp.id }
                                            val sq = found?.copy(views = maxOf(found.views, tp.views)) ?: SquadThreadItem(
                                                id = tp.id,
                                                community = tp.communitySlug ?: "k/general",
                                                communityMono = (tp.communitySlug ?: "k/kg").removePrefix("k/").take(2).uppercase().ifBlank { "KG" },
                                                communityBg = 0xFF2C2C32,
                                                communityAvatarUrl = tp.communityIconUrl,
                                                author = if (tp.anonymousMask) "Anonymous" else currentUserHandle,
                                                authorAvatarUrl = if (tp.anonymousMask) null else currentUserAvatarUrl,
                                                authorIsSquare = !tp.anonymousMask && currentUserIsSquare,
                                                authorVerified = !tp.anonymousMask && currentTier != SubscriptionTier.FREE,
                                                authorIsGov = !tp.anonymousMask && currentTier.isGov,
                                                campus = tp.campus ?: currentUserCampus,
                                                timeAgo = tp.createdAt.take(10),
                                                flair = tp.flair ?: if (tp.anonymousMask) "Anonymous" else "",
                                                flairColor = tp.flairColor,
                                                flairTextColor = tp.flairTextColor,
                                                anonymousMask = tp.anonymousMask,
                                                affiliatedOrg = if (tp.anonymousMask) null else currentUserAffiliatedOrg,
                                                affiliatedOrgAvatarUrl = if (tp.anonymousMask) null else currentUserAffiliatedOrgAvatarUrl,
                                                title = tp.title.orEmpty(),
                                                body = tp.body,
                                                mediaItems = tp.mediaItems,
                                                score = tp.upvotes - tp.downvotes,
                                                downvotes = tp.downvotes,
                                                reposts = tp.reposts,
                                                commentCount = tp.replies,
                                                views = tp.views,
                                                editedAt = tp.editedAt,
                                                editCount = tp.editCount,
                                            )
                                            KruzSquadPostCard(
                                                item = sq,
                                                communities = communities,
                                                currentUserHandle = currentUserHandle,
                                                showJoinButton = false,
                                                horizontalPadding = 0.dp,
                                                onOpenPost = { onOpenPostAnalytics?.invoke(tp.id) },
                                                onOpenPostAnalytics = onOpenPostAnalytics,
                                            )
                                        }
                                        "reel" -> {
                                            val found = reels.firstOrNull { it.id == tp.id }
                                            val rl = found?.copy(views = maxOf(found.views, tp.views)) ?: ReelCardItem(
                                                id = tp.id,
                                                creatorName = selfName,
                                                creatorHandle = currentUserHandle,
                                                creatorInitials = selfInit,
                                                creatorColor = 0xFF2E323B,
                                                creatorAvatarUrl = currentUserAvatarUrl,
                                                creatorVerified = currentTier != SubscriptionTier.FREE,
                                                creatorIsOrg = currentTier.isOrg,
                                                creatorIsGov = currentTier.isGov,
                                                creatorIsSquare = currentUserIsSquare,
                                                affiliatedOrg = currentUserAffiliatedOrg,
                                                affiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                campus = tp.campus ?: currentUserCampus,
                                                badge = "REEL",
                                                caption = tp.body,
                                                soundTitle = tp.soundTitle ?: "Original audio",
                                                backdropHex = 0xFF141418,
                                                posterUrl = tp.mediaUrl ?: tp.mediaItems.firstOrNull()?.url,
                                                thumbnailUrl = tp.mediaUrl,
                                                isLivePk = false,
                                                likes = tp.likes,
                                                shares = tp.reposts,
                                                commentCount = tp.replies,
                                                timeAgo = tp.createdAt.take(10),
                                                views = tp.views,
                                                editedAt = tp.editedAt,
                                                editCount = tp.editCount,
                                            )
                                            KruzAnalyticsReelCard(
                                                reel = rl,
                                                viewsOverride = tp.views,
                                                onClick = { onOpenPostAnalytics?.invoke(tp.id) },
                                            )
                                        }
                                        else -> {
                                            val found = posts.firstOrNull { it.id == tp.id }
                                            val pulse = found?.copy(views = maxOf(found.views, tp.views)) ?: PulsePostItem(
                                                id = tp.id,
                                                authorName = selfName,
                                                handle = currentUserHandle,
                                                campus = tp.campus ?: currentUserCampus,
                                                initials = selfInit,
                                                accentHex = 0xFF2E323B,
                                                avatarUrl = currentUserAvatarUrl,
                                                isSquareAvatar = currentUserIsSquare,
                                                verified = currentTier != SubscriptionTier.FREE,
                                                isGov = currentTier.isGov,
                                                affiliatedOrg = currentUserAffiliatedOrg,
                                                affiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                timeAgo = tp.createdAt.take(10),
                                                timestampFull = tp.createdAt,
                                                body = tp.body,
                                                mediaItems = tp.mediaItems,
                                                views = tp.views,
                                                likes = tp.likes,
                                                reposts = tp.reposts,
                                                bookmarks = tp.bookmarks,
                                                editedAt = tp.editedAt,
                                                editCount = tp.editCount,
                                            )
                                            KruzPulsePostCard(
                                                post = pulse,
                                                currentUserHandle = currentUserHandle,
                                                horizontalPadding = 0.dp,
                                                viewCountOverride = tp.views,
                                                onOpenPost = { onOpenPostAnalytics?.invoke(tp.id) },
                                                onOpenPostAnalytics = onOpenPostAnalytics,
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                            .clickable(enabled = onOpenPostAnalytics != null) { onOpenPostAnalytics?.invoke(tp.id) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${fmtCardCount(tp.views)} views · ${fmtCardCount(tp.engagements)} eng (${String.format("%.1f%%", tp.engagementRate)})",
                                            color = p.inkMuted,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                        Row(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.brand.copy(alpha = 0.12f))
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(KruzIcons.ViewsBars, contentDescription = null, tint = p.brand, modifier = Modifier.size(12.5.dp))
                                            Text("View stats", color = p.brand, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    "market" -> {
                        val ownedAssets = marketAssets.filter { it.ownedShares > 0.0 }
                        val portfolioValKz = ownedAssets.sumOf {
                            (1.0 + 0.04 * it.sharesSupply) * it.ownedShares
                        }
                        val portfolioPnlKz = ownedAssets.sumOf {
                            ((1.0 + 0.04 * it.sharesSupply) - it.avgEntryKz) * it.ownedShares
                        }
                        val filtered = marketAssets.filter { a ->
                            val matchesCat = when (marketFilter) {
                                "all" -> true
                                "owned" -> a.ownedShares > 0.0
                                else -> a.category == marketFilter
                            }
                            val matchesQ = marketQuery.isBlank() ||
                                a.ticker.contains(marketQuery, ignoreCase = true) ||
                                a.authorHandle.contains(marketQuery, ignoreCase = true) ||
                                a.postSnippet.contains(marketQuery, ignoreCase = true)
                            matchesCat && matchesQ
                        }

                        // Single Unified Portfolio Banner Card
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Your portfolio", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("${KruzRustEngine.formatKz(portfolioValKz)} KZ", color = p.inkPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
                                        Text(
                                            "${if (portfolioPnlKz >= 0.0) "+" else ""}${KruzRustEngine.formatKz(portfolioPnlKz)}",
                                            color = if (portfolioPnlKz >= 0.0) p.emerald else p.crimson,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (portfolioPnlKz >= 0.0) Color(0x1F10B981) else Color(0x1FEF4444))
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("${ownedAssets.size} held", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text("${marketAssets.size} listed", color = p.inkMuted, fontSize = 11.5.sp)
                                    Text(
                                        "Non-cash KZ",
                                        color = p.inkMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }

                        // Clean Search Pill
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, CircleShape)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                                BasicTextField(
                                    value = marketQuery,
                                    onValueChange = { marketQuery = it },
                                    singleLine = true,
                                    cursorBrush = SolidColor(p.brand),
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        if (marketQuery.isEmpty()) Text("Search posts, creators, or codes...", color = p.inkMuted, fontSize = 13.5.sp)
                                        inner()
                                    },
                                )
                                if (marketQuery.isNotEmpty()) {
                                    Box(
                                        modifier = Modifier.size(20.dp).clip(CircleShape).background(p.bgCard).clickable { marketQuery = "" },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.XBold, contentDescription = "Clear", tint = p.inkSecondary, modifier = Modifier.size(10.dp))
                                    }
                                }
                            }
                        }

                        // Pill Filter Chips
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    "all" to "All",
                                    "trending" to "Trending",
                                    "early" to "Early",
                                    "campus" to "Campus",
                                    "owned" to "Owned (${ownedAssets.size})",
                                ).forEach { (id, label) ->
                                    val active = marketFilter == id
                                    Text(
                                        label,
                                        color = if (active) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else p.bgSubtle)
                                            .border(1.dp, if (active) Color.Transparent else p.borderHairline, CircleShape)
                                            .clickable { marketFilter = id }
                                            .padding(horizontal = 13.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }

                        // Spacious Post Market Cards
                        items(filtered, key = { it.id }) { asset ->
                            val spot = 1.0 + 0.04 * asset.sharesSupply
                            val up = asset.change24hPct >= 0
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                    .clickable { selectedAssetId = asset.id }
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                ) {
                                    KruzAvatar(asset.authorInitials, asset.authorColorHex, asset.authorAvatarRes, avatarUrl = asset.authorAvatarUrl, size = 38.dp, isSquare = asset.authorIsSquare || asset.authorTier.isOrg)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(
                                            asset.postSnippet.ifBlank { "Media post" },
                                            color = p.inkPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            lineHeight = 19.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("@${asset.authorHandle} · ${asset.campus}", color = p.inkMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (asset.authorTier != SubscriptionTier.FREE) {
                                                VerifiedBadge(size = 11.5.dp, isOrg = asset.authorTier.isOrg, isGov = asset.authorTier.isGov)
                                            }
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text("${KruzRustEngine.formatKz(spot)} KZ", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                                        Text(
                                            "${if (up) "+" else ""}${String.format("%.1f%%", asset.change24hPct)}",
                                            color = if (up) p.emerald else p.crimson,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (up) Color(0x1F10B981) else Color(0x1FEF4444))
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            asset.authorName.ifBlank { "@${asset.authorHandle}" },
                                            color = p.brand,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(p.brand.copy(alpha = 0.14f))
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                        Text("${asset.holders} holders", color = p.inkMuted, fontSize = 11.5.sp)
                                        if (asset.ownedShares > 0) {
                                            Text("· ${String.format("%.1f", asset.ownedShares)} sh", color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    MiniSparkline(asset.sparkline, up, modifier = Modifier.size(width = 52.dp, height = 20.dp))
                                }
                            }
                        }
                    }

                    "inspiration" -> {
                        items(inspiration, key = { it.id }) { ins ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Row(modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 9.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(KruzIcons.LightbulbFill, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(12.dp))
                                        Text(ins.tag, color = p.inkPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Text(ins.growthLabel, color = p.emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(ins.title, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                Text(ins.hook, color = p.inkSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${ins.sound} · ${ins.postsCount}", color = p.inkMuted, fontSize = 11.5.sp)
                                    Text("Use hook", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).border(1.dp, p.borderStrong, CircleShape).clickable { onUseIdea(ins.title) }.padding(horizontal = 12.dp, vertical = 5.dp))
                                }
                            }
                        }
                    }

                    "academy" -> {
                        items(ACADEMY_LESSONS, key = { it.first }) { (id, tag, copy) ->
                            val done = completedLessons.contains(id)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text(tag, color = p.inkPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 9.dp, vertical = 3.dp))
                                    Text(
                                        if (done) "Done" else "Mark read",
                                        color = if (done) p.emerald else p.inkSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clip(CircleShape).border(1.dp, p.borderHairline, CircleShape).clickable { completedLessons = if (done) completedLessons - id else completedLessons + id }.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                Text(copy.first, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(copy.second, color = p.inkSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                            }
                        }
                    }

                    "payouts" -> {
                        val ms = monetizationStatus ?: MonetizationStatusModel()
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    if (ms.rewardsEnabled) "Enrolled" else "Bi-weekly NGN pool",
                                    color = if (ms.rewardsEnabled) p.emerald else p.inkPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(if (ms.rewardsEnabled) Color(0x1F10B981) else p.bgCard).padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                                Text("Content Rewards", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(p.bgCard).padding(10.dp)) {
                                        Text("Available cash", color = p.inkMuted, fontSize = 11.sp)
                                        Text("₦${String.format("%,.2f", ms.availableKobo / 100.0)}", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                    Column(modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(p.bgCard).padding(10.dp)) {
                                        Text("Estimated cycle", color = p.inkMuted, fontSize = 11.sp)
                                        Text("₦${String.format("%,.2f", ms.estimatedCycleKobo / 100.0)}", color = p.emerald, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                                Text(
                                    "Quality score: ${ms.currentCycleQualityScore} (${ms.currentCycleQualifiedViews} qualified views, ${String.format("%.2f", ms.tierMultiplierBps / 10000.0)}x tier multiplier). 40% of net Premium revenue enters the pool every 14 days, capped at 15% per creator.",
                                    color = p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Open Cash Wallet",
                                        color = p.btnSolidInk,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clip(CircleShape).background(p.btnSolidBg).clickable(onClick = onOpenWallet).padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                    Text(
                                        "Premium Plans",
                                        color = p.inkPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clip(CircleShape).border(1.dp, p.borderStrong, CircleShape).clickable(onClick = onOpenPremium).padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                        if (ms.tier1Gates.isNotEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.bgSubtle).padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("Tier 1 · Tips Milestones", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    ms.tier1Gates.forEach { g ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(g.label, color = if (g.met) p.inkPrimary else p.inkSecondary, fontSize = 12.5.sp)
                                            Text(
                                                if (g.target == 1L) (if (g.met) "Done" else "Required") else "${String.format("%,d", g.current)} / ${String.format("%,d", g.target)}",
                                                color = if (g.met) p.emerald else p.inkMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (ms.tier2Gates.isNotEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.bgSubtle).padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("Tier 2 · Rewards Milestones", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    ms.tier2Gates.forEach { g ->
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(g.label, color = if (g.met) p.inkPrimary else p.inkSecondary, fontSize = 12.5.sp)
                                            Text(
                                                if (g.target == 1L) (if (g.met) "Done" else "Required") else "${String.format("%,d", g.current)} / ${String.format("%,d", g.target)}",
                                                color = if (g.met) p.emerald else p.inkMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        item {
                            val plan = monetizationStatus?.subscriptionPlan
                            var subEnabled by remember(plan) { mutableStateOf(plan?.enabled ?: false) }
                            var subTitle by remember(plan) { mutableStateOf(plan?.title ?: "Supporter Tier") }
                            var subDesc by remember(plan) { mutableStateOf(plan?.description ?: "Exclusive posts, early drops & subscriber badge.") }
                            var subPriceNgn by remember(plan) { mutableStateOf(((plan?.monthlyPriceKobo ?: 150_000L) / 100L).toString()) }
                            var subSaving by remember { mutableStateOf(false) }
                            val subScope = rememberCoroutineScope()

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(11.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Creator Subscriptions", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                        Text("Keep 90% of monthly revenue (10% fee)", color = p.inkMuted, fontSize = 12.sp)
                                    }
                                    val subsEligible = monetizationStatus?.rewardsEnabled == true
                                    com.kruz.app.ui.components.KruzSwitch(
                                        checked = subsEligible && subEnabled,
                                        onCheckedChange = {
                                            if (!subsEligible) onToast("Complete Tier 2 Creator Rewards milestones first")
                                            else subEnabled = it
                                        },
                                    )
                                }
                                if (monetizationStatus?.rewardsEnabled != true) {
                                    Text(
                                        "Locked · Complete Tier 2 Creator Rewards milestones in Content Rewards to enable Subscriptions.",
                                        color = p.brand,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(p.brand.copy(alpha = 0.12f))
                                            .padding(horizontal = 11.dp, vertical = 8.dp),
                                    )
                                }
                                BasicTextField(
                                    value = subTitle,
                                    onValueChange = { subTitle = it.take(48) },
                                    singleLine = true,
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                                    cursorBrush = SolidColor(p.brand),
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).border(1.dp, p.borderHairline, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
                                )
                                BasicTextField(
                                    value = subDesc,
                                    onValueChange = { subDesc = it.take(180) },
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                                    cursorBrush = SolidColor(p.brand),
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).border(1.dp, p.borderHairline, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                                BasicTextField(
                                    value = subPriceNgn,
                                    onValueChange = { subPriceNgn = it.filter(Char::isDigit) },
                                    singleLine = true,
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                    cursorBrush = SolidColor(p.brand),
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).border(1.dp, p.borderHairline, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
                                    decorationBox = { inner -> if (subPriceNgn.isEmpty()) Text("Monthly price in ₦ (500 to 100,000)", color = p.inkMuted, fontSize = 13.5.sp); inner() },
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        if (subSaving) "Saving..." else "Save Tier",
                                        color = p.btnSolidInk,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.btnSolidBg)
                                            .clickable(enabled = !subSaving) {
                                                val kobo = (subPriceNgn.toLongOrNull() ?: 0L) * 100L
                                                if (kobo < 50_000L || kobo > 10_000_000L) {
                                                    onToast("Price must be between ₦500 and ₦100,000/month")
                                                    return@clickable
                                                }
                                                subSaving = true
                                                subScope.launch {
                                                    com.kruz.app.data.KruzSupabaseClient.upsertMyCreatorSubPlan(
                                                        enabled = subEnabled,
                                                        title = subTitle.trim().ifBlank { "Supporter Tier" },
                                                        description = subDesc.trim(),
                                                        monthlyPriceKobo = kobo,
                                                        perks = listOf("Subscriber-only posts", "Supporter badge on replies", "Priority DM attention"),
                                                    ).onSuccess {
                                                        onToast(if (subEnabled) "Creator Subscriptions is LIVE!" else "Subscription tier saved")
                                                    }.onFailure { err ->
                                                        onToast(err.message ?: "Could not save tier")
                                                    }
                                                    subSaving = false
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 9.dp),
                                    )
                                    Text(
                                        "Open Wallet",
                                        color = p.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clip(CircleShape).border(1.dp, p.borderStrong, CircleShape).clickable(onClick = onOpenWallet).padding(horizontal = 14.dp, vertical = 9.dp),
                                    )
                                }
                            }
                        }
                    }
                }
    }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val isTwoPane = maxWidth >= 700.dp || layout.posture == KruzPosture.BOOK
                if (isTwoPane) {
                    KruzTwoPaneLayout(
                        modifier = Modifier.fillMaxSize(),
                        pane1Weight = 0.40f,
                        minPane1Width = 300.dp,
                        maxPane1Width = 420.dp,
                        pane1 = {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                studioHomeItems()
                            }
                        },
                        pane2 = {
                            val rightView = if (view == "home") "analytics" else view
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                studioDetailItems(rightView)
                            }
                        },
                    )
                } else {
                    com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            studioDetailItems(view)
                        }
                    }
                }
            }
        }

        val resch = rescheduleTarget
        if (resch != null) {
            val utcFmt = remember {
                java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
            }
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                topCornerRadius = 24.dp,
                onDismiss = { rescheduleTarget = null },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Reschedule post", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "Pick a new publish time or edit full details in the composer.",
                        color = p.inkMuted,
                        fontSize = 13.sp,
                    )
                    val presets = remember {
                        val calTom9 = java.util.Calendar.getInstance().apply {
                            add(java.util.Calendar.DAY_OF_YEAR, 1)
                            set(java.util.Calendar.HOUR_OF_DAY, 9)
                            set(java.util.Calendar.MINUTE, 0)
                            set(java.util.Calendar.SECOND, 0)
                        }
                        listOf(
                            Triple("In 1 hour", utcFmt.format(java.util.Date(System.currentTimeMillis() + 3_600_000L)), "in 1 hour"),
                            Triple("In 3 hours", utcFmt.format(java.util.Date(System.currentTimeMillis() + 3 * 3_600_000L)), "in 3 hours"),
                            Triple("Tomorrow 9:00 AM", utcFmt.format(calTom9.time), "tomorrow at 9:00 AM"),
                            Triple("In 24 hours", utcFmt.format(java.util.Date(System.currentTimeMillis() + 24 * 3_600_000L)), "tomorrow"),
                            Triple("In 3 days", utcFmt.format(java.util.Date(System.currentTimeMillis() + 72 * 3_600_000L)), "in 3 days"),
                        )
                    }
                    presets.forEach { (label, iso, toastWhen) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                .clickable {
                                    onReschedulePost(resch.id, iso, toastWhen)
                                    rescheduleTarget = null
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(label, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(p.btnSolidBg)
                            .clickable {
                                rescheduleTarget = null
                                onEditScheduledPost(resch)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text("Edit post & custom time", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        val asset = marketAssets.find { it.id == selectedAssetId }
        if (asset != null) {
            val rawPid = asset.id.removePrefix("pm-")
            val pPost = posts.firstOrNull { it.id == rawPid || it.threadChildren.any { c -> c.id == rawPid } }
            val sPost = squads.firstOrNull { it.id == rawPid }
            val rItem = reels.firstOrNull { it.id == rawPid }
            PostMarketSheet(
                asset = asset,
                kzBalance = kzBalance,
                pulsePost = pPost,
                squadPost = sPost,
                reelItem = rItem,
                communities = communities,
                currentUserHandle = currentUserHandle,
                onOpenPost = { pid, kind ->
                    selectedAssetId = null
                    onOpenPost?.invoke(pid, kind)
                },
                onTradeMarket = onTradeMarket,
                onSendTraderChat = onSendTraderChat,
                onClose = { selectedAssetId = null },
                onToast = onToast,
            )
        }
    }
}

@Composable
private fun StudioHubTile(
    title: String,
    caption: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(p.bgCard),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(19.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            Text(caption, color = p.inkMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun StudioKzHubTile(
    title: String,
    caption: String,
    badge: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape).background(p.bgCard),
                contentAlignment = Alignment.Center,
            ) {
                KzCoinMark(size = 20.dp)
            }
            Text(
                badge,
                color = p.emerald,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(Color(0x1F10B981)).padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            Text(caption, color = p.inkMuted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun BentoMetricCard(label: String, value: String, delta: String, modifier: Modifier = Modifier) {
    val p = LocalKruzPalette.current
    val deltaColor = when {
        delta.startsWith("-") -> p.crimson
        delta.startsWith("+") -> p.emerald
        else -> p.inkMuted
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = p.inkMuted, fontSize = 12.sp)
        Text(value, color = p.inkPrimary, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
        Text(delta, color = deltaColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun StudioCompactRow(
    icon: ImageVector,
    title: String,
    badge: String? = null,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(19.dp))
            Text(title, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (badge != null) {
                Text(
                    badge,
                    color = p.inkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
        }
    }
}

/** Dark vertical Reels stage card rendered in Account Analytics matching ReelsScreen. */
@Composable
private fun KruzAnalyticsReelCard(
    reel: ReelCardItem,
    viewsOverride: Int? = null,
    onClick: () -> Unit,
) {
    val views = viewsOverride ?: reel.views
    val cover = reel.thumbnailUrl?.takeIf { it.isNotBlank() } ?: reel.posterUrl?.takeIf { it.isNotBlank() }
    val commentTotal = maxOf(reel.commentCount, reel.comments.size)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF141418))
            .border(1.dp, Color(0x18FFFFFF), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
    ) {
        if (!cover.isNullOrBlank()) {
            KruzMediaImage(
                resId = reel.posterRes,
                url = cover,
                contentDescription = reel.caption.ifBlank { "Reel" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0x47000000), Color(0x12000000), Color(0xD9000000)),
                    ),
                ),
        )
        Text(
            reel.badge.ifBlank { "REEL" },
            color = Color.White,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
                .clip(CircleShape)
                .background(Color(0xB30C0C0E))
                .padding(horizontal = 9.dp, vertical = 3.dp),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, end = 66.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KruzAvatar(
                    initials = reel.creatorInitials.ifBlank { "K" },
                    colorHex = reel.creatorColor,
                    drawableRes = reel.creatorAvatarRes,
                    avatarUrl = reel.creatorAvatarUrl,
                    size = 32.dp,
                    isSquare = reel.creatorIsSquare && reel.creatorIsOrg,
                )
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            reel.creatorName.ifBlank { "@${reel.creatorHandle}" },
                            color = Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (reel.creatorVerified || reel.creatorIsOrg || reel.creatorIsGov) {
                            VerifiedBadge(size = 12.5.dp, isOrg = reel.creatorIsOrg, isGov = reel.creatorIsGov)
                        }
                        if (!reel.affiliatedOrg.isNullOrBlank()) {
                            KruzAffiliateBadge(orgName = reel.affiliatedOrg, avatarUrl = reel.affiliatedOrgAvatarUrl, size = 12.5.dp)
                        }
                    }
                    Text(
                        "@${reel.creatorHandle}${if (reel.campus.isNotBlank()) " · ${reel.campus}" else ""}",
                        color = Color(0xCCFFFFFF),
                        fontSize = 11.5.sp,
                        maxLines = 1,
                    )
                }
            }
            if (reel.caption.isNotBlank()) {
                KruzRichText(
                    text = reel.caption,
                    color = Color(0xF5FFFFFF),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x990C0C0E))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                Text(reel.soundTitle.ifBlank { "Original audio" }, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(KruzIcons.HeartFill, contentDescription = "Likes", tint = if (reel.liked) Color(0xFFFF5A36) else Color.White, modifier = Modifier.size(21.dp))
                Text(fmtCardCount(reel.likes), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(KruzIcons.ChatCircleDotsFill, contentDescription = "Comments", tint = Color.White, modifier = Modifier.size(20.dp))
                Text(fmtCardCount(commentTotal), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(KruzIcons.ShareFatFill, contentDescription = "Shares", tint = Color.White, modifier = Modifier.size(19.dp))
                Text(fmtCardCount(reel.shares), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(KruzIcons.ViewsBars, contentDescription = "Views", tint = Color.White.copy(alpha = 0.92f), modifier = Modifier.size(16.dp))
                Text(fmtCardCount(views), color = Color.White.copy(alpha = 0.92f), fontSize = 10.5.sp, fontWeight = FontWeight.Bold, style = TextStyle(fontFeatureSettings = "tnum"))
            }
        }
    }
}
