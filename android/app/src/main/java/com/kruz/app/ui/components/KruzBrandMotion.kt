package com.kruz.app.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

val KruzBrandOrange = Color(0xFFFF4F04)

/** Cached exact rounded-triangle path matching uploaded 1080×1080 Kruz logo (normalized 0..100 space). */
internal val CACHED_KRUZ_TRIANGLE_PATH: Path by lazy {
    Path().apply {
        moveTo(44.8f, 18.8f)
        quadraticTo(50.0f, 10.0f, 55.2f, 18.8f)
        lineTo(89.2f, 78.6f)
        quadraticTo(94.2f, 87.3f, 84.2f, 87.3f)
        lineTo(15.8f, 87.3f)
        quadraticTo(5.8f, 87.3f, 10.8f, 78.6f)
        close()
    }
}

/** Crisp static or eye-animated Kruz `#FF4F04` rounded-triangle mascot mark. */
@Composable
fun KruzLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    eyeOffsetX: Float = 0f,
    eyeOffsetY: Float = 0f,
    eyeBlinkScaleY: Float = 1f,
    tint: Color = KruzBrandOrange,
) {
    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 100f
        val sy = this.size.height / 100f
        scale(sx, sy, pivot = Offset.Zero) {
            drawPath(CACHED_KRUZ_TRIANGLE_PATH, color = tint)
            val blink = eyeBlinkScaleY.coerceIn(0.08f, 1f)
            // Left slanted pill eye (+23 deg)
            translate(left = eyeOffsetX, top = eyeOffsetY) {
                rotate(degrees = 23f, pivot = Offset(42.2f, 43.2f)) {
                    scale(scaleX = 1f, scaleY = blink, pivot = Offset(42.2f, 43.2f)) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(39.4f, 36.8f),
                            size = Size(5.6f, 12.8f),
                            cornerRadius = CornerRadius(2.8f, 2.8f),
                        )
                    }
                }
                // Right slanted pill eye (-23 deg)
                rotate(degrees = -23f, pivot = Offset(57.8f, 43.2f)) {
                    scale(scaleX = 1f, scaleY = blink, pivot = Offset(57.8f, 43.2f)) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(55.0f, 36.8f),
                            size = Size(5.6f, 12.8f),
                            cornerRadius = CornerRadius(2.8f, 2.8f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Theme-matched circular badge housing the tapered 14-segment comet ring orbiting the Kruz logo.
 * Background follows active mode (Dark #000000 / Dim #12151C / Light #FFFFFF) with crisp hairline ring.
 */
@Composable
fun KruzTaperedRingLoader(
    modifier: Modifier = Modifier,
    size: Dp = 54.dp,
    pullProgress: Float? = null, // null = continuous spin; 0..1 = finger-mapped pull arc
    animate: Boolean = true,
) {
    val p = LocalKruzPalette.current
    val trackColor = if (p.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFF14151A).copy(alpha = 0.09f)

    val phaseState = if (animate && pullProgress == null) {
        val transition = rememberInfiniteTransition(label = "kruzComet")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1150, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "cometPhase",
        )
    } else {
        remember { mutableFloatStateOf(0.18f) }
    }

    val phase = phaseState.value
    val headDeg = (phase * 360f) + (sin(phase * 2.0 * PI).toFloat() * 26f) - 90f
    val spanDeg = 110f + (sin(phase * 2.0 * PI).toFloat() * 52f)
    val eyeRad = Math.toRadians(headDeg.toDouble())
    val ex = if (pullProgress == null) (cos(eyeRad) * 4.4).toFloat() else 0f
    val ey = if (pullProgress == null) (sin(eyeRad) * 3.1).toFloat() else (1f - pullProgress) * 3.5f
    val blink = if (animate && pullProgress == null && phase > 0.90f && phase < 0.96f) 0.14f else 1f

    Box(
        modifier = modifier
            .size(size)
            .shadow(elevation = 6.dp, shape = CircleShape, clip = false)
            .background(p.bgSubtle, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeBase = (this.size.minDimension * 0.062f).coerceAtLeast(2.4f)
            val maxStroke = strokeBase * 1.12f
            val inset = maxStroke * 0.5f
            val arcSize = Size(this.size.width - inset * 2f, this.size.height - inset * 2f)
            val tl = Offset(inset, inset)

            // Subtle track circle flush on perimeter
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = tl,
                size = arcSize,
                style = Stroke(width = strokeBase * 0.92f, cap = StrokeCap.Round),
            )

            if (pullProgress != null) {
                val sweep = (pullProgress.coerceIn(0f, 1f)) * 360f
                if (sweep > 1f) {
                    drawArc(
                        color = KruzBrandOrange,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = tl,
                        size = arcSize,
                        style = Stroke(width = maxStroke, cap = StrokeCap.Round),
                    )
                }
            } else {
                val segs = 14
                val step = spanDeg / segs
                for (i in 0 until segs) {
                    val frac = (i + 1).toFloat() / segs
                    val segStart = headDeg - spanDeg + i * step
                    drawArc(
                        color = KruzBrandOrange.copy(alpha = frac.pow(1.5f)),
                        startAngle = segStart,
                        sweepAngle = step + 1.2f,
                        useCenter = false,
                        topLeft = tl,
                        size = arcSize,
                        style = Stroke(
                            width = strokeBase * (0.62f + frac * 0.50f),
                            cap = StrokeCap.Round,
                        ),
                    )
                }
            }
        }

        KruzLogoMark(
            size = size * 0.48f,
            eyeOffsetX = ex,
            eyeOffsetY = ey,
            eyeBlinkScaleY = blink,
        )
    }
}

/**
 * Overlaid background-less Reddit-style Pull-to-Refresh container.
 * Feed stays LOCKED in place — zero gap pushed above the feed; the transparent tapered
 * comet ring drops cleanly over the top center of the feed card.
 */
@Composable
fun KruzPullToRefreshOverlay(
    topOffsetDp: Dp,
    onRefresh: () -> Unit,
    previewActive: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { 64.dp.toPx() }
    val dropPx = with(density) { 30.dp.toPx() }

    var pullRaw by remember { mutableFloatStateOf(if (previewActive) thresholdPx * 1.08f else 0f) }
    var isRefreshing by remember { mutableStateOf(previewActive) }
    var atTop by remember { mutableStateOf(true) }

    val progress = (1f - exp(-pullRaw.coerceAtLeast(0f) / (thresholdPx * 1.35f))).coerceIn(0f, 1.1f)
    val clampedProg = progress.coerceIn(0f, 1f)

    val connection = remember(thresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && !isRefreshing && pullRaw > 0f && available.y < 0f) {
                    val consumed = available.y.coerceAtLeast(-pullRaw)
                    pullRaw = (pullRaw + consumed).coerceAtLeast(0f)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                atTop = consumed.y >= 0f && available.y >= 0f
                if (source == NestedScrollSource.UserInput && !isRefreshing && available.y > 0f && atTop) {
                    pullRaw = (pullRaw + available.y * 0.58f).coerceAtMost(thresholdPx * 2.4f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!isRefreshing && pullRaw > 0f) {
                    if (clampedProg >= 0.78f) {
                        isRefreshing = true
                        onRefresh()
                        scope.launch {
                            delay(1500)
                            isRefreshing = false
                            pullRaw = 0f
                        }
                    } else {
                        pullRaw = 0f
                    }
                    return Velocity(0f, available.y)
                }
                return Velocity.Zero
            }
        }
    }

    val showIndicator = isRefreshing || pullRaw > 2f
    val displayScale = if (isRefreshing) 1f else (0.76f + 0.24f * clampedProg)
    val displayY = if (isRefreshing) 0f else -dropPx * (1f - clampedProg)
    val displayAlpha = if (isRefreshing) 1f else min(1f, clampedProg * 2.1f)

    Box(modifier = modifier.fillMaxSize().nestedScroll(connection)) {
        content()

        if (showIndicator) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topOffsetDp + 16.dp)
                    .graphicsLayer {
                        translationY = displayY
                        scaleX = displayScale
                        scaleY = displayScale
                        alpha = displayAlpha
                    },
                contentAlignment = Alignment.Center,
            ) {
                KruzTaperedRingLoader(
                    size = 50.dp,
                    pullProgress = if (isRefreshing) null else clampedProg,
                    animate = !previewActive,
                )
            }
        }
    }
}

/**
 * Crisp 1.05s Kruz mascot splash transition: scale settle, playful eye glance, natural blink, and smooth exit fade.
 * Plays cleanly on cold launch and after signup onboarding with zero container box.
 */
@Composable
fun KruzSplashOverlay(
    onFinished: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val progress = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(durationMillis = 1050, easing = LinearEasing))
        onFinished()
    }

    val t = progress.value
    val scaleVal = when {
        t < 0.30f -> {
            val k = FastOutSlowInEasing.transform(t / 0.30f)
            0.84f + k * 0.22f
        }
        t < 0.48f -> {
            val k = FastOutSlowInEasing.transform((t - 0.30f) / 0.18f)
            1.06f - k * 0.06f
        }
        else -> 1f
    }
    val eyeOffsetX = when {
        t < 0.22f -> 0f
        t < 0.42f -> -3.2f * FastOutSlowInEasing.transform((t - 0.22f) / 0.20f)
        t < 0.64f -> -3.2f + 6.4f * FastOutSlowInEasing.transform((t - 0.42f) / 0.22f)
        t < 0.76f -> 3.2f * (1f - FastOutSlowInEasing.transform((t - 0.64f) / 0.12f))
        else -> 0f
    }
    val blink = if (t in 0.74f..0.86f) {
        val phase = (t - 0.74f) / 0.12f
        abs(cos(phase * PI)).toFloat().coerceAtLeast(0.10f)
    } else 1f
    val overlayAlpha = if (t > 0.86f) {
        (1f - ((t - 0.86f) / 0.14f)).coerceIn(0f, 1f)
    } else 1f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha }
            .background(p.bgCanvas)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {},
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = scaleVal
                scaleY = scaleVal
            },
        ) {
            KruzLogoMark(
                size = 86.dp,
                eyeOffsetX = eyeOffsetX,
                eyeBlinkScaleY = blink,
            )
        }
    }
}
