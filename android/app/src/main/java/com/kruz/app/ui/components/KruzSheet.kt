package com.kruz.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import android.view.WindowManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
private fun SheetHandlePill(
    isDragging: Boolean,
    bottomPadding: Dp,
) {
    val p = LocalKruzPalette.current
    val handleWidth by animateDpAsState(
        targetValue = if (isDragging) 46.dp else 36.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "handleWidth",
    )
    val handleColor by animateColorAsState(
        targetValue = if (isDragging) p.inkSecondary else p.borderStrong,
        animationSpec = tween(140),
        label = "handleColor",
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = bottomPadding),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(handleWidth)
                .height(4.dp)
                .clip(CircleShape)
                .background(handleColor),
        )
    }
}

/**
 * Reusable zero-jank spring-physics bottom sheet:
 * - Dismisses all the way offscreen based on measured sheet height (never hardcoded 420dp!)
 * - Velocity-aware fling dismiss + direct dismiss on deep drag from expanded state
 * - Scrim fade and translationY run purely in draw/layer phase (zero full-sheet recomposition during drag)
 */
@Composable
fun KruzDraggableSheet(
    defaultHeightFraction: Float? = null,
    maxDefaultHeightDp: Dp = 700.dp,
    expandedHeightFraction: Float = 0.93f,
    allowExpand: Boolean = true,
    scrimMaxAlpha: Float = 0.65f,
    sheetBg: Color = LocalKruzPalette.current.sheetBg,
    topCornerRadius: Dp = 24.dp,
    panelModifier: Modifier = Modifier,
    maxTabletWidth: Dp = 560.dp,
    onDismiss: () -> Unit,
    headerContent: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val layout = LocalKruzLayoutInfo.current
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 92.dp.toPx() }
    val expandThresholdPx = with(density) { 42.dp.toPx() }
    val collapseThresholdPx = with(density) { 56.dp.toPx() }
    val minFlingDragPx = with(density) { 24.dp.toPx() }
    val maxPullUpPx = with(density) { 44.dp.toPx() }
    val offscreenBufferPx = with(density) { 48.dp.toPx() }

    var expanded by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var isDismissing by remember { mutableStateOf(false) }
    var sheetHeightPx by remember { mutableFloatStateOf(0f) }
    val dragOffsetY = remember { Animatable(0f) }

    // Capture host Activity insets BEFORE entering the Dialog subwindow, because Android 11-15
    // often reports 0.dp for WindowInsets.navigationBars inside decorFitsSystemWindows=false Dialogs.
    val hostView = LocalView.current
    val hostRootInsets = remember(hostView) { ViewCompat.getRootWindowInsets(hostView) }
    val rawNavBottomPx = hostRootInsets?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
    val rawGestureBottomPx = hostRootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemGestures())?.bottom ?: 0
    val rawCutoutBottomPx = hostRootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout())?.bottom ?: 0
    val rawStatusTopPx = hostRootInsets?.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
    val rawNavBottomDp = with(density) { rawNavBottomPx.toDp() }
    val rawGestureBottomDp = with(density) { rawGestureBottomPx.toDp() }
    val rawCutoutBottomDp = with(density) { rawCutoutBottomPx.toDp() }
    val rawStatusTopDp = with(density) { rawStatusTopPx.toDp() }

    val hostNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hostDisplayCutoutBottom = WindowInsets.displayCutout.asPaddingValues().calculateBottomPadding()
    val hostImeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val hostStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Dialog(
        onDismissRequest = { if (!isDismissing) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        val view = LocalView.current
        var dialogImeBottomPx by remember { mutableIntStateOf(0) }
        var dialogNavBottomPx by remember { mutableIntStateOf(0) }
        var dialogStatusTopPx by remember { mutableIntStateOf(0) }

        DisposableEffect(view) {
            val win = (view.parent as? DialogWindowProvider)?.window
            if (win != null) {
                win.setDimAmount(0f)
                win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                win.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                win.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
                win.setBackgroundDrawableResource(android.R.color.transparent)
                @Suppress("DEPRECATION")
                win.statusBarColor = android.graphics.Color.TRANSPARENT
                @Suppress("DEPRECATION")
                win.navigationBarColor = android.graphics.Color.TRANSPARENT
                win.setGravity(android.view.Gravity.BOTTOM or android.view.Gravity.FILL_HORIZONTAL)
                val lp = win.attributes
                lp.width = WindowManager.LayoutParams.MATCH_PARENT
                lp.height = WindowManager.LayoutParams.MATCH_PARENT
                lp.x = 0
                lp.y = 0
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                win.attributes = lp
                @Suppress("DEPRECATION")
                win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
                WindowCompat.setDecorFitsSystemWindows(win, false)
                ViewCompat.setOnApplyWindowInsetsListener(win.decorView) { _, insets ->
                    dialogImeBottomPx = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.ime()).bottom
                    val nav = insets.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
                    val gest = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemGestures()).bottom
                    val cut = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout()).bottom
                    dialogNavBottomPx = maxOf(nav, gest, cut)
                    dialogStatusTopPx = insets.getInsetsIgnoringVisibility(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top
                    insets
                }
                ViewCompat.requestApplyInsets(win.decorView)
            }
            onDispose {
                win?.decorView?.let { ViewCompat.setOnApplyWindowInsetsListener(it, null) }
            }
        }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val denom = maxOf(sheetHeightPx, dismissThresholdPx * 4f, 600f)
                val p = (1f - (dragOffsetY.value / denom)).coerceIn(0f, 1f)
                drawRect(Color.Black.copy(alpha = scrimMaxAlpha * p))
            }
            .clickable {
                if (!isDismissing) onDismiss()
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        val containerMaxH = maxHeight
        val containerHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val dismissTargetPx = maxOf(sheetHeightPx, containerHeightPx * 0.85f) + offscreenBufferPx

        val innerNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val innerImeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val dialogNavBottomDp = with(density) { dialogNavBottomPx.toDp() }
        val dialogImeBottomDp = with(density) { dialogImeBottomPx.toDp() }
        val dialogStatusTopDp = with(density) { dialogStatusTopPx.toDp() }
        val safeNavBottom = maxOf(
            hostNavBottom,
            innerNavBottom,
            rawNavBottomDp,
            rawGestureBottomDp,
            rawCutoutBottomDp,
            hostDisplayCutoutBottom,
            dialogNavBottomDp,
            24.dp,
        )
        val safeImeBottom = maxOf(innerImeBottom, hostImeBottom, dialogImeBottomDp)
        val effectiveBottomInset = maxOf(safeImeBottom, safeNavBottom + 10.dp)
        val effectiveStatusTop = maxOf(hostStatusTop, rawStatusTopDp, dialogStatusTopDp)
        val safeMaxSheetH = (containerMaxH - effectiveStatusTop - 18.dp).coerceAtLeast(240.dp)

        val targetHeight = if (defaultHeightFraction != null) {
            if (expanded) minOf(containerMaxH * expandedHeightFraction, safeMaxSheetH)
            else minOf(containerMaxH * defaultHeightFraction, maxDefaultHeightDp, safeMaxSheetH)
        } else {
            safeMaxSheetH
        }
        val animatedHeight by animateDpAsState(
            targetValue = targetHeight,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
            label = "sheetHeight",
        )

        val baseWidthMod = Modifier
            .padding(horizontal = if (layout.isTabletOrWide) 16.dp else 0.dp)
            .then(panelModifier)
            .then(if (layout.isTabletOrWide) Modifier.widthIn(max = maxTabletWidth) else Modifier)
            .fillMaxWidth()

        val sheetModifier = if (defaultHeightFraction != null) {
            baseWidthMod
                .height(if (isDragging) targetHeight else animatedHeight)
        } else {
            baseWidthMod
                .wrapContentHeight()
                .heightIn(max = safeMaxSheetH)
        }

        val sheetShape = RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius)
        Column(
            modifier = sheetModifier
                .onSizeChanged { if (it.height > 0) sheetHeightPx = it.height.toFloat() }
                .graphicsLayer {
                    val y = dragOffsetY.value
                    translationY = if (y < 0f && (!allowExpand || expanded)) y * 0.16f else y
                }
                .clip(sheetShape)
                .then(
                    if (layout.isTabletOrWide) Modifier.border(1.dp, p.borderHairline, sheetShape)
                    else Modifier,
                )
                .background(sheetBg)
                .padding(bottom = effectiveBottomInset)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            // Draggable handle pill + optional header block
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(expanded, allowExpand, dismissTargetPx, sheetHeightPx) {
                        val velocityTracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = {
                                if (isDismissing) return@detectVerticalDragGestures
                                velocityTracker.resetTracking()
                                isDragging = true
                            },
                            onDragCancel = {
                                isDragging = false
                                if (!isDismissing) {
                                    scope.launch {
                                        dragOffsetY.animateTo(
                                            0f,
                                            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                                        )
                                    }
                                }
                            },
                            onDragEnd = {
                                isDragging = false
                                if (isDismissing) return@detectVerticalDragGestures
                                val delta = dragOffsetY.value
                                val vy = velocityTracker.calculateVelocity().y
                                scope.launch {
                                    val dismissNow: () -> Unit = {
                                        isDismissing = true
                                        scope.launch {
                                            val remaining = (dismissTargetPx - dragOffsetY.value).coerceAtLeast(1f)
                                            val speed = maxOf(vy, 2600f)
                                            val durMs = ((remaining / speed) * 1000f).roundToInt().coerceIn(85, 200)
                                            dragOffsetY.animateTo(
                                                targetValue = dismissTargetPx,
                                                animationSpec = tween(durationMillis = durMs, easing = LinearOutSlowInEasing),
                                            )
                                            onDismiss()
                                        }
                                    }
                                    when {
                                        allowExpand && expanded -> {
                                            val deepDrag = delta >= maxOf(dismissThresholdPx * 2.1f, sheetHeightPx * 0.42f)
                                            when {
                                                deepDrag || vy >= 1550f -> dismissNow()
                                                delta > collapseThresholdPx || vy > 600f -> {
                                                    expanded = false
                                                    dragOffsetY.animateTo(
                                                        0f,
                                                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                                                    )
                                                }
                                                else -> dragOffsetY.animateTo(
                                                    0f,
                                                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                                                )
                                            }
                                        }
                                        allowExpand && !expanded && (delta < -expandThresholdPx || vy < -700f) -> {
                                            expanded = true
                                            dragOffsetY.animateTo(
                                                0f,
                                                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                                            )
                                        }
                                        delta > dismissThresholdPx || (delta > minFlingDragPx && vy > 900f) || vy > 1400f -> {
                                            dismissNow()
                                        }
                                        else -> {
                                            dragOffsetY.animateTo(
                                                0f,
                                                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                                            )
                                        }
                                    }
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (isDismissing) return@detectVerticalDragGestures
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val next = (dragOffsetY.value + dragAmount).coerceAtLeast(
                                    if (allowExpand && !expanded) -maxPullUpPx else -16f,
                                )
                                scope.launch { dragOffsetY.snapTo(next) }
                            },
                        )
                    },
            ) {
                SheetHandlePill(
                    isDragging = isDragging,
                    bottomPadding = if (headerContent != null) 2.dp else 8.dp,
                )
                headerContent?.invoke(this)
            }

            content()
        }
    }
    }
}

@Composable
private fun VerifiedInfoRow(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String? = null,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(22.dp),
            contentAlignment = Alignment.Center,
        ) {
            leading()
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = p.inkPrimary,
                fontSize = 14.5.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = p.inkMuted,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                )
            }
        }
    }
}

/** X-style draggable verification info sheet triggered by tapping a VerifiedBadge. */
@Composable
fun VerifiedAccountSheet(
    accountName: String,
    handle: String,
    tier: SubscriptionTier,
    isSelf: Boolean,
    affiliatedOrg: String? = null,
    affiliatedOrgAvatarUrl: String? = null,
    verifiedSince: String = "Recently",
    onOpenPremium: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val isOrg = tier.isOrg
    val isGov = tier.isGov
    val tierDisplay = when {
        isGov -> "Campus & SUG Official"
        isOrg -> tier.label
        tier == SubscriptionTier.FREE -> "Kruz Premium"
        else -> "Kruz ${tier.label}"
    }

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.62f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KruzVerifiedSeal(size = 30.dp, isOrg = isOrg, isGov = isGov)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = when {
                            isGov -> "Official campus & SUG"
                            isOrg -> "Verified organization"
                            else -> "Verified account"
                        },
                        color = p.inkPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.4).sp,
                    )
                    Text(
                        text = "$accountName · @$handle",
                        color = p.inkMuted,
                        fontSize = 13.sp,
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

            Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
                VerifiedInfoRow(
                    leading = { KruzVerifiedSeal(size = 21.dp, isOrg = isOrg, isGov = isGov) },
                    title = when {
                        isGov -> "This account is verified as an official Nigerian university, faculty, or SUG organization on Kruz."
                        isOrg -> "This account is verified as an official organization on Kruz."
                        else -> "This account is verified because it's subscribed to $tierDisplay."
                    },
                    subtitle = if (isGov) {
                        "Verified campus authority accounts are free for recognized unions and institutions."
                    } else {
                        "Verified accounts receive priority visibility and creator tools across Kruz."
                    },
                )

                VerifiedInfoRow(
                    leading = {
                        Icon(
                            imageVector = KruzIcons.CalendarBlank,
                            contentDescription = null,
                            tint = p.inkSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    title = "Verified since $verifiedSince",
                    subtitle = "Identity confirmed · Active campus verification",
                )

                val cleanAffil = affiliatedOrg?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                if (cleanAffil != null) {
                    VerifiedInfoRow(
                        leading = { KruzAffiliateBadge(orgName = cleanAffil, avatarUrl = affiliatedOrgAvatarUrl, size = 21.dp) },
                        title = "Affiliated with $cleanAffil",
                        subtitle = "Official campus community badge",
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 2.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(p.btnSolidBg)
                        .clickable {
                            onDismiss()
                            onOpenPremium()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (isSelf) "Manage Kruz Premium" else "Subscribe to get verified",
                        color = p.btnSolidInk,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Got it",
                        color = p.inkPrimary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private data class ShareContact(
    val name: String,
    val initials: String,
    val colorHex: Long,
    val avatarRes: Int? = null,
)

private data class ShareActionItem(
    val key: String,
    val label: String,
    val icon: ImageVector,
    val bg: Color,
    val fg: Color,
    val borderColor: Color? = null,
    val onClick: () -> Unit,
)

data class KruzShareFriend(
    val userId: String = "",
    val name: String,
    val handle: String,
    val initials: String,
    val colorHex: Long = 0xFF2E323B,
    val avatarUrl: String? = null,
    val isSquare: Boolean = false,
    val verified: Boolean = false,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val conversationId: String? = null,
)

/**
 * Unified Kruz Share & Reshare Sheet supporting:
 * - "tiktok": Real friends DM row + Repost, Copy link, Add to Story, Save, Duet, Delete (if self), Report
 * - "reddit": Real friends DM row + Crosspost, Add to Story, Copy link, Save post, Hide, More
 * - "x": Real friends DM row + Quote, Repost, Add to Story, Copy link, Bookmark, Share via...
 * - "comment": Real friends DM row + Copy text, Copy link, System Share
 */
@Composable
fun KruzShareSheet(
    mode: String,
    title: String = "Send to",
    shareUrl: String = "",
    shareTitle: String = "Kruz",
    shareText: String = "",
    friends: List<KruzShareFriend> = emptyList(),
    reposted: Boolean = false,
    bookmarked: Boolean = false,
    crossposted: Boolean = false,
    canDelete: Boolean = false,
    onToggleRepost: () -> Unit = {},
    onToggleBookmark: () -> Unit = {},
    onToggleCrosspost: () -> Unit = {},
    onAddToStory: (() -> Unit)? = null,
    downloadLabel: String? = null,
    onDownloadMedia: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onSecondaryAction: () -> Unit = {},
    onSendToFriend: (KruzShareFriend) -> Unit,
    onToast: (String) -> Unit,
    panelModifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val shareCtx = androidx.compose.ui.platform.LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var remoteFriends by remember { mutableStateOf<List<KruzShareFriend>>(emptyList()) }
    var sentHandles by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(searchQuery) {
        val q = searchQuery.trim().removePrefix("@")
        if (!com.kruz.app.data.KruzSupabaseClient.isSignedIn) {
            remoteFriends = emptyList()
            return@LaunchedEffect
        }
        if (q.isNotEmpty()) kotlinx.coroutines.delay(180)
        val arr = com.kruz.app.data.KruzSupabaseClient.listShareRecipients(q, limit = 20)
        val myUid = com.kruz.app.data.KruzSupabaseClient.currentUserId
        remoteFriends = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val uid = o.optString("id")
                if (uid == myUid) continue
                val h = com.kruz.app.data.KruzSupabaseClient.optClean(o, "handle") ?: continue
                val dn = com.kruz.app.data.KruzSupabaseClient.optClean(o, "display_name") ?: h
                val tier = (com.kruz.app.data.KruzSupabaseClient.optClean(o, "account_tier") ?: "free").lowercase()
                val shape = (com.kruz.app.data.KruzSupabaseClient.optClean(o, "avatar_shape") ?: "circle").lowercase()
                val isOrg = tier.startsWith("org_")
                val isGov = tier == "gov" || tier == "gov_school"
                add(
                    KruzShareFriend(
                        userId = uid,
                        name = dn,
                        handle = h,
                        initials = dn.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "U" },
                        avatarUrl = com.kruz.app.data.KruzSupabaseClient.optClean(o, "avatar_url"),
                        isSquare = isOrg && shape == "square",
                        verified = tier != "free" && tier.isNotBlank(),
                        isOrg = isOrg,
                        isGov = isGov,
                    ),
                )
            }
        }
    }

    val displayedFriends = remember(friends, remoteFriends, searchQuery) {
        val q = searchQuery.trim().removePrefix("@").lowercase()
        val allowedSet = com.kruz.app.data.KruzFastCache.followingHandlesFlow.value
        val filteredLocal = friends.filter { f ->
            val key = f.handle.trim().removePrefix("@").lowercase()
            val allowed = allowedSet.isEmpty() || allowedSet.contains(key)
            val matches = q.isEmpty() || key.contains(q) || f.name.lowercase().contains(q)
            allowed && matches
        }
        val seen = mutableSetOf<String>()
        buildList {
            (filteredLocal + remoteFriends).forEach { f ->
                val key = f.handle.lowercase()
                if (seen.add(key)) add(f)
            }
        }
    }

    val actions = when (mode) {
        "comment" -> listOf(
            ShareActionItem(
                key = "copy_text",
                label = "Copy text",
                icon = KruzIcons.LinkSimple,
                bg = p.bgCard,
                fg = p.inkPrimary,
                borderColor = p.borderHairline,
                onClick = {
                    val text = shareText.ifBlank { shareUrl }
                    if (text.isNotBlank()) com.kruz.app.util.KruzShareHelper.copyToClipboard(shareCtx, shareTitle, text)
                    onToast("Comment copied")
                    onDismiss()
                },
            ),
            ShareActionItem(
                key = "copy_link",
                label = "Copy link",
                icon = KruzIcons.LinkSimple,
                bg = p.bgCard,
                fg = p.inkPrimary,
                borderColor = p.borderHairline,
                onClick = {
                    if (shareUrl.isNotBlank()) com.kruz.app.util.KruzShareHelper.copyToClipboard(shareCtx, shareTitle, shareUrl)
                    onToast("Link copied")
                    onDismiss()
                },
            ),
            ShareActionItem(
                key = "more",
                label = "Share",
                icon = KruzIcons.Export,
                bg = p.bgCard,
                fg = p.inkPrimary,
                borderColor = p.borderHairline,
                onClick = {
                    if (shareUrl.isNotBlank()) com.kruz.app.util.KruzShareHelper.shareLink(shareCtx, shareTitle, shareText, shareUrl)
                    else onToast("Opened system share")
                    onDismiss()
                },
            ),
        )
        "tiktok" -> buildList {
            add(
                ShareActionItem(
                    key = "repost",
                    label = if (reposted) "Remove repost" else "Repost",
                    icon = KruzIcons.RepeatBold,
                    bg = if (reposted) p.crimson.copy(alpha = 0.16f) else Color(0xFFF5B82E),
                    fg = if (reposted) p.crimson else Color(0xFF0C0C0E),
                    borderColor = if (reposted) p.crimson.copy(alpha = 0.35f) else null,
                    onClick = { onToggleRepost(); onDismiss() },
                ),
            )
            add(
                ShareActionItem(
                    key = "story",
                    label = "Story",
                    icon = KruzIcons.PlusCircle,
                    bg = p.brand.copy(alpha = 0.16f),
                    fg = p.brand,
                    borderColor = p.brand.copy(alpha = 0.32f),
                    onClick = {
                        onAddToStory?.invoke() ?: onSecondaryAction()
                        onDismiss()
                    },
                ),
            )
            if (onDownloadMedia != null) {
                add(
                    ShareActionItem(
                        key = "download",
                        label = downloadLabel ?: "Save video",
                        icon = KruzIcons.DownloadSimpleBold,
                        bg = p.bgCard,
                        fg = p.inkPrimary,
                        borderColor = p.borderHairline,
                        onClick = { onDownloadMedia(); onDismiss() },
                    ),
                )
            }
            add(
                ShareActionItem(
                    key = "copy",
                    label = "Copy link",
                    icon = KruzIcons.LinkSimple,
                    bg = p.bgCard,
                    fg = p.inkPrimary,
                    borderColor = p.borderHairline,
                    onClick = {
                        if (shareUrl.isNotBlank()) com.kruz.app.util.KruzShareHelper.copyToClipboard(shareCtx, shareTitle, shareUrl)
                        onToast("Reel link copied")
                        onDismiss()
                    },
                ),
            )
            add(
                ShareActionItem(
                    key = "save",
                    label = when {
                        onDownloadMedia != null && bookmarked -> "Bookmarked"
                        onDownloadMedia != null -> "Bookmark"
                        bookmarked -> "Saved"
                        else -> "Save"
                    },
                    icon = if (bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                    bg = if (bookmarked) p.brand.copy(alpha = 0.16f) else p.bgCard,
                    fg = if (bookmarked) p.brand else p.inkPrimary,
                    borderColor = if (bookmarked) p.brand.copy(alpha = 0.32f) else p.borderHairline,
                    onClick = { onToggleBookmark(); onDismiss() },
                ),
            )
            if (canDelete && onDelete != null) {
                add(
                    ShareActionItem(
                        key = "delete",
                        label = "Delete",
                        icon = KruzIcons.XBold,
                        bg = p.crimson.copy(alpha = 0.15f),
                        fg = p.crimson,
                        borderColor = p.crimson.copy(alpha = 0.35f),
                        onClick = { onDelete(); onDismiss() },
                    ),
                )
            }
            add(
                ShareActionItem(
                    key = "report",
                    label = "Report",
                    icon = KruzIcons.FlagFill,
                    bg = p.crimson.copy(alpha = 0.14f),
                    fg = p.crimson,
                    onClick = { onToast("Report submitted"); onDismiss() },
                ),
            )
        }
        "reddit" -> buildList {
            if (onAddToStory != null) {
                add(
                    ShareActionItem(
                        key = "story",
                        label = "Story",
                        icon = KruzIcons.PlusCircle,
                        bg = p.brand.copy(alpha = 0.16f),
                        fg = p.brand,
                        borderColor = p.brand.copy(alpha = 0.32f),
                        onClick = { onAddToStory(); onDismiss() },
                    ),
                )
            }
            if (onDownloadMedia != null) {
                add(
                    ShareActionItem(
                        key = "download",
                        label = downloadLabel ?: "Save media",
                        icon = KruzIcons.DownloadSimpleBold,
                        bg = p.bgCard,
                        fg = p.inkPrimary,
                        borderColor = p.borderHairline,
                        onClick = { onDownloadMedia(); onDismiss() },
                    ),
                )
            }
            add(
                ShareActionItem(
                    key = "crosspost",
                    label = if (crossposted) "Uncrosspost" else "Crosspost",
                    icon = KruzIcons.RepeatBold,
                    bg = if (crossposted) p.crimson.copy(alpha = 0.14f) else p.bgCard,
                    fg = if (crossposted) p.crimson else p.inkPrimary,
                    borderColor = if (crossposted) p.crimson.copy(alpha = 0.32f) else p.borderHairline,
                    onClick = { onToggleCrosspost(); onDismiss() },
                ),
            )
            add(
                ShareActionItem(
                    key = "copy",
                    label = "Copy link",
                    icon = KruzIcons.LinkSimple,
                    bg = p.bgCard,
                    fg = p.inkPrimary,
                    borderColor = p.borderHairline,
                    onClick = {
                        if (shareUrl.isNotBlank()) com.kruz.app.util.KruzShareHelper.copyToClipboard(shareCtx, shareTitle, shareUrl)
                        onToast("Thread link copied")
                        onDismiss()
                    },
                ),
            )
            add(
                ShareActionItem(
                    key = "save",
                    label = if (bookmarked) "Saved" else "Save",
                    icon = if (bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                    bg = if (bookmarked) p.brand.copy(alpha = 0.16f) else p.bgCard,
                    fg = if (bookmarked) p.brand else p.inkPrimary,
                    borderColor = if (bookmarked) p.brand.copy(alpha = 0.32f) else p.borderHairline,
                    onClick = { onToggleBookmark(); onDismiss() },
                ),
            )
            add(
                ShareActionItem(
                    key = "more",
                    label = "More",
                    icon = KruzIcons.Export,
                    bg = p.bgCard,
                    fg = p.inkPrimary,
                    borderColor = p.borderHairline,
                    onClick = {
                        if (shareUrl.isNotBlank()) com.kruz.app.util.KruzShareHelper.shareLink(shareCtx, shareTitle, shareText, shareUrl)
                        else onToast("Opened system share")
                        onDismiss()
                    },
                ),
            )
        }
        else -> buildList {
            if (onAddToStory != null) {
                add(
                    ShareActionItem(
                        key = "story",
                        label = "Story",
                        icon = KruzIcons.PlusCircle,
                        bg = p.brand.copy(alpha = 0.16f),
                        fg = p.brand,
                        borderColor = p.brand.copy(alpha = 0.32f),
                        onClick = { onAddToStory(); onDismiss() },
                    ),
                )
            }
            if (onDownloadMedia != null) {
                add(
                    ShareActionItem(
                        key = "download",
                        label = downloadLabel ?: "Save media",
                        icon = KruzIcons.DownloadSimpleBold,
                        bg = p.bgCard,
                        fg = p.inkPrimary,
                        borderColor = p.borderHairline,
                        onClick = { onDownloadMedia(); onDismiss() },
                    ),
                )
            }
            add(
                ShareActionItem(
                    key = "quote",
                    label = "Quote",
                    icon = KruzIcons.PencilSimpleLine,
                    bg = p.bgCard,
                    fg = p.inkPrimary,
                    borderColor = p.borderHairline,
                    onClick = { onSecondaryAction(); onDismiss() },
                ),
            )
            add(
                ShareActionItem(
                    key = "repost",
                    label = if (reposted) "Undo" else "Repost",
                    icon = KruzIcons.RepeatBold,
                    bg = if (reposted) p.emerald.copy(alpha = 0.18f) else p.bgCard,
                    fg = if (reposted) p.emerald else p.inkPrimary,
                    borderColor = if (reposted) p.emerald.copy(alpha = 0.35f) else p.borderHairline,
                    onClick = { onToggleRepost(); onDismiss() },
                ),
            )
            add(
                ShareActionItem(
                    key = "copy",
                    label = "Copy link",
                    icon = KruzIcons.LinkSimple,
                    bg = p.bgCard,
                    fg = p.inkPrimary,
                    borderColor = p.borderHairline,
                    onClick = {
                        if (shareUrl.isNotBlank()) com.kruz.app.util.KruzShareHelper.copyToClipboard(shareCtx, shareTitle, shareUrl)
                        onToast("Post link copied")
                        onDismiss()
                    },
                ),
            )
            add(
                ShareActionItem(
                    key = "save",
                    label = if (bookmarked) "Saved" else "Save",
                    icon = if (bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                    bg = if (bookmarked) p.brand.copy(alpha = 0.16f) else p.bgCard,
                    fg = if (bookmarked) p.brand else p.inkPrimary,
                    borderColor = if (bookmarked) p.brand.copy(alpha = 0.32f) else p.borderHairline,
                    onClick = { onToggleBookmark(); onDismiss() },
                ),
            )
            add(
                ShareActionItem(
                    key = "more",
                    label = "Share",
                    icon = KruzIcons.Export,
                    bg = p.bgCard,
                    fg = p.inkPrimary,
                    borderColor = p.borderHairline,
                    onClick = {
                        if (shareUrl.isNotBlank()) com.kruz.app.util.KruzShareHelper.shareLink(shareCtx, shareTitle, shareText, shareUrl)
                        else onToast("Opened system share")
                        onDismiss()
                    },
                ),
            )
        }
    }

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.58f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        panelModifier = panelModifier,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 4.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }

            // Friend search pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                    cursorBrush = SolidColor(p.brand),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) Text("Search friends to send...", color = p.inkMuted, fontSize = 13.5.sp)
                        inner()
                    },
                )
            }

            if (displayedFriends.isEmpty()) {
                Text(
                    if (searchQuery.isBlank()) "Search a @username to send via DM" else "No matching users found",
                    color = p.inkMuted,
                    fontSize = 12.5.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    displayedFriends.forEach { c ->
                        val wasSent = sentHandles.contains(c.handle.lowercase())
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .width(68.dp)
                                .clickable(enabled = !wasSent) {
                                    sentHandles = sentHandles + c.handle.lowercase()
                                    onSendToFriend(c)
                                },
                        ) {
                            Box(contentAlignment = Alignment.BottomEnd) {
                                KruzAvatar(
                                    initials = c.initials,
                                    colorHex = c.colorHex,
                                    avatarUrl = c.avatarUrl,
                                    isSquare = c.isSquare && c.isOrg,
                                    size = 50.dp,
                                )
                                if (wasSent) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(p.brand)
                                            .border(1.5.dp, p.sheetBg, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.CheckBold, contentDescription = "Sent", tint = Color.White, modifier = Modifier.size(10.dp))
                                    }
                                }
                            }
                            Text(
                                if (wasSent) "Sent" else c.name,
                                color = if (wasSent) p.brand else p.inkSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                thickness = 1.dp,
                color = p.borderHairline,
                modifier = Modifier.padding(horizontal = 20.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                actions.forEach { a ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier
                            .width(70.dp)
                            .clickable(onClick = a.onClick),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(a.bg)
                                .then(
                                    if (a.borderColor != null) Modifier.border(1.dp, a.borderColor, CircleShape)
                                    else Modifier,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(a.icon, contentDescription = a.label, tint = a.fg, modifier = Modifier.size(20.dp))
                        }
                        Text(
                            a.label,
                            color = p.inkSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

/**
 * TikTok-style Repost Thought Note sheet triggered after reposting a reel
 * or tapping the "You reposted · Add a thought" pill on FYP.
 */
@Composable
fun ReelRepostNoteSheet(
    creatorHandle: String,
    initialNote: String,
    userAvatarRes: Int? = null,
    onSaveNote: (String) -> Unit,
    onRemoveRepost: () -> Unit,
    panelModifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var draft by remember(initialNote, creatorHandle) {
        mutableStateOf(TextFieldValue(initialNote, TextRange(initialNote.length)))
    }
    val focusRequester = remember { FocusRequester() }
    val quickNotes = listOf("😂", "🔥", "😭", "💀", "💯", "Real")
    val mentionQuery = activeMentionQuery(draft.text)

    LaunchedEffect(creatorHandle) {
        delay(120)
        runCatching { focusRequester.requestFocus() }
    }

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.58f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        panelModifier = panelModifier,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box {
                        KruzAvatar("K", 0xFF2E323B, userAvatarRes, isSelfAvatar = true, size = 34.dp)
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .size(15.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFF5B82E))
                                .border(1.5.dp, p.sheetBg, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.RepeatBold, contentDescription = null, tint = Color(0xFF0C0C0E), modifier = Modifier.size(9.dp))
                        }
                    }
                    Column {
                        Text(
                            if (initialNote.isBlank()) "Add a thought" else "Edit thought",
                            color = p.inkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            "Friends see this note on @$creatorHandle's reel",
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                        )
                    }
                }
                Box(
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }

            if (mentionQuery != null) {
                KruzMentionSuggestions(
                    query = mentionQuery,
                    onSelect = { handle ->
                        val next = insertMentionHandle(draft.text, handle).take(80)
                        draft = TextFieldValue(next, TextRange(next.length))
                    },
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.bgCard)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                    .clickable { runCatching { focusRequester.requestFocus() } }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { incoming ->
                            if (incoming.text.length <= 80 || incoming.composition != null) {
                                val clipped = if (incoming.text.length > 80 && incoming.composition == null) {
                                    incoming.text.take(80)
                                } else incoming.text
                                draft = incoming.copy(
                                    text = clipped,
                                    selection = TextRange(
                                        incoming.selection.start.coerceIn(0, clipped.length),
                                        incoming.selection.end.coerceIn(0, clipped.length),
                                    ),
                                )
                            }
                        },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp, lineHeight = 20.sp),
                        cursorBrush = SolidColor(p.brand),
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { onSaveNote(draft.text.trim()) },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .focusRequester(focusRequester),
                        decorationBox = { inner ->
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopStart) {
                                if (draft.text.isEmpty()) {
                                    Text("Say something about this reel...", color = p.inkMuted, fontSize = 14.5.sp)
                                }
                                inner()
                            }
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Text("${draft.text.length}/80", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickNotes.forEach { chip ->
                    Text(
                        chip,
                        color = p.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .border(1.dp, p.borderHairline, CircleShape)
                            .clickable {
                                val next = if (draft.text.isBlank()) chip else "${draft.text} $chip"
                                if (next.length <= 80) {
                                    draft = TextFieldValue(next, TextRange(next.length))
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Remove repost",
                    color = p.crimson,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onRemoveRepost)
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                )
                Box(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(p.brand)
                        .clickable { onSaveNote(draft.text.trim()) }
                        .padding(horizontal = 22.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (draft.text.isBlank()) "Done" else if (initialNote.isBlank()) "Post note" else "Save",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
fun KruzCrosspostPickerSheet(
    sourceCommunity: String,
    postTitle: String,
    communities: List<com.kruz.app.model.CommunityItem> = emptyList(),
    onSelectCommunity: (community: String, mono: String, bgHex: Long, avatarRes: Int?) -> Unit,
    panelModifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val targets = communities.filterNot { it.slug == sourceCommunity }

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.58f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        panelModifier = panelModifier,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "Crosspost to Squad",
                        color = p.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        postTitle,
                        color = p.inkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                }
            }

            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (targets.isEmpty()) {
                    Text(
                        "Create or join another Squad to crosspost.",
                        color = p.inkMuted,
                        fontSize = 13.5.sp,
                        modifier = Modifier.padding(vertical = 18.dp, horizontal = 6.dp),
                    )
                }
                targets.forEach { target ->
                    val mono = target.name.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { target.slug.removePrefix("k/").take(2).uppercase() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSelectCommunity(target.slug, mono, target.accentHex, null)
                                onDismiss()
                            }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        KruzAvatar(mono, target.accentHex, null, avatarUrl = target.avatarUrl, size = 34.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(target.slug, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("${target.membersCount} members", color = p.inkMuted, fontSize = 12.sp)
                        }
                        Icon(
                            KruzIcons.CaretRightBold,
                            contentDescription = null,
                            tint = p.inkMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
    }
}
