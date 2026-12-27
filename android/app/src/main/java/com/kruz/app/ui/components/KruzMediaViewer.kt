package com.kruz.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.material3.Icon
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
import com.kruz.app.util.KruzShareHelper
import kotlin.math.abs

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
)

/** CompositionLocal trigger allowing any KruzMediaGrid / MediaFrame to open the X/Reddit fullscreen lightbox. */
val LocalOpenMediaViewer = staticCompositionLocalOf<(KruzMediaViewerPayload) -> Unit> { {} }

/**
 * Full-screen X/Reddit-style Media Lightbox with HorizontalPager swiping, real aspect-ratio-safe
 * video playback, pinch-to-zoom, vertical drag-to-dismiss, and live synced engagement state & counts.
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

    val scrimAlpha = (1f - (abs(dragDismissY) / 420f)).coerceIn(0.25f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha))
            .pointerInput(currentScale) {
                if (currentScale <= 1.02f) {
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
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentScale <= 1.02f,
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
                                if (media.isVideo) {
                                    videoPaused = !videoPaused
                                } else {
                                    showChrome = !showChrome
                                }
                            },
                            onDoubleTap = {
                                if (!media.isVideo) {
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
                                    offsetX = (offsetX + pan.x).coerceIn(-600f, 600f)
                                    offsetY = (offsetY + pan.y).coerceIn(-600f, 600f)
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (media.isVideo) {
                    KruzVideoPlayer(
                        videoUrl = media.url,
                        fallbackResId = media.resId,
                        isPlaying = !videoPaused && pagerState.currentPage == page,
                        isMuted = videoMuted,
                        looping = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (videoPaused) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(CircleShape)
                                .background(Color(0xAA000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.PlayFill, contentDescription = "Resume video", tint = Color.White, modifier = Modifier.size(28.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 110.dp)
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color(0xAA16161B))
                            .clickable { videoMuted = !videoMuted },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (videoMuted) KruzIcons.SpeakerSimpleHigh else KruzIcons.SpeakerHighFill,
                            contentDescription = if (videoMuted) "Unmute" else "Mute",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                } else {
                    KruzMediaImage(
                        resId = media.resId,
                        url = media.url,
                        contentDescription = media.altText.ifBlank { "Media ${page + 1} of ${items.size}" },
                        contentScale = ContentScale.Fit,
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
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0x99000000))
                    .statusBarsPadding()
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

        // Bottom overlay chrome with live counts & synced states
        AnimatedVisibility(
            visible = showChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xB3000000))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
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
                                        Text(payload.authorName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
    }
}
