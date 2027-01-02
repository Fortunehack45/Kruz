package com.kruz.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.media.KruzSpaceReplayEngine
import com.kruz.app.model.SpaceItem
import com.kruz.app.ui.theme.LocalKruzPalette
import dev.chrisbanes.haze.HazeState
import java.util.Locale

private fun fmtReplayMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

/** X-style full Space Replay sheet backed by KruzSpaceReplayEngine & Android MediaSession. */
@Composable
fun KruzSpaceReplaySheet(
    onOpenHost: (String) -> Unit = {},
    onShareSpace: (SpaceItem) -> Unit = {},
) {
    val space = KruzSpaceReplayEngine.activeSpace ?: return
    if (!KruzSpaceReplayEngine.sheetExpanded) return
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val isPlaying = KruzSpaceReplayEngine.isPlaying
    val isBuffering = KruzSpaceReplayEngine.isBuffering
    val posMs = KruzSpaceReplayEngine.positionMs
    val durMs = KruzSpaceReplayEngine.durationMs
    val speed = KruzSpaceReplayEngine.playbackSpeed
    val err = KruzSpaceReplayEngine.errorMessage

    var scrubbing by remember(space.id) { mutableStateOf(false) }
    var scrubFrac by remember(space.id) { mutableFloatStateOf(0f) }

    val pulse = rememberInfiniteTransition(label = "replayPulse")
    val ringScale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (isPlaying) 1.14f else 1f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "replayRingScale",
    )
    val ringAlpha by pulse.animateFloat(
        initialValue = if (isPlaying) 0.55f else 0f,
        targetValue = if (isPlaying) 0.12f else 0f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "replayRingAlpha",
    )

    val hostShape = if (space.hostIsSquare) RoundedCornerShape(22.dp) else CircleShape
    val speedLabel = if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"
    val liveFrac = if (scrubbing) scrubFrac else if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f
    val shownPos = if (scrubbing && durMs > 0L) (scrubFrac * durMs).toLong() else posMs

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        sheetBg = p.sheetBg,
        onDismiss = { KruzSpaceReplayEngine.minimize() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable { KruzSpaceReplayEngine.minimize() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.CaretDownBold, contentDescription = "Minimize", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.brand.copy(alpha = 0.14f))
                        .padding(horizontal = 11.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(KruzIcons.Broadcast, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                    Text("SPACE REPLAY", color = p.brand, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { onShareSpace(space) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.Export, contentDescription = "Share Space", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { KruzSpaceReplayEngine.stop(ctx) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                    }
                }
            }

            // Title & stats
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    space.title,
                    color = p.inkPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 25.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "${space.topic.ifBlank { "General" }} · ${space.peakListeners.coerceAtLeast(space.listeners)} tuned in${if (durMs > 0L) " · ${fmtReplayMs(durMs)}" else ""}",
                    color = p.inkMuted,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            // Stage centerpiece matching org square vs personal circle frame
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .padding(vertical = 8.dp)
                    .clickable(enabled = space.hostHandle.isNotBlank()) { onOpenHost(space.hostHandle) },
            ) {
                Box(modifier = Modifier.size(98.dp), contentAlignment = Alignment.Center) {
                    if (isPlaying) {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .scale(ringScale)
                                .border(2.5.dp, p.brand.copy(alpha = ringAlpha), hostShape),
                        )
                    }
                    KruzAvatar(
                        initials = space.avatarOneInitials.ifBlank { space.hostName.take(2).uppercase().ifBlank { "H" } },
                        colorHex = space.avatarOneColor,
                        drawableRes = space.avatarOneRes,
                        avatarUrl = space.hostAvatarUrl,
                        isSquare = space.hostIsSquare,
                        size = 76.dp,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(space.hostName.ifBlank { "Host" }, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                    if (space.hostVerified) {
                        VerifiedBadge(size = 13.5.dp, isOrg = space.hostIsSquare, isGov = space.hostIsGov)
                    }
                    if (!space.hostAffiliatedOrg.isNullOrBlank()) {
                        KruzAffiliateBadge(orgName = space.hostAffiliatedOrg, avatarUrl = space.hostAffiliatedOrgAvatarUrl, size = 13.5.dp)
                    }
                }
                Text(
                    "Host${if (space.hostHandle.isNotBlank()) " · @${space.hostHandle}" else ""}",
                    color = p.inkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            if (err != null) {
                Text(err, color = p.crimson, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }

            // Scrubber
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Slider(
                    value = liveFrac,
                    onValueChange = {
                        scrubbing = true
                        scrubFrac = it
                    },
                    onValueChangeFinished = {
                        if (durMs > 0L) {
                            KruzSpaceReplayEngine.seekTo(ctx, (scrubFrac * durMs).toLong())
                        }
                        scrubbing = false
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = p.inkPrimary,
                        activeTrackColor = p.brand,
                        inactiveTrackColor = p.borderStrong,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmtReplayMs(shownPos), color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (durMs > 0L) fmtReplayMs(durMs) else "--:--", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Transport controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable { KruzSpaceReplayEngine.cycleSpeed(ctx) }
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(speedLabel, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable { KruzSpaceReplayEngine.skipBy(ctx, -15_000L) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("-15s", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    modifier = Modifier
                        .size(62.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(p.brand, Color(0xFFFF7A4A))))
                        .clickable { KruzSpaceReplayEngine.togglePlayPause(ctx) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isBuffering) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp, modifier = Modifier.size(24.dp))
                    } else {
                        Icon(
                            if (isPlaying) KruzIcons.PauseFill else KruzIcons.PlayFill,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable { KruzSpaceReplayEngine.skipBy(ctx, 15_000L) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+15s", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable { onShareSpace(space) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ShareFatFill, contentDescription = "Share", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/** Compact bottom replay dock shown above the nav bar when a Space Replay is minimized. */
@Composable
fun KruzSpaceReplayMiniBar(
    hazeState: HazeState? = LocalKruzHazeState.current,
    blurEnabled: Boolean = LocalKruzBlurEnabled.current,
) {
    val space = KruzSpaceReplayEngine.activeSpace ?: return
    if (KruzSpaceReplayEngine.sheetExpanded) return
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val isPlaying = KruzSpaceReplayEngine.isPlaying
    val posMs = KruzSpaceReplayEngine.positionMs
    val durMs = KruzSpaceReplayEngine.durationMs
    val frac = if (durMs > 0L) (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f) else 0f

    KruzChromeTouchShield(
        modifier = Modifier
            .fillMaxWidth()
            .kruzFrostedSurface(
                hazeState = hazeState,
                palette = p,
                blurEnabled = blurEnabled,
            ),
    ) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 0.5.dp, color = kruzGlassEdgeColor(p))
        Box(modifier = Modifier.fillMaxWidth().height(2.dp).background(p.borderHairline)) {
            Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(frac).background(p.brand))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { KruzSpaceReplayEngine.expand() }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KruzAvatar(
                initials = space.avatarOneInitials.ifBlank { space.hostName.take(2).ifBlank { "H" } },
                colorHex = space.avatarOneColor,
                avatarUrl = space.hostAvatarUrl,
                isSquare = space.hostIsSquare,
                size = 34.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(space.title, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Replay · ${fmtReplayMs(posMs)}${if (durMs > 0L) " / ${fmtReplayMs(durMs)}" else ""}",
                    color = p.inkMuted,
                    fontSize = 11.5.sp,
                )
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(p.brand)
                    .clickable { KruzSpaceReplayEngine.togglePlayPause(ctx) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (isPlaying) KruzIcons.PauseFill else KruzIcons.PlayFill,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { KruzSpaceReplayEngine.stop(ctx) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.XBold, contentDescription = "Close replay", tint = p.inkSecondary, modifier = Modifier.size(14.dp))
            }
        }
    }
    }
}
