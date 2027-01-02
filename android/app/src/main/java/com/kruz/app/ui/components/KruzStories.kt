package com.kruz.app.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.kruz.app.data.DeviceMediaEntry
import com.kruz.app.data.DeviceMediaThumb
import com.kruz.app.data.KruzDeviceGallery
import com.kruz.app.model.StorySlideItem
import com.kruz.app.model.StoryUserGroup
import com.kruz.app.model.StoryViewerItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val STORY_UNSEEN_BRUSH = Brush.linearGradient(
    listOf(Color(0xFFFF5A36), Color(0xFFFF8A50)),
)
private val STORY_CF_BRUSH = Brush.linearGradient(
    listOf(Color(0xFF22C55E), Color(0xFF4ADE80)),
)

private val STORY_BG_PRESETS = listOf(
    "Obsidian" to (0xFF141720L to 0xFF0A0B0EL),
    "Coral Dusk" to (0xFF3A1811L to 0xFF141118L),
    "Deep Indigo" to (0xFF151C38L to 0xFF0D0F18L),
    "Forest Slate" to (0xFF0E291DL to 0xFF0C1414L),
    "Espresso" to (0xFF2D2112L to 0xFF110F0EL),
)

/** Clean borderless Stories rail directly under the Pulse filter pills. */
@Composable
fun KruzStoriesRail(
    stories: List<StoryUserGroup>,
    selfStory: StoryUserGroup?,
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    userInitials: String = "K",
    onOpenStory: (Int) -> Unit,
    onOpenComposer: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val hasSelfSlides = selfStory != null && selfStory.slides.isNotEmpty()

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Slot 0: Your Story (compose when empty, or view + corner '+' badge when active)
        item(key = "story-self") {
            Column(
                modifier = Modifier
                    .width(66.dp)
                    .clickable {
                        if (hasSelfSlides) onOpenStory(-1) else onOpenComposer()
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    val selfIsSq = (selfStory?.isSquareAvatar == true) || LocalUserIsSquareAvatar.current
                    val selfUrl = selfStory?.avatarUrl?.takeIf { it.isNotBlank() } ?: userAvatarUrl
                    val selfRingShape = if (selfIsSq) RoundedCornerShape(18.dp) else CircleShape
                    if (hasSelfSlides) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(selfRingShape)
                                .border(2.2.dp, STORY_UNSEEN_BRUSH, selfRingShape)
                                .padding(3.5.dp),
                        ) {
                            KruzAvatar(userInitials.ifBlank { "K" }, 0xFF2E323B, userAvatarRes, avatarUrl = selfUrl, isSquare = selfIsSq, isSelfAvatar = true, size = 57.dp, modifier = Modifier.fillMaxSize())
                        }
                    } else {
                        KruzAvatar(userInitials.ifBlank { "K" }, 0xFF2E323B, userAvatarRes, avatarUrl = selfUrl, isSquare = selfIsSq, isSelfAvatar = true, size = 58.dp)
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = (-1).dp, y = (-1).dp)
                            .size(21.dp)
                            .clip(CircleShape)
                            .background(p.brand)
                            .border(2.dp, p.bgCanvas, CircleShape)
                            .clickable(onClick = onOpenComposer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            KruzIcons.PlusBold,
                            contentDescription = "Add story",
                            tint = Color.White,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
                Text(
                    "Your story",
                    color = p.inkSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        itemsIndexed(stories, key = { _, it -> it.id }) { idx, group ->
            val groupRingShape = if (group.isSquareAvatar) RoundedCornerShape(18.dp) else CircleShape
            Column(
                modifier = Modifier
                    .width(66.dp)
                    .clickable { onOpenStory(idx) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(groupRingShape)
                        .then(
                            when {
                                group.seen -> Modifier.border(1.5.dp, p.borderStrong, groupRingShape)
                                group.isCloseFriends -> Modifier.border(2.2.dp, STORY_CF_BRUSH, groupRingShape)
                                else -> Modifier.border(2.2.dp, STORY_UNSEEN_BRUSH, groupRingShape)
                            },
                        )
                        .padding(3.5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    KruzAvatar(
                        initials = group.initials,
                        colorHex = group.accentHex,
                        drawableRes = group.avatarRes,
                        avatarUrl = group.avatarUrl,
                        isSquare = group.isSquareAvatar,
                        size = 57.dp,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Text(
                    text = group.handle.substringBefore("_").replaceFirstChar { it.uppercase() },
                    color = if (group.seen) p.inkMuted else p.inkPrimary,
                    fontSize = 11.5.sp,
                    fontWeight = if (group.seen) FontWeight.Normal else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Fullscreen Story Viewer with segmented progress, press-hold pause, swipe-down dismiss, DM reply & viewers sheet. */
@Composable
fun StoryViewerOverlay(
    groups: List<StoryUserGroup>,
    initialGroupIdx: Int = 0,
    initialSlideIdx: Int = 0,
    autoAdvance: Boolean = true,
    onMarkSeen: (String) -> Unit,
    onViewSlide: (String, String) -> Unit = { _, _ -> },
    onLoadViewers: (suspend (String) -> List<StoryViewerItem>)? = null,
    onToggleSlideLike: (String, String) -> Unit,
    onSendReply: (StoryUserGroup, StorySlideItem, String) -> Unit,
    onOpenComposer: () -> Unit,
    onDeleteSlide: (String, String) -> Unit = { _, _ -> },
    onOpenSharedPost: (postKind: String, postId: String) -> Unit = { _, _ -> },
    onToast: (String) -> Unit = {},
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val offscreenPx = with(density) { 900.dp.toPx() }

    if (groups.isEmpty()) {
        LaunchedEffect(Unit) { onClose() }
        return
    }

    var groupIdx by remember(initialGroupIdx) { mutableIntStateOf(initialGroupIdx.coerceIn(0, groups.lastIndex)) }
    var slideIdx by remember(groupIdx, initialSlideIdx) {
        val targetG = groups[groupIdx.coerceIn(0, groups.lastIndex)]
        val init = if (groupIdx == initialGroupIdx.coerceIn(0, groups.lastIndex)) {
            initialSlideIdx.coerceIn(0, targetG.slides.lastIndex)
        } else 0
        mutableIntStateOf(init)
    }
    var isHolding by remember { mutableStateOf(false) }
    var replyText by remember { mutableStateOf("") }
    var replyFocused by remember { mutableStateOf(false) }
    var showViewersSheet by remember { mutableStateOf(false) }
    var showPostTooltip by remember(groupIdx, slideIdx) { mutableStateOf(false) }
    var liveViewers by remember { mutableStateOf<List<StoryViewerItem>>(emptyList()) }
    var viewersLoading by remember { mutableStateOf(false) }
    val dragOffsetY = remember { Animatable(0f) }

    val activeGroup = groups[groupIdx.coerceIn(0, groups.lastIndex)]
    val safeSlideIdx = slideIdx.coerceIn(0, activeGroup.slides.lastIndex)
    val slide = activeGroup.slides[safeSlideIdx]
    val paused = isHolding || replyFocused || showViewersSheet || showPostTooltip
    val isVideoSlide = (
        slide.type == "video" ||
            slide.mediaUri?.substringBefore('?')?.substringBefore('#')?.lowercase()?.let {
                it.endsWith(".mp4") || it.endsWith(".mov") || it.endsWith(".webm") || it.endsWith(".mkv") || it.endsWith(".m4v")
            } == true
        ) && !slide.mediaUri.isNullOrBlank()
    var videoSlideAdvanced by remember(groupIdx, safeSlideIdx) { mutableStateOf(false) }

    val progress = remember(groupIdx, safeSlideIdx, autoAdvance) { Animatable(if (autoAdvance) 0f else 0.42f) }

    fun goNext() {
        if (safeSlideIdx < activeGroup.slides.lastIndex) {
            slideIdx = safeSlideIdx + 1
        } else if (groupIdx < groups.lastIndex) {
            onMarkSeen(activeGroup.id)
            groupIdx += 1
            slideIdx = 0
        } else {
            onMarkSeen(activeGroup.id)
            onClose()
        }
    }

    fun goPrev() {
        if (safeSlideIdx > 0) {
            slideIdx = safeSlideIdx - 1
        } else if (groupIdx > 0) {
            groupIdx -= 1
            slideIdx = 0
        }
    }

    LaunchedEffect(activeGroup.id) {
        onMarkSeen(activeGroup.id)
    }

    LaunchedEffect(activeGroup.id, slide.id) {
        if (!activeGroup.isSelf) {
            onViewSlide(activeGroup.id, slide.id)
        }
        liveViewers = slide.viewerItems
    }

    LaunchedEffect(showViewersSheet, slide.id, activeGroup.isSelf) {
        if (showViewersSheet && activeGroup.isSelf && onLoadViewers != null) {
            viewersLoading = true
            liveViewers = runCatching { onLoadViewers(slide.id) }.getOrDefault(slide.viewerItems)
            viewersLoading = false
        }
    }

    LaunchedEffect(groupIdx, safeSlideIdx, paused, autoAdvance, isVideoSlide) {
        if (autoAdvance && !paused && !isVideoSlide) {
            val remainingFrac = (1f - progress.value).coerceAtLeast(0f)
            val dur = (slide.durationMs * remainingFrac).toInt().coerceAtLeast(200)
            progress.animateTo(1f, tween(dur, easing = LinearEasing))
            if (progress.value >= 0.999f) {
                goNext()
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = (1f - (dragOffsetY.value / 700f)).coerceIn(0.45f, 1f)))
            .graphicsLayer { translationY = dragOffsetY.value.coerceAtLeast(0f) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .pointerInput(groupIdx, safeSlideIdx) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        scope.launch {
                            if (dragOffsetY.value > dismissThresholdPx) {
                                dragOffsetY.animateTo(offscreenPx, tween(170))
                                onClose()
                            } else {
                                dragOffsetY.animateTo(0f, tween(180))
                            }
                        }
                    },
                    onVerticalDrag = { change, amount ->
                        val next = (dragOffsetY.value + amount).coerceAtLeast(0f)
                        if (next > 0f || amount > 0f) {
                            change.consume()
                            scope.launch { dragOffsetY.snapTo(next) }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val isWideStory = maxWidth > maxHeight * 0.72f
        val stageMod = if (isWideStory) {
            val stageW = minOf(460.dp, maxWidth, (maxHeight * 9f / 16f).coerceIn(320.dp, maxOf(320.dp, maxWidth)))
            Modifier
                .width(stageW)
                .fillMaxHeight()
                .padding(vertical = 12.dp)
                .clip(RoundedCornerShape(18.dp))
        } else {
            Modifier.fillMaxSize()
        }
        BoxWithConstraints(modifier = stageMod) {
        // Full-bleed Story Slide Media / Gradient Text Card
        val pickedBitmap = rememberDecodedAvatarBitmap(slide.mediaUri?.let { runCatching { Uri.parse(it) }.getOrNull() })
        val locBg = when (slide.locationStyle) {
            1 -> Color(0xD912141A)
            2 -> Color(0xFFFF4F04)
            else -> Color.White
        }
        val locFg = if (slide.locationStyle == 0) Color(0xFF121216) else Color.White
        val locPinTint = if (slide.locationStyle == 2) Color.White else Color(0xFFFF4F04)

        if (slide.type == "post" && slide.sharedPost != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(slide.bgHexStart), Color(slide.bgHexEnd)))),
            )
            if (slide.caption.isNotBlank()) {
                Text(
                    text = slide.caption,
                    color = Color.White,
                    fontSize = 15.5.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .kruzImeNavPadding()
                        .padding(start = 18.dp, end = 18.dp, bottom = 84.dp),
                )
            }
        } else if (slide.type == "text" || (slide.mediaRes == null && slide.mediaUri.isNullOrBlank())) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(slide.bgHexStart), Color(slide.bgHexEnd))))
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    val textFont = storyFontFromStyle(slide.textStyle)
                    Text(
                        text = if (textFont.id == 4) slide.caption.uppercase() else slide.caption,
                        color = Color.White,
                        fontSize = 25.sp,
                        lineHeight = 33.sp,
                        fontFamily = textFont.family,
                        fontWeight = textFont.weight,
                        fontStyle = textFont.style,
                        letterSpacing = if (textFont.id == 4) 1.2.sp else 0.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
            // Ambient gradient backdrop behind lossless fit-inside media (zero cutout / zero ratio distortion)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(slide.bgHexStart), Color(slide.bgHexEnd)))),
            )
            val fitMode = if (slide.mediaFit.equals("fill", ignoreCase = true)) "fill" else "fit"
            if (isVideoSlide && !slide.mediaUri.isNullOrBlank()) {
                KruzVideoPlayer(
                    videoUrl = slide.mediaUri,
                    fallbackResId = slide.mediaRes,
                    isPlaying = !isHolding && !showViewersSheet && !replyFocused && !showPostTooltip,
                    isMuted = false,
                    looping = false,
                    scaleMode = fitMode,
                    onTimeUpdate = { posMs, durMs ->
                        if (durMs > 0L) {
                            val effectiveDur = durMs.coerceIn(1_000L, MAX_STORY_VIDEO_DURATION_MS)
                            val frac = (posMs.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f)
                            scope.launch { progress.snapTo(frac) }
                            if (autoAdvance && !paused && !videoSlideAdvanced && posMs >= (effectiveDur - 250L).coerceAtLeast(0L)) {
                                videoSlideAdvanced = true
                                goNext()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                KruzMediaImage(
                    resId = slide.mediaRes,
                    url = slide.mediaUri,
                    contentDescription = slide.caption,
                    contentScale = if (fitMode == "fill") ContentScale.Crop else ContentScale.Fit,
                    maxDecodeDim = 2160,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            // Legibility top & bottom scrims (zero blur)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent))),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))),
            )
            if (slide.caption.isNotBlank()) {
                Text(
                    text = slide.caption,
                    color = Color.White,
                    fontSize = 15.5.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .kruzImeNavPadding()
                        .padding(start = 18.dp, end = 18.dp, bottom = 84.dp),
                )
            }
        }

        // Persisted Instagram-style Text Overlay & Positioned Location Sticker
        if (slide.textOverlay.isNotBlank()) {
            val pill = storyPillFromStyle(slide.textStyle)
            val fontSpec = storyFontFromStyle(slide.textStyle)
            val txtMod = when (pill) {
                1 -> Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White).padding(horizontal = 14.dp, vertical = 7.dp)
                2 -> Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFFF4F04)).padding(horizontal = 14.dp, vertical = 7.dp)
                else -> Modifier.padding(horizontal = 24.dp)
            }
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val maxW = with(LocalDensity.current) { maxWidth.toPx() }
                val maxH = with(LocalDensity.current) { maxHeight.toPx() }
                Text(
                    text = if (fontSpec.id == 4) slide.textOverlay.uppercase() else slide.textOverlay,
                    color = if (pill == 1) Color(0xFF121216) else Color.White,
                    fontSize = 22.sp,
                    fontFamily = fontSpec.family,
                    fontWeight = fontSpec.weight,
                    fontStyle = fontSpec.style,
                    letterSpacing = if (fontSpec.id == 4) 1.2.sp else 0.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                x = (slide.textOffsetX * maxW).roundToInt(),
                                y = (slide.textOffsetY * maxH).roundToInt(),
                            )
                        }
                        .then(txtMod),
                )
            }
        }
        if (!slide.campusSticker.isNullOrBlank()) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val maxW = with(LocalDensity.current) { maxWidth.toPx() }
                val maxH = with(LocalDensity.current) { maxHeight.toPx() }
                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                x = (slide.locationOffsetX * maxW).roundToInt(),
                                y = (slide.locationOffsetY * maxH).roundToInt(),
                            )
                        }
                        .clip(RoundedCornerShape(10.dp))
                        .background(locBg)
                        .border(if (slide.locationStyle == 1) 1.dp else 0.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(KruzIcons.MapPin, contentDescription = null, tint = locPinTint, modifier = Modifier.size(13.dp))
                    Text(slide.campusSticker, color = locFg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Invisible left/right tap & press-hold pause overlay
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 110.dp, bottom = 120.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(0.32f)
                    .fillMaxHeight()
                    .pointerInput(groupIdx, safeSlideIdx) {
                        detectTapGestures(
                            onTap = { goPrev() },
                            onPress = {
                                val job = scope.launch { delay(180); isHolding = true }
                                tryAwaitRelease()
                                job.cancel()
                                isHolding = false
                            },
                        )
                    },
            )
            Box(
                modifier = Modifier
                    .weight(0.68f)
                    .fillMaxHeight()
                    .pointerInput(groupIdx, safeSlideIdx) {
                        detectTapGestures(
                            onTap = {
                                if (showPostTooltip) showPostTooltip = false else goNext()
                            },
                            onPress = {
                                val job = scope.launch { delay(180); isHolding = true }
                                tryAwaitRelease()
                                job.cancel()
                                isHolding = false
                            },
                        )
                    },
            )
        }

        // Interactive TikTok/Kruz Shared Post Card rendered ABOVE tap zones so tapping opens post
        val spCard = slide.sharedPost
        if (slide.type == "post" && spCard != null) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val maxW = with(LocalDensity.current) { maxWidth.toPx() }
                val maxH = with(LocalDensity.current) { maxHeight.toPx() }
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset {
                            IntOffset(
                                x = (spCard.offsetX * maxW).roundToInt(),
                                y = (spCard.offsetY * maxH).roundToInt(),
                            )
                        }
                        .graphicsLayer {
                            val s = spCard.scale.coerceIn(0.75f, 1.25f)
                            scaleX = s
                            scaleY = s
                        },
                ) {
                    KruzStorySharedPostCard(
                        post = spCard,
                        showTapPrompt = showPostTooltip,
                        onCardClick = {
                            if (showPostTooltip) {
                                onClose()
                                onOpenSharedPost(spCard.postKind, spCard.postId)
                            } else {
                                showPostTooltip = true
                            }
                        },
                        onOpenClick = {
                            onClose()
                            onOpenSharedPost(spCard.postKind, spCard.postId)
                        },
                    )
                }
            }
        }

        // Protective top gradient scrim so author name, badges & timeAgo stay sharp on bright photos
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .align(Alignment.TopCenter)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color(0xC2000000), Color(0x4D000000), Color.Transparent),
                    ),
                ),
        )

        // Top chrome (segmented progress + author header)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .displayCutoutPadding()
                .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 10.dp)
                .alpha(if (isHolding) 0f else 1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                activeGroup.slides.forEachIndexed { i, _ ->
                    val frac = when {
                        i < safeSlideIdx -> 1f
                        i == safeSlideIdx -> progress.value
                        else -> 0f
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(frac)
                                .clip(CircleShape)
                                .background(Color.White),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    KruzAvatar(
                        initials = activeGroup.initials,
                        colorHex = activeGroup.accentHex,
                        drawableRes = activeGroup.avatarRes,
                        avatarUrl = activeGroup.avatarUrl,
                        isSquare = activeGroup.isSquareAvatar,
                        isSelfAvatar = activeGroup.isSelf,
                        size = 34.dp,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        val headerShadow = androidx.compose.ui.graphics.Shadow(
                            color = Color(0xB8000000),
                            offset = androidx.compose.ui.geometry.Offset(0f, 1f),
                            blurRadius = 6f,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                activeGroup.authorName,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = androidx.compose.ui.text.TextStyle(shadow = headerShadow),
                            )
                            if (activeGroup.verified) {
                                VerifiedBadge(size = 12.5.dp, isOrg = activeGroup.isSquareAvatar, isGov = activeGroup.isGov)
                            }
                            if (!activeGroup.affiliatedOrg.isNullOrBlank()) {
                                KruzAffiliateBadge(orgName = activeGroup.affiliatedOrg, avatarUrl = activeGroup.affiliatedOrgAvatarUrl, size = 13.dp)
                            }
                            Text(
                                slide.timeAgo,
                                color = Color.White.copy(alpha = 0.90f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                style = androidx.compose.ui.text.TextStyle(shadow = headerShadow),
                            )
                            if (activeGroup.isCloseFriends) {
                                Text(
                                    "Close",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFF22C55E))
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                        if (!slide.musicTag.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(11.dp))
                                Text(slide.musicTag, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0x66000000))
                        .clickable(onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close story", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }

        // Bottom reply / quick reactions OR own-story viewers dock (theme-aware Light/Dark/OLED)
        val storyPillBg = if (p.isDark) Color(0xCC151821) else Color(0xF5FFFFFF)
        val storyPillBorder = if (p.isDark) Color.White.copy(alpha = 0.16f) else Color(0x22000000)
        val storyPillInk = if (p.isDark) Color.White else Color(0xFF0F1419)
        val storyPillMuted = if (p.isDark) Color.White.copy(alpha = 0.62f) else Color(0xFF536471)
        val storyAddBg = if (p.isDark) Color.White else Color(0xFF0F1419)
        val storyAddInk = if (p.isDark) Color(0xFF0A0B0E) else Color.White
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .kruzImeNavPadding()
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .alpha(if (isHolding) 0f else 1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (replyFocused && !activeGroup.isSelf) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    listOf("🔥", "😂", "👏", "❤️").forEach { emoji ->
                        Text(
                            emoji,
                            fontSize = 24.sp,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(storyPillBg)
                                .border(1.dp, storyPillBorder, CircleShape)
                                .clickable {
                                    onSendReply(activeGroup, slide, emoji)
                                    replyFocused = false
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            val parsedStickers = remember(slide.id, slide.stickersJson) {
                runCatching {
                    val arr = org.json.JSONArray(slide.stickersJson.ifBlank { "[]" })
                    buildList {
                        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(it) }
                    }
                }.getOrDefault(emptyList())
            }
            if (parsedStickers.isNotEmpty()) {
                val isUuidSlide = slide.id.length == 36
                Column(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    parsedStickers.forEach { stk ->
                        val stkId = stk.optString("id")
                        val stkType = stk.optString("type", "poll")
                        val stkPrompt = stk.optString("prompt", "Campus poll")
                        var answered by remember(slide.id, stkId) { mutableStateOf(false) }
                        var qaText by remember(slide.id, stkId) { mutableStateOf("") }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xE612141A))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(stkPrompt, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                            if (stkType == "poll") {
                                val opts = stk.optJSONArray("options") ?: org.json.JSONArray()
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (oi in 0 until minOf(2, opts.length())) {
                                        val optLabel = opts.optString(oi, "Option ${oi + 1}")
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (answered) Color(0xFFFF4F04).copy(alpha = 0.35f) else Color.White.copy(alpha = 0.12f))
                                                .clickable {
                                                    answered = true
                                                    if (isUuidSlide) {
                                                        scope.launch {
                                                            com.kruz.app.data.KruzSupabaseClient.submitStoryStickerResponse(
                                                                slide.id,
                                                                stkId,
                                                                org.json.JSONObject().put("choice", oi.toString()).put("label", optLabel),
                                                            )
                                                        }
                                                    }
                                                    onToast("Voted: $optLabel")
                                                }
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(optLabel, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            } else if (stkType == "slider") {
                                val em = stk.optString("emoji", "🔥")
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    listOf(25, 50, 75, 100).forEach { pct ->
                                        Text(
                                            "$em $pct%",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (answered) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.14f))
                                                .clickable {
                                                    answered = true
                                                    if (isUuidSlide) {
                                                        scope.launch {
                                                            com.kruz.app.data.KruzSupabaseClient.submitStoryStickerResponse(
                                                                slide.id,
                                                                stkId,
                                                                org.json.JSONObject().put("value", pct).put("emoji", em),
                                                            )
                                                        }
                                                    }
                                                    onToast("Sent $pct% $em")
                                                }
                                                .padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            } else {
                                if (answered) {
                                    Text("Answer sent!", color = Color(0xFFFF8A50), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                } else {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        BasicTextField(
                                            value = qaText,
                                            onValueChange = { if (it.length <= 120) qaText = it },
                                            textStyle = TextStyle(color = Color.White, fontSize = 12.5.sp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.1f))
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                        Text(
                                            "Send",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color(0xFFFF4F04))
                                                .clickable {
                                                    val txt = qaText.trim()
                                                    if (txt.isEmpty()) return@clickable
                                                    answered = true
                                                    if (isUuidSlide) {
                                                        scope.launch {
                                                            com.kruz.app.data.KruzSupabaseClient.submitStoryStickerResponse(
                                                                slide.id,
                                                                stkId,
                                                                org.json.JSONObject().put("text", txt),
                                                            )
                                                        }
                                                    }
                                                    onToast("Reply sent")
                                                }
                                                .padding(horizontal = 12.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (activeGroup.isSelf) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(storyPillBg)
                            .border(1.dp, storyPillBorder, CircleShape)
                            .clickable { showViewersSheet = true }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(KruzIcons.Users, contentDescription = null, tint = storyPillInk, modifier = Modifier.size(14.dp))
                        val displayViews = maxOf(slide.viewsCount, liveViewers.size, slide.viewers.size)
                        Text("Seen $displayViews", color = storyPillInk, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(storyPillBg)
                                .border(1.dp, storyPillBorder, CircleShape)
                                .clickable {
                                    scope.launch {
                                        val res = com.kruz.app.data.KruzSupabaseClient.createOrAddStoryHighlight(
                                            title = "Highlights",
                                            storyId = slide.id.takeIf { it.length == 36 },
                                            slideType = slide.type,
                                            mediaUrl = slide.mediaUri,
                                            caption = slide.caption,
                                            textOverlay = slide.textOverlay.ifBlank { null },
                                            bgHexStart = com.kruz.app.media.storyHexLongToCss(slide.bgHexStart),
                                            bgHexEnd = com.kruz.app.media.storyHexLongToCss(slide.bgHexEnd),
                                            stickersJson = slide.stickersJson,
                                            filterId = slide.filterId,
                                        )
                                        onToast(if (res?.optBoolean("ok", false) == true) "Saved to Highlights" else "Could not save highlight")
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(KruzIcons.BookmarkSimpleFill, contentDescription = null, tint = Color(0xFFFF4F04), modifier = Modifier.size(13.dp))
                            Text("Highlight", color = storyPillInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(storyPillBg)
                                .border(1.dp, storyPillBorder, CircleShape)
                                .clickable {
                                    onDeleteSlide(activeGroup.id, slide.id)
                                    onToast("Story slide deleted")
                                }
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                        ) {
                            Text("Delete", color = p.crimson, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(storyAddBg)
                                .clickable(onClick = onOpenComposer)
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Text("+ Add", color = storyAddInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(storyPillBg)
                            .border(1.dp, storyPillBorder, CircleShape)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BasicTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            textStyle = TextStyle(color = storyPillInk, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.brand),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { replyFocused = it.isFocused },
                            decorationBox = { inner ->
                                if (replyText.isEmpty()) {
                                    Text("Reply to ${activeGroup.authorName.substringBefore(" ")}...", color = storyPillMuted, fontSize = 14.sp)
                                }
                                inner()
                            },
                        )
                        if (replyText.isNotBlank()) {
                            Icon(
                                KruzIcons.PaperPlaneRightFill,
                                contentDescription = "Send reply",
                                tint = p.brand,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable {
                                        onSendReply(activeGroup, slide, replyText.trim())
                                        replyText = ""
                                        replyFocused = false
                                    },
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(storyPillBg)
                            .border(1.dp, storyPillBorder, CircleShape)
                            .clickable { onToggleSlideLike(activeGroup.id, slide.id) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (slide.liked) KruzIcons.HeartFill else KruzIcons.Heart,
                            contentDescription = "Like story",
                            tint = if (slide.liked) p.brand else storyPillInk,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(storyPillBg)
                            .border(1.dp, storyPillBorder, CircleShape)
                            .clickable { onToast("Story link copied") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.Export, contentDescription = "Share story", tint = storyPillInk, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
        }

        if (showViewersSheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                onDismiss = { showViewersSheet = false },
            ) {
                val totalViewers = maxOf(slide.viewsCount, liveViewers.size, slide.viewers.size)
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Viewers ($totalViewers)", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    HorizontalDivider(color = p.borderHairline)
                    when {
                        viewersLoading && liveViewers.isEmpty() -> {
                            Text("Loading viewers...", color = p.inkMuted, fontSize = 13.5.sp)
                        }
                        liveViewers.isNotEmpty() -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 360.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(liveViewers, key = { it.id.ifBlank { it.handle } }) { v ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        KruzAvatar(
                                            initials = v.displayName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { v.handle.take(2) },
                                            colorHex = 0xFF2E323B,
                                            avatarUrl = v.avatarUrl,
                                            isSquare = v.isSquareAvatar,
                                            size = 36.dp,
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(v.displayName.ifBlank { "@${v.handle}" }, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (v.verified) VerifiedBadge(size = 12.dp, isOrg = v.isOrg, isGov = v.isGov)
                                                if (!v.affiliatedOrg.isNullOrBlank()) {
                                                    KruzAffiliateBadge(orgName = v.affiliatedOrg, avatarUrl = v.affiliatedOrgAvatarUrl, size = 12.5.dp)
                                                }
                                            }
                                            Text(
                                                "@${v.handle}${if (v.viewedAt.isNotBlank()) " · ${v.viewedAt}" else ""}",
                                                color = p.inkMuted,
                                                fontSize = 12.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (v.liked) {
                                        Icon(KruzIcons.HeartFill, contentDescription = "Liked story", tint = Color(0xFFFF5A36), modifier = Modifier.size(16.dp))
                                    }
                                }
                                }
                            }
                        }
                        slide.viewers.isNotEmpty() -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 360.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(slide.viewers, key = { it }) { viewer ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzAvatar(viewer.take(2), 0xFF2E323B, size = 34.dp)
                                    Text(viewer, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                                }
                            }
                        }
                        else -> {
                            Text("No views yet.", color = p.inkMuted, fontSize = 13.5.sp)
                        }
                    }
                }
            }
        }
    }
}

private data class StoryFontSpec(
    val id: Int,
    val label: String,
    val family: androidx.compose.ui.text.font.FontFamily,
    val weight: FontWeight,
    val style: androidx.compose.ui.text.font.FontStyle = androidx.compose.ui.text.font.FontStyle.Normal,
)

private val STORY_FONTS = listOf(
    StoryFontSpec(0, "Modern", androidx.compose.ui.text.font.FontFamily.SansSerif, FontWeight.ExtraBold),
    StoryFontSpec(1, "Classic", androidx.compose.ui.text.font.FontFamily.Serif, FontWeight.Bold),
    StoryFontSpec(2, "Mono", androidx.compose.ui.text.font.FontFamily.Monospace, FontWeight.Bold),
    StoryFontSpec(3, "Script", androidx.compose.ui.text.font.FontFamily.Cursive, FontWeight.Bold, androidx.compose.ui.text.font.FontStyle.Italic),
    StoryFontSpec(4, "Strong", androidx.compose.ui.text.font.FontFamily.SansSerif, FontWeight.Black),
)

private val StoryUppercaseTransformation = androidx.compose.ui.text.input.VisualTransformation { text ->
    val upper = text.text.uppercase()
    val mapping = object : androidx.compose.ui.text.input.OffsetMapping {
        override fun originalToTransformed(offset: Int): Int = offset.coerceIn(0, upper.length)
        override fun transformedToOriginal(offset: Int): Int = offset.coerceIn(0, text.text.length)
    }
    androidx.compose.ui.text.input.TransformedText(
        androidx.compose.ui.text.AnnotatedString(upper),
        mapping,
    )
}

private fun storyFontFromStyle(packed: Int): StoryFontSpec =
    STORY_FONTS[(packed / 3).coerceAtLeast(0) % STORY_FONTS.size]

private fun storyPillFromStyle(packed: Int): Int =
    packed.coerceAtLeast(0) % 3

private val STORY_LOCATIONS = listOf(
    "FUTA, Akure",
    "UNILAG, Akoka",
    "OAU, Ile-Ife",
    "UI, Ibadan",
    "UNIBEN, Benin City",
    "UNN, Nsukka",
    "ABU, Zaria",
    "Victoria Island, Lagos",
    "Lekki Phase 1, Lagos",
    "Yaba Tech Hub, Lagos",
    "Wuse II, Abuja",
    "Gwarinpa, Abuja",
    "Port Harcourt, Rivers",
    "Kano City",
)

private suspend fun searchGlobalPlaces(query: String): List<String> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    val clean = query.trim()
    if (clean.length < 2) return@withContext emptyList()
    runCatching {
        val enc = java.net.URLEncoder.encode(clean, "UTF-8")
        val url = java.net.URL("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=10&q=$enc")
        val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "KruzSocialApp/1.0 (https://app.kruzsocial.xyz)")
        }
        try {
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = org.json.JSONArray(body)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val dn = o.optString("display_name").trim()
                    if (dn.isNotBlank()) {
                        val parts = dn.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        val shortLabel = parts.take(3).joinToString(", ")
                        if (shortLabel.isNotBlank() && !contains(shortLabel)) add(shortLabel)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(emptyList())
}

private val STORY_MUSIC_TRACKS = listOf(
    "Original audio",
    "Ambient Lo-Fi",
    "Afro Instrumental",
    "Late Night Synth",
    "Acoustic Live",
)

/** Instagram-style Story Composer backed by real device MediaStore photos/videos + system Photo Picker. */
@Composable
fun StoryComposerOverlay(
    campus: String,
    initialSharedPost: com.kruz.app.model.StorySharedPostData? = null,
    onPublish: (slide: StorySlideItem, isCloseFriends: Boolean) -> Unit,
    onPostToFeed: ((mediaUri: String, isVideo: Boolean, caption: String) -> Unit)? = null,
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val editorScope = rememberCoroutineScope()
    val cameraController = remember { KruzCameraController() }
    var mode by remember(initialSharedPost?.postId) { mutableStateOf(if (initialSharedPost != null) "post" else "photo") } // "photo" | "video" | "text" | "post"
    var mediaFit by remember { mutableStateOf("fit") } // "fit" (lossless any ratio) | "fill"
    var sharedPostCard by remember(initialSharedPost?.postId) { mutableStateOf(initialSharedPost) }
    var cardOffsetX by remember(initialSharedPost?.postId) { mutableFloatStateOf(initialSharedPost?.offsetX ?: 0f) }
    var cardOffsetY by remember(initialSharedPost?.postId) { mutableFloatStateOf(initialSharedPost?.offsetY ?: 0f) }
    var cardScale by remember(initialSharedPost?.postId) { mutableFloatStateOf(initialSharedPost?.scale ?: 1f) }
    var selectedMediaUri by remember { mutableStateOf<Uri?>(null) }
    var selectedIsVideo by remember { mutableStateOf(false) }
    var isRecordingVideo by remember { mutableStateOf(false) }
    var recSeconds by remember { mutableIntStateOf(0) }
    var showEditor by remember { mutableStateOf(false) }
    var selectedFilter by remember { mutableStateOf("Original") }
    var muteVideo by remember { mutableStateOf(false) }
    var videoSpeed by remember { mutableFloatStateOf(1f) }
    var videoDurationMs by remember { mutableLongStateOf(0L) }
    var trimStartFrac by remember { mutableFloatStateOf(0f) }
    var trimEndFrac by remember { mutableFloatStateOf(1f) }
    var seekToMs by remember { mutableStateOf<Long?>(null) }
    var seekNonce by remember { mutableIntStateOf(0) }
    var isExporting by remember { mutableStateOf(false) }
    var shutterFlash by remember { mutableStateOf(false) }
    var showArLens by remember { mutableStateOf(false) }
    var activeFilterId by remember { mutableStateOf("none") }
    var stickersList by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var showStickerSheet by remember { mutableStateOf(false) }
    var stickerType by remember { mutableStateOf("poll") }
    var stkPrompt by remember { mutableStateOf("") }
    var stkOptA by remember { mutableStateOf("") }
    var stkOptB by remember { mutableStateOf("") }
    var stkEmoji by remember { mutableStateOf("🔥") }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (mode == "video" && selectedMediaUri == null && !isRecordingVideo) {
            cameraController.startVideoRecording(
                ctx,
                maxDurationMs = MAX_STORY_VIDEO_DURATION_MS.toInt(),
                maxBitrateBps = STORY_VIDEO_MAX_BITRATE_BPS,
                onStarted = { isRecordingVideo = true },
                onError = {},
            )
        }
    }

    LaunchedEffect(selectedMediaUri, selectedIsVideo) {
        val uri = selectedMediaUri
        if (uri != null && selectedIsVideo) {
            val durMs = readVideoDurationMs(ctx, uri)
            if (durMs > 0L) {
                videoDurationMs = durMs
                if (durMs > MAX_STORY_VIDEO_DURATION_MS) {
                    val (s, e) = clampTrimFractions(
                        totalDurationMs = durMs,
                        newStartFrac = 0f,
                        newEndFrac = 1f,
                        maxSelectionMs = MAX_STORY_VIDEO_DURATION_MS,
                        movingStart = true,
                    )
                    trimStartFrac = s
                    trimEndFrac = e
                    showEditor = true
                }
            }
        }
    }

    LaunchedEffect(isRecordingVideo) {
        if (!isRecordingVideo) {
            recSeconds = 0
            return@LaunchedEffect
        }
        recSeconds = 0
        while (isRecordingVideo && recSeconds < MAX_STORY_VIDEO_SECONDS) {
            delay(1000)
            recSeconds += 1
        }
        if (isRecordingVideo) {
            isRecordingVideo = false
            cameraController.stopVideoRecording { file ->
                if (file != null) {
                    selectedMediaUri = Uri.fromFile(file)
                    selectedIsVideo = true
                }
            }
        }
    }
    var recentMedia by remember { mutableStateOf<List<DeviceMediaEntry>>(emptyList()) }
    var hasMediaPerm by remember {
        mutableStateOf(
            KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = false) ||
                KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = true),
        )
    }
    var presetIdx by remember { mutableIntStateOf(1) }
    var caption by remember { mutableStateOf("") }
    var locationLabel by remember { mutableStateOf<String?>(null) }
    var locationStyle by remember { mutableIntStateOf(0) } // 0 white | 1 dark | 2 coral
    var locationOffsetX by remember { mutableFloatStateOf(0f) }
    var locationOffsetY by remember { mutableFloatStateOf(0f) }
    var textOffsetX by remember { mutableFloatStateOf(0f) }
    var textOffsetY by remember { mutableFloatStateOf(0f) }
    var activeDragTarget by remember { mutableStateOf<String?>(null) }
    var isDraggingSticker by remember { mutableStateOf(false) }
    var isOverTrash by remember { mutableStateOf(false) }
    var selectedMusic by remember { mutableStateOf<String?>(null) }
    var textOverlay by remember { mutableStateOf("") }
    var textStyle by remember { mutableIntStateOf(0) }
    var editingTextOverlay by remember { mutableStateOf(false) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var locationQuery by remember { mutableStateOf("") }
    var showMusicSheet by remember { mutableStateOf(false) }
    var closeFriends by remember { mutableStateOf(false) }
    var storyFrontCamera by remember { mutableStateOf(false) }
    var cameraTextureView by remember { mutableStateOf<android.view.TextureView?>(null) }

    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(120)
            shutterFlash = false
        }
    }

    val mediaPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasMediaPerm = KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = false) ||
            KruzDeviceGallery.hasMediaReadPermission(ctx, wantVideo = true)
    }

    LaunchedEffect(hasMediaPerm) {
        if (hasMediaPerm) {
            recentMedia = KruzDeviceGallery.queryRecentVisualMedia(ctx, 24)
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedMediaUri = uri
            val mime = ctx.contentResolver.getType(uri).orEmpty()
            val pathLower = uri.toString().substringBefore('?').lowercase()
            selectedIsVideo = mime.startsWith("video/") ||
                pathLower.endsWith(".mp4") ||
                pathLower.endsWith(".mov") ||
                pathLower.endsWith(".webm") ||
                pathLower.endsWith(".mkv") ||
                pathLower.endsWith(".m4v")
            mode = if (selectedIsVideo) "video" else "photo"
            trimStartFrac = 0f
            trimEndFrac = 1f
            selectedFilter = "Original"
            videoDurationMs = 0L
        }
    }
    val (bgStart, bgEnd) = STORY_BG_PRESETS[presetIdx].second

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val isWideStage = maxWidth > maxHeight * 0.72f
        val stageModifier = if (isWideStage) {
            Modifier
                .padding(vertical = 12.dp)
                .width(minOf(480.dp, maxHeight * 9f / 16f).coerceAtLeast(320.dp))
                .fillMaxHeight()
                .clip(RoundedCornerShape(22.dp))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
        } else {
            Modifier.fillMaxSize()
        }

        BoxWithConstraints(
            modifier = stageModifier
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
        val canvasW = with(LocalDensity.current) { maxWidth.toPx() }.coerceAtLeast(1f)
        val canvasH = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
        val stageMaxHeight = maxHeight

        if (mode == "post" && sharedPostCard != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(bgStart), Color(bgEnd)))),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset {
                        IntOffset(
                            x = (cardOffsetX * canvasW).roundToInt(),
                            y = (cardOffsetY * canvasH).roundToInt(),
                        )
                    }
                    .graphicsLayer {
                        val s = cardScale.coerceIn(0.75f, 1.25f)
                        scaleX = s
                        scaleY = s
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            cardOffsetX = (cardOffsetX + dragAmount.x / canvasW).coerceIn(-0.28f, 0.28f)
                            cardOffsetY = (cardOffsetY + dragAmount.y / canvasH).coerceIn(-0.28f, 0.28f)
                        }
                    },
            ) {
                KruzStorySharedPostCard(
                    post = sharedPostCard!!,
                    showTapPrompt = false,
                    onCardClick = {
                        cardScale = when {
                            cardScale < 0.9f -> 1f
                            cardScale < 1.1f -> 1.15f
                            else -> 0.85f
                        }
                    },
                )
            }
        } else if (mode == "photo" || mode == "video") {
            if (selectedMediaUri != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brush.verticalGradient(listOf(Color(bgStart), Color(bgEnd)))),
                ) {
                    if (selectedIsVideo) {
                        KruzVideoPlayer(
                            videoUrl = selectedMediaUri.toString(),
                            isPlaying = true,
                            isMuted = muteVideo,
                            looping = true,
                            playbackSpeed = videoSpeed,
                            scaleMode = mediaFit,
                            seekToMs = seekToMs,
                            seekNonce = seekNonce,
                            onTimeUpdate = { posMs, durMs ->
                                if (durMs > 0L && videoDurationMs != durMs) {
                                    videoDurationMs = durMs
                                    if (durMs > MAX_STORY_VIDEO_DURATION_MS &&
                                        ((trimEndFrac - trimStartFrac) * durMs).toLong() > MAX_STORY_VIDEO_DURATION_MS + 500L
                                    ) {
                                        val (s, e) = clampTrimFractions(
                                            totalDurationMs = durMs,
                                            newStartFrac = trimStartFrac,
                                            newEndFrac = trimEndFrac,
                                            maxSelectionMs = MAX_STORY_VIDEO_DURATION_MS,
                                            movingStart = true,
                                        )
                                        trimStartFrac = s
                                        trimEndFrac = e
                                        showEditor = true
                                    }
                                }
                                if (durMs > 1_000L && trimEndFrac < 0.999f && posMs >= (durMs * trimEndFrac).toLong()) {
                                    seekToMs = (durMs * trimStartFrac).toLong()
                                    seekNonce += 1
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                        val scrim = kruzFilterScrimColor(selectedFilter)
                        if (scrim != Color.Transparent) {
                            Box(modifier = Modifier.fillMaxSize().background(scrim))
                        }
                    } else {
                        KruzMediaImage(
                            resId = null,
                            url = selectedMediaUri.toString(),
                            contentDescription = "Captured story media",
                            contentScale = if (mediaFit == "fill") ContentScale.Crop else ContentScale.Fit,
                            maxDecodeDim = 2160,
                            colorFilter = kruzFilterColorFilter(selectedFilter),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(start = 58.dp, top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x9912141A))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                                .clickable {
                                    selectedMediaUri = null
                                    selectedIsVideo = false
                                    showEditor = false
                                    selectedFilter = "Original"
                                    trimStartFrac = 0f
                                    trimEndFrac = 1f
                                    muteVideo = false
                                    videoSpeed = 1f
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(KruzIcons.CameraBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text("Retake", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (showEditor) Color(0xFFFF4F04) else Color(0x9912141A))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                                .clickable { showEditor = !showEditor }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(KruzIcons.SlidersHorizontal, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            Text("Edit", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (mediaFit == "fit") Color.White else Color(0x9912141A))
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                                .clickable { mediaFit = if (mediaFit == "fit") "fill" else "fit" }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (mediaFit == "fit") "Fit" else "Fill",
                                color = if (mediaFit == "fit") Color(0xFF0A0B0E) else Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    if (!showArLens) {
                        KruzLiveCameraView(
                            frontCamera = storyFrontCamera,
                            onTextureViewReady = { cameraTextureView = it },
                            controller = cameraController,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    if (isRecordingVideo) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(top = 60.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC0A0B0E))
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF4F04)))
                            Text(
                                "${recSeconds / 60}:${(recSeconds % 60).toString().padStart(2, '0')} / 2:00",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
            }
            if (shutterFlash) {
                Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.85f)))
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent))),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color(bgStart), Color(bgEnd)))),
            )
        }

        // Symmetric top bar: Close | Photo/Video/Text pill | Spacer(40.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x9912141A))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(16.dp))
            }

            if (mode == "post") {
                Spacer(Modifier.weight(1f))
            } else if (selectedMediaUri == null) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0x9912141A))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .padding(3.dp),
                ) {
                    listOf("photo" to "Photo", "video" to "Video", "text" to "Text").forEach { (key, label) ->
                        val active = mode == key
                        Text(
                            label,
                            color = if (active) Color(0xFF0A0B0E) else Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color.Transparent)
                                .clickable(enabled = !isRecordingVideo) { mode = key }
                                .padding(horizontal = 13.dp, vertical = 6.dp),
                        )
                    }
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.size(40.dp))
        }

        // Right-side vertical frosted creative tool rail (uniform 40.dp circles, zero squishing)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 68.dp, end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (activeFilterId != "none") Color(0xFFFF4F04) else Color(0x9912141A))
                    .border(1.dp, Color.White.copy(alpha = if (activeFilterId != "none") 0.35f else 0.18f), CircleShape)
                    .clickable { showArLens = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.SparkleFill, contentDescription = "AR Lenses", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (stickersList.isNotEmpty()) Color(0xFFFF4F04) else Color(0x9912141A))
                    .border(1.dp, Color.White.copy(alpha = if (stickersList.isNotEmpty()) 0.35f else 0.18f), CircleShape)
                    .clickable { showStickerSheet = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.FlameFill, contentDescription = "Interactive sticker", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (editingTextOverlay || textOverlay.isNotBlank()) Color(0xFFFF4F04) else Color(0x9912141A))
                    .border(1.dp, Color.White.copy(alpha = if (editingTextOverlay || textOverlay.isNotBlank()) 0.35f else 0.18f), CircleShape)
                    .clickable { editingTextOverlay = !editingTextOverlay },
                contentAlignment = Alignment.Center,
            ) {
                Text("Aa", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (!locationLabel.isNullOrBlank()) Color(0xFFFF4F04) else Color(0x9912141A))
                    .border(1.dp, Color.White.copy(alpha = if (!locationLabel.isNullOrBlank()) 0.35f else 0.18f), CircleShape)
                    .clickable { showLocationSheet = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.MapPin, contentDescription = "Location sticker", tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (!selectedMusic.isNullOrBlank()) Color(0xFFFF4F04) else Color(0x9912141A))
                    .border(1.dp, Color.White.copy(alpha = if (!selectedMusic.isNullOrBlank()) 0.35f else 0.18f), CircleShape)
                    .clickable { showMusicSheet = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.MusicNotesFill, contentDescription = "Add music", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }

        // Draggable persisted textOverlay rendered directly inside full-bleed BoxWithConstraints (exact coordinates!)
        if (mode != "text" && !editingTextOverlay && textOverlay.isNotBlank()) {
            val pill = storyPillFromStyle(textStyle)
            val fontSpec = storyFontFromStyle(textStyle)
            val txtBg = when (pill) {
                1 -> Color.White
                2 -> Color(0xFFFF4F04)
                else -> Color.Transparent
            }
            val txtFg = if (pill == 1) Color(0xFF121216) else Color.White
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset {
                        IntOffset(
                            x = (textOffsetX * canvasW).roundToInt(),
                            y = (textOffsetY * canvasH).roundToInt(),
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                activeDragTarget = "text"
                                isDraggingSticker = true
                            },
                            onDragCancel = {
                                activeDragTarget = null
                                isDraggingSticker = false
                                isOverTrash = false
                            },
                            onDragEnd = {
                                if (isOverTrash && activeDragTarget == "text") {
                                    textOverlay = ""
                                    textOffsetX = 0f
                                    textOffsetY = 0f
                                }
                                activeDragTarget = null
                                isDraggingSticker = false
                                isOverTrash = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                textOffsetX = (textOffsetX + dragAmount.x / canvasW).coerceIn(-0.42f, 0.42f)
                                textOffsetY = (textOffsetY + dragAmount.y / canvasH).coerceIn(-0.38f, 0.32f)
                                isOverTrash = textOffsetY > 0.24f
                            },
                        )
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .background(txtBg)
                    .clickable { editingTextOverlay = true }
                    .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (fontSpec.id == 4) textOverlay.uppercase() else textOverlay,
                    color = txtFg,
                    fontSize = 22.sp,
                    fontFamily = fontSpec.family,
                    fontWeight = fontSpec.weight,
                    fontStyle = fontSpec.style,
                    letterSpacing = if (fontSpec.id == 4) 1.2.sp else 0.sp,
                    textAlign = TextAlign.Center,
                )
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (pill == 1) Color(0x1F000000) else Color.White.copy(alpha = 0.24f))
                        .clickable { textStyle = fontSpec.id * 3 + ((pill + 1) % 3) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Aa", color = txtFg, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // Center text mode input OR optional Aa overlay editor
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .offset(y = (-54).dp)
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (mode == "text") {
                val textModeFont = storyFontFromStyle(textStyle)
                BasicTextField(
                    value = caption,
                    onValueChange = { if (it.length <= 160) caption = it },
                    visualTransformation = if (textModeFont.id == 4) StoryUppercaseTransformation else androidx.compose.ui.text.input.VisualTransformation.None,
                    textStyle = TextStyle(
                        color = Color.White,
                        fontSize = 25.sp,
                        lineHeight = 33.sp,
                        fontFamily = textModeFont.family,
                        fontWeight = textModeFont.weight,
                        fontStyle = textModeFont.style,
                        letterSpacing = if (textModeFont.id == 4) 1.2.sp else 0.sp,
                        textAlign = TextAlign.Center,
                    ),
                    cursorBrush = SolidColor(Color(0xFFFF4F04)),
                    decorationBox = { inner ->
                        if (caption.isEmpty()) {
                            Text(
                                if (textModeFont.id == 4) "SHARE A MOMENT..." else "Share a moment...",
                                color = Color.White.copy(alpha = 0.55f),
                                fontSize = 25.sp,
                                fontFamily = textModeFont.family,
                                fontWeight = textModeFont.weight,
                                fontStyle = textModeFont.style,
                                letterSpacing = if (textModeFont.id == 4) 1.2.sp else 0.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        inner()
                    },
                )
            } else if (editingTextOverlay) {
                val activeFont = storyFontFromStyle(textStyle)
                val activePill = storyPillFromStyle(textStyle)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BasicTextField(
                        value = textOverlay,
                        onValueChange = { if (it.length <= 80) textOverlay = it },
                        visualTransformation = if (activeFont.id == 4) StoryUppercaseTransformation else androidx.compose.ui.text.input.VisualTransformation.None,
                        textStyle = TextStyle(
                            color = if (activePill == 1) Color(0xFF121216) else Color.White,
                            fontSize = 22.sp,
                            fontFamily = activeFont.family,
                            fontWeight = activeFont.weight,
                            fontStyle = activeFont.style,
                            letterSpacing = if (activeFont.id == 4) 1.2.sp else 0.sp,
                            textAlign = TextAlign.Center,
                        ),
                        cursorBrush = SolidColor(Color(0xFFFF4F04)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when (activePill) {
                                    1 -> Color.White
                                    2 -> Color(0xFFFF4F04)
                                    else -> Color(0xB30A0B0E)
                                },
                            )
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        decorationBox = { inner ->
                            if (textOverlay.isEmpty()) {
                                Text(
                                    if (activeFont.id == 4) "TYPE OVERLAY TEXT..." else "Type overlay text...",
                                    color = if (activePill == 1) Color(0x99121216) else Color.White.copy(alpha = 0.6f),
                                    fontSize = 20.sp,
                                    fontFamily = activeFont.family,
                                    fontWeight = activeFont.weight,
                                    fontStyle = activeFont.style,
                                    letterSpacing = if (activeFont.id == 4) 1.2.sp else 0.sp,
                                )
                            }
                            inner()
                        },
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        STORY_FONTS.forEach { f ->
                            val selected = activeFont.id == f.id
                            Text(
                                f.label,
                                color = if (selected) Color(0xFF0A0B0E) else Color.White,
                                fontSize = 12.sp,
                                fontFamily = f.family,
                                fontWeight = f.weight,
                                fontStyle = f.style,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White else Color(0xB312141A))
                                    .clickable { textStyle = f.id * 3 + activePill }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
            if (!selectedMusic.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xCC151821))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable { showMusicSheet = true }
                        .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color(0xFFFF4F04), modifier = Modifier.size(13.dp))
                    Text(selectedMusic!!, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable { selectedMusic = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Remove music", tint = Color.White, modifier = Modifier.size(9.dp))
                    }
                }
            }
        }

        // Draggable, style-cycling, one-tap-removable Instagram Location Sticker
        val curLoc = locationLabel
        if (!curLoc.isNullOrBlank()) {
            val locBg = when (locationStyle) {
                1 -> Color(0xD912141A)
                2 -> Color(0xFFFF4F04)
                else -> Color.White
            }
            val locFg = if (locationStyle == 0) Color(0xFF121216) else Color.White
            val locPinTint = if (locationStyle == 2) Color.White else Color(0xFFFF4F04)
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset {
                        IntOffset(
                            x = (locationOffsetX * canvasW).roundToInt(),
                            y = (locationOffsetY * canvasH).roundToInt(),
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = {
                                activeDragTarget = "location"
                                isDraggingSticker = true
                            },
                            onDragCancel = {
                                activeDragTarget = null
                                isDraggingSticker = false
                                isOverTrash = false
                            },
                            onDragEnd = {
                                if (isOverTrash && activeDragTarget == "location") {
                                    locationLabel = null
                                    locationOffsetX = 0f
                                    locationOffsetY = 0f
                                }
                                activeDragTarget = null
                                isDraggingSticker = false
                                isOverTrash = false
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                locationOffsetX = (locationOffsetX + dragAmount.x / canvasW).coerceIn(-0.35f, 0.35f)
                                locationOffsetY = (locationOffsetY + dragAmount.y / canvasH).coerceIn(-0.35f, 0.35f)
                                isOverTrash = locationOffsetY > 0.24f
                            },
                        )
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(locBg)
                    .border(if (locationStyle == 1) 1.dp else 0.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                    .clickable { locationStyle = (locationStyle + 1) % 3 }
                    .padding(start = 11.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.MapPin, contentDescription = null, tint = locPinTint, modifier = Modifier.size(13.dp))
                Text(curLoc, color = locFg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(if (locationStyle == 0) Color(0x1A000000) else Color.White.copy(alpha = 0.22f))
                        .clickable {
                            locationLabel = null
                            locationOffsetX = 0f
                            locationOffsetY = 0f
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Remove location", tint = locFg, modifier = Modifier.size(9.dp))
                }
            }
        }

        // Trash dropzone when dragging location sticker
        if (isDraggingSticker) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 140.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(if (isOverTrash) 62.dp else 50.dp)
                        .clip(CircleShape)
                        .background(if (isOverTrash) Color(0xFFEF4444) else Color(0xCC151821))
                        .border(1.5.dp, if (isOverTrash) Color.White else Color.White.copy(alpha = 0.45f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Remove sticker", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Text("Drop to remove", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        // Bottom Controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .kruzImeNavPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .alpha(if (isDraggingSticker) 0.25f else 1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if ((mode == "photo" || mode == "video") && selectedMediaUri == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color(0x9912141A))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .clickable {
                                mediaPicker.launch(
                                    PickVisualMediaRequest(
                                        if (mode == "video") ActivityResultContracts.PickVisualMedia.VideoOnly
                                        else ActivityResultContracts.PickVisualMedia.ImageAndVideo,
                                    ),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (mode == "video") KruzIcons.VideoCamera else KruzIcons.Image,
                            contentDescription = "Open Gallery",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .border(4.dp, if (isRecordingVideo) Color(0xFFFF4F04) else Color.White, CircleShape)
                            .padding(if (isRecordingVideo) 18.dp else 5.dp)
                            .clip(if (isRecordingVideo) RoundedCornerShape(8.dp) else CircleShape)
                            .background(if (mode == "video" || isRecordingVideo) Color(0xFFFF4F04) else Color.White)
                            .clickable {
                                if (mode == "video") {
                                    if (isRecordingVideo) {
                                        isRecordingVideo = false
                                        cameraController.stopVideoRecording { file ->
                                            if (file != null) {
                                                selectedMediaUri = Uri.fromFile(file)
                                                selectedIsVideo = true
                                            } else {
                                                android.widget.Toast.makeText(
                                                    ctx,
                                                    "Could not save video. Please try recording again.",
                                                    android.widget.Toast.LENGTH_SHORT,
                                                ).show()
                                            }
                                        }
                                    } else {
                                        val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(
                                            ctx,
                                            android.Manifest.permission.RECORD_AUDIO,
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                        if (!hasMic) {
                                            micPermLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                        } else {
                                            cameraController.startVideoRecording(
                                                ctx,
                                                maxDurationMs = MAX_STORY_VIDEO_DURATION_MS.toInt(),
                                                maxBitrateBps = STORY_VIDEO_MAX_BITRATE_BPS,
                                                onStarted = { isRecordingVideo = true },
                                                onError = { msg ->
                                                    isRecordingVideo = false
                                                    android.widget.Toast.makeText(
                                                        ctx,
                                                        msg.ifBlank { "Unable to start recording" },
                                                        android.widget.Toast.LENGTH_SHORT,
                                                    ).show()
                                                },
                                            )
                                        }
                                    }
                                } else {
                                    val bmp = captureCameraFrame(cameraTextureView) ?: cameraTextureView?.bitmap
                                    if (bmp != null) {
                                        runCatching {
                                            shutterFlash = true
                                            val outFile = java.io.File(ctx.cacheDir, "kruz_story_${System.currentTimeMillis()}.jpg")
                                            java.io.FileOutputStream(outFile).use { fos ->
                                                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, fos)
                                            }
                                            selectedMediaUri = Uri.fromFile(outFile)
                                            selectedIsVideo = false
                                        }
                                    } else {
                                        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                    }
                                }
                            },
                    )

                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(Color(0x9912141A))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .clickable(enabled = !isRecordingVideo) { storyFrontCamera = !storyFrontCamera },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.Repeat, contentDescription = "Flip Camera", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (mode == "photo" || mode == "video") {
                if (selectedIsVideo && selectedMediaUri != null && videoDurationMs > MAX_STORY_VIDEO_DURATION_MS) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xD91A120E))
                            .border(1.dp, Color(0xFFFF4F04).copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(KruzIcons.VideoCamera, contentDescription = null, tint = Color(0xFFFF4F04), modifier = Modifier.size(14.dp))
                        Text(
                            "Story videos can be up to 2:00 — drag the trim sliders to pick any 2-minute clip.",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 15.sp,
                        )
                    }
                }
                if (showEditor && selectedMediaUri != null) {
                    KruzMediaEditToolbar(
                        isVideo = selectedIsVideo,
                        selectedFilter = selectedFilter,
                        onSelectFilter = { selectedFilter = it },
                        muteVideo = muteVideo,
                        onToggleMute = { muteVideo = !muteVideo },
                        videoSpeed = videoSpeed,
                        onSelectSpeed = { videoSpeed = it },
                        videoDurationMs = videoDurationMs,
                        trimStartFrac = trimStartFrac,
                        trimEndFrac = trimEndFrac,
                        maxSelectionMs = MAX_STORY_VIDEO_DURATION_MS,
                        onTrimChange = { s, e ->
                            trimStartFrac = s
                            trimEndFrac = e
                            if (videoDurationMs > 0L) {
                                seekToMs = (videoDurationMs * s).toLong()
                                seekNonce += 1
                            }
                        },
                    )
                    if (mediaFit == "fit") {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            STORY_BG_PRESETS.forEachIndexed { idx, (label, pair) ->
                                val active = presetIdx == idx
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Brush.verticalGradient(listOf(Color(pair.first), Color(pair.second))))
                                        .border(if (active) 2.dp else 1.dp, if (active) Color.White else Color.White.copy(alpha = 0.25f), CircleShape)
                                        .clickable { presetIdx = idx },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (active) Icon(KruzIcons.CheckBold, contentDescription = label, tint = Color.White, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                }
                BasicTextField(
                    value = caption,
                    onValueChange = { if (it.length <= 120) caption = it },
                    textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                    cursorBrush = SolidColor(Color(0xFFFF4F04)),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(Color(0xCC151821))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    decorationBox = { inner ->
                        if (caption.isEmpty()) Text("Add a caption...", color = Color.White.copy(alpha = 0.6f), fontSize = 14.5.sp)
                        inner()
                    },
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item(key = "story_gallery_btn") {
                        Column(
                            modifier = Modifier
                                .size(width = 52.dp, height = 66.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xCC151821))
                                .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
                                .clickable {
                                    mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                                },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(KruzIcons.PlusBold, contentDescription = "Pick from gallery", tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.height(2.dp))
                            Text("Gallery", color = Color.White.copy(alpha = 0.85f), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!hasMediaPerm) {
                        item(key = "story_perm_btn") {
                            Row(
                                modifier = Modifier
                                    .height(66.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xCC151821))
                                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                                    .clickable { mediaPermLauncher.launch(KruzDeviceGallery.requiredMediaPermissions()) }
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Icon(KruzIcons.Image, contentDescription = null, tint = Color(0xFFFF4F04), modifier = Modifier.size(15.dp))
                                Text("Show recent photos & videos", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else if (recentMedia.isNotEmpty()) {
                        items(recentMedia, key = { "${it.isVideo}-${it.id}" }) { entry ->
                            val active = selectedMediaUri == entry.uri
                            Box(
                                modifier = Modifier
                                    .size(width = 52.dp, height = 66.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(if (active) 2.2.dp else 1.dp, if (active) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                                    .clickable {
                                        selectedMediaUri = entry.uri
                                        selectedIsVideo = entry.isVideo
                                        mode = if (entry.isVideo) "video" else "photo"
                                        trimStartFrac = 0f
                                        trimEndFrac = 1f
                                        selectedFilter = "Original"
                                        videoDurationMs = 0L
                                    },
                            ) {
                                DeviceMediaThumb(entry = entry, modifier = Modifier.fillMaxSize())
                                if (entry.isVideo && entry.durationLabel.isNotBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(3.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xCC000000))
                                            .padding(horizontal = 3.dp, vertical = 1.dp),
                                    ) {
                                        Text(entry.durationLabel, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (mode == "post") {
                    BasicTextField(
                        value = caption,
                        onValueChange = { if (it.length <= 120) caption = it },
                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(Color(0xFFFF4F04)),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(Color(0xCC151821))
                            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        decorationBox = { inner ->
                            if (caption.isEmpty()) Text("Add a caption...", color = Color.White.copy(alpha = 0.6f), fontSize = 14.5.sp)
                            inner()
                        },
                    )
                } else {
                    val activeFont = storyFontFromStyle(textStyle)
                    val activePill = storyPillFromStyle(textStyle)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        STORY_FONTS.forEach { f ->
                            val selected = activeFont.id == f.id
                            Text(
                                f.label,
                                color = if (selected) Color(0xFF0A0B0E) else Color.White,
                                fontSize = 12.sp,
                                fontFamily = f.family,
                                fontWeight = f.weight,
                                fontStyle = f.style,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) Color.White else Color(0xB312141A))
                                    .clickable { textStyle = f.id * 3 + activePill }
                                    .padding(horizontal = 13.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    STORY_BG_PRESETS.forEachIndexed { idx, (label, pair) ->
                        val active = presetIdx == idx
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Brush.verticalGradient(listOf(Color(pair.first), Color(pair.second))))
                                .border(if (active) 2.5.dp else 1.dp, if (active) Color.White else Color.White.copy(alpha = 0.24f), CircleShape)
                                .clickable { presetIdx = idx },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (active) Icon(KruzIcons.CheckBold, contentDescription = label, tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC151821))
                        .border(1.dp, if (closeFriends) Color(0xFF22C55E) else Color.White.copy(alpha = 0.16f), CircleShape)
                        .clickable { closeFriends = !closeFriends }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (closeFriends) Color(0xFF22C55E) else Color(0xFFFF4F04)),
                    )
                    Text(
                        if (closeFriends) "Close Friends" else "Your Story",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                val canShareStory = !isExporting && (mode == "text" || mode == "post" || selectedMediaUri != null)
                if (selectedMediaUri != null && onPostToFeed != null && (mode == "photo" || mode == "video")) {
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1F222C))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .clickable(enabled = !isExporting) {
                                val rawUri = selectedMediaUri!!
                                editorScope.launch {
                                    isExporting = true
                                    val finalUri = if (selectedIsVideo) {
                                        val sMs = (videoDurationMs * trimStartFrac).toLong()
                                        val eMs = (videoDurationMs * trimEndFrac).toLong()
                                        trimMp4Video(ctx, rawUri, sMs, eMs, muteVideo) ?: rawUri
                                    } else {
                                        applyPhotoFilterToFile(ctx, rawUri, selectedFilter) ?: rawUri
                                    }
                                    isExporting = false
                                    onPostToFeed(
                                        finalUri.toString(),
                                        selectedIsVideo,
                                        caption.trim().ifBlank { textOverlay.trim() },
                                    )
                                }
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Post", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                !canShareStory -> Color(0x66FFFFFF)
                                closeFriends -> Color(0xFF22C55E)
                                else -> Color.White
                            },
                        )
                        .clickable(enabled = canShareStory) {
                            val rawUri = selectedMediaUri
                            editorScope.launch {
                                isExporting = true
                                var resolvedClipMs = 5500L
                                val finalUri = if (mode != "text" && mode != "post" && rawUri != null) {
                                    if (selectedIsVideo) {
                                        val totalDurMs = videoDurationMs.takeIf { it > 0L } ?: readVideoDurationMs(ctx, rawUri)
                                        if (totalDurMs > 0L) {
                                            val rawSMs = (totalDurMs * trimStartFrac).toLong().coerceIn(0L, totalDurMs)
                                            val rawEMs = (totalDurMs * trimEndFrac).toLong().coerceIn(rawSMs, totalDurMs)
                                            val clampedEMs = minOf(rawEMs, rawSMs + MAX_STORY_VIDEO_DURATION_MS, totalDurMs)
                                            resolvedClipMs = (clampedEMs - rawSMs).coerceIn(1_000L, MAX_STORY_VIDEO_DURATION_MS)
                                            val needsTrim = muteVideo || rawSMs > 250L || clampedEMs < totalDurMs - 250L || totalDurMs > MAX_STORY_VIDEO_DURATION_MS
                                            if (needsTrim) {
                                                trimMp4Video(ctx, rawUri, rawSMs, clampedEMs, muteVideo) ?: rawUri
                                            } else rawUri
                                        } else {
                                            if (muteVideo) trimMp4Video(ctx, rawUri, 0L, MAX_STORY_VIDEO_DURATION_MS, true) ?: rawUri else rawUri
                                        }
                                    } else {
                                        applyPhotoFilterToFile(ctx, rawUri, selectedFilter) ?: rawUri
                                    }
                                } else null
                                isExporting = false
                                val finalSharedPost = if (mode == "post" && sharedPostCard != null) {
                                    sharedPostCard!!.copy(
                                        offsetX = cardOffsetX,
                                        offsetY = cardOffsetY,
                                        scale = cardScale,
                                    )
                                } else null
                                val slide = StorySlideItem(
                                    id = "st-self-${System.currentTimeMillis()}",
                                    type = when {
                                        mode == "post" && finalSharedPost != null -> "post"
                                        mode != "text" && selectedIsVideo -> "video"
                                        mode == "text" -> "text"
                                        else -> "photo"
                                    },
                                    mediaRes = null,
                                    mediaUri = finalUri?.toString(),
                                    mediaFit = mediaFit,
                                    sharedPost = finalSharedPost,
                                    caption = caption.trim().ifBlank {
                                        if (mode == "text") "Good energy today" else ""
                                    },
                                    bgHexStart = bgStart,
                                    bgHexEnd = bgEnd,
                                    musicTag = selectedMusic,
                                    campusSticker = locationLabel,
                                    locationStyle = locationStyle,
                                    locationOffsetX = locationOffsetX,
                                    locationOffsetY = locationOffsetY,
                                    textOverlay = textOverlay.trim(),
                                    textStyle = textStyle,
                                    textOffsetX = textOffsetX,
                                    textOffsetY = textOffsetY,
                                    timeAgo = "now",
                                    durationMs = if (mode != "text" && selectedIsVideo) resolvedClipMs else 5500L,
                                    viewers = emptyList(),
                                    stickersJson = org.json.JSONArray(stickersList).toString(),
                                    filterId = activeFilterId.takeIf { it != "none" },
                                )
                                onPublish(slide, closeFriends)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (isExporting) "Saving..." else "Share Story",
                        color = if (closeFriends && canShareStory) Color.White else Color(0xFF0A0B0E),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        }

        // Unlimited Global Location Picker Sheet (Live OpenStreetMap search + custom + campus suggestions)
        if (showLocationSheet) {
            var remotePlaces by remember { mutableStateOf<List<String>>(emptyList()) }
            var searchingPlaces by remember { mutableStateOf(false) }

            LaunchedEffect(locationQuery) {
                val q = locationQuery.trim()
                if (q.length < 2) {
                    remotePlaces = emptyList()
                    searchingPlaces = false
                    return@LaunchedEffect
                }
                searchingPlaces = true
                delay(300)
                remotePlaces = searchGlobalPlaces(q)
                searchingPlaces = false
            }

            val localMatches = STORY_LOCATIONS.filter {
                locationQuery.isBlank() || it.contains(locationQuery, ignoreCase = true)
            }
            val combinedPlaces = remember(remotePlaces, localMatches, locationQuery) {
                if (locationQuery.trim().length >= 2) (remotePlaces + localMatches).distinct()
                else localMatches
            }

            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = true,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                onDismiss = { showLocationSheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Location sticker", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        if (!locationLabel.isNullOrBlank()) {
                            Text(
                                "Remove location",
                                color = p.crimson,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    locationLabel = null
                                    locationOffsetX = 0f
                                    locationOffsetY = 0f
                                    showLocationSheet = false
                                },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                        BasicTextField(
                            value = locationQuery,
                            onValueChange = { locationQuery = it },
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.brand),
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (locationQuery.isEmpty()) Text("Search any city, campus, or place...", color = p.inkMuted, fontSize = 14.sp)
                                inner()
                            },
                        )
                    }
                    if (locationQuery.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.brand.copy(alpha = 0.12f))
                                .clickable {
                                    locationLabel = locationQuery.trim()
                                    locationQuery = ""
                                    showLocationSheet = false
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(KruzIcons.MapPin, contentDescription = null, tint = p.brand, modifier = Modifier.size(15.dp))
                            Text("Use \"${locationQuery.trim()}\"", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (searchingPlaces) {
                        Text("Searching places...", color = p.inkMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp))
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(combinedPlaces, key = { it }) { loc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (locationLabel == loc) p.brand.copy(alpha = 0.12f) else p.bgSubtle)
                                    .clickable {
                                        locationLabel = loc
                                        showLocationSheet = false
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(KruzIcons.MapPin, contentDescription = null, tint = p.brand, modifier = Modifier.size(15.dp))
                                Text(loc, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Selectable / Removable Music Picker Sheet
        if (showMusicSheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                onDismiss = { showMusicSheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Add music", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        if (!selectedMusic.isNullOrBlank()) {
                            Text(
                                "Remove music",
                                color = p.crimson,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    selectedMusic = null
                                    showMusicSheet = false
                                },
                            )
                        }
                    }
                    STORY_MUSIC_TRACKS.forEach { track ->
                        val active = selectedMusic == track
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) p.brand.copy(alpha = 0.14f) else p.bgSubtle)
                                .clickable {
                                    selectedMusic = track
                                    showMusicSheet = false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                                Text(track, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (active) Icon(KruzIcons.CheckBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }

        if (showStickerSheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.56f,
                sheetBg = p.sheetBg,
                topCornerRadius = 24.dp,
                onDismiss = { showStickerSheet = false },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                        .padding(top = 4.dp, bottom = 26.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Interactive sticker", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("poll" to "Poll", "question" to "Q&A", "slider" to "Slider").forEach { (id, lbl) ->
                            val act = stickerType == id
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (act) Color(0xFFFF4F04) else p.bgCard)
                                    .border(1.dp, if (act) Color(0xFFFF4F04) else p.borderHairline, CircleShape)
                                    .clickable { stickerType = id }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(lbl, color = if (act) Color.White else p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    BasicTextField(
                        value = stkPrompt,
                        onValueChange = { if (it.length <= 80) stkPrompt = it },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(Color(0xFFFF4F04)),
                        decorationBox = { inner ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.bgCard)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                            ) {
                                if (stkPrompt.isEmpty()) Text("Ask a question or prompt...", color = p.inkMuted, fontSize = 13.5.sp)
                                inner()
                            }
                        },
                    )
                    if (stickerType == "poll") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BasicTextField(
                                value = stkOptA,
                                onValueChange = { if (it.length <= 28) stkOptA = it },
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.sp),
                                cursorBrush = SolidColor(Color(0xFFFF4F04)),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.bgCard)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 10.dp, vertical = 11.dp),
                                    ) {
                                        if (stkOptA.isEmpty()) Text("Option A (Yes)", color = p.inkMuted, fontSize = 12.5.sp)
                                        inner()
                                    }
                                },
                            )
                            BasicTextField(
                                value = stkOptB,
                                onValueChange = { if (it.length <= 28) stkOptB = it },
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.sp),
                                cursorBrush = SolidColor(Color(0xFFFF4F04)),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.bgCard)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                            .padding(horizontal = 10.dp, vertical = 11.dp),
                                    ) {
                                        if (stkOptB.isEmpty()) Text("Option B (No)", color = p.inkMuted, fontSize = 12.5.sp)
                                        inner()
                                    }
                                },
                            )
                        }
                    } else if (stickerType == "slider") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf("🔥", "❤️", "😂", "🎓").forEach { em ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (stkEmoji == em) Color(0xFFFF4F04).copy(alpha = 0.2f) else p.bgCard)
                                        .border(1.dp, if (stkEmoji == em) Color(0xFFFF4F04) else p.borderHairline, RoundedCornerShape(12.dp))
                                        .clickable { stkEmoji = em }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KruzAppleEmoji(emoji = em, size = 24.dp)
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF4F04))
                            .clickable {
                                val prompt = stkPrompt.trim().ifBlank {
                                    when (stickerType) {
                                        "poll" -> "Quick campus poll"
                                        "slider" -> "Vibe check"
                                        else -> "Ask me anything"
                                    }
                                }
                                val stkObj = org.json.JSONObject()
                                    .put("id", "stk-${System.currentTimeMillis()}")
                                    .put("type", stickerType)
                                    .put("prompt", prompt)
                                if (stickerType == "poll") {
                                    stkObj.put("options", org.json.JSONArray(listOf(stkOptA.trim().ifBlank { "Yes" }, stkOptB.trim().ifBlank { "No" })))
                                } else if (stickerType == "slider") {
                                    stkObj.put("emoji", stkEmoji)
                                }
                                stickersList = stickersList.filterNot { it.optString("type") == stickerType } + stkObj
                                stkPrompt = ""
                                stkOptA = ""
                                stkOptB = ""
                                showStickerSheet = false
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Add sticker", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }

        if (showArLens) {
            KruzArCameraSheet(
                initialFrontCamera = storyFrontCamera,
                onPhotoCaptured = { uri, filterId ->
                    showArLens = false
                    selectedMediaUri = uri
                    selectedIsVideo = false
                    mode = "photo"
                    activeFilterId = filterId
                },
                onCaptureFilterSelected = { filterId ->
                    activeFilterId = filterId
                },
                onClose = { showArLens = false },
            )
        }
    }
}
