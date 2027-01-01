package com.kruz.app.ui.components

import android.app.Activity
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import com.kruz.app.model.KruzTab
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.theme.KruzFontFamily
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette

enum class KruzWidthClass { COMPACT, MEDIUM, EXPANDED }

enum class KruzPosture { NORMAL, BOOK, TABLETOP }

data class KruzLayoutInfo(
    val widthClass: KruzWidthClass = KruzWidthClass.COMPACT,
    val isTabletOrWide: Boolean = false,
    val hasHinge: Boolean = false,
    val posture: KruzPosture = KruzPosture.NORMAL,
    val hingeBoundsDp: DpRect? = null,
    val pane1WidthDp: Dp? = null,
    val pane2WidthDp: Dp? = null,
    val windowWidthDp: Dp = 390.dp,
    val windowHeightDp: Dp = 844.dp,
    val contentWidthDp: Dp = 390.dp,
    val isShortHeight: Boolean = false,
    val canTwoPane: Boolean = false,
)

val LocalKruzLayoutInfo = compositionLocalOf { KruzLayoutInfo() }

fun computeKruzLayoutInfo(
    widthDp: Dp,
    windowLayoutInfo: WindowLayoutInfo?,
    density: Density,
    materialWidthClass: WindowWidthSizeClass? = null,
    heightDp: Dp = 900.dp,
): KruzLayoutInfo {
    val fold = windowLayoutInfo?.displayFeatures
        ?.filterIsInstance<FoldingFeature>()
        ?.firstOrNull {
            it.isSeparating ||
                it.occlusionType == FoldingFeature.OcclusionType.FULL ||
                it.state == FoldingFeature.State.HALF_OPENED
        }

    val hingeBoundsDp = fold?.bounds?.let { pxRect ->
        with(density) {
            DpRect(
                left = pxRect.left.toDp(),
                top = pxRect.top.toDp(),
                right = pxRect.right.toDp(),
                bottom = pxRect.bottom.toDp(),
            )
        }
    }

    val posture = when {
        fold == null -> KruzPosture.NORMAL
        fold.orientation == FoldingFeature.Orientation.VERTICAL &&
            (fold.state == FoldingFeature.State.HALF_OPENED || fold.isSeparating) -> KruzPosture.BOOK
        fold.orientation == FoldingFeature.Orientation.HORIZONTAL &&
            (fold.state == FoldingFeature.State.HALF_OPENED || fold.isSeparating) -> KruzPosture.TABLETOP
        else -> KruzPosture.NORMAL
    }

    val widthClass = when {
        heightDp < 480.dp && posture == KruzPosture.NORMAL -> KruzWidthClass.COMPACT
        materialWidthClass == WindowWidthSizeClass.Expanded || widthDp >= 840.dp -> KruzWidthClass.EXPANDED
        materialWidthClass == WindowWidthSizeClass.Medium || widthDp >= 600.dp -> KruzWidthClass.MEDIUM
        else -> KruzWidthClass.COMPACT
    }

    val hasHinge = fold != null && (
        fold.occlusionType == FoldingFeature.OcclusionType.FULL ||
            fold.isSeparating ||
            (hingeBoundsDp != null && ((hingeBoundsDp.right - hingeBoundsDp.left) > 0.dp || (hingeBoundsDp.bottom - hingeBoundsDp.top) > 0.dp))
        )

    val pane1WidthDp = if (posture == KruzPosture.BOOK && hingeBoundsDp != null) {
        hingeBoundsDp.left.coerceAtLeast(220.dp)
    } else null

    val pane2WidthDp = if (posture == KruzPosture.BOOK && hingeBoundsDp != null) {
        (widthDp - hingeBoundsDp.right).coerceAtLeast(220.dp)
    } else null

    val railWidthDp = when (widthClass) {
        KruzWidthClass.EXPANDED -> 229.dp
        KruzWidthClass.MEDIUM -> 77.dp
        KruzWidthClass.COMPACT -> 0.dp
    }
    val contentWidthDp = (widthDp - railWidthDp).coerceAtLeast(0.dp)
    val isShortHeight = heightDp < 560.dp
    val canTwoPane = contentWidthDp >= 700.dp || posture == KruzPosture.BOOK

    return KruzLayoutInfo(
        widthClass = widthClass,
        isTabletOrWide = widthClass != KruzWidthClass.COMPACT,
        hasHinge = hasHinge,
        posture = posture,
        hingeBoundsDp = hingeBoundsDp,
        pane1WidthDp = pane1WidthDp,
        pane2WidthDp = pane2WidthDp,
        windowWidthDp = widthDp,
        windowHeightDp = heightDp,
        contentWidthDp = contentWidthDp,
        isShortHeight = isShortHeight,
        canTwoPane = canTwoPane,
    )
}

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun rememberKruzLayoutInfo(activity: Activity? = LocalContext.current as? Activity): KruzLayoutInfo {
    val config = LocalConfiguration.current
    val density = LocalDensity.current
    val widthDp = config.screenWidthDp.dp
    val heightDp = config.screenHeightDp.dp
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    val materialSizeClass = if (activity != null && !isRobolectric) {
        runCatching { calculateWindowSizeClass(activity).widthSizeClass }.getOrNull()
    } else null

    val layoutInfo by produceState<WindowLayoutInfo?>(initialValue = null, key1 = activity, key2 = isRobolectric) {
        if (activity != null && !isRobolectric) {
            runCatching {
                WindowInfoTracker.getOrCreate(activity)
                    .windowLayoutInfo(activity)
                    .collect { info -> value = info }
            }
        }
    }

    return remember(widthDp, heightDp, layoutInfo, density, materialSizeClass) {
        computeKruzLayoutInfo(
            widthDp = widthDp,
            windowLayoutInfo = layoutInfo,
            density = density,
            materialWidthClass = materialSizeClass,
            heightDp = heightDp,
        )
    }
}

/** Centers single-column feeds at maxWidth (680.dp) on MEDIUM/EXPANDED displays. */
@Composable
fun KruzCenteredFeedContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 680.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val layout = LocalKruzLayoutInfo.current
    if (!layout.isTabletOrWide) {
        Box(modifier = modifier.fillMaxWidth(), content = content)
    } else {
        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                modifier = Modifier.fillMaxHeight().widthIn(max = maxWidth).fillMaxWidth(),
                content = content,
            )
        }
    }
}

/**
 * Hinge-aware two-pane list-detail container for Tablet, Foldable & Surface Duo.
 * When `posture == BOOK` with `hingeBoundsDp`, snaps pane1 left of the hinge and pane2 right
 * of the hinge so content never renders underneath a physical or occluding fold.
 */
@Composable
fun KruzTwoPaneLayout(
    modifier: Modifier = Modifier,
    pane1Weight: Float = 0.40f,
    minPane1Width: Dp = 290.dp,
    maxPane1Width: Dp = 400.dp,
    pane1: @Composable BoxScope.() -> Unit,
    pane2: @Composable BoxScope.() -> Unit,
) {
    val p = LocalKruzPalette.current
    val layout = LocalKruzLayoutInfo.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalWidth = maxWidth
        val hinge = layout.hingeBoundsDp
        val isBookWithHinge = layout.posture == KruzPosture.BOOK && hinge != null && layout.pane1WidthDp != null
        val hingeGapDp = if (isBookWithHinge && hinge != null) {
            (hinge.right - hinge.left).coerceAtLeast(1.dp)
        } else {
            1.dp
        }
        val maxSafePane1 = (totalWidth - hingeGapDp - 120.dp).coerceAtLeast(0.dp)
        val minSafePane1 = minOf(180.dp, maxSafePane1)
        val pane1Width = if (isBookWithHinge && layout.pane1WidthDp != null) {
            if (totalWidth < 290.dp) {
                minOf(layout.pane1WidthDp, (totalWidth - hingeGapDp).coerceAtLeast(0.dp) * 0.45f)
            } else {
                layout.pane1WidthDp.coerceIn(minSafePane1, maxSafePane1)
            }
        } else {
            val desiredWidth = (totalWidth * pane1Weight).coerceIn(minPane1Width, maxPane1Width)
            if (totalWidth < maxOf(minPane1Width, 290.dp)) {
                minOf(desiredWidth, (totalWidth - hingeGapDp).coerceAtLeast(0.dp) * 0.45f)
            } else {
                minOf(desiredWidth, maxSafePane1)
            }
        }

        Row(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.width(pane1Width).fillMaxHeight(), content = pane1)
            if (isBookWithHinge && hingeGapDp > 1.dp) {
                Box(
                    modifier = Modifier
                        .width(hingeGapDp)
                        .fillMaxHeight()
                        .background(p.bgCanvas)
                        .testTag("kruz_hinge_gap"),
                )
            } else {
                VerticalDivider(
                    thickness = 1.dp,
                    color = p.borderHairline,
                    modifier = Modifier.testTag("kruz_hinge_gap"),
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxHeight(), content = pane2)
        }
    }
}

/**
 * Tabletop posture split: stage/video in top pane above horizontal hinge, controls/chat in bottom pane.
 */
@Composable
fun KruzTabletopSplitLayout(
    modifier: Modifier = Modifier,
    topBackground: Color = Color.Black,
    bottomBackground: Color = LocalKruzPalette.current.bgCanvas,
    topPane: @Composable BoxScope.() -> Unit,
    bottomPane: @Composable BoxScope.() -> Unit,
) {
    val layout = LocalKruzLayoutInfo.current
    val hinge = layout.hingeBoundsDp
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalHeight = maxHeight
        val hasHorizHinge = layout.posture == KruzPosture.TABLETOP && hinge != null && hinge.top > 120.dp
        val hingeHeight = if (hasHorizHinge && hinge != null) (hinge.bottom - hinge.top).coerceAtLeast(1.dp) else 1.dp
        val topHeight = if (hasHorizHinge && hinge != null) {
            hinge.top.coerceIn(140.dp, (totalHeight - hingeHeight - 140.dp).coerceAtLeast(140.dp))
        } else {
            totalHeight * 0.5f
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topHeight)
                    .background(topBackground),
                content = topPane,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(hingeHeight)
                    .background(Color.Black)
                    .testTag("kruz_tabletop_hinge_gap"),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(bottomBackground),
                content = bottomPane,
            )
        }
    }
}

/** Compact 76.dp left NavigationRail for MEDIUM screens (600dp..839dp). */
@Composable
fun KruzNavigationRail(
    activeTab: KruzTab,
    unreadMessages: Int,
    unreadNotifs: Int,
    @DrawableRes userAvatarRes: Int?,
    userAvatarUrl: String?,
    userInitials: String,
    isSquareAvatar: Boolean,
    onSelectTab: (KruzTab) -> Unit,
    onCompose: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenWallet: () -> Unit,
    onOpenDrawer: () -> Unit,
    activeSheet: String? = null,
    showProfile: Boolean = false,
    showCallsHub: Boolean = false,
    showSearch: Boolean = false,
    onOpenSearch: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val noModalOpen = activeSheet == null && !showProfile && !showCallsHub && !showSearch
    Row(modifier = Modifier.fillMaxHeight().testTag("kruz_nav_rail")) {
        Column(
            modifier = Modifier
                .width(76.dp)
                .fillMaxHeight()
                .background(p.bgCanvas)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onOpenDrawer),
                    contentAlignment = Alignment.Center,
                ) {
                    KruzLogoMark(size = 24.dp)
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(p.brand)
                        .clickable(onClick = onCompose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.PlusBold, contentDescription = "Compose", tint = Color.White, modifier = Modifier.size(19.dp))
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KruzTab.entries.forEach { tab ->
                    val active = noModalOpen && activeTab == tab
                    val icon = when (tab) {
                        KruzTab.PULSE -> if (active) KruzIcons.HouseFill else KruzIcons.House
                        KruzTab.SQUADS -> if (active) KruzIcons.UsersThreeFill else KruzIcons.UsersThree
                        KruzTab.VIBE -> if (active) KruzIcons.VideoCameraFill else KruzIcons.VideoCamera
                        KruzTab.REELS -> if (active) KruzIcons.PlayCircleFill else KruzIcons.PlayCircle
                        KruzTab.CHAT -> if (active) KruzIcons.ChatCircleFill else KruzIcons.ChatCircle
                    }
                    RailIconButton(
                        icon = icon,
                        label = tab.label,
                        active = active,
                        badgeCount = if (tab == KruzTab.CHAT) unreadMessages else 0,
                        onClick = { onSelectTab(tab) },
                    )
                }

                if (onOpenSearch != null) {
                    RailIconButton(
                        icon = KruzIcons.MagnifyingGlassBold,
                        label = "Explore",
                        active = showSearch,
                        badgeCount = 0,
                        onClick = onOpenSearch,
                    )
                }

                RailIconButton(
                    icon = KruzIcons.Phone,
                    label = "Calls",
                    active = showCallsHub,
                    badgeCount = 0,
                    onClick = onOpenCalls,
                )

                RailIconButton(
                    icon = KruzIcons.Bell,
                    label = "Alerts",
                    active = activeSheet == "notifications",
                    badgeCount = unreadNotifs,
                    onClick = onOpenNotifications,
                )

                RailIconButton(
                    icon = KruzIcons.Wallet,
                    label = "Wallet",
                    active = activeSheet == "wallet",
                    badgeCount = 0,
                    onClick = onOpenWallet,
                )
            }

            Box(
                modifier = Modifier
                    .padding(bottom = 4.dp)
                    .then(
                        if (showProfile) {
                            Modifier
                                .border(2.dp, p.brand, if (isSquareAvatar) RoundedCornerShape(12.dp) else CircleShape)
                                .padding(2.dp)
                        } else Modifier,
                    )
                    .clickable(onClick = onOpenDrawer),
            ) {
                KruzAvatar(
                    initials = userInitials.ifBlank { "K" },
                    colorHex = 0xFF2E323B,
                    drawableRes = userAvatarRes,
                    avatarUrl = userAvatarUrl,
                    isSelfAvatar = true,
                    size = 38.dp,
                    isSquare = isSquareAvatar,
                )
            }
        }
        VerticalDivider(thickness = 1.dp, color = p.borderHairline)
    }
}

@Composable
private fun RailIconButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    badgeCount: Int,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) p.bgCard else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (active) p.inkPrimary else p.inkMuted,
                modifier = Modifier.size(21.dp),
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .offset(x = 8.dp, y = (-4).dp)
                        .clip(CircleShape)
                        .background(p.brand)
                        .padding(horizontal = 4.dp, vertical = 0.5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (badgeCount > 99) "99+" else "$badgeCount",
                        color = Color.White,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Text(
            label,
            color = if (active) p.inkPrimary else p.inkMuted,
            fontSize = 9.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** Persistent 228.dp left rail for EXPANDED screens (>= 840dp). Replaces BottomTabBar + ModalNavigationDrawer. */
@Composable
fun KruzPermanentNavigationRail(
    activeTab: KruzTab,
    activeSheet: String?,
    showProfile: Boolean,
    showCallsHub: Boolean,
    showSearch: Boolean,
    unreadMessages: Int,
    unreadNotifs: Int,
    bookmarkedCount: Int,
    campus: String,
    walletBalanceLabel: String,
    userName: String,
    selfHandle: String,
    subscriptionTier: SubscriptionTier,
    isSquareAvatar: Boolean,
    @DrawableRes userAvatarRes: Int?,
    userAvatarUrl: String?,
    themeMode: KruzThemeMode,
    onSelectTab: (KruzTab) -> Unit,
    onCompose: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenCalls: () -> Unit,
    onOpenWallet: () -> Unit,
    onOpenCreatorStudio: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenPremium: () -> Unit,
    onOpenSpaces: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenCampusPicker: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleTheme: () -> Unit,
    onOpenAccountSwitcher: () -> Unit,
    draftsScheduledCount: Int = 0,
    onOpenDraftsScheduled: (() -> Unit)? = null,
    onOpenPostMarket: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val initials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
    val noModalOpen = activeSheet == null && !showProfile && !showCallsHub && !showSearch

    Row(modifier = Modifier.fillMaxHeight().testTag("kruz_perm_rail")) {
        Column(
            modifier = Modifier
                .width(228.dp)
                .fillMaxHeight()
                .background(p.bgCanvas)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        KruzLogoMark(size = 21.dp)
                        Text(
                            text = buildAnnotatedString {
                                append("kruz")
                                withStyle(SpanStyle(color = p.brand)) { append(".") }
                            },
                            color = p.inkPrimary,
                            fontFamily = KruzFontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 21.sp,
                            letterSpacing = (-1.0).sp,
                        )
                    }
                    Text(
                        campus,
                        color = p.inkSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable(onClick = onOpenCampusPicker)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }

                PermRailNavItem(
                    icon = if (noModalOpen && activeTab == KruzTab.PULSE) KruzIcons.HouseFill else KruzIcons.House,
                    label = "Home",
                    active = noModalOpen && activeTab == KruzTab.PULSE,
                    onClick = { onSelectTab(KruzTab.PULSE) },
                )
                PermRailNavItem(
                    icon = if (noModalOpen && activeTab == KruzTab.SQUADS) KruzIcons.UsersThreeFill else KruzIcons.UsersThree,
                    label = "Squads",
                    active = noModalOpen && activeTab == KruzTab.SQUADS,
                    onClick = { onSelectTab(KruzTab.SQUADS) },
                )
                PermRailNavItem(
                    icon = KruzIcons.MagnifyingGlassBold,
                    label = "Explore",
                    active = showSearch,
                    onClick = onOpenSearch,
                )
                PermRailNavItem(
                    icon = KruzIcons.Bell,
                    label = "Notifications",
                    active = activeSheet == "notifications",
                    badgeCount = unreadNotifs,
                    onClick = onOpenNotifications,
                )
                PermRailNavItem(
                    icon = if (noModalOpen && activeTab == KruzTab.CHAT) KruzIcons.ChatCircleFill else KruzIcons.ChatCircle,
                    label = "Messages",
                    active = noModalOpen && activeTab == KruzTab.CHAT,
                    badgeCount = unreadMessages,
                    onClick = { onSelectTab(KruzTab.CHAT) },
                )
                PermRailNavItem(
                    icon = KruzIcons.Phone,
                    label = "Calls",
                    active = showCallsHub,
                    onClick = onOpenCalls,
                )
                PermRailNavItem(
                    icon = if (noModalOpen && activeTab == KruzTab.VIBE) KruzIcons.VideoCameraFill else KruzIcons.VideoCamera,
                    label = "VibeMatch",
                    active = noModalOpen && activeTab == KruzTab.VIBE,
                    onClick = { onSelectTab(KruzTab.VIBE) },
                )
                PermRailNavItem(
                    icon = if (noModalOpen && activeTab == KruzTab.REELS) KruzIcons.PlayCircleFill else KruzIcons.PlayCircle,
                    label = "Reels",
                    active = noModalOpen && activeTab == KruzTab.REELS,
                    onClick = { onSelectTab(KruzTab.REELS) },
                )
                PermRailNavItem(
                    icon = KruzIcons.Wallet,
                    label = "Wallet",
                    metaPill = walletBalanceLabel.takeIf { it.isNotBlank() },
                    active = activeSheet == "wallet",
                    onClick = onOpenWallet,
                )
                PermRailNavItem(
                    icon = KruzIcons.ChartLineUp,
                    label = "Creator Studio",
                    active = activeSheet == "creator_studio" || activeSheet == "analytics",
                    onClick = onOpenCreatorStudio,
                )
                if (onOpenPostMarket != null) {
                    PermRailNavItem(
                        icon = KruzIcons.TrendUp,
                        label = "Post Market",
                        active = activeSheet == "post_market",
                        onClick = onOpenPostMarket,
                    )
                }
                if (onOpenDraftsScheduled != null) {
                    PermRailNavItem(
                        icon = KruzIcons.CalendarBlank,
                        label = "Drafts & Scheduled",
                        badgeCount = draftsScheduledCount,
                        active = false,
                        onClick = onOpenDraftsScheduled,
                    )
                }
                PermRailNavItem(
                    icon = KruzIcons.BookmarkSimple,
                    label = "Bookmarks",
                    active = activeSheet == "bookmarks",
                    badgeCount = bookmarkedCount,
                    onClick = onOpenBookmarks,
                )
                PermRailNavItem(
                    icon = KruzIcons.User,
                    label = "Profile",
                    active = showProfile,
                    onClick = onOpenProfile,
                )

                HorizontalDivider(color = p.borderHairline, modifier = Modifier.padding(vertical = 4.dp))

                // Compact utility strip (Premium, Live Spaces, Settings, Theme)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    UtilityChipIcon(KruzIcons.Crown, "Premium", activeSheet == "premium" || activeSheet == "premium_org", onOpenPremium)
                    UtilityChipIcon(KruzIcons.Broadcast, "Live Spaces", false, onOpenSpaces)
                    UtilityChipIcon(KruzIcons.GearSix, "Settings", activeSheet == "settings", onOpenSettings)
                    KruzThemeToggleButton(themeMode = themeMode, onCycle = onCycleTheme, modifier = Modifier.size(32.dp))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(p.brand)
                        .clickable(onClick = onCompose),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(KruzIcons.PlusBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Text("Post", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }

                // Account Switcher Footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                        .clickable(onClick = onOpenAccountSwitcher)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    KruzAvatar(
                        initials = initials,
                        colorHex = 0xFF2E323B,
                        drawableRes = userAvatarRes,
                        avatarUrl = userAvatarUrl,
                        isSelfAvatar = true,
                        size = 32.dp,
                        isSquare = isSquareAvatar,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                userName.ifBlank { "Kruz User" },
                                color = p.inkPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (subscriptionTier != SubscriptionTier.FREE) {
                                VerifiedBadge(size = 12.dp, isOrg = subscriptionTier.isOrg, isGov = subscriptionTier.isGov)
                            }
                        }
                        Text(
                            if (selfHandle.isNotBlank()) "@$selfHandle" else "@kruz_user",
                            color = p.inkMuted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(KruzIcons.ArrowsLeftRightBold, contentDescription = "Switch account", tint = p.inkMuted, modifier = Modifier.size(14.dp))
                }
            }
        }
        VerticalDivider(thickness = 1.dp, color = p.borderHairline)
    }
}

@Composable
private fun PermRailNavItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    badgeCount: Int = 0,
    metaPill: String? = null,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) p.bgCard else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) p.inkPrimary else p.inkSecondary,
                modifier = Modifier.size(19.dp),
            )
            Text(
                label,
                color = if (active) p.inkPrimary else p.inkSecondary,
                fontSize = 14.sp,
                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(p.brand)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            ) {
                Text(
                    if (badgeCount > 99) "99+" else "$badgeCount",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else if (!metaPill.isNullOrBlank()) {
            Text(
                metaPill,
                color = p.inkMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun UtilityChipIcon(
    icon: ImageVector,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(if (active) p.brand.copy(alpha = 0.18f) else p.bgCard)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (active) p.brand else p.inkSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}
