package com.kruz.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.PostMediaItem
import com.kruz.app.util.KruzMediaDownloader
import com.kruz.app.util.KruzShareHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private fun fmtMediaTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

private val PLAYBACK_SPEEDS = listOf(1f, 1.25f, 1.5f, 2f, 0.5f)

data class KruzMediaViewerPayload(
    val items: List<PostMediaItem>,
    val initialIndex: Int = 0,
    val postId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val authorAvatarUrl: String? = null,
    val authorIsSquare: Boolean = false,
    val authorVerified: Boolean = false,
    val authorIsOrg: Boolean = false,
    val authorIsGov: Boolean = false,
    val authorAffiliatedOrg: String? = null,
    val authorAffiliatedOrgAvatarUrl: String? = null,
    val caption: String = "",
    val likes: Int = 0,
    val reposts: Int = 0,
    val replies: Int = 0,
    val liked: Boolean = false,
    val reposted: Boolean = false,
    val bookmarked: Boolean = false,
    val isChatMedia: Boolean = false,
)

/** CompositionLocal trigger allowing any KruzMediaGrid / MediaFrame to open the X/Reddit fullscreen lightbox. */
val LocalOpenMediaViewer = staticCompositionLocalOf<(KruzMediaViewerPayload) -> Unit> { {} }

/**
 * Full-screen X/Reddit-style Media Lightbox with HorizontalPager swiping, real aspect-ratio-safe
 * video playback with scrubbing/speed/skip controls, pinch-to-zoom, vertical drag-to-dismiss,
 * and live synced engagement state & counts.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KruzMediaLightbox(
    payload: KruzMediaViewerPayload,
    onToggleLike: ((String) -> Unit)? = null,
    onToggleRepost: ((String) -> Unit)? = null,
    onToggleBookmark: ((String) -> Unit)? = null,
    onOpenProfile: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit = {},
) {
    val ctx = LocalContext.current
    val downloadScope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    val items = payload.items
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val safeStart = payload.initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeStart) { items.size }
    var showChrome by remember { mutableStateOf(true) }
    var dragDismissY by remember { mutableFloatStateOf(0f) }
    var currentScale by remember { mutableFloatStateOf(1f) }
    var liked by remember(payload.postId, payload.liked) { mutableStateOf(payload.liked) }
    var reposted by remember(payload.postId, payload.reposted) { mutableStateOf(payload.reposted) }
    var bookmarked by remember(payload.postId, payload.bookmarked) { mutableStateOf(payload.bookmarked) }
    var videoPaused by remember { mutableStateOf(false) }
    var videoMuted by remember { mutableStateOf(false) }
    var positionMs by remember(pagerState.currentPage) { mutableLongStateOf(0L) }
    var durationMs by remember(pagerState.currentPage) { mutableLongStateOf(0L) }
    var buffering by remember(pagerState.currentPage) { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1f) }
    var seekTargetMs by remember { mutableStateOf<Long?>(null) }
    var seekNonce by remember { mutableIntStateOf(0) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var seekBadgeText by remember { mutableStateOf<String?>(null) }
    var seekBadgeNonce by remember { mutableIntStateOf(0) }

    val activeItem = items.getOrNull(pagerState.currentPage)
    val activeIsVideo = activeItem?.isVideo == true
    val pipHost = com.kruz.app.media.LocalKruzPipHost.current
    val inPip = pipHost.isInPipMode
    val layout = LocalKruzLayoutInfo.current
    val isTabletop = layout.posture == KruzPosture.TABLETOP && !inPip
    var videoW by remember(pagerState.currentPage) { mutableIntStateOf(9) }
    var videoH by remember(pagerState.currentPage) { mutableIntStateOf(16) }

    fun seekRelative(deltaMs: Long) {
        val dur = durationMs.coerceAtLeast(0L)
        val next = (positionMs + deltaMs).coerceIn(0L, if (dur > 0L) dur else (positionMs + deltaMs).coerceAtLeast(0L))
        positionMs = next
        seekTargetMs = next
        seekNonce += 1
        seekBadgeText = if (deltaMs < 0) "-10s" else "+10s"
        seekBadgeNonce += 1
    }

    var lastSyncedPosMs by remember(pagerState.currentPage) { mutableLongStateOf(-1L) }
    var lastSyncedDurMs by remember(pagerState.currentPage) { mutableLongStateOf(-1L) }
    var lastSyncClockMs by remember(pagerState.currentPage) { mutableLongStateOf(0L) }

    LaunchedEffect(activeIsVideo, videoPaused, videoW, videoH, playbackSpeed, pagerState.currentPage) {
        if (activeIsVideo) {
            val title = payload.caption.ifBlank { "Kruz Video" }
            val sub = payload.authorName.ifBlank { if (payload.authorHandle.isNotBlank()) "@${payload.authorHandle}" else "Kruz" }
            val mediaId = "video:${payload.postId}:${pagerState.currentPage}"
            pipHost.activeVideo = com.kruz.app.media.ActivePipVideo(
                id = "${payload.postId}-${pagerState.currentPage}",
                title = title,
                subtitle = sub,
                isPlaying = !videoPaused,
                aspectW = videoW.coerceAtLeast(1),
                aspectH = videoH.coerceAtLeast(1),
                onTogglePlayPause = { videoPaused = !videoPaused },
            )
            com.kruz.app.media.KruzMediaSessionBridge.update(
                context = ctx,
                state = com.kruz.app.media.KruzNowPlayingState(
                    mediaId = mediaId,
                    kind = "video",
                    title = title,
                    subtitle = sub,
                    artworkUrl = activeItem?.thumbnailUrl ?: payload.authorAvatarUrl,
                    isPlaying = !videoPaused,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    speed = playbackSpeed,
                    canSeek = true,
                ),
                onPlayPause = { videoPaused = !videoPaused },
                onSeekTo = { target ->
                    positionMs = target
                    seekTargetMs = target
                    seekNonce += 1
                    lastSyncedPosMs = target
                    lastSyncClockMs = android.os.SystemClock.elapsedRealtime()
                    com.kruz.app.media.KruzMediaSessionBridge.syncPosition(
                        mediaId = mediaId,
                        positionMs = target,
                        durationMs = durationMs,
                        isPlaying = !videoPaused,
                        speed = playbackSpeed,
                    )
                },
                onSkipBy = { delta -> seekRelative(delta) },
                onStop = { onDismiss() },
            )
        } else {
            pipHost.activeVideo = null
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            pipHost.activeVideo = null
            if (activeIsVideo) {
                com.kruz.app.media.KruzMediaSessionBridge.clear(ctx, mediaId = "video:${payload.postId}:${pagerState.currentPage}")
            }
        }
    }

    LaunchedEffect(showChrome, videoPaused, isScrubbing, activeIsVideo, pagerState.currentPage, seekNonce) {
        if (activeIsVideo && showChrome && !videoPaused && !isScrubbing) {
            delay(3200)
            showChrome = false
        }
    }

    LaunchedEffect(seekBadgeNonce) {
        if (seekBadgeNonce > 0) {
            delay(650)
            seekBadgeText = null
        }
    }

    val scrimAlpha = (1f - (abs(dragDismissY) / 420f)).coerceIn(0.25f, 1f)

    val mediaStageContent: @Composable BoxScope.() -> Unit = {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentScale <= 1.02f && !isScrubbing,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dragDismissY },
        ) { page ->
            val media = items[page]
            var scale by remember(page) { mutableFloatStateOf(1f) }
            var offsetX by remember(page) { mutableFloatStateOf(0f) }
            var offsetY by remember(page) { mutableFloatStateOf(0f) }

            LaunchedEffect(pagerState.currentPage, scale) {
                if (pagerState.currentPage == page) currentScale = scale
            }
            LaunchedEffect(pagerState.currentPage) {
                if (pagerState.currentPage != page) {
                    scale = 1f; offsetX = 0f; offsetY = 0f
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(page, media.isVideo) {
                        detectTapGestures(
                            onTap = {
                                showChrome = !showChrome
                            },
                            onDoubleTap = { offset ->
                                if (media.isVideo) {
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    if (offset.x < w * 0.4f) seekRelative(-10_000L)
                                    else if (offset.x > w * 0.6f) seekRelative(10_000L)
                                    else videoPaused = !videoPaused
                                } else {
                                    if (scale > 1.2f) {
                                        scale = 1f; offsetX = 0f; offsetY = 0f
                                    } else {
                                        scale = 2.3f
                                    }
                                }
                            },
                        )
                    }
                    .pointerInput(page, scale) {
                        if (scale > 1.02f && !media.isVideo) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 3.5f)
                                scale = nextScale
                                if (nextScale <= 1.02f) {
                                    offsetX = 0f; offsetY = 0f
                                } else {
                                    val maxX = (size.width * (nextScale - 1f) / 2f).coerceAtLeast(0f)
                                    val maxY = (size.height * (nextScale - 1f) / 2f).coerceAtLeast(0f)
                                    offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                                    offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (media.isVideo) {
                    val isCurrent = pagerState.currentPage == page
                    KruzVideoPlayer(
                        videoUrl = media.url,
                        fallbackResId = media.resId,
                        posterUrl = media.thumbnailUrl,
                        isPlaying = !videoPaused && isCurrent,
                        isMuted = videoMuted,
                        looping = true,
                        manageAudioFocus = false,
                        playbackSpeed = playbackSpeed,
                        seekToMs = if (isCurrent) seekTargetMs else null,
                        seekNonce = if (isCurrent) seekNonce else 0,
                        onTimeUpdate = if (isCurrent) { pos, dur ->
                            if (!isScrubbing) {
                                positionMs = pos
                                durationMs = dur
                            }
                            val nowClock = android.os.SystemClock.elapsedRealtime()
                            val durAppeared = lastSyncedDurMs <= 0L && dur > 0L
                            val wrapped = lastSyncedPosMs > 0L && pos + 1200L < lastSyncedPosMs
                            if (durAppeared || wrapped || nowClock - lastSyncClockMs >= 1200L) {
                                lastSyncedPosMs = pos
                                lastSyncedDurMs = dur
                                lastSyncClockMs = nowClock
                                com.kruz.app.media.KruzMediaSessionBridge.syncPosition(
                                    mediaId = "video:${payload.postId}:$page",
                                    positionMs = pos,
                                    durationMs = dur,
                                    isPlaying = !videoPaused,
                                    speed = playbackSpeed,
                                )
                            }
                        } else null,
                        onBufferingChange = if (isCurrent) { b -> buffering = b } else null,
                        onVideoSizeChanged = if (isCurrent) { w, h ->
                            if (w > 0 && h > 0) {
                                videoW = w
                                videoH = h
                            }
                        } else null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (isCurrent && !inPip && (showChrome || videoPaused || buffering)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xA614161B))
                                    .clickable { seekRelative(-10_000L) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("-10", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC14161B))
                                    .clickable {
                                        videoPaused = !videoPaused
                                        showChrome = true
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (buffering && !videoPaused) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(24.dp),
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (videoPaused) KruzIcons.PlayFill else KruzIcons.PauseFill,
                                        contentDescription = if (videoPaused) "Play" else "Pause",
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xA614161B))
                                    .clickable { seekRelative(10_000L) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("+10", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    if (isCurrent && !inPip && seekBadgeText != null) {
                        Box(
                            modifier = Modifier
                                .align(if (seekBadgeText!!.startsWith("-")) Alignment.CenterStart else Alignment.CenterEnd)
                                .padding(horizontal = 36.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC000000))
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(seekBadgeText!!, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                } else {
                    KruzMediaImage(
                        resId = media.resId,
                        url = media.url,
                        contentDescription = media.altText.ifBlank { "Media ${page + 1} of ${items.size}" },
                        contentScale = ContentScale.Fit,
                        maxDecodeDim = com.kruz.app.util.KruzMemoryBudget.current.maxLightboxImageDim,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            },
                    )
                }
            }
        }

        // Top overlay chrome
        AnimatedVisibility(
            visible = !inPip && (showChrome || isTabletop),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x99000000))
                    .statusBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
            Row(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x88202228))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close viewer", tint = Color.White, modifier = Modifier.size(17.dp))
                }

                if (items.size > 1) {
                    Text(
                        "${pagerState.currentPage + 1} / ${items.size}",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x88202228))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val curMediaUrl = activeItem?.url?.trim().orEmpty()
                    if (curMediaUrl.startsWith("http://", ignoreCase = true) || curMediaUrl.startsWith("https://", ignoreCase = true)) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(0x88202228))
                                .clickable(enabled = !downloading) {
                                    downloading = true
                                    onToast(if (activeIsVideo) "Saving video..." else "Saving photo...")
                                    downloadScope.launch {
                                        val res = KruzMediaDownloader.saveMediaToDevice(
                                            context = ctx,
                                            url = curMediaUrl,
                                            isVideo = activeIsVideo,
                                            creatorHandle = payload.authorHandle.ifBlank { "kruz" },
                                        )
                                        downloading = false
                                        res.onSuccess { msg -> onToast(msg) }
                                            .onFailure { err -> onToast(err.message ?: "Could not save media") }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (downloading) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Icon(
                                    KruzIcons.DownloadSimpleBold,
                                    contentDescription = if (activeIsVideo) "Save video" else "Save photo",
                                    tint = Color.White,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x88202228))
                            .clickable {
                                val next = !bookmarked
                                bookmarked = next
                                if (payload.postId.isNotBlank()) onToggleBookmark?.invoke(payload.postId)
                                else onToast(if (next) "Saved" else "Removed from saved")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                            contentDescription = "Save",
                            tint = if (bookmarked) Color(0xFFFF4F04) else Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0x88202228))
                            .clickable {
                                val url = if (payload.postId.isNotBlank()) KruzShareHelper.postUrl(payload.postId) else items[pagerState.currentPage].url.orEmpty()
                                if (url.isNotBlank()) {
                                    KruzShareHelper.shareLink(
                                        ctx,
                                        payload.authorName.ifBlank { "Kruz" },
                                        payload.caption,
                                        url,
                                    )
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.Export, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                }
            }
            }
        }
    }

    val mediaControlsContent: @Composable ColumnScope.() -> Unit = {
                if (activeIsVideo) {
                    val liveFrac = if (isScrubbing) scrubFraction else if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    val displayPosMs = if (isScrubbing && durationMs > 0L) (scrubFraction * durationMs).toLong() else positionMs
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Slider(
                            value = liveFrac,
                            onValueChange = { frac ->
                                isScrubbing = true
                                scrubFraction = frac
                            },
                            onValueChangeFinished = {
                                if (durationMs > 0L) {
                                    val target = (scrubFraction * durationMs).toLong().coerceIn(0L, durationMs)
                                    positionMs = target
                                    seekTargetMs = target
                                    seekNonce += 1
                                }
                                isScrubbing = false
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color(0xFFFF4F04),
                                inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                            ),
                            modifier = Modifier.fillMaxWidth().height(26.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${fmtMediaTime(displayPosMs)} / ${fmtMediaTime(durationMs)}",
                                color = Color.White.copy(alpha = 0.88f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val speedLabel = if (playbackSpeed % 1f == 0f) "${playbackSpeed.toInt()}x" else "${playbackSpeed}x"
                                Text(
                                    speedLabel,
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFF20222A))
                                        .clickable {
                                            val curIdx = PLAYBACK_SPEEDS.indexOfFirst { abs(it - playbackSpeed) < 0.01f }
                                            playbackSpeed = PLAYBACK_SPEEDS[(curIdx + 1) % PLAYBACK_SPEEDS.size]
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF20222A))
                                            .clickable { pipHost.enterPip() },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = KruzIcons.ArrowsOutSimple,
                                            contentDescription = "Floating player",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF20222A))
                                        .clickable { videoMuted = !videoMuted },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (videoMuted) KruzIcons.SpeakerSimpleHigh else KruzIcons.SpeakerHighFill,
                                        contentDescription = if (videoMuted) "Unmute" else "Mute",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (items.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        repeat(items.size) { i ->
                            val active = i == pagerState.currentPage
                            Box(
                                modifier = Modifier
                                    .padding(horizontal = 3.dp)
                                    .width(if (active) 18.dp else 6.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (active) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.42f)),
                            )
                        }
                    }
                }

                if (payload.authorName.isNotBlank() || payload.caption.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (payload.authorName.isNotBlank()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable(enabled = payload.authorHandle.isNotBlank()) {
                                    val target = payload.authorHandle.trim().removePrefix("@")
                                    if (target.isNotBlank()) {
                                        onDismiss()
                                        onOpenProfile?.invoke(target)
                                    }
                                },
                            ) {
                                KruzAvatar(
                                    initials = payload.authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                    colorHex = 0xFF2E323B,
                                    drawableRes = null,
                                    avatarUrl = payload.authorAvatarUrl,
                                    size = 32.dp,
                                    isSquare = payload.authorIsSquare,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            payload.authorName,
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (payload.authorVerified) {
                                            VerifiedBadge(size = 13.5.dp, isOrg = payload.authorIsOrg, isGov = payload.authorIsGov)
                                        }
                                        if (!payload.authorAffiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = payload.authorAffiliatedOrg, avatarUrl = payload.authorAffiliatedOrgAvatarUrl, size = 14.dp)
                                        }
                                    }
                                    if (payload.authorHandle.isNotBlank()) {
                                        Text("@${payload.authorHandle}", color = Color.White.copy(alpha = 0.68f), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                        if (payload.caption.isNotBlank()) {
                            Text(
                                payload.caption,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 13.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                if (!payload.isChatMedia) {
                    val liveLikes = (payload.likes + (if (liked && !payload.liked) 1 else if (!liked && payload.liked) -1 else 0)).coerceAtLeast(0)
                    val liveReposts = (payload.reposts + (if (reposted && !payload.reposted) 1 else if (!reposted && payload.reposted) -1 else 0)).coerceAtLeast(0)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable { onDismiss() },
                        ) {
                            Icon(KruzIcons.ChatCircle, contentDescription = "Reply", tint = Color.White, modifier = Modifier.size(20.dp))
                            Text("${payload.replies}", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable {
                                liked = !liked
                                if (payload.postId.isNotBlank()) onToggleLike?.invoke(payload.postId)
                            },
                        ) {
                            Icon(
                                if (liked) KruzIcons.HeartFill else KruzIcons.Heart,
                                contentDescription = "Like",
                                tint = if (liked) Color(0xFFFF4F04) else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("$liveLikes", color = if (liked) Color(0xFFFF4F04) else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.clickable {
                                reposted = !reposted
                                if (payload.postId.isNotBlank()) onToggleRepost?.invoke(payload.postId)
                            },
                        ) {
                            Icon(
                                KruzIcons.RepeatBold,
                                contentDescription = "Repost",
                                tint = if (reposted) Color(0xFF10B981) else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("$liveReposts", color = if (reposted) Color(0xFF10B981) else Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Icon(
                            if (bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                            contentDescription = "Bookmark",
                            tint = if (bookmarked) Color(0xFFFF4F04) else Color.White,
                            modifier = Modifier.size(20.dp).clickable {
                                bookmarked = !bookmarked
                                if (payload.postId.isNotBlank()) onToggleBookmark?.invoke(payload.postId)
                            },
                        )
                    }
                }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .pointerInput(currentScale, isScrubbing) {
                if (currentScale <= 1.02f && !isScrubbing) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (abs(dragDismissY) > 130f) onDismiss() else dragDismissY = 0f
                        },
                        onDragCancel = { dragDismissY = 0f },
                        onVerticalDrag = { _, dy -> dragDismissY += dy },
                    )
                }
            },
    ) {
        if (isTabletop) {
            KruzTabletopSplitLayout(
                topBackground = Color.Black,
                bottomBackground = Color(0xFF0C0C0E),
                topPane = mediaStageContent,
                bottomPane = {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        content = mediaControlsContent,
                    )
                },
            )
        } else {
            mediaStageContent()
            AnimatedVisibility(
                visible = !inPip && (showChrome || (activeIsVideo && videoPaused)),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xC2000000))
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = mediaControlsContent,
                )
                }
            }
        }
    }
}
