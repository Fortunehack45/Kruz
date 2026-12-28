package com.kruz.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kruz.app.model.ProfileAchievementsSummary
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

internal data class RimPalette(
    val label: String,
    val stops: List<Color>,
    val edgeDark: Color,
    val edgeLight: Color,
    val pillBg: Color,
    val pillInk: Color,
)

internal fun achievementRimPalette(rim: String): RimPalette = when (rim.lowercase()) {
    "bronze" -> RimPalette(
        label = "Bronze",
        stops = listOf(Color(0xFFF3CA9F), Color(0xFF9E5B2D), Color(0xFFFCE0C0), Color(0xFF623414), Color(0xFFC8834B), Color(0xFFF3CA9F)),
        edgeDark = Color(0xFF5A2F13),
        edgeLight = Color(0xFFF7D5B1),
        pillBg = Color(0xFFB87333),
        pillInk = Color.White,
    )
    "silver" -> RimPalette(
        label = "Silver",
        stops = listOf(Color(0xFFF6F9FC), Color(0xFF8892A0), Color(0xFFFFFFFF), Color(0xFF535C69), Color(0xFFC9D2DC), Color(0xFFF6F9FC)),
        edgeDark = Color(0xFF47505C),
        edgeLight = Color(0xFFFFFFFF),
        pillBg = Color(0xFFA6B0BD),
        pillInk = Color(0xFF0C0C0E),
    )
    "gold" -> RimPalette(
        label = "Gold",
        stops = listOf(Color(0xFFFFF3BC), Color(0xFFC48617), Color(0xFFFFF9DC), Color(0xFF7A4B05), Color(0xFFE7B644), Color(0xFFFFF3BC)),
        edgeDark = Color(0xFF6D4204),
        edgeLight = Color(0xFFFFF1B8),
        pillBg = Color(0xFFF5B82E),
        pillInk = Color(0xFF1A1303),
    )
    "obsidian" -> RimPalette(
        label = "Legendary",
        stops = listOf(Color(0xFFFFE4A3), Color(0xFFC87B2C), Color(0xFFFFF2C8), Color(0xFF5C360D), Color(0xFFE5AC4E), Color(0xFFFFE4A3)),
        edgeDark = Color(0xFF4B2B0A),
        edgeLight = Color(0xFFFFE9B2),
        pillBg = Color(0xFFF5B82E),
        pillInk = Color(0xFF1A1303),
    )
    "locked" -> RimPalette(
        label = "Locked",
        stops = listOf(Color(0xFF434752), Color(0xFF23262E), Color(0xFF4F5461), Color(0xFF181A20), Color(0xFF343842), Color(0xFF434752)),
        edgeDark = Color(0xFF15171C),
        edgeLight = Color(0xFF5A606E),
        pillBg = Color(0xFF3A3D45),
        pillInk = Color(0xFFA0A0AB),
    )
    else -> RimPalette(
        label = "Common",
        stops = listOf(Color(0xFFC2CAD6), Color(0xFF697282), Color(0xFFE0E6F0), Color(0xFF464E5B), Color(0xFF8E97A8), Color(0xFFC2CAD6)),
        edgeDark = Color(0xFF3D4552),
        edgeLight = Color(0xFFE2E8F2),
        pillBg = Color(0xFF6E7785),
        pillInk = Color.White,
    )
}

/** Always settles coin navigation on an exact 360° multiple (front face). */
internal fun normalizeNavTargetAngle(currentDeg: Float, direction: Int): Float {
    val base = (currentDeg / 360f).roundToInt() * 360f
    return base + if (direction >= 0) 360f else -360f
}

/** Always settles drag/flick gestures on an exact 180° face (front or back), never mid-turn. */
internal fun computeCanonicalSnapAngle(currentDeg: Float, velocityPxPerSec: Float): Float {
    return if (abs(velocityPxPerSec) > 450f) {
        if (velocityPxPerSec > 0f) {
            (ceil((currentDeg + 1f) / 180f) * 180f)
        } else {
            (floor((currentDeg - 1f) / 180f) * 180f)
        }
    } else {
        (currentDeg / 180f).roundToInt() * 180f
    }
}

internal fun blendColor(a: Color, b: Color, ratioB: Float): Color {
    val t = ratioB.coerceIn(0f, 1f)
    val inv = 1f - t
    return Color(
        red = a.red * inv + b.red * t,
        green = a.green * inv + b.green * t,
        blue = a.blue * inv + b.blue * t,
        alpha = a.alpha * inv + b.alpha * t,
    )
}

private class ReusableMedalPaths {
    val tmp = Path()
    val tmp2 = Path()
    val sheen = Path()
    val kruzLogo = Path()
    val band = Path()
}

/**
 * True sculpted 3D milled-edge coin rendered in a single hardware-accelerated Canvas
 * with 0 B/frame path allocations. Features:
 * - Grounded elliptical contact shadow scaling dynamically with |cos(θ)|
 * - Physical extruded metallic coin edge with 32 machined vertical reeding grooves
 * - Angle-reactive anisotropic brushed metallic bevel rim (zero dashed borders)
 * - Domed hard-enamel dish + sweeping diagonal specular highlight
 * - 3-pass embossed 3D emblems on front
 * - Official color-matched Kruz mascot logo + guaranteed non-overlapping multi-line title on back
 */
internal data class ReverseCoinBounds(
    val innerRingRadiusPx: Float,
    val maxCornerRadiusPx: Float,
)

/**
 * Computes the machined inner thin ring radius and the worst-case corner radius of all
 * reverse-face typography boxes relative to the coin face center (cx, cy).
 */
internal fun computeReverseCoinBounds(sizePx: Float): ReverseCoinBounds {
    val radius = sizePx * 0.46f
    val wellRadius = radius * 0.805f
    val innerRingR = wellRadius * 0.90f
    // Reverse column spans -0.27..+0.27 of sizePx centered at (cx, cy):
    //   Logo spacer: -0.27 .. -0.06
    //   Title box:   width 0.50 (+/-0.25), y -0.06 .. +0.11
    //   Date box:    width 0.40 (+/-0.20), y +0.11 .. +0.185
    //   KRUZ box:    width 0.24 (+/-0.12), y +0.185 .. +0.25
    val titleCorner = kotlin.math.hypot(0.25f * sizePx, 0.11f * sizePx)
    val dateCorner = kotlin.math.hypot(0.20f * sizePx, 0.185f * sizePx)
    val stampCorner = kotlin.math.hypot(0.12f * sizePx, 0.25f * sizePx)
    return ReverseCoinBounds(
        innerRingRadiusPx = innerRingR,
        maxCornerRadiusPx = maxOf(titleCorner, dateCorner, stampCorner),
    )
}

@Composable
fun KruzAchievementMedal3D(
    emblemKey: String,
    enamelTop: Color,
    enamelBottom: Color,
    rim: String,
    size: Dp,
    rotationYDeg: Float,
    unlocked: Boolean = true,
    tierLabel: String? = null,
    ringBg: Color = LocalKruzPalette.current.bgCanvas,
    backTitle: String = "",
    backSubtitle: String = "",
    modifier: Modifier = Modifier,
) {
    val effRim = if (unlocked) rim else "locked"
    val rimPal = achievementRimPalette(effRim)
    val eTop = if (unlocked) enamelTop else blendColor(Color(0xFF282B34), enamelTop, 0.16f)
    val eBot = if (unlocked) enamelBottom else blendColor(Color(0xFF17191F), enamelBottom, 0.14f)
    val paths = remember { ReusableMedalPaths() }

    val normMod = ((rotationYDeg % 360f) + 360f) % 360f
    val rad = normMod * (PI / 180.0)
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()
    val absCos = abs(cosA).coerceAtLeast(0.004f)
    val showBack = normMod > 90f && normMod < 270f
    val faceSign = if (cosA >= 0f) 1f else -1f

    Box(
        modifier = modifier.size(width = size + 16.dp, height = size + 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val coinPx = size.toPx()
            val radius = coinPx * 0.46f
            val cx = this.size.width / 2f
            val cy = radius + 4.dp.toPx()
            val thickness = radius * 0.175f
            val halfOffset = thickness * 0.5f * sinA * faceSign
            val frontCx = cx + halfOffset
            val backCx = cx - halfOffset
            val rx = radius * absCos
            val s = (radius * 2f) / 120f

            // 1. Grounded studio contact shadow
            val shadowRx = radius * (0.40f + 0.46f * absCos)
            val shadowRy = radius * 0.115f
            val shadowCy = cy + radius + 9.dp.toPx()
            withTransform({
                translate(left = cx, top = shadowCy)
                scale(scaleX = shadowRx / radius, scaleY = shadowRy / radius, pivot = Offset.Zero)
            }) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Black.copy(alpha = 0.28f), Color.Black.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset.Zero,
                        radius = radius,
                    ),
                    radius = radius,
                    center = Offset.Zero,
                )
            }

            // 2. Extruded 3D milled/reeded coin edge
            if (abs(frontCx - backCx) > 0.6f) {
                val edgeDir = if (backCx >= frontCx) 1f else -1f
                // Back outer rim silhouette
                withTransform({
                    translate(left = backCx, top = cy)
                    scale(scaleX = absCos, scaleY = 1f, pivot = Offset.Zero)
                }) {
                    drawCircle(
                        brush = Brush.verticalGradient(
                            colors = listOf(rimPal.edgeLight, rimPal.stops[1], rimPal.edgeDark, rimPal.stops[3]),
                            startY = -radius,
                            endY = radius,
                        ),
                        radius = radius,
                        center = Offset.Zero,
                    )
                }

                // Connecting side cylinder band spanning top to bottom
                val bandPath = paths.band.apply {
                    reset()
                    moveTo(backCx, cy - radius)
                    lineTo(frontCx, cy - radius)
                    lineTo(frontCx, cy + radius)
                    lineTo(backCx, cy + radius)
                    close()
                }
                drawPath(
                    path = bandPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            rimPal.edgeLight,
                            rimPal.stops[1],
                            rimPal.stops[2],
                            rimPal.stops[1],
                            rimPal.edgeDark,
                            rimPal.stops[4],
                        ),
                        startY = cy - radius,
                        endY = cy + radius,
                    ),
                )

                // Draw outer curved silhouette of side band behind milling
                val steps = 32
                for (i in 0..steps) {
                    val phi = -84f + (168f * i / steps)
                    val phiRad = phi * (PI / 180.0)
                    val cosP = cos(phiRad).toFloat()
                    val sinP = sin(phiRad).toFloat()
                    val y = cy + radius * sinP
                    val x0 = frontCx + edgeDir * rx * cosP
                    val x1 = backCx + edgeDir * rx * cosP
                    val toothLight = (cosP * 0.55f + 0.45f).coerceIn(0f, 1f)
                    if (i % 2 == 0) {
                        drawLine(
                            color = Color.Black.copy(alpha = 0.28f * toothLight),
                            start = Offset(x0, y),
                            end = Offset(x1, y),
                            strokeWidth = (1.15f * s).coerceAtLeast(1f),
                        )
                    } else {
                        drawLine(
                            color = rimPal.edgeLight.copy(alpha = 0.52f * toothLight),
                            start = Offset(x0, y),
                            end = Offset(x1, y),
                            strokeWidth = (0.95f * s).coerceAtLeast(0.8f),
                        )
                    }
                }
            }

            // 3. Facing sculpted metallic disc (front or back)
            withTransform({
                translate(left = frontCx, top = cy)
                scale(scaleX = absCos, scaleY = 1f, pivot = Offset.Zero)
            }) {
                // Outer chamfer bevel lip
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = rimPal.stops,
                        center = Offset.Zero,
                    ),
                    radius = radius,
                    center = Offset.Zero,
                )
                // Brushed secondary directional sheen shifted by rotation
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (unlocked) 0.34f else 0.12f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.30f),
                            Color.White.copy(alpha = if (unlocked) 0.18f else 0.06f),
                        ),
                        start = Offset(-radius + sinA * radius * 0.45f, -radius),
                        end = Offset(radius - sinA * radius * 0.45f, radius),
                    ),
                    radius = radius,
                    center = Offset.Zero,
                )
                // Outer hairline lip separation
                drawCircle(
                    color = Color.Black.copy(alpha = 0.34f),
                    radius = radius - 0.6f * s,
                    center = Offset.Zero,
                    style = Stroke(width = 1.1f * s),
                )
                // Raised inner bevel ring catching top-left studio light
                drawCircle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = if (unlocked) 0.58f else 0.18f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.35f),
                        ),
                        start = Offset(-radius * 0.8f, -radius * 0.8f),
                        end = Offset(radius * 0.8f, radius * 0.8f),
                    ),
                    radius = radius * 0.875f,
                    center = Offset.Zero,
                    style = Stroke(width = 1.8f * s),
                )

                val wellRadius = radius * 0.805f

                if (showBack) {
                    // Satin-matte reverse well subtly tinted toward the achievement's own color
                    val backWellTop = blendColor(Color(0xFF1F232C), enamelTop, if (unlocked) 0.24f else 0.10f)
                    val backWellBot = blendColor(Color(0xFF0E1015), enamelBottom, if (unlocked) 0.18f else 0.08f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(backWellTop, backWellBot),
                            center = Offset(-radius * 0.18f, -radius * 0.22f),
                            radius = wellRadius * 1.45f,
                        ),
                        radius = wellRadius,
                        center = Offset.Zero,
                    )
                    // Recessed well groove
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.55f),
                        radius = wellRadius,
                        center = Offset.Zero,
                        style = Stroke(width = 2.2f * s),
                    )
                    // Fine solid machined inner bevel (zero dashed rings!)
                    drawCircle(
                        color = rimPal.edgeLight.copy(alpha = if (unlocked) 0.22f else 0.10f),
                        radius = wellRadius * 0.90f,
                        center = Offset.Zero,
                        style = Stroke(width = 0.8f * s),
                    )

                    // Official color-matched Kruz mascot logo centered in the top zone
                    val logoTop = if (unlocked) enamelTop else blendColor(enamelTop, Color(0xFF6B7280), 0.52f)
                    val logoBot = if (unlocked) enamelBottom else blendColor(enamelBottom, Color(0xFF3E4452), 0.58f)
                    val eyeColor = if (logoTop.luminance() > 0.58f) Color(0xFF13151B) else Color.White
                    drawOfficialKruzLogoMark(
                        paths = paths,
                        centerX = 0f,
                        centerY = -radius * 0.36f,
                        markSize = radius * 0.34f,
                        topColor = logoTop,
                        bottomColor = logoBot,
                        eyeColor = eyeColor,
                        shadowScale = s,
                    )

                    // Moving specular reflection across the reverse face
                    val glintX = sinA * radius * 0.72f
                    drawCircle(
                        brush = Brush.linearGradient(
                            colors = listOf(Color.Transparent, Color.White.copy(alpha = if (unlocked) 0.10f else 0.04f), Color.Transparent),
                            start = Offset(glintX - radius * 0.35f, -wellRadius),
                            end = Offset(glintX + radius * 0.35f, wellRadius),
                        ),
                        radius = wellRadius,
                        center = Offset.Zero,
                    )
                } else {
                    // Deep domed hard-enamel dish
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                blendColor(eTop, Color.White, if (unlocked) 0.14f else 0.04f),
                                eTop,
                                eBot,
                            ),
                            center = Offset(-radius * 0.22f + sinA * radius * 0.16f, -radius * 0.26f),
                            radius = wellRadius * 1.48f,
                        ),
                        radius = wellRadius,
                        center = Offset.Zero,
                    )
                    // Recessed enamel dish shadow groove
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.52f),
                        radius = wellRadius,
                        center = Offset.Zero,
                        style = Stroke(width = 2.4f * s),
                    )
                    // Bottom bounce light arc inside dish
                    drawArc(
                        color = Color.White.copy(alpha = if (unlocked) 0.14f else 0.04f),
                        startAngle = 25f,
                        sweepAngle = 130f,
                        useCenter = false,
                        topLeft = Offset(-wellRadius * 0.92f, -wellRadius * 0.92f),
                        size = Size(wellRadius * 1.84f, wellRadius * 1.84f),
                        style = Stroke(width = 1.2f * s, cap = StrokeCap.Round),
                    )

                    // 3D Embossed Relief Emblem (shadow + bevel highlight + satin fill)
                    withTransform({
                        translate(left = -60f * s, top = -60f * s)
                    }) {
                        drawMedalEmblem3D(
                            key = emblemKey,
                            s = s,
                            color = Color.White.copy(alpha = if (unlocked) 1f else 0.34f),
                            cutoutColor = eBot,
                            unlocked = unlocked,
                            paths = paths,
                        )
                    }

                    // Domed enamel glass sheen moving dynamically with coin rotation
                    val glintShift = sinA * radius * 0.52f
                    val sheenPath = paths.sheen.apply {
                        reset()
                        moveTo(-wellRadius * 0.88f, -wellRadius * 0.08f)
                        cubicTo(-wellRadius * 0.80f, -wellRadius * 0.96f, wellRadius * 0.80f, -wellRadius * 0.96f, wellRadius * 0.88f, -wellRadius * 0.08f)
                        cubicTo(wellRadius * 0.56f, -wellRadius * 0.38f, -wellRadius * 0.56f, -wellRadius * 0.38f, -wellRadius * 0.88f, -wellRadius * 0.08f)
                        close()
                    }
                    drawPath(
                        path = sheenPath,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (unlocked) 0.28f else 0.06f),
                                Color.White.copy(alpha = if (unlocked) 0.06f else 0.01f),
                                Color.Transparent,
                            ),
                            start = Offset(glintShift - wellRadius * 0.25f, -wellRadius * 0.92f),
                            end = Offset(glintShift + wellRadius * 0.25f, -wellRadius * 0.06f),
                        ),
                    )
                }
            }
        }

        // Backplate engraved typography strictly confined inside the fine inner ring
        if (showBack && absCos > 0.16f) {
            val coinPxDp = size.value
            val titleScale = coinPxDp / 160f
            val titleSp = when {
                backTitle.length <= 12 -> 9.6f
                backTitle.length <= 18 -> 8.6f
                else -> 7.8f
            } * titleScale
            val subSp = 7.4f * titleScale
            val stampSp = 6.8f * titleScale
            val textAlpha = ((absCos - 0.14f) / 0.24f).coerceIn(0f, 1f)
            val stampColor = if (unlocked) blendColor(enamelTop, rimPal.edgeLight, 0.32f) else blendColor(enamelTop, rimPal.edgeLight, 0.52f)
            val halfOffsetDp = (size * 0.46f * 0.175f * 0.5f * sinA * faceSign)
            // Exact vertical delta from Box center (size*0.50 + 9.dp) to Canvas coin center (size*0.46 + 4.dp)
            val coinCenterOffsetY = -(size * 0.04f + 5.dp)

            Column(
                modifier = Modifier
                    .width(size * 0.52f)
                    .height(size * 0.54f)
                    .offset(y = coinCenterOffsetY)
                    .graphicsLayer {
                        translationX = halfOffsetDp.toPx()
                        scaleX = absCos
                        alpha = textAlpha
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Reserved Logo Zone (top: -0.27.. -0.06 of size)
                Spacer(Modifier.height(size * 0.21f))
                // Full Multi-Line Title Zone (-0.06..+0.11 of size, width 0.50)
                Box(
                    modifier = Modifier
                        .width(size * 0.50f)
                        .height(size * 0.17f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = backTitle.uppercase(),
                        color = Color(0xFFF4F5F8),
                        fontSize = titleSp.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.25.sp,
                        lineHeight = (titleSp * 1.14f).sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        softWrap = true,
                    )
                }
                // Date / Status (+0.11..+0.185 of size, width 0.40) + KRUZ hallmark (+0.185..+0.25, width 0.24)
                Box(
                    modifier = Modifier
                        .width(size * 0.40f)
                        .height(size * 0.075f),
                    contentAlignment = Alignment.Center,
                ) {
                    if (backSubtitle.isNotBlank()) {
                        Text(
                            text = backSubtitle.uppercase(),
                            color = Color(0xFFB1B6C2),
                            fontSize = subSp.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .width(size * 0.24f)
                        .height(size * 0.065f),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text(
                        text = "KRUZ",
                        color = stampColor,
                        fontSize = stampSp.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        // Matte tier pill on front face only (zero harsh borders)
        if (!showBack && unlocked && !tierLabel.isNullOrBlank() && absCos > 0.35f) {
            val isLarge = size >= 100.dp
            val halfOffsetDp = (size * 0.46f * 0.175f * 0.5f * sinA * faceSign)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = if (isLarge) (-16).dp else 2.dp, y = if (isLarge) (-22).dp else 2.dp)
                    .graphicsLayer {
                        translationX = halfOffsetDp.toPx()
                        alpha = ((absCos - 0.35f) / 0.25f).coerceIn(0f, 1f)
                    }
                    .clip(CircleShape)
                    .background(rimPal.pillBg)
                    .padding(horizontal = if (isLarge) 9.dp else 4.5.dp, vertical = if (isLarge) 3.5.dp else 1.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tierLabel,
                    color = rimPal.pillInk,
                    fontSize = if (isLarge) 11.5.sp else 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = if (isLarge) 11.5.sp else 8.5.sp,
                )
            }
        }
    }
}

/**
 * Unified circular sculpted brushed-metal & hard-enamel coin used across the
 * 24dp profile strip and 50dp shelf grid (zero dashed rings, 3D embossed relief).
 */
@Composable
fun KruzAchievementMedal(
    emblemKey: String,
    enamelTop: Color,
    enamelBottom: Color,
    rim: String,
    size: Dp,
    unlocked: Boolean = true,
    tierLabel: String? = null,
    ringBg: Color = LocalKruzPalette.current.bgCanvas,
    showBackplate: Boolean = false,
    backTitle: String = "",
    backSubtitle: String = "",
    modifier: Modifier = Modifier,
) {
    if (showBackplate) {
        KruzAchievementMedal3D(
            emblemKey = emblemKey,
            enamelTop = enamelTop,
            enamelBottom = enamelBottom,
            rim = rim,
            size = size,
            rotationYDeg = 180f,
            unlocked = unlocked,
            tierLabel = tierLabel,
            ringBg = ringBg,
            backTitle = backTitle,
            backSubtitle = backSubtitle,
            modifier = modifier,
        )
        return
    }

    val effRim = if (unlocked) rim else "locked"
    val rimPal = achievementRimPalette(effRim)
    val eTop = if (unlocked) enamelTop else blendColor(Color(0xFF282B34), enamelTop, 0.14f)
    val eBot = if (unlocked) enamelBottom else blendColor(Color(0xFF17191F), enamelBottom, 0.12f)
    val paths = remember { ReusableMedalPaths() }

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension / 120f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = 56f * s

            // Subtle grounded rim shadow on grid/large medals
            if (size >= 40.dp) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.24f),
                    radius = radius * 0.96f,
                    center = Offset(center.x, center.y + 3.2f * s),
                )
            }

            // 1. Sculpted brushed-metal bevel rim (conical sheen + top-left lip)
            drawCircle(
                brush = Brush.sweepGradient(colors = rimPal.stops, center = center),
                radius = radius,
                center = center,
            )
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = if (unlocked) 0.36f else 0.12f), Color.Transparent, Color.Black.copy(alpha = 0.28f)),
                    start = Offset(center.x - radius, center.y - radius),
                    end = Offset(center.x + radius, center.y + radius),
                ),
                radius = radius,
                center = center,
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.30f),
                radius = radius - 0.5f * s,
                center = center,
                style = Stroke(width = 1.2f * s),
            )
            // Inner chamfer bevel highlight
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color.White.copy(alpha = if (unlocked) 0.55f else 0.18f), Color.Transparent, Color.Black.copy(alpha = 0.35f)),
                    start = Offset(center.x - radius * 0.8f, center.y - radius * 0.8f),
                    end = Offset(center.x + radius * 0.8f, center.y + radius * 0.8f),
                ),
                radius = 49.5f * s,
                center = center,
                style = Stroke(width = 1.5f * s),
            )

            // 2. Domed radial hard-enamel dish (zero dashed rings!)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(blendColor(eTop, Color.White, if (unlocked) 0.14f else 0.04f), eTop, eBot),
                    center = Offset(44f * s, 38f * s),
                    radius = 78f * s,
                ),
                radius = 45.8f * s,
                center = center,
            )
            drawCircle(
                color = Color.Black.copy(alpha = 0.50f),
                radius = 45.5f * s,
                center = center,
                style = Stroke(width = 2.2f * s),
            )

            // 3. 3D embossed relief emblem
            drawMedalEmblem3D(
                key = emblemKey,
                s = s,
                color = Color.White.copy(alpha = if (unlocked) 1f else 0.34f),
                cutoutColor = eBot,
                unlocked = unlocked,
                paths = paths,
            )

            // 4. Soft enamel glass sheen across top dome
            val sheen = paths.sheen.apply {
                reset()
                moveTo(24f * s, 56f * s)
                cubicTo(24f * s, 26f * s, 96f * s, 26f * s, 96f * s, 56f * s)
                cubicTo(86f * s, 43f * s, 74f * s, 36f * s, 60f * s, 36f * s)
                cubicTo(46f * s, 36f * s, 34f * s, 43f * s, 24f * s, 56f * s)
                close()
            }
            drawPath(
                path = sheen,
                brush = Brush.verticalGradient(
                    colors = listOf(Color.White.copy(alpha = if (unlocked) 0.24f else 0.06f), Color.Transparent),
                    startY = 26f * s,
                    endY = 56f * s,
                ),
            )
        }

        if (unlocked && !tierLabel.isNullOrBlank()) {
            val isLarge = size >= 100.dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = if (isLarge) (-6).dp else 2.dp, y = if (isLarge) (-8).dp else 2.dp)
                    .clip(CircleShape)
                    .background(rimPal.pillBg)
                    .padding(horizontal = if (isLarge) 9.dp else 4.5.dp, vertical = if (isLarge) 3.dp else 1.5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    tierLabel,
                    color = rimPal.pillInk,
                    fontSize = if (isLarge) 12.sp else 8.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = if (isLarge) 12.sp else 8.5.sp,
                )
            }
        }
    }
}

/** Exact official Kruz rounded-triangle mascot mark from ic_launcher_foreground.xml. */
private fun DrawScope.drawOfficialKruzLogoMark(
    paths: ReusableMedalPaths,
    centerX: Float,
    centerY: Float,
    markSize: Float,
    topColor: Color,
    bottomColor: Color,
    eyeColor: Color,
    shadowScale: Float,
) {
    val u = markSize / 100f
    val ox = centerX - 50f * u
    val oy = centerY - 50f * u
    val p = paths.kruzLogo.apply {
        reset()
        moveTo(ox + 44.8f * u, oy + 18.8f * u)
        quadraticTo(ox + 50f * u, oy + 10f * u, ox + 55.2f * u, oy + 18.8f * u)
        lineTo(ox + 89.2f * u, oy + 78.6f * u)
        quadraticTo(ox + 94.2f * u, oy + 87.3f * u, ox + 84.2f * u, oy + 87.3f * u)
        lineTo(ox + 15.8f * u, oy + 87.3f * u)
        quadraticTo(ox + 5.8f * u, oy + 87.3f * u, ox + 10.8f * u, oy + 78.6f * u)
        close()
    }
    // 1. Cast shadow for embossed coin depth
    withTransform({ translate(left = 0.8f * shadowScale, top = 1.9f * shadowScale) }) {
        drawPath(p, color = Color.Black.copy(alpha = 0.48f))
    }
    // 2. Top-left rim catch highlight
    withTransform({ translate(left = -0.5f * shadowScale, top = -0.6f * shadowScale) }) {
        drawPath(p, color = Color.White.copy(alpha = 0.24f))
    }
    // 3. Main achievement-color-matched sculpted gradient fill
    drawPath(
        path = p,
        brush = Brush.verticalGradient(
            colors = listOf(blendColor(topColor, Color.White, 0.16f), topColor, bottomColor),
            startY = oy + 12f * u,
            endY = oy + 88f * u,
        ),
    )
    // 4. Two iconic ±23° tilted pill eyes
    rotate(23f, Offset(ox + 43.7f * u, oy + 41.8f * u)) {
        drawRoundRect(
            color = eyeColor,
            topLeft = Offset(ox + 41.6f * u, oy + 37.2f * u),
            size = Size(4.2f * u, 9.2f * u),
            cornerRadius = CornerRadius(2.1f * u, 2.1f * u),
        )
    }
    rotate(-23f, Offset(ox + 56.3f * u, oy + 41.8f * u)) {
        drawRoundRect(
            color = eyeColor,
            topLeft = Offset(ox + 54.2f * u, oy + 37.2f * u),
            size = Size(4.2f * u, 9.2f * u),
            cornerRadius = CornerRadius(2.1f * u, 2.1f * u),
        )
    }
}

private fun DrawScope.drawMedalEmblem3D(
    key: String,
    s: Float,
    color: Color,
    cutoutColor: Color,
    unlocked: Boolean,
    paths: ReusableMedalPaths,
) {
    // 1. Cast shadow pass (embossed depth)
    withTransform({ translate(left = 1.1f * s, top = 2.0f * s) }) {
        drawMedalEmblem(key, s, Color.Black.copy(alpha = if (unlocked) 0.42f else 0.25f), Color.Transparent, paths)
    }
    // 2. Top-left bevel highlight pass
    withTransform({ translate(left = -0.6f * s, top = -0.7f * s) }) {
        drawMedalEmblem(key, s, Color.White.copy(alpha = if (unlocked) 0.42f else 0.14f), Color.Transparent, paths)
    }
    // 3. Crisp satin foreground fill
    drawMedalEmblem(key, s, color, cutoutColor, paths)
}

private fun DrawScope.drawMedalEmblem(
    key: String,
    s: Float,
    color: Color,
    cutoutColor: Color,
    paths: ReusableMedalPaths,
) {
    when (key) {
        "og" -> {
            drawOfficialKruzLogoMark(
                paths = paths,
                centerX = 60f * s,
                centerY = 60f * s,
                markSize = 54f * s,
                topColor = color,
                bottomColor = color,
                eyeColor = if (cutoutColor == Color.Transparent) Color.Transparent else Color(0xFF16161A),
                shadowScale = 0f,
            )
        }
        "streak" -> {
            val outer = paths.tmp.apply {
                reset()
                moveTo(62f * s, 34f * s)
                cubicTo(71f * s, 45f * s, 78f * s, 52f * s, 78f * s, 63f * s)
                cubicTo(78f * s, 74f * s, 70f * s, 82f * s, 60f * s, 82f * s)
                cubicTo(50f * s, 82f * s, 42f * s, 74f * s, 42f * s, 63f * s)
                cubicTo(42f * s, 55f * s, 46f * s, 49f * s, 50f * s, 46f * s)
                cubicTo(50f * s, 51f * s, 53f * s, 54f * s, 56f * s, 54f * s)
                cubicTo(54f * s, 46f * s, 57f * s, 39f * s, 62f * s, 34f * s)
                close()
            }
            drawPath(outer, color = color)
            if (cutoutColor != Color.Transparent) {
                drawCircle(color = cutoutColor.copy(alpha = 0.85f), radius = 6.5f * s, center = Offset(60f * s, 68f * s))
            }
        }
        "squad", "users_plus" -> {
            drawCircle(color = color, radius = 7.5f * s, center = Offset(49f * s, 50f * s))
            drawCircle(color = color.copy(alpha = color.alpha * 0.72f), radius = 7f * s, center = Offset(71f * s, 50f * s))
            val leftBody = paths.tmp.apply {
                reset()
                moveTo(35f * s, 75f * s)
                cubicTo(37f * s, 63f * s, 43f * s, 60f * s, 49f * s, 60f * s)
                cubicTo(55f * s, 60f * s, 61f * s, 63f * s, 63f * s, 75f * s)
                close()
            }
            val rightBody = paths.tmp2.apply {
                reset()
                moveTo(62f * s, 75f * s)
                cubicTo(63f * s, 66f * s, 67f * s, 62f * s, 72f * s, 62f * s)
                cubicTo(77f * s, 62f * s, 81f * s, 66f * s, 83f * s, 75f * s)
                close()
            }
            drawPath(leftBody, color = color)
            drawPath(rightBody, color = color.copy(alpha = color.alpha * 0.72f))
        }
        "mic" -> {
            drawRoundRect(
                color = color,
                topLeft = Offset(51f * s, 37f * s),
                size = Size(18f * s, 29f * s),
                cornerRadius = CornerRadius(9f * s, 9f * s),
            )
            drawArc(
                color = color,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(43f * s, 41f * s),
                size = Size(34f * s, 34f * s),
                style = Stroke(width = 5f * s, cap = StrokeCap.Round),
            )
            drawLine(color, Offset(60f * s, 75f * s), Offset(60f * s, 83f * s), strokeWidth = 5f * s, cap = StrokeCap.Round)
            drawLine(color, Offset(50f * s, 83f * s), Offset(70f * s, 83f * s), strokeWidth = 5f * s, cap = StrokeCap.Round)
        }
        "verified", "shield_check" -> {
            val shield = paths.tmp.apply {
                reset()
                moveTo(60f * s, 35f * s)
                lineTo(80f * s, 43f * s)
                lineTo(80f * s, 60f * s)
                cubicTo(80f * s, 72f * s, 71f * s, 80f * s, 60f * s, 85f * s)
                cubicTo(49f * s, 80f * s, 40f * s, 72f * s, 40f * s, 60f * s)
                lineTo(40f * s, 43f * s)
                close()
            }
            drawPath(shield, color = color)
            if (cutoutColor != Color.Transparent) {
                val check = paths.tmp2.apply {
                    reset()
                    moveTo(51f * s, 59f * s)
                    lineTo(57.5f * s, 65.5f * s)
                    lineTo(70f * s, 53f * s)
                }
                drawPath(check, color = cutoutColor, style = Stroke(width = 5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        "crown" -> {
            val crown = paths.tmp.apply {
                reset()
                moveTo(37f * s, 71f * s)
                lineTo(41f * s, 47f * s)
                lineTo(52f * s, 57f * s)
                lineTo(60f * s, 41f * s)
                lineTo(68f * s, 57f * s)
                lineTo(79f * s, 47f * s)
                lineTo(83f * s, 71f * s)
                close()
            }
            drawPath(crown, color = color, style = Stroke(width = 2.5f * s, join = StrokeJoin.Round))
            drawPath(crown, color = color)
            drawRoundRect(color, Offset(37f * s, 75f * s), Size(46f * s, 5.5f * s), CornerRadius(2.75f * s, 2.75f * s))
        }
        "eye" -> {
            val eye = paths.tmp.apply {
                reset()
                moveTo(35f * s, 60f * s)
                cubicTo(44f * s, 43f * s, 76f * s, 43f * s, 85f * s, 60f * s)
                cubicTo(76f * s, 77f * s, 44f * s, 77f * s, 35f * s, 60f * s)
                close()
            }
            drawPath(eye, color = color, style = Stroke(width = 4.8f * s, join = StrokeJoin.Round))
            drawCircle(color = color, radius = 7.5f * s, center = Offset(60f * s, 60f * s))
        }
        "chat" -> {
            drawRoundRect(color, Offset(37f * s, 38f * s), Size(46f * s, 34f * s), CornerRadius(10f * s, 10f * s))
            val tail = paths.tmp.apply {
                reset()
                moveTo(47f * s, 71f * s)
                lineTo(43f * s, 82f * s)
                lineTo(58f * s, 71f * s)
                close()
            }
            drawPath(tail, color = color)
            if (cutoutColor != Color.Transparent) {
                drawCircle(cutoutColor, 3.2f * s, Offset(50f * s, 55f * s))
                drawCircle(cutoutColor, 3.2f * s, Offset(60f * s, 55f * s))
                drawCircle(cutoutColor, 3.2f * s, Offset(70f * s, 55f * s))
            }
        }
        "coin" -> {
            drawCircle(color, radius = 20f * s, center = Offset(60f * s, 60f * s), style = Stroke(width = 4.5f * s))
            drawLine(color, Offset(52f * s, 71f * s), Offset(52f * s, 49f * s), strokeWidth = 4.2f * s, cap = StrokeCap.Round)
            drawLine(color, Offset(52f * s, 49f * s), Offset(68f * s, 71f * s), strokeWidth = 4.2f * s, cap = StrokeCap.Round)
            drawLine(color, Offset(68f * s, 71f * s), Offset(68f * s, 49f * s), strokeWidth = 4.2f * s, cap = StrokeCap.Round)
            drawLine(color, Offset(47f * s, 57f * s), Offset(73f * s, 57f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
            drawLine(color, Offset(47f * s, 63f * s), Offset(73f * s, 63f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
        }
        "heart" -> {
            val h = paths.tmp.apply {
                reset()
                moveTo(60f * s, 79f * s)
                cubicTo(36f * s, 64f * s, 36f * s, 42f * s, 51f * s, 42f * s)
                cubicTo(56f * s, 42f * s, 59f * s, 45f * s, 60f * s, 49f * s)
                cubicTo(61f * s, 45f * s, 64f * s, 42f * s, 69f * s, 42f * s)
                cubicTo(84f * s, 42f * s, 84f * s, 64f * s, 60f * s, 79f * s)
                close()
            }
            drawPath(h, color = color)
        }
        "camera" -> {
            drawRoundRect(color, Offset(37f * s, 44f * s), Size(46f * s, 32f * s), CornerRadius(7f * s, 7f * s))
            drawRoundRect(color, Offset(49f * s, 38f * s), Size(22f * s, 9f * s), CornerRadius(4f * s, 4f * s))
            if (cutoutColor != Color.Transparent) {
                drawCircle(cutoutColor, 9f * s, Offset(60f * s, 60f * s))
                drawCircle(color, 5f * s, Offset(60f * s, 60f * s))
            }
        }
        "trend" -> {
            val line = paths.tmp.apply {
                reset()
                moveTo(39f * s, 72f * s)
                lineTo(52f * s, 58f * s)
                lineTo(62f * s, 65f * s)
                lineTo(81f * s, 45f * s)
            }
            drawPath(line, color = color, style = Stroke(width = 5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(color, Offset(69f * s, 45f * s), Offset(81f * s, 45f * s), strokeWidth = 5f * s, cap = StrokeCap.Round)
            drawLine(color, Offset(81f * s, 45f * s), Offset(81f * s, 57f * s), strokeWidth = 5f * s, cap = StrokeCap.Round)
        }
        "compass" -> {
            drawCircle(color, 21f * s, Offset(60f * s, 60f * s), style = Stroke(width = 4.2f * s))
            val diamond = paths.tmp.apply {
                reset()
                moveTo(68f * s, 48f * s)
                lineTo(62f * s, 64f * s)
                lineTo(52f * s, 72f * s)
                lineTo(58f * s, 56f * s)
                close()
            }
            drawPath(diamond, color = color)
        }
        "freshman" -> {
            drawCircle(color, 9.5f * s, Offset(60f * s, 48f * s))
            val body = paths.tmp.apply {
                reset()
                moveTo(41f * s, 78f * s)
                cubicTo(43f * s, 65f * s, 50f * s, 60f * s, 60f * s, 60f * s)
                cubicTo(70f * s, 60f * s, 77f * s, 65f * s, 79f * s, 78f * s)
                close()
            }
            drawPath(body, color = color)
        }
        "viral" -> {
            val sp = paths.tmp.apply {
                reset()
                moveTo(60f * s, 35f * s)
                lineTo(66f * s, 53f * s)
                lineTo(84f * s, 59f * s)
                lineTo(66f * s, 65f * s)
                lineTo(60f * s, 83f * s)
                lineTo(54f * s, 65f * s)
                lineTo(36f * s, 59f * s)
                lineTo(54f * s, 53f * s)
                close()
            }
            drawPath(sp, color = color)
        }
        else -> {
            val star = paths.tmp.apply {
                reset()
                moveTo(60f * s, 35f * s)
                lineTo(67.4f * s, 50.2f * s)
                lineTo(84f * s, 52.6f * s)
                lineTo(72f * s, 64.3f * s)
                lineTo(74.8f * s, 80.9f * s)
                lineTo(60f * s, 73f * s)
                lineTo(45.2f * s, 80.9f * s)
                lineTo(48f * s, 64.3f * s)
                lineTo(36f * s, 52.6f * s)
                lineTo(52.6f * s, 50.2f * s)
                close()
            }
            drawPath(star, color = color)
        }
    }
}

/**
 * Ultra-minimal single-row Achievements trigger (~36dp tall) on ProfileScreen.
 * Zero card box, zero border, zero idle animation. Tapping opens the full-screen 3D inspector.
 */
@Composable
fun ProfileAchievementsMinimalRow(
    summary: ProfileAchievementsSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val shown = summary.pinned.take(4)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp)
            .testTag("profile_achievements_row"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            if (shown.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((-8).dp),
                ) {
                    shown.forEachIndexed { idx, item ->
                        Box(
                            modifier = Modifier
                                .zIndex((shown.size - idx).toFloat())
                                .background(p.bgCanvas, CircleShape)
                                .padding(1.5.dp),
                        ) {
                            KruzAchievementMedal(
                                emblemKey = item.emblemKey,
                                enamelTop = Color(item.enamelTopHex),
                                enamelBottom = Color(item.enamelBottomHex),
                                rim = item.rim,
                                size = 24.dp,
                                unlocked = true,
                            )
                        }
                    }
                }
            } else {
                KruzAchievementMedal(
                    emblemKey = "star",
                    enamelTop = Color(0xFF475569),
                    enamelBottom = Color(0xFF1E293B),
                    rim = "locked",
                    size = 24.dp,
                    unlocked = false,
                )
            }
            Text(
                text = if (summary.unlockedCount == 1) "1 achievement" else "${summary.unlockedCount} achievements",
                color = p.inkSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            KruzIcons.CaretRightBold,
            contentDescription = "Open achievements",
            tint = p.inkMuted,
            modifier = Modifier.size(14.dp),
        )
    }
}
