package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kruz.app.ui.theme.KruzPalette
import dev.chrisbanes.haze.HazeDefaults
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild

/** Implicit HazeState provided by scrollable screens (feeds, Profile, etc.) to floating glass chrome. */
val LocalKruzHazeState = compositionLocalOf<HazeState?> { null }

/** Implicit toggle to disable GPU RenderEffect blur under Robolectric tests while preserving tint fallback. */
val LocalKruzBlurEnabled = compositionLocalOf { true }

/**
 * Calibrated frosted-glass HazeStyle for Kruz's bottom navigation bar and mini players
 * (real-time backdrop blur + micro-grain + tinted frost).
 */
fun kruzFrostedGlassStyle(
    palette: KruzPalette,
    forceDark: Boolean = false,
): HazeStyle {
    return if (forceDark || palette.isDark) {
        val base = if (forceDark) Color(0xFF0A0A0D) else palette.bgCanvas
        HazeStyle(
            backgroundColor = base,
            tints = listOf(
                HazeTint(color = Color(0xFFB4B4C2).copy(alpha = 0.10f), blendMode = BlendMode.Overlay),
                HazeTint(color = base.copy(alpha = 0.62f)),
            ),
            blurRadius = 26.dp,
            noiseFactor = 0.12f,
            fallbackTint = HazeTint(color = base.copy(alpha = 0.94f)),
        )
    } else {
        val base = palette.bgCanvas
        HazeStyle(
            backgroundColor = base,
            tints = listOf(
                HazeTint(color = Color.White.copy(alpha = 0.36f), blendMode = BlendMode.SrcOver),
                HazeTint(color = base.copy(alpha = 0.62f)),
            ),
            blurRadius = 26.dp,
            noiseFactor = 0.10f,
            fallbackTint = HazeTint(color = base.copy(alpha = 0.95f)),
        )
    }
}

/** Progressive frosted-glass style used on the top status-bar veil when scrolling. */
fun kruzScrolledStatusGlassStyle(palette: KruzPalette): HazeStyle {
    return if (palette.isDark) {
        HazeStyle(
            backgroundColor = palette.bgCanvas,
            tints = listOf(
                HazeTint(color = Color(0xFFA8A8B6).copy(alpha = 0.12f), blendMode = BlendMode.Overlay),
                HazeTint(color = palette.bgCanvas.copy(alpha = 0.54f)),
            ),
            blurRadius = 24.dp,
            noiseFactor = 0.14f,
            fallbackTint = HazeTint(color = palette.bgCanvas.copy(alpha = 0.90f)),
        )
    } else {
        HazeStyle(
            backgroundColor = palette.bgCanvas,
            tints = listOf(
                HazeTint(color = Color.White.copy(alpha = 0.36f), blendMode = BlendMode.SrcOver),
                HazeTint(color = palette.bgCanvas.copy(alpha = 0.56f)),
            ),
            blurRadius = 24.dp,
            noiseFactor = 0.10f,
            fallbackTint = HazeTint(color = palette.bgCanvas.copy(alpha = 0.92f)),
        )
    }
}

fun kruzGlassEdgeColor(
    palette: KruzPalette,
    forceDark: Boolean = false,
): Color = if (forceDark || palette.isDark) {
    Color.White.copy(alpha = 0.09f)
} else {
    Color.Black.copy(alpha = 0.08f)
}

fun kruzGlassButtonBg(palette: KruzPalette): Color = if (palette.isDark) {
    Color.White.copy(alpha = 0.10f)
} else {
    Color.Black.copy(alpha = 0.06f)
}

fun kruzGlassButtonBorder(palette: KruzPalette): Color = if (palette.isDark) {
    Color.White.copy(alpha = 0.08f)
} else {
    Color.Black.copy(alpha = 0.06f)
}

/**
 * Applies a real-time frosted-glass backdrop surface when [hazeState] is provided,
 * falling back cleanly to the opaque canvas color on non-floating layouts.
 */
fun Modifier.kruzFrostedSurface(
    hazeState: HazeState?,
    palette: KruzPalette,
    forceDark: Boolean = false,
    blurEnabled: Boolean = true,
    effectAlpha: (() -> Float)? = null,
): Modifier {
    if (hazeState == null) {
        val base = if (forceDark) Color(0xFF0A0A0D) else palette.bgCanvas
        return this.background(base)
    }
    val style = kruzFrostedGlassStyle(palette, forceDark)
    val canBlur = blurEnabled && HazeDefaults.blurEnabled()
    return this.hazeChild(
        state = hazeState,
        style = style,
    ) {
        this.blurEnabled = canBlur
        if (effectAlpha != null) {
            this.alpha = effectAlpha().coerceIn(0f, 1f)
        }
    }
}

/**
 * Progressive top frosted-glass status veil that blurs scrolled feed cards beneath the clock
 * and fades seamlessly into the content without a hard horizontal border.
 */
fun Modifier.kruzFrostedStatusBar(
    hazeState: HazeState?,
    palette: KruzPalette,
    blurEnabled: Boolean = true,
    effectAlpha: (() -> Float)? = null,
): Modifier {
    if (hazeState == null) return this.background(palette.bgCanvas)
    val style = kruzScrolledStatusGlassStyle(palette)
    val canBlur = blurEnabled && HazeDefaults.blurEnabled()
    return this.hazeChild(
        state = hazeState,
        style = style,
    ) {
        this.blurEnabled = canBlur
        this.progressive = HazeProgressive.verticalGradient(
            startIntensity = 1f,
            endIntensity = 0f,
            preferPerformance = true,
        )
        if (effectAlpha != null) {
            this.alpha = effectAlpha().coerceIn(0f, 1f)
        }
    }
}
