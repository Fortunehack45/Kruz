package com.kruz.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.AchievementItem
import com.kruz.app.model.formatProfileDayMonthYear
import com.kruz.app.ui.components.KruzAchievementMedal
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzOverlayContainer
import com.kruz.app.ui.components.achievementRimPalette
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val DIFFICULTY_TABS = listOf(
    "all" to "All",
    "starter" to "Starter",
    "easy" to "Easy",
    "medium" to "Medium",
    "hard" to "Hard",
    "legendary" to "Legendary",
)

/**
 * Full-Screen Kruz Achievements Inspector — unified hard-enamel coin system,
 * difficulty categories (Starter -> Easy -> Medium -> Hard -> Legendary),
 * and GitHub-style 3D coin-turn & drag-to-flip navigation.
 */
@Composable
fun AchievementsScreen(
    handle: String,
    items: List<AchievementItem>,
    isOwner: Boolean,
    initialSlug: String? = null,
    onTogglePin: (String) -> Unit,
    onShareBadge: (AchievementItem) -> Unit,
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    var activeDiff by remember { mutableStateOf("all") }
    var selectedSlug by remember(items, initialSlug) {
        mutableStateOf(
            initialSlug?.takeIf { s -> items.any { it.slug == s } }
                ?: items.firstOrNull { it.unlocked }?.slug
                ?: items.firstOrNull()?.slug.orEmpty(),
        )
    }
    var isFlipped by remember { mutableStateOf(false) }
    var previewTierOverride by remember { mutableStateOf<Int?>(null) }
    val rotationY = remember { Animatable(0f) }

    val filtered = remember(items, activeDiff) {
        if (activeDiff == "all") items else items.filter { it.difficulty.equals(activeDiff, ignoreCase = true) }
    }
    val activeIdx = remember(filtered, selectedSlug) {
        val idx = filtered.indexOfFirst { it.slug == selectedSlug }
        if (idx >= 0) idx else 0
    }
    val active = filtered.getOrNull(activeIdx) ?: items.firstOrNull()
    val unlockedCount = remember(items) { items.count { it.unlocked } }

    fun navigateTo(target: AchievementItem, dir: Int) {
        if (target.slug == selectedSlug) return
        previewTierOverride = null
        isFlipped = false
        selectedSlug = target.slug
        scope.launch {
            rotationY.animateTo(
                targetValue = rotationY.value + (if (dir >= 0) 360f else -360f),
                animationSpec = tween(520, easing = FastOutSlowInEasing),
            )
        }
    }

    KruzOverlayContainer(modifier = Modifier.background(p.bgCanvas)) {
        KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).navigationBarsPadding()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onBack),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                        }
                        Column {
                            Text("Achievements", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                            Text(
                                "@${handle.removePrefix("@")} · $unlockedCount of ${items.size} unlocked",
                                color = p.inkMuted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    if (active != null) {
                        Text(
                            "Flip",
                            color = p.inkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable {
                                    isFlipped = !isFlipped
                                    val base = (rotationY.value / 360f).roundToInt() * 360f
                                    scope.launch {
                                        rotationY.animateTo(
                                            targetValue = base + if (isFlipped) 180f else 0f,
                                            animationSpec = tween(420, easing = FastOutSlowInEasing),
                                        )
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 28.dp),
                ) {
                    if (active != null) {
                        item(key = "hero_stage") {
                            val shownTierObj = previewTierOverride?.let { pt -> active.tiers.firstOrNull { it.tier == pt } }
                            val shownRim = if (active.unlocked) (shownTierObj?.rim ?: active.rim) else "locked"
                            val shownTierLabel = if (active.unlocked) (shownTierObj?.label ?: active.tierLabel) else null
                            val shownDate = active.unlockedAt?.let { formatProfileDayMonthYear(it) }.orEmpty()
                            val rimPal = achievementRimPalette(shownRim)
                            val modAngle = ((rotationY.value % 360f) + 360f) % 360f
                            val showBack = modAngle in 90f..270f

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable(enabled = filtered.size > 1) {
                                                val prev = filtered[(activeIdx - 1 + filtered.size) % filtered.size]
                                                navigateTo(prev, -1)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Previous", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                                    }

                                    // 3D Coin Stage with drag-to-spin physics
                                    Box(
                                        modifier = Modifier
                                            .size(168.dp)
                                            .testTag("achievement_hero_medal")
                                            .pointerInput(active.slug) {
                                                var totalDx = 0f
                                                detectHorizontalDragGestures(
                                                    onDragStart = { totalDx = 0f },
                                                    onHorizontalDrag = { _, dragAmount ->
                                                        totalDx += dragAmount
                                                        scope.launch {
                                                            rotationY.snapTo(rotationY.value + dragAmount * 0.85f)
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        val snapped = (rotationY.value / 180f).roundToInt() * 180f
                                                        isFlipped = abs((snapped / 180f).roundToInt()) % 2 == 1
                                                        scope.launch {
                                                            rotationY.animateTo(snapped, tween(340, easing = FastOutSlowInEasing))
                                                        }
                                                    },
                                                )
                                            }
                                            .clickable {
                                                isFlipped = !isFlipped
                                                val base = (rotationY.value / 360f).roundToInt() * 360f
                                                scope.launch {
                                                    rotationY.animateTo(base + if (isFlipped) 180f else 0f, tween(420, easing = FastOutSlowInEasing))
                                                }
                                            }
                                            .graphicsLayer {
                                                this.rotationY = rotationY.value
                                                cameraDistance = 12f * density
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (showBack) {
                                            KruzAchievementMedal(
                                                emblemKey = active.emblemKey,
                                                enamelTop = Color(active.enamelTopHex),
                                                enamelBottom = Color(active.enamelBottomHex),
                                                rim = shownRim,
                                                size = 160.dp,
                                                unlocked = active.unlocked,
                                                showBackplate = true,
                                                backTitle = active.name,
                                                backSubtitle = if (active.unlocked) shownDate else "Locked",
                                                modifier = Modifier.graphicsLayer { this.rotationY = 180f },
                                            )
                                        } else {
                                            KruzAchievementMedal(
                                                emblemKey = active.emblemKey,
                                                enamelTop = Color(active.enamelTopHex),
                                                enamelBottom = Color(active.enamelBottomHex),
                                                rim = shownRim,
                                                size = 160.dp,
                                                unlocked = active.unlocked,
                                                tierLabel = shownTierLabel,
                                                ringBg = p.bgCanvas,
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable(enabled = filtered.size > 1) {
                                                val next = filtered[(activeIdx + 1) % filtered.size]
                                                navigateTo(next, 1)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.CaretRightBold, contentDescription = "Next", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                                    }
                                }

                                AnimatedContent(
                                    targetState = active,
                                    transitionSpec = {
                                        (fadeIn(tween(180)) + slideInHorizontally { it / 6 }) togetherWith
                                            (fadeOut(tween(140)) + slideOutHorizontally { -it / 6 })
                                    },
                                    label = "achHeroCopy",
                                ) { cur ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(cur.name, color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                                            Text(
                                                if (cur.unlocked) "${rimPal.label}${if (!shownTierLabel.isNullOrBlank()) " · $shownTierLabel" else ""}" else cur.difficulty.replaceFirstChar { it.uppercase() },
                                                color = p.inkSecondary,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(p.bgCard)
                                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                        Text(
                                            cur.description,
                                            color = p.inkSecondary,
                                            fontSize = 13.5.sp,
                                            textAlign = TextAlign.Center,
                                            lineHeight = 19.sp,
                                        )
                                        Text(
                                            if (cur.unlocked && shownDate.isNotBlank()) "Earned $shownDate"
                                            else if (cur.unlocked) "Unlocked"
                                            else "Locked · ${cur.difficulty.replaceFirstChar { it.uppercase() }} tier",
                                            color = p.inkMuted,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }

                                // Tier Switcher for multi-tier stacked medals
                                if (active.isStacked && active.tiers.size > 1 && active.unlocked) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        active.tiers.forEach { t ->
                                            val sel = (previewTierOverride ?: active.tierLevel) == t.tier
                                            Text(
                                                "${t.label} · ${t.threshold}",
                                                color = if (sel) p.btnSolidInk else p.inkSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (sel) p.btnSolidBg else p.bgCard)
                                                    .clickable {
                                                        previewTierOverride = t.tier
                                                        isFlipped = false
                                                        scope.launch {
                                                            rotationY.animateTo(rotationY.value + 180f, tween(360, easing = FastOutSlowInEasing))
                                                        }
                                                    }
                                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }

                                // Locked progress bar (owner view only)
                                if (!active.unlocked && isOwner) {
                                    val frac = (active.progress.toFloat() / active.target.toFloat()).coerceIn(0f, 1f)
                                    Column(
                                        modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(p.bgCard)) {
                                            Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(frac).clip(CircleShape).background(p.brand))
                                        }
                                        Text("${active.progress} / ${active.target} (${(frac * 100).roundToInt()}%)", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }

                                if (active.unlocked) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "Share badge",
                                            color = p.btnSolidInk,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.btnSolidBg)
                                                .clickable { onShareBadge(active) }
                                                .padding(horizontal = 16.dp, vertical = 9.dp),
                                        )
                                        if (isOwner) {
                                            Text(
                                                if (active.isPinned) "On profile" else "Show on profile",
                                                color = p.inkPrimary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(p.bgCard)
                                                    .clickable { onTogglePin(active.slug) }
                                                    .padding(horizontal = 16.dp, vertical = 9.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }

                    // Difficulty Category Filter Pills
                    item(key = "diff_filters") {
                        LazyRow(
                            modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(DIFFICULTY_TABS) { (id, label) ->
                                val sel = activeDiff == id
                                Text(
                                    label,
                                    color = if (sel) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (sel) p.btnSolidBg else p.bgCard)
                                        .clickable { activeDiff = id }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    // Difficulty-grouped medal shelves
                    val grouped = filtered.groupBy { it.difficulty.lowercase() }
                    val order = listOf("starter", "easy", "medium", "hard", "legendary")
                    order.forEach { diffKey ->
                        val groupItems = grouped[diffKey] ?: return@forEach
                        val label = DIFFICULTY_TABS.firstOrNull { it.first == diffKey }?.second ?: diffKey.replaceFirstChar { it.uppercase() }
                        val sub = when (diffKey) {
                            "starter" -> "Quick wins · 1st day"
                            "easy" -> "First week habits"
                            "medium" -> "Consistent activity"
                            "hard" -> "Dedicated creators"
                            else -> "Elite platform status"
                        }
                        item(key = "hdr_$diffKey") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(label.uppercase(), color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
                                    Text(sub, color = p.inkMuted, fontSize = 11.5.sp)
                                }
                                Text("${groupItems.count { it.unlocked }}/${groupItems.size}", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        val rows = groupItems.chunked(4)
                        items(rows.size, key = { "row_${diffKey}_$it" }) { rIdx ->
                            val rowItems = rows[rIdx]
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                rowItems.forEach { item ->
                                    val isSel = item.slug == active?.slug
                                    val itemIdxInFiltered = filtered.indexOfFirst { it.slug == item.slug }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(if (isSel) p.bgCard else Color.Transparent)
                                            .clickable {
                                                val dir = if (itemIdxInFiltered >= activeIdx) 1 else -1
                                                navigateTo(item, dir)
                                            }
                                            .padding(vertical = 10.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        KruzAchievementMedal(
                                            emblemKey = item.emblemKey,
                                            enamelTop = Color(item.enamelTopHex),
                                            enamelBottom = Color(item.enamelBottomHex),
                                            rim = item.rim,
                                            size = 50.dp,
                                            unlocked = item.unlocked,
                                            tierLabel = item.tierLabel,
                                            ringBg = if (isSel) p.bgCard else p.bgCanvas,
                                        )
                                        Text(
                                            item.name,
                                            color = if (item.unlocked) p.inkPrimary else p.inkMuted,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                repeat(4 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
