package com.kruz.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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

internal data class RimPalette(
    val label: String,
    val stops: List<Color>,
    val pillBg: Color,
    val pillInk: Color,
)

internal fun achievementRimPalette(rim: String): RimPalette = when (rim.lowercase()) {
    "bronze" -> RimPalette(
        label = "Bronze",
        stops = listOf(Color(0xFFF0C49A), Color(0xFF9F6033), Color(0xFFF7D7B7), Color(0xFF6E3D1B), Color(0xFFC68652)),
        pillBg = Color(0xFFB87333),
        pillInk = Color.White,
    )
    "silver" -> RimPalette(
        label = "Silver",
        stops = listOf(Color(0xFFF4F7FA), Color(0xFF8D96A3), Color(0xFFFFFFFF), Color(0xFF5D6673), Color(0xFFC7CFD9)),
        pillBg = Color(0xFFA6B0BD),
        pillInk = Color(0xFF0C0C0E),
    )
    "gold" -> RimPalette(
        label = "Gold",
        stops = listOf(Color(0xFFFFF1B5), Color(0xFFC98B1C), Color(0xFFFFF7D6), Color(0xFF8C5808), Color(0xFFE8B949)),
        pillBg = Color(0xFFF5B82E),
        pillInk = Color(0xFF1A1303),
    )
    "obsidian" -> RimPalette(
        label = "Legendary",
        stops = listOf(Color(0xFFFFE29E), Color(0xFFC97D2E), Color(0xFFFFF0C2), Color(0xFF6B4112), Color(0xFFE3AA4C)),
        pillBg = Color(0xFFF5B82E),
        pillInk = Color(0xFF1A1303),
    )
    "locked" -> RimPalette(
        label = "Locked",
        stops = listOf(Color(0xFF3A3D45), Color(0xFF24262C), Color(0xFF454952), Color(0xFF1B1D22), Color(0xFF2F323A)),
        pillBg = Color(0xFF3A3D45),
        pillInk = Color(0xFFA0A0AB),
    )
    else -> RimPalette(
        label = "Common",
        stops = listOf(Color(0xFFB8C0CC), Color(0xFF6E7785), Color(0xFFD8DEE8), Color(0xFF4E5663), Color(0xFF8A93A2)),
        pillBg = Color(0xFF6E7785),
        pillInk = Color.White,
    )
}

/**
 * Unified 120x120 circular brushed-metal & hard-enamel coin used identically across
 * the 24dp profile strip, 50dp shelf grid, and 164dp 3D hero inspector.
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
    val effRim = if (unlocked) rim else "locked"
    val rimPal = achievementRimPalette(effRim)
    val eTop = if (unlocked) enamelTop else Color(0xFF23262E)
    val eBot = if (unlocked) enamelBottom else Color(0xFF17191E)

    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension / 120f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // 1. Outer brushed-metal bevel rim (identical top-left -> bottom-right light angle)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = rimPal.stops,
                    start = Offset(14f * s, 10f * s),
                    end = Offset(106f * s, 110f * s),
                ),
                radius = 56f * s,
                center = center,
            )
            // Outer crisp hairline separation
            drawCircle(
                color = Color.Black.copy(alpha = 0.28f),
                radius = 55.4f * s,
                center = center,
                style = Stroke(width = 1.2f * s),
            )
            // Specular rim arc (top-left)
            drawArc(
                color = Color.White.copy(alpha = if (unlocked) 0.45f else 0.10f),
                startAngle = 190f,
                sweepAngle = 115f,
                useCenter = false,
                topLeft = Offset(18f * s, 18f * s),
                size = Size(84f * s, 84f * s),
                style = Stroke(width = 1.6f * s, cap = StrokeCap.Round),
            )

            if (showBackplate) {
                drawCircle(
                    color = Color(0xFF16181E),
                    radius = 46f * s,
                    center = center,
                )
                drawCircle(
                    color = rimPal.stops[1].copy(alpha = 0.55f),
                    radius = 46f * s,
                    center = center,
                    style = Stroke(width = 1.2f * s),
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.12f),
                    radius = 39f * s,
                    center = center,
                    style = Stroke(width = 1f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.5f * s, 4f * s))),
                )
                val tri = Path().apply {
                    moveTo(60f * s, 29f * s)
                    lineTo(68f * s, 44f * s)
                    lineTo(52f * s, 44f * s)
                    close()
                }
                drawPath(tri, color = rimPal.stops[0].copy(alpha = 0.88f))
            } else {
                // 2. Deep radial hard-enamel dish
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(eTop, eBot),
                        center = Offset(44f * s, 38f * s),
                        radius = 78f * s,
                    ),
                    radius = 46f * s,
                    center = center,
                )
                // 3. Recessed inner groove
                drawCircle(
                    color = Color.Black.copy(alpha = 0.48f),
                    radius = 45.5f * s,
                    center = center,
                    style = Stroke(width = 2.2f * s),
                )
                // 4. Hairline engraved tick ring
                drawCircle(
                    color = Color.White.copy(alpha = if (unlocked) 0.16f else 0.07f),
                    radius = 40f * s,
                    center = center,
                    style = Stroke(width = 1f * s, pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.5f * s, 5.5f * s))),
                )
                // 5. Centered unified vector emblem
                val embColor = Color.White.copy(alpha = if (unlocked) 1f else 0.28f)
                drawMedalEmblem(emblemKey, s, embColor, eBot)
                // 6. Soft enamel glass sheen across top half
                val sheen = Path().apply {
                    moveTo(24f * s, 56f * s)
                    cubicTo(24f * s, 26f * s, 96f * s, 26f * s, 96f * s, 56f * s)
                    cubicTo(86f * s, 43f * s, 74f * s, 36f * s, 60f * s, 36f * s)
                    cubicTo(46f * s, 36f * s, 34f * s, 43f * s, 24f * s, 56f * s)
                    close()
                }
                drawPath(
                    path = sheen,
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.White.copy(alpha = if (unlocked) 0.18f else 0.04f), Color.Transparent),
                        startY = 26f * s,
                        endY = 56f * s,
                    ),
                )
            }
        }

        if (showBackplate) {
            Column(
                modifier = Modifier.padding(top = 18.dp, start = 18.dp, end = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    backTitle.uppercase(),
                    color = Color(0xFFF4F4F6),
                    fontSize = (size.value * 0.075f).coerceIn(8f, 12.5f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (backSubtitle.isNotBlank()) {
                    Text(
                        backSubtitle.uppercase(),
                        color = Color(0xFF9A9FA9),
                        fontSize = (size.value * 0.06f).coerceIn(7f, 10f).sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    "KRUZ",
                    color = rimPal.stops[0],
                    fontSize = (size.value * 0.055f).coerceIn(6.5f, 9.5f).sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                )
            }
        }

        if (unlocked && !tierLabel.isNullOrBlank() && !showBackplate) {
            val isLarge = size >= 100.dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = if (isLarge) (-6).dp else 2.dp, y = if (isLarge) (-8).dp else 2.dp)
                    .clip(CircleShape)
                    .background(rimPal.pillBg)
                    .border(if (isLarge) 3.dp else 1.5.dp, ringBg, CircleShape)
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

private fun DrawScope.drawMedalEmblem(key: String, s: Float, color: Color, cutoutColor: Color) {
    when (key) {
        "og" -> {
            val tri = Path().apply {
                moveTo(60f * s, 35f * s)
                lineTo(83f * s, 77f * s)
                lineTo(37f * s, 77f * s)
                close()
            }
            drawPath(tri, color = color)
            rotate(22f, Offset(53.5f * s, 61f * s)) {
                drawRoundRect(
                    color = Color(0xFF16161A),
                    topLeft = Offset(51f * s, 55.5f * s),
                    size = Size(5f * s, 11f * s),
                    cornerRadius = CornerRadius(2.5f * s, 2.5f * s),
                )
            }
            rotate(-22f, Offset(66.5f * s, 61f * s)) {
                drawRoundRect(
                    color = Color(0xFF16161A),
                    topLeft = Offset(64f * s, 55.5f * s),
                    size = Size(5f * s, 11f * s),
                    cornerRadius = CornerRadius(2.5f * s, 2.5f * s),
                )
            }
        }
        "streak" -> {
            val outer = Path().apply {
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
            drawCircle(color = cutoutColor.copy(alpha = 0.85f), radius = 6.5f * s, center = Offset(60f * s, 68f * s))
        }
        "squad", "users_plus" -> {
            drawCircle(color = color, radius = 7.5f * s, center = Offset(49f * s, 50f * s))
            drawCircle(color = color.copy(alpha = 0.72f), radius = 7f * s, center = Offset(71f * s, 50f * s))
            val leftBody = Path().apply {
                moveTo(35f * s, 75f * s)
                cubicTo(37f * s, 63f * s, 43f * s, 60f * s, 49f * s, 60f * s)
                cubicTo(55f * s, 60f * s, 61f * s, 63f * s, 63f * s, 75f * s)
                close()
            }
            val rightBody = Path().apply {
                moveTo(62f * s, 75f * s)
                cubicTo(63f * s, 66f * s, 67f * s, 62f * s, 72f * s, 62f * s)
                cubicTo(77f * s, 62f * s, 81f * s, 66f * s, 83f * s, 75f * s)
                close()
            }
            drawPath(leftBody, color = color)
            drawPath(rightBody, color = color.copy(alpha = 0.72f))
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
            val shield = Path().apply {
                moveTo(60f * s, 35f * s)
                lineTo(80f * s, 43f * s)
                lineTo(80f * s, 60f * s)
                cubicTo(80f * s, 72f * s, 71f * s, 80f * s, 60f * s, 85f * s)
                cubicTo(49f * s, 80f * s, 40f * s, 72f * s, 40f * s, 60f * s)
                lineTo(40f * s, 43f * s)
                close()
            }
            drawPath(shield, color = color)
            val check = Path().apply {
                moveTo(51f * s, 59f * s)
                lineTo(57.5f * s, 65.5f * s)
                lineTo(70f * s, 53f * s)
            }
            drawPath(check, color = cutoutColor, style = Stroke(width = 5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        "crown" -> {
            val crown = Path().apply {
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
            val eye = Path().apply {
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
            val tail = Path().apply {
                moveTo(47f * s, 71f * s)
                lineTo(43f * s, 82f * s)
                lineTo(58f * s, 71f * s)
                close()
            }
            drawPath(tail, color = color)
            drawCircle(cutoutColor, 3.2f * s, Offset(50f * s, 55f * s))
            drawCircle(cutoutColor, 3.2f * s, Offset(60f * s, 55f * s))
            drawCircle(cutoutColor, 3.2f * s, Offset(70f * s, 55f * s))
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
            val h = Path().apply {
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
            drawCircle(cutoutColor, 9f * s, Offset(60f * s, 60f * s))
            drawCircle(color, 5f * s, Offset(60f * s, 60f * s))
        }
        "trend" -> {
            val line = Path().apply {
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
            val diamond = Path().apply {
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
            val body = Path().apply {
                moveTo(41f * s, 78f * s)
                cubicTo(43f * s, 65f * s, 50f * s, 60f * s, 60f * s, 60f * s)
                cubicTo(70f * s, 60f * s, 77f * s, 65f * s, 79f * s, 78f * s)
                close()
            }
            drawPath(body, color = color)
        }
        "viral" -> {
            val sp = Path().apply {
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
            // Crisp 5-point star / spark default
            val star = Path().apply {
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
