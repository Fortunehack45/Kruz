package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.kruz.app.R
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.ReelCardItem
import com.kruz.app.model.ReelCommentItem
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMentionSuggestions
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KruzTabletopSplitLayout
import com.kruz.app.ui.components.KzCoinMark
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.activeMentionQuery
import com.kruz.app.ui.components.insertMentionHandle
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette
import java.util.Locale

private fun fmtReel(n: Int): String = if (n >= 1000) {
    val v = n / 1000.0
    val s = String.format(Locale.US, "%.1f", v)
    if (s.endsWith(".0")) "${v.toInt()}K" else "${s}K"
} else "$n"

private fun fmtReelMs(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format(Locale.US, "%d:%02d", m, s)
}

/** Kruz Breathe Reels: containerless top tabs, clean 5-slot rail, sound pill, 24dp comment sheet. */
@Composable
fun ReelsScreen(
    reels: List<ReelCardItem>,
    dataSaver: Boolean,
    initialCommentReelIdx: Int? = null,
    initialReelId: String? = null,
    initialOpenComments: Boolean = false,
    initialCommentId: String? = null,
    focusCommentNonce: Int = 0,
    currentUserId: String? = null,
    currentUserHandle: String = "",
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    selfVerified: Boolean = false,
    selfIsOrg: Boolean = false,
    selfIsGov: Boolean = false,
    repostedReelNotes: Map<String, String> = emptyMap(),
    rankingSignals: com.kruz.app.core.KruzRankingSignals = com.kruz.app.core.KruzRankingSignals(),
    rankingEpoch: Int = 0,
    onAddComment: (String, String, String?, Boolean, String?) -> Unit = { _, _, _, _, _ -> },
    onEditComment: (String, String, String) -> Unit = { _, _, _ -> },
    onDeleteComment: (String, String, String) -> Unit = { _, _, _ -> },
    onToggleCommentLike: (String, String) -> Unit = { _, _ -> },
    onToggleCommentRepost: (String, String) -> Unit = { _, _ -> },
    onToggleCommentBookmark: (String, String) -> Unit = { _, _ -> },
    onQuoteComment: (ReelCardItem, ReelCommentItem) -> Unit = { _, _ -> },
    onShareComment: (ReelCardItem, ReelCommentItem) -> Unit = { _, _ -> },
    onToggleLike: (String) -> Unit = {},
    onToggleBookmark: (String) -> Unit = {},
    onOpenPostMarket: (ReelCardItem) -> Unit = {},
    onTipCreator: (ReelCardItem) -> Unit = {},
    onOpenShareSheet: (ReelCardItem) -> Unit = {},
    onToggleReelRepost: (ReelCardItem) -> Unit = {},
    onOpenRepostNote: (ReelCardItem) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    onDeleteReel: (String) -> Unit = {},
    onOpenPostAnalytics: ((String) -> Unit)? = null,
    onCommentSheetOpenChange: (Boolean) -> Unit = {},
    liveViewCounts: Map<String, Int> = emptyMap(),
    bottomChromeInsetDp: androidx.compose.ui.unit.Dp = 0.dp,
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    var commentReelIdx by remember { mutableStateOf<Int?>(initialCommentReelIdx) }
    var highlightedCommentId by remember { mutableStateOf<String?>(null) }
    val commentListState = androidx.compose.foundation.lazy.rememberLazyListState()
    var repostSheetReelComment by remember { mutableStateOf<Pair<ReelCardItem, ReelCommentItem>?>(null) }
    LaunchedEffect(commentReelIdx != null) { onCommentSheetOpenChange(commentReelIdx != null) }
    DisposableEffect(Unit) { onDispose { onCommentSheetOpenChange(false) } }
    var expandedReplies by remember { mutableStateOf(setOf<String>()) }
    var likedComments by remember { mutableStateOf(setOf<String>()) }
    var followedReels by remember { mutableStateOf(setOf<String>()) }
    var pausedReels by remember { mutableStateOf(setOf<String>()) }
    var commentDraftField by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val commentDraft = commentDraftField.text
    var commentAnon by remember { mutableStateOf(false) }
    var commentMediaUrl by remember(commentReelIdx) { mutableStateOf<String?>(null) }
    var commentGifEmojiTab by remember { mutableStateOf<String?>(null) }
    var editingCommentId by remember { mutableStateOf<String?>(null) }
    var editedCommentBodies by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val commentScope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val pipHost = com.kruz.app.media.LocalKruzPipHost.current
    val inPip = pipHost.isInPipMode
    val layout = LocalKruzLayoutInfo.current
    val isTabletop = layout.posture == KruzPosture.TABLETOP && !inPip
    var heartBursts by remember { mutableStateOf<List<Triple<Long, Offset, Float>>>(emptyList()) }
    var tipsEnabledByHandle by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var replyTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var feedTab by remember { mutableIntStateOf(1) }
    val quickEmojis = listOf("😂", "❤️", "🔥", "😭", "💀", "👏", "😍")

    val reelIdsKey = remember(reels) { reels.map { it.id } }
    val orderedReelIds = remember(reelIdsKey, feedTab, followedReels, rankingEpoch, rankingSignals.followingHandles) {
        val base = when (feedTab) {
            0 -> reels.filter { followedReels.contains(it.id) || rankingSignals.followingHandles.contains(it.creatorHandle.lowercase()) }.ifEmpty { reels }
            2 -> reels.filter { it.isLivePk }.ifEmpty { reels }
            else -> reels
        }
        if (feedTab != 1) base.map { it.id }
        else {
            val inputs = base.map { r ->
                val ageH = com.kruz.app.core.parseRelativeAgeHours(r.timeAgo)
                val aKey = r.creatorHandle.removePrefix("@").lowercase()
                val topics = com.kruz.app.core.inferPostTopics(null, null, "${r.caption} ${r.soundTitle}")
                val (overlap, tw) = com.kruz.app.core.computeTopicAffinityInputs(rankingSignals, topics)
                val aSig = rankingSignals.authorSignals[aKey]
                val avgWatchSecs = if (r.avgDwellMs > 0) r.avgDwellMs / 1000.0 else 6.0
                com.kruz.app.core.ReelFusedInputV18(
                    watchRatio = (avgWatchSecs / 15.0).coerceIn(0.0, 3.0),
                    rewatches = r.rewatches.toDouble(),
                    avgWatchSecs = avgWatchSecs,
                    likes = r.likes.toDouble(),
                    comments = maxOf(r.commentCount, r.comments.size).toDouble(),
                    shares = r.shares.toDouble(),
                    saves = if (r.bookmarked) 1.0 else 0.0,
                    skips = r.skips.toDouble(),
                    ageHours = ageH,
                    isFollowing = followedReels.contains(r.id) || rankingSignals.followingHandles.contains(aKey),
                    campusMatch = rankingSignals.campus.isNotBlank() && r.campus == rankingSignals.campus,
                    interestOverlap = overlap,
                    authorDwellSecs = (aSig?.dwellMs ?: 0L) / 1000.0,
                    authorSkips = (aSig?.skips ?: 0).toDouble(),
                    authorEngagements = (aSig?.engagements ?: 0).toDouble(),
                    topicWeight = tw,
                )
            }
            val scores = com.kruz.app.core.KruzRustEngine.rankReelsV18FusedBatch(inputs)
            base.indices
                .sortedByDescending { scores.getOrElse(it) { 0.0 } }
                .map { base[it].id }
        }
    }
    val visibleReels = remember(orderedReelIds, reels) {
        val byId = reels.associateBy { it.id }
        orderedReelIds.mapNotNull { byId[it] }
    }

    BackHandler(enabled = commentReelIdx != null) {
        commentReelIdx = null
        replyTarget = null
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (visibleReels.isEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(KruzIcons.PlayFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(36.dp))
                Text("No reels yet", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Share the first short clip to light up this feed.",
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 13.5.sp,
                )
            }
        } else {
        key(feedTab) {
            val pagerState = rememberPagerState(pageCount = { visibleReels.size })
            val currentReel = visibleReels.getOrNull(pagerState.currentPage)
            val currentReelPaused = currentReel != null && pausedReels.contains(currentReel.id)
            var activeReelPositionMs by remember { mutableLongStateOf(0L) }
            var activeReelDurationMs by remember { mutableLongStateOf(0L) }
            val activeSeekHandlerRef = remember { mutableStateOf<((Long) -> Unit)?>(null) }

            LaunchedEffect(pagerState.currentPage, visibleReels.size) {
                activeReelPositionMs = 0L
                activeReelDurationMs = 0L
                val cur = visibleReels.getOrNull(pagerState.currentPage)
                if (cur != null) {
                    com.kruz.app.core.KruzFeedTelemetry.onReelEnter(
                        reelId = cur.id,
                        durationMs = 15_000L,
                        authorHandle = cur.creatorHandle,
                        topics = com.kruz.app.core.inferPostTopics(null, null, "${cur.caption} ${cur.soundTitle}"),
                    )
                }
                val prefetchUrls = visibleReels.mapNotNull { it.videoUrl?.takeIf { u -> u.isNotBlank() } }
                com.kruz.app.ui.components.KruzVideoDiskCache.prefetchPrioritized(
                    ctx = ctx,
                    urls = prefetchUrls,
                    currentIndex = pagerState.currentPage,
                    dataSaver = dataSaver,
                    maxQueued = 3,
                )
            }
            DisposableEffect(currentReel?.id) {
                val rid = currentReel?.id
                onDispose {
                    if (!rid.isNullOrBlank()) com.kruz.app.core.KruzFeedTelemetry.onReelExit(rid)
                }
            }

            LaunchedEffect(currentReel?.id, currentReelPaused, commentReelIdx != null) {
                if (currentReel != null && commentReelIdx == null) {
                    val rid = currentReel.id
                    val title = currentReel.caption.ifBlank { "@${currentReel.creatorHandle}" }
                    val sub = currentReel.creatorName.ifBlank { "@${currentReel.creatorHandle}" }
                    pipHost.activeVideo = com.kruz.app.media.ActivePipVideo(
                        id = rid,
                        title = title,
                        subtitle = sub,
                        isPlaying = !currentReelPaused,
                        aspectW = 9,
                        aspectH = 16,
                        onTogglePlayPause = {
                            pausedReels = if (pausedReels.contains(rid)) pausedReels - rid else pausedReels + rid
                        },
                    )
                    com.kruz.app.media.KruzMediaSessionBridge.update(
                        context = ctx,
                        state = com.kruz.app.media.KruzNowPlayingState(
                            mediaId = "reel:$rid",
                            kind = "reel",
                            title = title,
                            subtitle = "$sub · Reel",
                            artworkUrl = currentReel.thumbnailUrl ?: currentReel.posterUrl ?: currentReel.creatorAvatarUrl,
                            isPlaying = !currentReelPaused,
                            positionMs = activeReelPositionMs,
                            durationMs = activeReelDurationMs,
                            canSeek = true,
                        ),
                        onPlayPause = {
                            pausedReels = if (pausedReels.contains(rid)) pausedReels - rid else pausedReels + rid
                        },
                        onSeekTo = { target ->
                            activeSeekHandlerRef.value?.invoke(target)
                        },
                        onSkipBy = { delta ->
                            val dur = activeReelDurationMs.coerceAtLeast(0L)
                            val raw = activeReelPositionMs + delta
                            val target = if (dur > 0L) raw.coerceIn(0L, dur) else raw.coerceAtLeast(0L)
                            activeSeekHandlerRef.value?.invoke(target)
                        },
                    )
                }
            }
            DisposableEffect(Unit) {
                onDispose {
                    pipHost.activeVideo = null
                    currentReel?.id?.let { com.kruz.app.media.KruzMediaSessionBridge.clear(ctx, mediaId = "reel:$it") }
                }
            }
            LaunchedEffect(initialReelId, initialOpenComments, initialCommentId, focusCommentNonce, visibleReels.size) {
                if (!initialReelId.isNullOrBlank()) {
                    val targetIdx = visibleReels.indexOfFirst { it.id == initialReelId }
                    if (targetIdx >= 0) {
                        pagerState.scrollToPage(targetIdx)
                        if (initialOpenComments || !initialCommentId.isNullOrBlank()) {
                            val rIdxResolved = reels.indexOfFirst { it.id == initialReelId }.takeIf { it >= 0 } ?: targetIdx
                            commentReelIdx = rIdxResolved
                            val targetCid = initialCommentId?.takeIf { it.isNotBlank() }
                            val reelObj = reels.getOrNull(rIdxResolved)
                            if (targetCid != null && reelObj != null) {
                                val parentCid = com.kruz.app.model.findReelCommentParentId(reelObj.comments, targetCid)
                                if (parentCid != null) {
                                    expandedReplies = expandedReplies + parentCid
                                }
                                val scrollTopIdx = reelObj.comments
                                    .indexOfFirst { it.id == (parentCid ?: targetCid) }
                                highlightedCommentId = targetCid
                                if (scrollTopIdx >= 0) {
                                    kotlinx.coroutines.delay(140L)
                                    commentListState.animateScrollToItem(scrollTopIdx)
                                }
                                kotlinx.coroutines.delay(2600L)
                                if (highlightedCommentId == targetCid) highlightedCommentId = null
                            }
                        }
                    }
                }
            }
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize().background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
            val tabletStageWidth = minOf(500.dp, maxWidth, (maxHeight * 9f / 16f).coerceIn(340.dp, maxOf(340.dp, maxWidth)))
            VerticalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = if (layout.isTabletOrWide && !isTabletop) {
                    Modifier.width(tabletStageWidth).fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                },
            ) { page ->
                val reel = visibleReels[page]
                val rLiked = reel.liked
                val rReposted = repostedReelNotes.containsKey(reel.id)
                val myRepostNote = repostedReelNotes[reel.id].orEmpty()
                val rSaved = reel.bookmarked
                val rFollowed = followedReels.contains(reel.id)
                val rPaused = pausedReels.contains(reel.id)
                val isSettledPage = pagerState.settledPage == page
                val isSelfReel = currentUserHandle.isNotBlank() && reel.creatorHandle.equals(currentUserHandle, ignoreCase = true)
                val creatorKey = reel.creatorHandle.trim().removePrefix("@").lowercase()
                LaunchedEffect(creatorKey, isSelfReel) {
                    if (!isSelfReel && creatorKey.isNotBlank() && creatorKey !in tipsEnabledByHandle && KruzSupabaseClient.isSignedIn) {
                        KruzSupabaseClient.getCreatorMonetizationPublic(creatorKey).onSuccess { obj ->
                            tipsEnabledByHandle = tipsEnabledByHandle + (creatorKey to obj.optBoolean("tips_enabled", false))
                        }.onFailure {
                            tipsEnabledByHandle = tipsEnabledByHandle + (creatorKey to false)
                        }
                    }
                }
                val canTipReel = !isSelfReel && tipsEnabledByHandle[creatorKey] == true
                var reelProgress by remember(reel.id) { mutableFloatStateOf(0f) }
                var reelPositionMs by remember(reel.id) { mutableLongStateOf(0L) }
                var reelDurationMs by remember(reel.id) { mutableLongStateOf(0L) }
                var reelSeekTargetMs by remember(reel.id) { mutableStateOf<Long?>(null) }
                var reelSeekNonce by remember(reel.id) { mutableIntStateOf(0) }
                var isScrubbing by remember(reel.id) { mutableStateOf(false) }
                var isBuffering by remember(reel.id) { mutableStateOf(false) }
                var scrubPreviewMs by remember(reel.id) { mutableLongStateOf(0L) }
                var lastSyncedPosMs by remember(reel.id) { mutableLongStateOf(-1L) }
                var lastSyncedDurMs by remember(reel.id) { mutableLongStateOf(-1L) }
                var lastSyncClockMs by remember(reel.id) { mutableLongStateOf(0L) }
                var lastDragSeekClockMs by remember(reel.id) { mutableLongStateOf(0L) }
                var lastSeekPerformedClockMs by remember(reel.id) { mutableLongStateOf(0L) }
                var boxWidthPx by remember(reel.id) { mutableFloatStateOf(1f) }
                var barWidthPx by remember(reel.id) { mutableFloatStateOf(1f) }

                LaunchedEffect(isSettledPage) {
                    if (!isSettledPage) {
                        reelPositionMs = 0L
                        reelProgress = 0f
                        isBuffering = false
                    } else if (reelPositionMs > 0L) {
                        reelSeekTargetMs = 0L
                        reelSeekNonce += 1
                        reelPositionMs = 0L
                        reelProgress = 0f
                    }
                }

                val performSeek: (Long) -> Unit = { rawTarget ->
                    val dur = reelDurationMs.coerceAtLeast(0L)
                    val target = if (dur > 0L) rawTarget.coerceIn(0L, dur) else rawTarget.coerceAtLeast(0L)
                    val nowClock = android.os.SystemClock.elapsedRealtime()
                    lastSeekPerformedClockMs = nowClock
                    reelPositionMs = target
                    if (dur > 0L) reelProgress = (target.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    reelSeekTargetMs = target
                    reelSeekNonce += 1
                    if (pagerState.currentPage == page) {
                        activeReelPositionMs = target
                        lastSyncedPosMs = target
                        lastSyncClockMs = nowClock
                        com.kruz.app.media.KruzMediaSessionBridge.syncPosition(
                            mediaId = "reel:${reel.id}",
                            positionMs = target,
                            durationMs = dur,
                            isPlaying = !rPaused,
                            speed = 1f,
                        )
                    }
                }
                if (pagerState.currentPage == page) {
                    SideEffect {
                        activeSeekHandlerRef.value = performSeek
                    }
                }

                val handleTimeUpdate: (Long, Long) -> Unit = { pos, dur ->
                    if (dur > 0L) reelDurationMs = dur
                    val nowClock = android.os.SystemClock.elapsedRealtime()
                    val insideSeekGuard = lastSeekPerformedClockMs > 0L && (nowClock - lastSeekPerformedClockMs) < 350L
                    if (!isScrubbing && !insideSeekGuard) {
                        reelPositionMs = pos
                        if (dur > 0L) reelProgress = (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                    }
                    if (pagerState.currentPage == page && !insideSeekGuard) {
                        activeReelPositionMs = pos
                        if (dur > 0L) activeReelDurationMs = dur
                        com.kruz.app.core.KruzFeedTelemetry.onReelProgress(reel.id, pos, dur)
                        val durAppeared = lastSyncedDurMs <= 0L && dur > 0L
                        val wrapped = lastSyncedPosMs > 0L && pos + 1200L < lastSyncedPosMs
                        if (durAppeared || wrapped || nowClock - lastSyncClockMs >= 1200L) {
                            lastSyncedPosMs = pos
                            lastSyncedDurMs = dur
                            lastSyncClockMs = nowClock
                            com.kruz.app.media.KruzMediaSessionBridge.syncPosition(
                                mediaId = "reel:${reel.id}",
                                positionMs = pos,
                                durationMs = dur,
                                isPlaying = !rPaused,
                                speed = 1f,
                            )
                        }
                    }
                }

                val videoStageContent: @Composable BoxScope.() -> Unit = {
                if (reel.isLivePk && (reel.opponentPosterRes != null || !reel.opponentPosterUrl.isNullOrBlank())) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        com.kruz.app.ui.components.KruzVideoPlayer(
                            videoUrl = reel.videoUrl?.takeIf { it.isNotBlank() },
                            fallbackResId = reel.posterRes,
                            posterUrl = reel.thumbnailUrl ?: reel.posterUrl,
                            isPlaying = !rPaused && isSettledPage,
                            isMuted = false,
                            looping = true,
                            manageAudioFocus = false,
                            seekToMs = reelSeekTargetMs,
                            seekNonce = reelSeekNonce,
                            onTimeUpdate = handleTimeUpdate,
                            onBufferingChange = { isBuffering = it },
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        com.kruz.app.ui.components.KruzMediaImage(
                            resId = reel.opponentPosterRes,
                            url = reel.opponentPosterUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                } else {
                    com.kruz.app.ui.components.KruzVideoPlayer(
                        videoUrl = reel.videoUrl?.takeIf { it.isNotBlank() },
                        fallbackResId = reel.posterRes,
                        posterUrl = reel.thumbnailUrl ?: reel.posterUrl,
                        isPlaying = !rPaused && isSettledPage,
                        isMuted = false,
                        looping = true,
                        manageAudioFocus = false,
                        seekToMs = reelSeekTargetMs,
                        seekNonce = reelSeekNonce,
                        onTimeUpdate = handleTimeUpdate,
                        onBufferingChange = { isBuffering = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (isBuffering && isSettledPage && !rPaused && !inPip) {
                    androidx.compose.material3.CircularProgressIndicator(
                        color = Color.White.copy(alpha = 0.85f),
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.align(Alignment.Center).size(34.dp),
                    )
                }

                // Scrims for legibility over bright daytime photos
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color(0x88000000),
                            0.18f to Color.Transparent,
                            0.62f to Color.Transparent,
                            1f to Color(0xD9000000),
                        ),
                    ),
                )

                // Live PK score bar (no Gift pill)
                if (reel.isLivePk) {
                    val total = (reel.hostScore + reel.opponentScore).coerceAtLeast(1)
                    val hostFrac = reel.hostScore.toFloat() / total
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(top = 56.dp, start = 16.dp, end = 16.dp)
                            .fillMaxWidth()
                            .height(20.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF27272E)),
                    ) {
                        Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(hostFrac).background(p.brand))
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("${reel.campus} · ${reel.hostScore}", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            Text("${reel.opponentScore} · ${reel.opponentCampus}", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (rPaused && !inPip) {
                    Box(
                        modifier = Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape).background(Color(0x8A000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.PlayFill, contentDescription = "Paused", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                }

                // Floating TikTok-style Kruz coral double-tap heart bursts
                if (!inPip && pagerState.currentPage == page) {
                    val dens = androidx.compose.ui.platform.LocalDensity.current
                    heartBursts.forEach { (bId, pos, angle) ->
                        key(bId) {
                            val sc = remember { Animatable(0.35f) }
                            val al = remember { Animatable(1f) }
                            val dy = remember { Animatable(0f) }
                            LaunchedEffect(Unit) {
                                launch {
                                    sc.animateTo(1.28f, tween(160, easing = FastOutSlowInEasing))
                                    sc.animateTo(1.0f, tween(120, easing = FastOutSlowInEasing))
                                    delay(160)
                                    sc.animateTo(1.42f, tween(260, easing = FastOutSlowInEasing))
                                }
                                launch {
                                    dy.animateTo(-48f, tween(680, easing = FastOutSlowInEasing))
                                }
                                launch {
                                    delay(360)
                                    al.animateTo(0f, tween(320))
                                }
                            }
                            val xDp = with(dens) { pos.x.toDp() } - 42.dp
                            val yDp = with(dens) { pos.y.toDp() } - 42.dp
                            Icon(
                                imageVector = KruzIcons.HeartFill,
                                contentDescription = null,
                                tint = Color(0xFFFF5A36),
                                modifier = Modifier
                                    .offset(x = xDp, y = yDp + dy.value.dp)
                                    .size(84.dp)
                                    .graphicsLayer {
                                        scaleX = sc.value
                                        scaleY = sc.value
                                        rotationZ = angle
                                        alpha = al.value
                                    },
                            )
                        }
                    }
                }
                }

                val latestRLiked by rememberUpdatedState(rLiked)
                val stageMod = Modifier
                    .fillMaxSize()
                    .onSizeChanged { if (it.width > 0) boxWidthPx = it.width.toFloat() }
                    .pointerInput(reel.id) {
                        detectTapGestures(
                            onTap = {
                                pausedReels = if (pausedReels.contains(reel.id)) pausedReels - reel.id else pausedReels + reel.id
                            },
                            onDoubleTap = { tapOffset ->
                                if (!latestRLiked) onToggleLike(reel.id)
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                val bId = System.nanoTime()
                                val tilt = ((kotlin.random.Random.nextFloat() * 24f) - 12f)
                                heartBursts = (heartBursts + Triple(bId, tapOffset, tilt)).takeLast(6)
                                commentScope.launch {
                                    delay(720L)
                                    heartBursts = heartBursts.filterNot { it.first == bId }
                                }
                            },
                        )
                    }
                    .pointerInput(reel.id, reelDurationMs) {
                        if (reelDurationMs <= 0L) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = {
                                isScrubbing = true
                                scrubPreviewMs = reelPositionMs.coerceIn(0L, reelDurationMs)
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                val spanMs = reelDurationMs.coerceAtMost(60_000L).toFloat()
                                val deltaMs = (dragAmount / boxWidthPx.coerceAtLeast(1f)) * spanMs
                                val nextMs = (scrubPreviewMs + deltaMs.toLong()).coerceIn(0L, reelDurationMs)
                                scrubPreviewMs = nextMs
                                reelProgress = (nextMs.toFloat() / reelDurationMs.toFloat()).coerceIn(0f, 1f)
                                val nowClock = android.os.SystemClock.elapsedRealtime()
                                if (nowClock - lastDragSeekClockMs >= 140L) {
                                    lastDragSeekClockMs = nowClock
                                    reelSeekTargetMs = nextMs
                                    reelSeekNonce += 1
                                }
                            },
                            onDragEnd = {
                                val target = scrubPreviewMs
                                isScrubbing = false
                                performSeek(target)
                            },
                            onDragCancel = {
                                isScrubbing = false
                            },
                        )
                    }

                if (isTabletop) {
                    KruzTabletopSplitLayout(
                        topBackground = Color.Black,
                        bottomBackground = Color(0xFF0C0C0E),
                        topPane = {
                            Box(modifier = stageMod, content = videoStageContent)
                        },
                        bottomPane = {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.clickable { onOpenProfile(reel.creatorHandle) },
                                    ) {
                                        KruzAvatar(
                                            initials = reel.creatorInitials,
                                            colorHex = reel.creatorColor,
                                            drawableRes = reel.creatorAvatarRes,
                                            avatarUrl = reel.creatorAvatarUrl ?: if (isSelfReel) userAvatarUrl else null,
                                            isSelfAvatar = isSelfReel,
                                            isSquare = reel.creatorIsSquare && reel.creatorIsOrg,
                                            size = 34.dp,
                                        )
                                        Text(reel.creatorName.ifBlank { "@${reel.creatorHandle}" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                                        if (reel.creatorVerified || reel.creatorIsOrg || reel.creatorIsGov) {
                                            VerifiedBadge(size = 13.dp, isOrg = reel.creatorIsOrg, isGov = reel.creatorIsGov)
                                        }
                                        Text(reel.campus, color = Color(0xFF9CA3AF), fontSize = 11.5.sp)
                                    }
                                    if (reel.caption.isNotBlank()) {
                                        KruzRichText(
                                            text = reel.caption,
                                            color = Color(0xFFF5F5F7),
                                            fontSize = 13.5.sp,
                                            lineHeight = 19.sp,
                                            onMentionClick = onOpenProfile,
                                            onHashtagClick = { onSearchHashtag("#$it") },
                                            onCommunityClick = onOpenCommunity,
                                        )
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceAround,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onToggleLike(reel.id) }) {
                                            Icon(KruzIcons.HeartFill, contentDescription = "Like", tint = if (rLiked) p.brand else Color.White, modifier = Modifier.size(24.dp))
                                            Text(fmtReel(reel.likes), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { commentReelIdx = reels.indexOfFirst { it.id == reel.id }.coerceAtLeast(0) }) {
                                            Icon(KruzIcons.ChatCircleDotsFill, contentDescription = "Comments", tint = Color.White, modifier = Modifier.size(24.dp))
                                            Text(fmtReel(if (reel.commentCount > 0) reel.commentCount else reel.comments.size), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onToggleBookmark(reel.id) }) {
                                            Icon(KruzIcons.BookmarkSimpleFill, contentDescription = "Save", tint = if (rSaved) p.brand else Color.White, modifier = Modifier.size(23.dp))
                                            Text(if (rSaved) "Saved" else "Save", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onOpenPostMarket(reel) }) {
                                            KzCoinMark(size = 22.dp)
                                            Text("KZ", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onToggleReelRepost(reel) }) {
                                            Icon(
                                                KruzIcons.RepeatBold,
                                                contentDescription = if (rReposted) "Remove repost" else "Repost",
                                                tint = if (rReposted) Color(0xFFF5B82E) else Color.White,
                                                modifier = Modifier.size(22.dp),
                                            )
                                            Text(
                                                if (reel.shares > 0) fmtReel(reel.shares) else "Repost",
                                                color = if (rReposted) Color(0xFFF5B82E) else Color.White,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onOpenShareSheet(reel) }) {
                                            Icon(KruzIcons.ShareFatFill, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(22.dp))
                                            Text("Share", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                        val reelViewsDisplay = liveViewCounts[reel.id] ?: reel.views
                                        if (reelViewsDisplay > 0 || isSelfReel) {
                                            val canOpenReelStats = isSelfReel && onOpenPostAnalytics != null
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                modifier = if (canOpenReelStats) Modifier.clickable { onOpenPostAnalytics?.invoke(reel.id) } else Modifier,
                                            ) {
                                                Icon(KruzIcons.ViewsBars, contentDescription = if (canOpenReelStats) "Reel analytics ($reelViewsDisplay views)" else "$reelViewsDisplay views", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(17.dp))
                                                Text(com.kruz.app.ui.components.fmtCardCount(reelViewsDisplay), color = Color.White.copy(alpha = 0.9f), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                                            }
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(32.dp)
                                            .onSizeChanged { if (it.width > 0) barWidthPx = it.width.toFloat() },
                                        contentAlignment = Alignment.BottomStart,
                                    ) {
                                        ReelsScrubBarVisual(
                                            progress = reelProgress,
                                            isScrubbing = isScrubbing,
                                            barWidthPx = barWidthPx,
                                            activeColor = p.brand,
                                        )
                                    }
                                }
                            }
                        },
                    )
                } else {
                Box(modifier = stageMod) {
                videoStageContent()

                if (!inPip) {
                // Creator caption + sound pill bottom-left
                Column(
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 78.dp, bottom = 18.dp + bottomChromeInsetDp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (rReposted) {
                        val hasNote = myRepostNote.isNotBlank()
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xD4121216))
                                .border(
                                    1.dp,
                                    if (hasNote) Color(0x73F5B82E) else Color(0x33FFFFFF),
                                    RoundedCornerShape(18.dp),
                                )
                                .clickable { onOpenRepostNote(reel) }
                                .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box {
                                KruzAvatar("K", 0xFF2E323B, userAvatarRes, isSelfAvatar = true, size = 20.dp)
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFF5B82E)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.RepeatBold, contentDescription = null, tint = Color(0xFF0C0C0E), modifier = Modifier.size(6.5.dp))
                                }
                            }
                            if (hasNote) {
                                Text(
                                    myRepostNote,
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Icon(KruzIcons.PencilSimpleLine, contentDescription = "Edit thought", tint = Color(0xDDF5B82E), modifier = Modifier.size(11.dp))
                            } else {
                                Text("You reposted", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text("·", color = Color(0x88FFFFFF), fontSize = 11.sp)
                                Text("Add a thought", color = Color(0xFFF5B82E), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Icon(KruzIcons.PencilSimpleLine, contentDescription = null, tint = Color(0xFFF5B82E), modifier = Modifier.size(11.dp))
                            }
                        }
                    } else if (reel.friendRepostAuthor != null) {
                        val hasFriendNote = !reel.friendRepostNote.isNullOrBlank()
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xD4121216))
                                .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(18.dp))
                                .clickable { onToast("${reel.friendRepostAuthor} reposted this reel") }
                                .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Box {
                                KruzAvatar(
                                    reel.friendRepostInitials ?: reel.friendRepostAuthor.take(2),
                                    reel.friendRepostColor,
                                    reel.friendRepostAvatarRes,
                                    avatarUrl = reel.friendRepostAvatarUrl,
                                    isSquare = reel.friendRepostIsSquare,
                                    size = 20.dp,
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFF5B82E)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.RepeatBold, contentDescription = null, tint = Color(0xFF0C0C0E), modifier = Modifier.size(6.5.dp))
                                }
                            }
                            Text(
                                if (hasFriendNote) reel.friendRepostNote!! else "${reel.friendRepostAuthor} reposted",
                                color = Color.White,
                                fontSize = if (hasFriendNote) 12.5.sp else 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.clickable { onOpenProfile(reel.creatorHandle) },
                    ) {
                        val displayCreator = reel.creatorName.ifBlank { "@${reel.creatorHandle}" }
                        Text(displayCreator, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        if (reel.creatorName.isNotBlank()) {
                            Text("@${reel.creatorHandle}", color = Color.White.copy(alpha = 0.72f), fontSize = 12.5.sp)
                        }
                        if (reel.creatorVerified || reel.creatorIsOrg || reel.creatorIsGov) {
                            VerifiedBadge(size = 13.5.dp, isOrg = reel.creatorIsOrg, isGov = reel.creatorIsGov)
                        }
                        val cleanAffil = reel.affiliatedOrg?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                        if (cleanAffil != null) {
                            KruzAffiliateBadge(
                                orgName = cleanAffil,
                                avatarUrl = reel.affiliatedOrgAvatarUrl,
                                size = 14.dp,
                                onClick = { onOpenProfile(cleanAffil.removePrefix("@")) },
                            )
                        }
                        Text(
                            reel.campus,
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x9E0C0C0E))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    if (reel.caption.isNotBlank()) {
                        KruzRichText(
                            text = reel.caption,
                            color = Color(0xFFF5F5F7),
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            onMentionClick = onOpenProfile,
                            onHashtagClick = { onSearchHashtag("#$it") },
                            onCommunityClick = onOpenCommunity,
                        )
                    }
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x8C0C0C0E))
                            .clickable { onToast("Sound: ${reel.soundTitle}") }
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                        Text(
                            reel.soundTitle,
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                // Spacious 5-slot right rail (no vinyl disc, no gift pill)
                Column(
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 18.dp + bottomChromeInsetDp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    val avShape = if (reel.creatorIsSquare && reel.creatorIsOrg) RoundedCornerShape(12.dp) else CircleShape
                    Box(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (isSelfReel) {
                                    onOpenProfile(reel.creatorHandle)
                                } else {
                                    val nextFollowing = !rFollowed
                                    followedReels = if (nextFollowing) followedReels + reel.id else followedReels - reel.id
                                    if (com.kruz.app.data.KruzSupabaseClient.isSignedIn) {
                                        commentScope.launch {
                                            com.kruz.app.data.KruzSupabaseClient.toggleFollow(reel.creatorHandle)
                                                .onFailure {
                                                    followedReels = if (nextFollowing) followedReels - reel.id else followedReels + reel.id
                                                    onToast(it.message ?: "Could not update follow")
                                                }
                                        }
                                    }
                                    onToast(if (nextFollowing) "Following @${reel.creatorHandle}" else "Unfollowed @${reel.creatorHandle}")
                                }
                            },
                    ) {
                        Box(modifier = Modifier.border(2.dp, Color.White, avShape)) {
                            KruzAvatar(
                                initials = reel.creatorInitials,
                                colorHex = reel.creatorColor,
                                drawableRes = reel.creatorAvatarRes,
                                avatarUrl = reel.creatorAvatarUrl ?: if (isSelfReel) userAvatarUrl else null,
                                isSelfAvatar = isSelfReel,
                                isSquare = reel.creatorIsSquare && reel.creatorIsOrg,
                                size = 44.dp,
                            )
                        }
                        if (!isSelfReel) {
                            TikTokFollowBadge(
                                followed = rFollowed,
                                reelId = reel.id,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .offset(y = 8.dp),
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onToggleLike(reel.id) }) {
                        Icon(KruzIcons.HeartFill, contentDescription = "Like", tint = if (rLiked) p.brand else Color.White, modifier = Modifier.size(30.dp))
                        Text(fmtReel(reel.likes), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { commentReelIdx = reels.indexOfFirst { it.id == reel.id }.coerceAtLeast(0) }) {
                        Icon(KruzIcons.ChatCircleDotsFill, contentDescription = "Comments", tint = Color.White, modifier = Modifier.size(28.dp))
                        Text(fmtReel(if (reel.commentCount > 0) reel.commentCount else reel.comments.size), color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onToggleBookmark(reel.id) }) {
                        Icon(KruzIcons.BookmarkSimpleFill, contentDescription = "Save", tint = if (rSaved) p.brand else Color.White, modifier = Modifier.size(27.dp))
                        Text(if (rSaved) "Saved" else "Save", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (canTipReel) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.clickable { onTipCreator(reel) }) {
                            Icon(KruzIcons.CoinsFill, contentDescription = "Tip creator", tint = p.brand, modifier = Modifier.size(25.dp))
                            Text("Tip", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.clickable { onOpenPostMarket(reel) }) {
                        KzCoinMark(size = 26.dp)
                        Text("KZ", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onToggleReelRepost(reel) }) {
                        Icon(
                            KruzIcons.RepeatBold,
                            contentDescription = if (rReposted) "Remove repost" else "Repost",
                            tint = if (rReposted) Color(0xFFF5B82E) else Color.White,
                            modifier = Modifier.size(27.dp),
                        )
                        Text(
                            if (reel.shares > 0) fmtReel(reel.shares) else "Repost",
                            color = if (rReposted) Color(0xFFF5B82E) else Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onOpenShareSheet(reel) }) {
                        Icon(KruzIcons.ShareFatFill, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(26.dp))
                        Text("Share", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    val reelViewsDisplayFull = liveViewCounts[reel.id] ?: reel.views
                    if (reelViewsDisplayFull > 0 || isSelfReel) {
                        val canOpenReelStats = isSelfReel && onOpenPostAnalytics != null
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = if (canOpenReelStats) Modifier.clickable { onOpenPostAnalytics?.invoke(reel.id) } else Modifier,
                        ) {
                            Icon(KruzIcons.ViewsBars, contentDescription = if (canOpenReelStats) "Reel analytics ($reelViewsDisplayFull views)" else "$reelViewsDisplayFull views", tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(19.dp))
                            Text(com.kruz.app.ui.components.fmtCardCount(reelViewsDisplayFull), color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                        }
                    }
                    KruzSpinningAudioDisc(
                        avatarUrl = reel.creatorAvatarUrl ?: if (isSelfReel) userAvatarUrl else null,
                        avatarRes = reel.creatorAvatarRes,
                        initials = reel.creatorInitials,
                        colorHex = reel.creatorColor,
                        isPlaying = !rPaused && pagerState.currentPage == page,
                        onClick = { onToast("Sound: ${reel.soundTitle}") },
                    )
                }

                // Floating TikTok-style scrub time pill while dragging horizontally
                if (isScrubbing && reelDurationMs > 0L) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 22.dp)
                            .clip(CircleShape)
                            .background(Color(0xD4101217))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            fmtReelMs(scrubPreviewMs),
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                        Text("/", color = Color(0x88FFFFFF), fontSize = 12.sp)
                        Text(
                            fmtReelMs(reelDurationMs),
                            color = Color(0xB8FFFFFF),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }

                // Interactive TikTok-style bottom progress & scrub bar
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(32.dp)
                        .onSizeChanged { if (it.width > 0) barWidthPx = it.width.toFloat() }
                        .pointerInput(reel.id, reelDurationMs) {
                            if (reelDurationMs <= 0L) return@pointerInput
                            detectTapGestures { offset ->
                                val frac = (offset.x / barWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                performSeek((frac * reelDurationMs).toLong())
                            }
                        }
                        .pointerInput(reel.id, reelDurationMs) {
                            if (reelDurationMs <= 0L) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = { startOffset ->
                                    isScrubbing = true
                                    val frac = (startOffset.x / barWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val target = (frac * reelDurationMs).toLong()
                                    scrubPreviewMs = target
                                    reelProgress = frac
                                },
                                onHorizontalDrag = { change, _ ->
                                    change.consume()
                                    val frac = (change.position.x / barWidthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val target = (frac * reelDurationMs).toLong()
                                    scrubPreviewMs = target
                                    reelProgress = frac
                                    val nowClock = android.os.SystemClock.elapsedRealtime()
                                    if (nowClock - lastDragSeekClockMs >= 140L) {
                                        lastDragSeekClockMs = nowClock
                                        reelSeekTargetMs = target
                                        reelSeekNonce += 1
                                    }
                                },
                                onDragEnd = {
                                    val target = scrubPreviewMs
                                    isScrubbing = false
                                    performSeek(target)
                                },
                                onDragCancel = {
                                    isScrubbing = false
                                },
                            )
                        },
                    contentAlignment = Alignment.BottomStart,
                ) {
                    ReelsScrubBarVisual(
                        progress = reelProgress,
                        isScrubbing = isScrubbing,
                        barWidthPx = barWidthPx,
                        activeColor = p.brand,
                    )
                }
                } // end !inPip
            }
            }
        }
        }
        }
        }

        // Containerless TikTok-style top switcher (Following | For You | Live)
        if (!inPip) Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf("Following", "For You", "Live").forEachIndexed { idx, label ->
                val active = feedTab == idx
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { feedTab = idx },
                ) {
                    Text(
                        label,
                        style = TextStyle(
                            color = if (active) Color.White else Color(0xB8FFFFFF),
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 15.sp,
                            shadow = Shadow(
                                color = Color(0xA6000000),
                                offset = Offset(0f, 1.5f),
                                blurRadius = 6f,
                            ),
                        ),
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (active) Color.White else Color.Transparent),
                    )
                }
            }
        }

        // Solid opaque draggable comment bottom sheet (66% default -> 92% expanded)
        val rIdx = commentReelIdx
        val commentReel = rIdx?.let { reels.getOrNull(it) }
        if (commentReel != null) {
            val reel = commentReel
            KruzDraggableSheet(
                defaultHeightFraction = 0.66f,
                expandedHeightFraction = 0.92f,
                allowExpand = true,
                scrimMaxAlpha = 0.44f,
                sheetBg = p.sheetBg,
                topCornerRadius = 24.dp,
                onDismiss = { commentReelIdx = null },
                headerContent = {
                    Box(modifier = Modifier.fillMaxWidth().height(42.dp).padding(horizontal = 14.dp)) {
                        val formattedComments = java.text.NumberFormat.getNumberInstance(Locale.US).format(maxOf(reel.commentCount, reel.comments.size))
                        Text(
                            "$formattedComments comments",
                            color = p.inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.align(Alignment.Center),
                        )
                        Icon(
                            KruzIcons.XBold,
                            contentDescription = "Close",
                            tint = p.inkSecondary,
                            modifier = Modifier.align(Alignment.CenterEnd).size(18.dp).clickable { commentReelIdx = null },
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                },
            ) {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {

                    LazyColumn(state = commentListState, modifier = Modifier.weight(1f).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(reel.comments, key = { it.id }) { rawC ->
                            val c = editedCommentBodies[rawC.id]?.let { rawC.copy(text = it) } ?: rawC
                            val isMine = (!currentUserId.isNullOrBlank() && c.authorId == currentUserId) ||
                                (!c.anonymousMask && currentUserHandle.isNotBlank() && c.user.equals(currentUserHandle, ignoreCase = true))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReelCommentRow(
                                    c = c,
                                    isReply = false,
                                    isSelf = isMine,
                                    selfVerified = selfVerified,
                                    selfIsOrg = selfIsOrg,
                                    selfIsGov = selfIsGov,
                                    liked = c.liked || likedComments.contains(c.id),
                                    highlighted = highlightedCommentId == c.id,
                                    hasReplies = c.replies.isNotEmpty(),
                                    expanded = expandedReplies.contains(c.id),
                                    onLike = { id ->
                                        likedComments = if (likedComments.contains(id)) likedComments - id else likedComments + id
                                        onToggleCommentLike(reel.id, id)
                                    },
                                    onRepost = { _ -> repostSheetReelComment = reel to c },
                                    onBookmark = { id -> onToggleCommentBookmark(reel.id, id) },
                                    onQuote = { target ->
                                        commentReelIdx = null
                                        onQuoteComment(reel, target)
                                    },
                                    onReply = { target ->
                                        editingCommentId = null
                                        replyTarget = c.id to target.user
                                    },
                                    onEdit = { target ->
                                        replyTarget = null
                                        editingCommentId = target.id
                                        commentDraftField = com.kruz.app.ui.components.textFieldValueAtEnd(target.text)
                                    },
                                    onDelete = { target ->
                                        if (replyTarget?.first == target.id) replyTarget = null
                                        if (editingCommentId == target.id) editingCommentId = null
                                        onDeleteComment(reel.id, target.id, target.text)
                                    },
                                    onShare = { target -> onShareComment(reel, target) },
                                    onOpenProfile = onOpenProfile,
                                    onToggleReplies = { expandedReplies = if (expandedReplies.contains(c.id)) expandedReplies - c.id else expandedReplies + c.id },
                                )
                                if (expandedReplies.contains(c.id)) {
                                    c.replies.forEach { rawR ->
                                        val r = editedCommentBodies[rawR.id]?.let { rawR.copy(text = it) } ?: rawR
                                        val isReplyMine = (!currentUserId.isNullOrBlank() && r.authorId == currentUserId) ||
                                            (!r.anonymousMask && currentUserHandle.isNotBlank() && r.user.equals(currentUserHandle, ignoreCase = true))
                                        Box(modifier = Modifier.padding(start = 44.dp)) {
                                            ReelCommentRow(
                                                c = r,
                                                isReply = true,
                                                isSelf = isReplyMine,
                                                selfVerified = selfVerified,
                                                selfIsOrg = selfIsOrg,
                                                selfIsGov = selfIsGov,
                                                liked = r.liked || likedComments.contains(r.id),
                                                highlighted = highlightedCommentId == r.id,
                                                hasReplies = false,
                                                expanded = false,
                                                onLike = { id ->
                                                    likedComments = if (likedComments.contains(id)) likedComments - id else likedComments + id
                                                    onToggleCommentLike(reel.id, id)
                                                },
                                                onRepost = { _ -> repostSheetReelComment = reel to r },
                                                onBookmark = { id -> onToggleCommentBookmark(reel.id, id) },
                                                onQuote = { target ->
                                                    commentReelIdx = null
                                                    onQuoteComment(reel, target)
                                                },
                                                onReply = { target ->
                                                    editingCommentId = null
                                                    replyTarget = c.id to target.user
                                                },
                                                onEdit = { target ->
                                                    replyTarget = null
                                                    editingCommentId = target.id
                                                    commentDraftField = com.kruz.app.ui.components.textFieldValueAtEnd(target.text)
                                                },
                                                onDelete = { target ->
                                                    if (replyTarget?.first == target.id) replyTarget = null
                                                    if (editingCommentId == target.id) editingCommentId = null
                                                    onDeleteComment(reel.id, target.id, target.text)
                                                },
                                                onShare = { target -> onShareComment(reel, target) },
                                                onOpenProfile = onOpenProfile,
                                                onToggleReplies = {},
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val rMentionQuery = activeMentionQuery(commentDraft)
                    if (rMentionQuery != null) {
                        KruzMentionSuggestions(
                            query = rMentionQuery,
                            onSelect = { handle ->
                                val next = insertMentionHandle(commentDraft, handle)
                                commentDraftField = com.kruz.app.ui.components.textFieldValueAtEnd(next)
                            },
                        )
                    }
                    val rEmojiQuery = com.kruz.app.ui.components.activeEmojiShortcodeQuery(commentDraft)
                    if (rEmojiQuery != null) {
                        com.kruz.app.ui.components.KruzEmojiShortcodeSuggestions(
                            query = rEmojiQuery,
                            onSelect = { em ->
                                commentDraftField = com.kruz.app.ui.components.textFieldValueAtEnd(
                                    com.kruz.app.ui.components.insertCustomEmojiTokenAtTail(commentDraft, em),
                                )
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                    Column(modifier = Modifier.fillMaxWidth().background(p.sheetBg).navigationBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (editingCommentId != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Editing comment (15-min Premium window)", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Icon(KruzIcons.XBold, contentDescription = "Cancel edit", tint = p.inkMuted, modifier = Modifier.size(13.dp).clickable { editingCommentId = null; commentDraftField = androidx.compose.ui.text.input.TextFieldValue("") })
                            }
                        }
                        replyTarget?.let { (_, user) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Replying to @$user", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Icon(KruzIcons.XBold, contentDescription = "Cancel reply", tint = p.inkMuted, modifier = Modifier.size(13.dp).clickable { replyTarget = null })
                            }
                        }
                        val attachedReelGif = commentMediaUrl
                        if (!attachedReelGif.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .width(116.dp)
                                    .height(80.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.bgCard),
                            ) {
                                com.kruz.app.ui.components.KruzMediaImage(
                                    resId = null,
                                    url = attachedReelGif,
                                    contentDescription = "GIF attachment",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.65f))
                                        .clickable { commentMediaUrl = null },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.XBold, contentDescription = "Remove GIF", tint = Color.White, modifier = Modifier.size(11.dp))
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            quickEmojis.forEach { em ->
                                Text(
                                    em,
                                    fontSize = 20.sp,
                                    modifier = Modifier.clickable {
                                        val cur = commentDraftField
                                        val start = cur.selection.min.coerceIn(0, cur.text.length)
                                        val end = cur.selection.max.coerceIn(0, cur.text.length)
                                        val next = cur.text.substring(0, start) + em + cur.text.substring(end)
                                        commentDraftField = androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(start + em.length))
                                    },
                                )
                            }
                        }
                        if (commentAnon) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(KruzIcons.EyeSlashFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                                    Text("Commenting anonymously", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Text("Turn off", color = p.inkMuted, fontSize = 12.sp, modifier = Modifier.clickable { commentAnon = false })
                            }
                        }
                        val canSendReelComment = commentDraft.isNotBlank() || !commentMediaUrl.isNullOrBlank()
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(if (commentAnon) p.brand.copy(alpha = 0.16f) else p.bgCard)
                                    .border(if (commentAnon) 1.dp else 0.dp, if (commentAnon) p.brand.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
                                    .clickable { commentAnon = !commentAnon },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (commentAnon) KruzIcons.EyeSlashFill else KruzIcons.EyeSlash,
                                    contentDescription = "Toggle anonymous comment",
                                    tint = if (commentAnon) p.brand else p.inkSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.weight(1f).height(38.dp).clip(CircleShape).background(p.bgCard).padding(start = 14.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                com.kruz.app.ui.components.KruzRichTextField(
                                    value = commentDraftField,
                                    onValueChange = { commentDraftField = it },
                                    placeholder = if (commentAnon) "Add anonymous comment..." else "Add comment...",
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                                    placeholderColor = p.inkMuted,
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .border(1.dp, p.inkSecondary, RoundedCornerShape(5.dp))
                                        .clickable { commentGifEmojiTab = "gif" }
                                        .padding(horizontal = 4.dp, vertical = 1.dp),
                                ) {
                                    Text("GIF", color = p.inkSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Icon(
                                    KruzIcons.Smiley,
                                    contentDescription = "Emoji",
                                    tint = p.inkSecondary,
                                    modifier = Modifier.size(17.dp).clickable { commentGifEmojiTab = "custom" },
                                )
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(if (canSendReelComment) p.brand else p.borderStrong)
                                        .clickable(enabled = canSendReelComment) {
                                            val editId = editingCommentId
                                            val text = commentDraft.trim()
                                            if (editId != null) {
                                                editedCommentBodies = editedCommentBodies + (editId to text)
                                                editingCommentId = null
                                                commentDraftField = androidx.compose.ui.text.input.TextFieldValue("")
                                                onEditComment(reel.id, editId, text)
                                            } else {
                                                onAddComment(reel.id, text, replyTarget?.first, commentAnon, commentMediaUrl)
                                                replyTarget?.first?.let { pid -> expandedReplies = expandedReplies + pid }
                                                commentDraftField = androidx.compose.ui.text.input.TextFieldValue("")
                                                commentMediaUrl = null
                                                replyTarget = null
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        KruzIcons.ArrowUpBold,
                                        contentDescription = "Send",
                                        tint = if (canSendReelComment) Color.White else p.inkMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        commentGifEmojiTab?.let { startTab ->
            com.kruz.app.ui.components.KruzGifEmojiSheet(
                initialTab = startTab,
                allowGif = true,
                onSelectGif = { gif ->
                    commentMediaUrl = gif.url
                    commentGifEmojiTab = null
                },
                onSelectEmoji = { token ->
                    val cur = commentDraftField
                    val start = cur.selection.min.coerceIn(0, cur.text.length)
                    val end = cur.selection.max.coerceIn(0, cur.text.length)
                    val next = cur.text.substring(0, start) + token + cur.text.substring(end)
                    commentDraftField = androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(start + token.length))
                    commentGifEmojiTab = null
                },
                onDismiss = { commentGifEmojiTab = null },
            )
        }

        repostSheetReelComment?.let { (targetReel, targetComment) ->
            RepostActionSheet(
                reposted = targetComment.reposted,
                onRepost = {
                    onToggleCommentRepost(targetReel.id, targetComment.id)
                    repostSheetReelComment = null
                },
                onQuote = {
                    repostSheetReelComment = null
                    commentReelIdx = null
                    onQuoteComment(targetReel, targetComment)
                },
                onDismiss = { repostSheetReelComment = null },
            )
        }
    }
}

@Composable
internal fun ReelsScrubBarVisual(
    progress: Float,
    isScrubbing: Boolean,
    barWidthPx: Float,
    activeColor: Color,
    modifier: Modifier = Modifier,
) {
    val trackHeight = if (isScrubbing) 4.dp else 2.dp
    val clampedProg = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (isScrubbing) Modifier.padding(bottom = 1.dp).height(14.dp)
                else Modifier.height(2.dp),
            )
            .testTag("reels_scrub_container"),
        contentAlignment = if (isScrubbing) Alignment.CenterStart else Alignment.BottomStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(Color(0x47FFFFFF)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clampedProg)
                    .background(if (isScrubbing) activeColor else Color.White),
            )
        }
        if (isScrubbing) {
            val dens = androidx.compose.ui.platform.LocalDensity.current
            val barWidthDp = with(dens) { barWidthPx.toDp() }
            val maxThumbOffsetDp = (barWidthDp - 12.dp).coerceAtLeast(0.dp)
            val thumbOffsetDp = (with(dens) { (clampedProg * barWidthPx).toDp() } - 6.dp)
                .coerceIn(0.dp, maxThumbOffsetDp)
            Box(
                modifier = Modifier
                    .offset(x = thumbOffsetDp)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .testTag("reels_scrub_thumb"),
            )
        }
    }
}

@Composable
private fun KruzSpinningAudioDisc(
    avatarUrl: String?,
    @DrawableRes avatarRes: Int?,
    initials: String,
    colorHex: Long,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    var angle by remember { mutableFloatStateOf(0f) }
    val isRobolectric = remember { android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    LaunchedEffect(isPlaying, isRobolectric) {
        if (!isPlaying || isRobolectric) return@LaunchedEffect
        var last = androidx.compose.runtime.withFrameNanos { it }
        while (isPlaying) {
            val now = androidx.compose.runtime.withFrameNanos { it }
            val dtSec = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
            last = now
            angle = (angle + dtSec * 68f) % 360f
        }
    }
    Box(
        modifier = Modifier
            .size(42.dp)
            .graphicsLayer { rotationZ = angle }
            .clip(CircleShape)
            .background(
                Brush.sweepGradient(
                    listOf(Color(0xFF14151A), Color(0xFF2D2F38), Color(0xFF121318), Color(0xFF2A2C34), Color(0xFF14151A)),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        KruzAvatar(
            initials = initials,
            colorHex = colorHex,
            drawableRes = avatarRes,
            avatarUrl = avatarUrl,
            size = 24.dp,
            isSquare = false,
        )
    }
}

private enum class FollowBadgeStage { PLUS, CONFIRMING, GONE }

/**
 * TikTok-style follow badge on creator avatar (zero green!):
 * Starts as Kruz Coral '+' -> rotates 360deg & morphs to Coral checkmark on Pure White ->
 * holds briefly -> scales & fades out cleanly so the followed avatar is uncluttered.
 */
@Composable
private fun TikTokFollowBadge(
    followed: Boolean,
    reelId: String,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    var stage by remember(reelId) {
        mutableStateOf(if (followed) FollowBadgeStage.GONE else FollowBadgeStage.PLUS)
    }
    var prevFollowed by remember(reelId) { mutableStateOf(followed) }
    val rotation = remember(reelId) { Animatable(0f) }
    val scale = remember(reelId) { Animatable(if (followed) 0f else 1f) }
    val alpha = remember(reelId) { Animatable(if (followed) 0f else 1f) }

    LaunchedEffect(followed) {
        if (followed && !prevFollowed) {
            stage = FollowBadgeStage.CONFIRMING
            alpha.snapTo(1f)
            scale.snapTo(0.85f)
            rotation.snapTo(0f)
            launch { rotation.animateTo(360f, tween(260, easing = FastOutSlowInEasing)) }
            scale.animateTo(1.12f, tween(130, easing = FastOutSlowInEasing))
            scale.animateTo(1.0f, tween(130, easing = FastOutSlowInEasing))
            delay(620)
            launch { scale.animateTo(0f, tween(220, easing = FastOutSlowInEasing)) }
            alpha.animateTo(0f, tween(220, easing = FastOutSlowInEasing))
            stage = FollowBadgeStage.GONE
        } else if (!followed && prevFollowed) {
            stage = FollowBadgeStage.PLUS
            rotation.snapTo(0f)
            launch { scale.animateTo(1f, tween(180, easing = FastOutSlowInEasing)) }
            alpha.animateTo(1f, tween(180, easing = FastOutSlowInEasing))
        }
        prevFollowed = followed
    }

    if (stage == FollowBadgeStage.GONE) return

    val bgColor by animateColorAsState(
        targetValue = if (stage == FollowBadgeStage.CONFIRMING) Color.White else p.brand,
        animationSpec = tween(160),
        label = "followBadgeBg",
    )
    val iconColor by animateColorAsState(
        targetValue = if (stage == FollowBadgeStage.CONFIRMING) p.brand else Color.White,
        animationSpec = tween(160),
        label = "followBadgeIcon",
    )

    Box(
        modifier = modifier
            .size(20.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = alpha.value
                rotationZ = rotation.value
            }
            .clip(CircleShape)
            .background(bgColor)
            .border(1.5.dp, Color.Black, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (stage == FollowBadgeStage.CONFIRMING) KruzIcons.CheckBold else KruzIcons.PlusBold,
            contentDescription = if (stage == FollowBadgeStage.CONFIRMING) "Followed" else "Follow",
            tint = iconColor,
            modifier = Modifier.size(11.dp),
        )
    }
}

@Composable
private fun ReelCommentRow(
    c: ReelCommentItem,
    isReply: Boolean,
    isSelf: Boolean = false,
    selfVerified: Boolean = false,
    selfIsOrg: Boolean = false,
    selfIsGov: Boolean = false,
    liked: Boolean,
    highlighted: Boolean = false,
    hasReplies: Boolean,
    expanded: Boolean,
    onLike: (String) -> Unit,
    onRepost: (String) -> Unit = {},
    onBookmark: (String) -> Unit = {},
    onQuote: (ReelCommentItem) -> Unit = {},
    onReply: (ReelCommentItem) -> Unit,
    onEdit: (ReelCommentItem) -> Unit = {},
    onDelete: (ReelCommentItem) -> Unit = {},
    onShare: (ReelCommentItem) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onToggleReplies: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val selfIsSquare = com.kruz.app.ui.components.LocalUserIsSquareAvatar.current
    val isAnonC = c.anonymousMask
    val effectiveSelf = isSelf && !isAnonC
    val showBadge = !isAnonC && (if (effectiveSelf) selfVerified else c.isVerified)
    val badgeIsOrg = !isAnonC && (if (effectiveSelf) selfIsOrg else c.isOrg)
    val badgeIsGov = !isAnonC && (if (effectiveSelf) selfIsGov else c.isGov)
    val cleanAffil = if (isAnonC) null else c.affiliatedOrg?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (highlighted) {
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.brand.copy(alpha = 0.14f))
                        .border(1.dp, p.brand.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                } else Modifier,
            ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (isAnonC) {
            Box(
                modifier = Modifier.size(if (isReply) 26.dp else 34.dp).clip(CircleShape).background(Color(0xFF2C2C32)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.EyeSlashFill, contentDescription = "Anonymous", tint = Color(0xFFA1A1AA), modifier = Modifier.size(if (isReply) 13.dp else 16.dp))
            }
        } else {
            KruzAvatar(
                initials = c.initials,
                colorHex = c.accentHex,
                drawableRes = c.avatarRes,
                avatarUrl = c.avatarUrl,
                isSelfAvatar = effectiveSelf,
                isSquare = if (effectiveSelf) selfIsSquare else c.isOrg,
                size = if (isReply) 26.dp else 34.dp,
                modifier = Modifier.clickable { onOpenProfile(c.user) },
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(enabled = !isAnonC) { onOpenProfile(c.user) },
            ) {
                Text(if (isAnonC) "Anonymous" else c.user, color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                if (showBadge) {
                    VerifiedBadge(size = 12.dp, isOrg = badgeIsOrg, isGov = badgeIsGov)
                }
                if (cleanAffil != null) {
                    KruzAffiliateBadge(
                        orgName = cleanAffil,
                        avatarUrl = c.affiliatedOrgAvatarUrl,
                        size = 12.dp,
                        onClick = { onOpenProfile(cleanAffil.removePrefix("@")) },
                    )
                }
                if (!isAnonC && c.isCreator) Text("· Creator", color = p.brand, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            if (c.text.isNotBlank()) {
                com.kruz.app.ui.components.KruzRichText(
                    text = c.text,
                    color = p.inkPrimary,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    onMentionClick = onOpenProfile,
                )
            }
            if (!c.mediaUrl.isNullOrBlank()) {
                com.kruz.app.ui.components.KruzMediaImage(
                    resId = null,
                    url = c.mediaUrl,
                    contentDescription = "Comment media",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .widthIn(max = 210.dp)
                        .heightIn(min = 100.dp, max = 160.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(c.timeAgo, color = p.inkMuted, fontSize = 12.sp)
                Text("Reply", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onReply(c) })
                Row(
                    modifier = Modifier.clickable { onRepost(c.id) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        if (c.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                        contentDescription = "Repost or quote comment",
                        tint = if (c.reposted) p.emerald else p.inkMuted,
                        modifier = Modifier.size(13.5.dp),
                    )
                    if (c.reposts > 0) Text(fmtReel(c.reposts), color = if (c.reposted) p.emerald else p.inkMuted, fontSize = 11.sp)
                }
                Icon(
                    if (c.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                    contentDescription = "Bookmark comment",
                    tint = if (c.bookmarked) p.brand else p.inkMuted,
                    modifier = Modifier.size(13.5.dp).clickable { onBookmark(c.id) },
                )
                Icon(
                    KruzIcons.Export,
                    contentDescription = "Share comment",
                    tint = p.inkMuted,
                    modifier = Modifier.size(13.5.dp).clickable { onShare(c) },
                )
                if (isSelf) {
                    Text("Edit", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onEdit(c) })
                    Text("Delete", color = p.crimson, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onDelete(c) })
                }
                if (c.likedByCreator) Text(
                    "Liked by creator",
                    color = p.brand,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(p.brand.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            if (hasReplies) {
                Row(
                    modifier = Modifier.padding(top = 4.dp).clickable(onClick = onToggleReplies),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.width(18.dp).height(1.dp).background(p.borderStrong))
                    Text(
                        if (expanded) "Hide replies" else if (c.replies.size == 1) "View 1 reply" else "View ${c.replies.size} replies",
                        color = if (expanded) p.inkMuted else p.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        KruzIcons.CaretDownBold,
                        contentDescription = if (expanded) "Collapse replies" else "Expand replies",
                        tint = if (expanded) p.inkMuted else p.inkSecondary,
                        modifier = Modifier.size(10.dp).rotate(if (expanded) 180f else 0f),
                    )
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onLike(c.id) }) {
            Icon(
                if (liked) KruzIcons.HeartFill else KruzIcons.Heart,
                contentDescription = "Like comment",
                tint = if (liked) p.brand else p.inkMuted,
                modifier = Modifier.size(if (isReply) 15.dp else 17.dp),
            )
            Text(fmtReel(c.likes), color = if (liked) p.brand else p.inkMuted, fontSize = 11.sp)
        }
    }
}
