package com.kruz.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.AchievementItem
import com.kruz.app.model.formatProfileDayMonthYear
import com.kruz.app.ui.components.KruzAchievementMedal
import com.kruz.app.ui.components.KruzAchievementMedal3D
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzOverlayContainer
import com.kruz.app.ui.components.achievementRimPalette
import com.kruz.app.ui.components.computeCanonicalSnapAngle
import com.kruz.app.ui.components.normalizeNavTargetAngle
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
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
 * Full-Screen Kruz Achievements Inspector — sculpted 3D milled-edge coins,
 * official color-matched Kruz mascot logo on the reverse face, canonical
 * non-stalling spin/drag physics, zero unnecessary borders, and fixed-height
 * hero stage for 0dp layout shift.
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

    var activeDiff by remember { mutableStateOf("all") }
    var selectedSlug by remember(items, initialSlug) {
        mutableStateOf(
            initialSlug?.takeIf { s -> items.any { it.slug == s } }
                ?: items.firstOrNull { it.unlocked }?.slug
                ?: items.firstOrNull()?.slug.orEmpty(),
        )
    }
    var previewTierOverride by remember { mutableStateOf<Int?>(null) }
    val rotationY = remember { Animatable(0f) }
    var canonicalTarget by remember { mutableFloatStateOf(0f) }
    var spinJob by remember { mutableStateOf<Job?>(null) }

    val filtered = remember(items, activeDiff) {
        if (activeDiff == "all") items else items.filter { it.difficulty.equals(activeDiff, ignoreCase = true) }
    }
    val activeIdx = remember(filtered, selectedSlug) {
        val idx = filtered.indexOfFirst { it.slug == selectedSlug }
        if (idx >= 0) idx else 0
    }
    val active = filtered.getOrNull(activeIdx) ?: items.firstOrNull()
    val unlockedCount = remember(items) { items.count { it.unlocked } }

    LaunchedEffect(active?.slug) {
        previewTierOverride = null
    }

    fun animateToExact(targetDeg: Float, durationMs: Int = 460) {
        canonicalTarget = targetDeg
        spinJob?.cancel()
        spinJob = scope.launch {
            rotationY.animateTo(
                targetValue = targetDeg,
                animationSpec = tween(durationMs, easing = FastOutSlowInEasing),
            )
        }
    }

    fun flipCoin() {
        animateToExact(canonicalTarget + 180f, 460)
    }

    fun navigateTo(target: AchievementItem, dir: Int) {
        if (target.slug == selectedSlug) return
        previewTierOverride = null
        selectedSlug = target.slug
        animateToExact(normalizeNavTargetAngle(canonicalTarget, dir), 520)
    }

    KruzOverlayContainer(modifier = Modifier.background(p.bgCanvas)) {
        KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).navigationBarsPadding()) {
                // Borderless matte header with weight-constrained title column
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(58.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Achievements",
                            color = p.inkPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.4).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "@${handle.removePrefix("@")} · $unlockedCount of ${items.size} unlocked",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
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
                                .clickable { flipCoin() }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 28.dp),
                ) {
                    if (active != null) {
                        item(key = "hero_stage") {
                            val hasStackedTiers = active.isStacked && active.tiers.size > 1
                            val defaultTierNum = if (active.unlocked && active.tierLevel > 0) active.tierLevel else active.tiers.firstOrNull()?.tier
                            val selectedTierNum = if (hasStackedTiers) (previewTierOverride ?: defaultTierNum) else null
                            val shownTierObj = selectedTierNum?.let { st -> active.tiers.firstOrNull { it.tier == st } }
                            val isShownTierUnlocked = if (shownTierObj != null) (active.unlocked && shownTierObj.tier <= active.tierLevel) else active.unlocked
                            val shownRim = if (isShownTierUnlocked) (shownTierObj?.rim ?: active.rim) else "locked"
                            val shownTierLabel = if (isShownTierUnlocked) (shownTierObj?.label ?: active.tierLabel) else null
                            val shownDate = active.unlockedAt?.let { formatProfileDayMonthYear(it) }.orEmpty()
                            val rimPal = achievementRimPalette(shownRim)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                // Fixed Slot 1: 3D Coin Stage (192dp — zero height change)
                                Row(
                                    modifier = Modifier.fillMaxWidth().height(192.dp),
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
                                        Icon(
                                            KruzIcons.ArrowLeftBold,
                                            contentDescription = "Previous",
                                            tint = if (filtered.size > 1) p.inkPrimary else p.inkMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }

                                    // Sculpted 3D milled coin with non-stalling drag/cancel velocity snap
                                    Box(
                                        modifier = Modifier
                                            .size(width = 180.dp, height = 182.dp)
                                            .testTag("achievement_hero_medal")
                                            .pointerInput(Unit) {
                                                val vt = VelocityTracker()
                                                detectHorizontalDragGestures(
                                                    onDragStart = {
                                                        vt.resetTracking()
                                                        spinJob?.cancel()
                                                    },
                                                    onHorizontalDrag = { change, dragAmount ->
                                                        vt.addPosition(change.uptimeMillis, change.position)
                                                        scope.launch {
                                                            rotationY.snapTo(rotationY.value + dragAmount * 0.9f)
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        val vx = vt.calculateVelocity().x
                                                        val target = computeCanonicalSnapAngle(rotationY.value, vx)
                                                        animateToExact(target, 360)
                                                    },
                                                    onDragCancel = {
                                                        val target = computeCanonicalSnapAngle(rotationY.value, 0f)
                                                        animateToExact(target, 340)
                                                    },
                                                )
                                            }
                                            .clickable { flipCoin() },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KruzAchievementMedal3D(
                                            emblemKey = active.emblemKey,
                                            enamelTop = Color(active.enamelTopHex),
                                            enamelBottom = Color(active.enamelBottomHex),
                                            rim = shownRim,
                                            size = 164.dp,
                                            rotationYDeg = rotationY.value,
                                            unlocked = isShownTierUnlocked,
                                            tierLabel = shownTierLabel,
                                            ringBg = p.bgCanvas,
                                            backTitle = active.name,
                                            backSubtitle = if (isShownTierUnlocked) shownDate.ifBlank { "Unlocked" } else "Locked",
                                        )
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
                                        Icon(
                                            KruzIcons.CaretRightBold,
                                            contentDescription = "Next",
                                            tint = if (filtered.size > 1) p.inkPrimary else p.inkMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }

                                // Fixed Slot 2: Eyebrow + Title + 2-Line Description (104dp — zero shift)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(104.dp)
                                        .padding(horizontal = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.Top),
                                ) {
                                    Row(
                                        modifier = Modifier.height(22.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = when {
                                                isShownTierUnlocked -> "${rimPal.label.uppercase()}${if (!shownTierLabel.isNullOrBlank()) " · $shownTierLabel" else ""}"
                                                shownTierObj != null -> "LOCKED · ${shownTierObj.label}"
                                                else -> active.difficulty.uppercase()
                                            },
                                            color = if (isShownTierUnlocked) rimPal.pillBg else p.inkMuted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.6.sp,
                                        )
                                        Text("·", color = p.inkMuted, fontSize = 11.sp)
                                        Text(
                                            text = when {
                                                isShownTierUnlocked && shownDate.isNotBlank() -> "Earned $shownDate"
                                                isShownTierUnlocked -> "Unlocked"
                                                shownTierObj != null && isOwner -> "${active.progress.coerceAtMost(shownTierObj.threshold)} / ${shownTierObj.threshold}"
                                                shownTierObj != null -> "Need ${shownTierObj.threshold}"
                                                else -> "Locked"
                                            },
                                            color = p.inkMuted,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }

                                    Text(
                                        text = active.name,
                                        color = p.inkPrimary,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.4).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )

                                    Box(
                                        modifier = Modifier.fillMaxWidth().height(42.dp),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        Text(
                                            text = active.description,
                                            color = p.inkSecondary,
                                            fontSize = 13.5.sp,
                                            textAlign = TextAlign.Center,
                                            lineHeight = 19.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                // Fixed Slot 3: Unified Footer (76dp — tier pills + progress bar or actions)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 76.dp)
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(if (hasStackedTiers && !isShownTierUnlocked) 6.dp else 8.dp),
                                    ) {
                                        if (hasStackedTiers) {
                                            Row(
                                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                active.tiers.forEach { t ->
                                                    val isTierEarned = active.unlocked && t.tier <= active.tierLevel
                                                    val sel = selectedTierNum == t.tier
                                                    val pillBg = when {
                                                        sel && isTierEarned -> p.btnSolidBg
                                                        sel -> p.bgCard
                                                        isTierEarned -> p.bgCard
                                                        else -> p.bgCard.copy(alpha = 0.58f)
                                                    }
                                                    val pillInk = when {
                                                        sel && isTierEarned -> p.btnSolidInk
                                                        sel -> p.inkPrimary
                                                        isTierEarned -> p.inkSecondary
                                                        else -> p.inkMuted
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(pillBg)
                                                            .then(
                                                                if (sel && !isTierEarned) {
                                                                    Modifier.border(1.dp, p.inkMuted.copy(alpha = 0.55f), CircleShape)
                                                                } else {
                                                                    Modifier
                                                                },
                                                            )
                                                            .clickable {
                                                                previewTierOverride = t.tier
                                                                animateToExact(normalizeNavTargetAngle(canonicalTarget, 1), 460)
                                                            }
                                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                                    ) {
                                                        if (!isTierEarned) {
                                                            Icon(
                                                                KruzIcons.LockSimpleFill,
                                                                contentDescription = "Locked",
                                                                tint = pillInk,
                                                                modifier = Modifier.size(10.dp),
                                                            )
                                                        }
                                                        Text(
                                                            "${t.label} · ${t.threshold}",
                                                            color = pillInk,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (isShownTierUnlocked) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                if (isOwner) {
                                                    Text(
                                                        if (active.isPinned) "Pinned" else "Pin",
                                                        color = if (active.isPinned) p.btnSolidInk else p.inkPrimary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(if (active.isPinned) p.btnSolidBg else p.bgCard)
                                                            .clickable { onTogglePin(active.slug) }
                                                            .padding(horizontal = 18.dp, vertical = 7.dp),
                                                    )
                                                }
                                                Text(
                                                    "Share",
                                                    color = if (isOwner && !active.isPinned) p.btnSolidInk else p.inkPrimary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(if (isOwner && !active.isPinned) p.btnSolidBg else p.bgCard)
                                                        .clickable { onShareBadge(active) }
                                                        .padding(horizontal = 18.dp, vertical = 7.dp),
                                                )
                                            }
                                        } else if (isOwner) {
                                            val tierTarget = (shownTierObj?.threshold ?: active.target).coerceAtLeast(1)
                                            val clamped = active.progress.coerceIn(0, tierTarget)
                                            val frac = (clamped.toFloat() / tierTarget.toFloat()).coerceIn(0f, 1f)
                                            Column(
                                                modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(if (hasStackedTiers) 4.dp else 6.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(6.dp)
                                                        .clip(CircleShape)
                                                        .background(p.bgCard),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxHeight()
                                                            .fillMaxWidth(frac)
                                                            .clip(CircleShape)
                                                            .background(p.brand),
                                                    )
                                                }
                                                Text(
                                                    "$clamped / $tierTarget (${(frac * 100).roundToInt()}%)",
                                                    color = p.inkMuted,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        } else {
                                            Text(
                                                shownTierObj?.let { "Locked · Need ${it.threshold}" }
                                                    ?: "Locked · ${active.difficulty.replaceFirstChar { it.uppercase() }} tier",
                                                color = p.inkMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Borderless Difficulty Category Filter Pills
                    item(key = "diff_filters") {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp, bottom = 10.dp)
                                .testTag("achievements_diff_filters"),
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
                                        .clickable {
                                            activeDiff = id
                                            previewTierOverride = null
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    // Difficulty-grouped medal shelves (complete 2-line titles, zero truncation)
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
                                            .padding(vertical = 10.dp, horizontal = 3.dp),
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
                                            lineHeight = 13.sp,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            softWrap = true,
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 26.dp),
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
