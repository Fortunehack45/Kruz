package com.kruz.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.view.TextureView
import android.view.View
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

data class KruzArLens(
    val id: String,
    val label: String,
    val badge: String,
    val swatchA: Long,
    val swatchB: Long,
    val isAr: Boolean = false,
    val scanlines: Boolean = false,
)

data class FaceAnchorNorm(
    val cx: Float,
    val cy: Float,
    val eyeDist: Float,
    val angleDeg: Float,
    val yawDeg: Float = 0f,
    val smileProb: Float = 0f,
    val faceW: Float = 0.36f,
    val faceH: Float = 0.44f,
    val noseX: Float,
    val noseY: Float,
    val mouthX: Float,
    val mouthY: Float,
    val foreheadY: Float,
    val cheekLX: Float,
    val cheekLY: Float,
    val cheekRX: Float,
    val cheekRY: Float,
    val leftEyeX: Float = cx - eyeDist * 0.5f,
    val leftEyeY: Float = cy,
    val rightEyeX: Float = cx + eyeDist * 0.5f,
    val rightEyeY: Float = cy,
)

val KRUZ_AR_LENSES: List<KruzArLens> = listOf(
    KruzArLens("none", "Natural", "✦", 0xFF2B2F3A, 0xFF181A20),
    KruzArLens("sparkle_blush", "Soft Glam", "✨", 0xFFFF8FAB, 0xFFFFC2D1, isAr = true),
    KruzArLens("y2k_shades", "Chrome Y2K", "🕶️", 0xFF334155, 0xFF0F172A, isAr = true),
    KruzArLens("butterfly_glow", "Monarch", "🦋", 0xFFFF6B35, 0xFF9333EA, isAr = true),
    KruzArLens("heart_eyes", "Heart Eyes", "😍", 0xFFFF4D6D, 0xFFC9184A, isAr = true),
    KruzArLens("angel_halo", "Golden Halo", "😇", 0xFFFDE047, 0xFFF59E0B, isAr = true),
    KruzArLens("royal_crown", "Crown", "👑", 0xFFFACC15, 0xFFEA580C, isAr = true),
    KruzArLens("cat_glam", "Velvet Cat", "🐱", 0xFF52525B, 0xFFF472B6, isAr = true),
    KruzArLens("puppy", "Puppy", "🐶", 0xFFB45309, 0xFF713F12, isAr = true),
    KruzArLens("cyber_visor", "Cyber Visor", "⚡", 0xFF06B6D4, 0xFFA855F7, isAr = true),
    KruzArLens("kruz_flame", "Kruz Aura", "🔥", 0xFFFF8A00, 0xFFFF4F04, isAr = true),
    KruzArLens("golden_hour", "Golden Hour", "🌅", 0xFFF59E0B, 0xFFB45309),
    KruzArLens("editorial_bw", "Noir B&W", "◐", 0xFFD4D4D8, 0xFF18181B),
    KruzArLens("lagos_neon", "Lagos Neon", "🌃", 0xFFEC4899, 0xFF3B82F6),
    KruzArLens("soft_glow", "Soft Glow", "🌸", 0xFFFBCFE8, 0xFFE9D5FF),
    KruzArLens("digicam_2005", "Digicam 05", "📷", 0xFF38BDF8, 0xFF1E3A8A),
    KruzArLens("vhs_90s", "90s VHS", "📼", 0xFF14B8A6, 0xFF1E293B, scanlines = true),
)

/** Real GPU ColorMatrix grades applied directly to the live TextureView AND baked into captured JPEGs. */
fun buildColorMatrixForLens(lensId: String): ColorMatrix? = when (lensId) {
    "editorial_bw" -> ColorMatrix().apply {
        setSaturation(0f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.28f, 0f, 0f, 0f, -24f,
                    0f, 1.28f, 0f, 0f, -24f,
                    0f, 0f, 1.28f, 0f, -24f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    "golden_hour" -> ColorMatrix().apply {
        setSaturation(1.22f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.14f, 0f, 0f, 0f, 12f,
                    0f, 1.04f, 0f, 0f, 5f,
                    0f, 0f, 0.80f, 0f, -8f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    "lagos_neon" -> ColorMatrix().apply {
        setSaturation(1.36f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.14f, 0f, 0.06f, 0f, -4f,
                    0f, 0.94f, 0.04f, 0f, -4f,
                    0.08f, 0f, 1.24f, 0f, 10f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    "vhs_90s" -> ColorMatrix().apply {
        setSaturation(0.76f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    0.92f, 0.06f, 0f, 0f, 16f,
                    0.04f, 0.98f, 0.04f, 0f, 18f,
                    0f, 0.06f, 0.84f, 0f, 14f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    "soft_glow", "sparkle_blush", "angel_halo" -> ColorMatrix().apply {
        setSaturation(1.08f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.05f, 0f, 0.02f, 0f, 10f,
                    0f, 1.02f, 0.01f, 0f, 8f,
                    0.02f, 0f, 1.04f, 0f, 10f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    "digicam_2005" -> ColorMatrix().apply {
        setSaturation(1.18f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    0.94f, 0f, 0f, 0f, -4f,
                    0f, 1.05f, 0f, 0f, 2f,
                    0f, 0.04f, 1.16f, 0f, 8f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    "y2k_shades", "cyber_visor" -> ColorMatrix().apply {
        setSaturation(1.15f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.04f, 0f, 0.04f, 0f, -2f,
                    0f, 0.99f, 0.03f, 0f, -1f,
                    0.06f, 0f, 1.12f, 0f, 6f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    "kruz_flame", "heart_eyes" -> ColorMatrix().apply {
        setSaturation(1.16f)
        postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.09f, 0f, 0f, 0f, 6f,
                    0f, 1.01f, 0f, 0f, 1f,
                    0f, 0f, 0.96f, 0f, -2f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
    }
    else -> null
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

/** Adaptive velocity-aware smoothing (steady when still, zero-lag snap when moving head fast). */
private fun smoothAnchor(prev: FaceAnchorNorm?, next: FaceAnchorNorm): FaceAnchorNorm {
    if (prev == null) return next
    val delta = hypot((next.cx - prev.cx).toDouble(), (next.cy - prev.cy).toDouble()).toFloat()
    val t = when {
        delta > 0.06f -> 0.85f
        delta > 0.025f -> 0.68f
        else -> 0.42f
    }
    var da = next.angleDeg - prev.angleDeg
    while (da > 180f) da -= 360f
    while (da < -180f) da += 360f
    return FaceAnchorNorm(
        cx = lerpF(prev.cx, next.cx, t),
        cy = lerpF(prev.cy, next.cy, t),
        eyeDist = lerpF(prev.eyeDist, next.eyeDist, t),
        angleDeg = prev.angleDeg + da * t,
        yawDeg = lerpF(prev.yawDeg, next.yawDeg, t),
        smileProb = lerpF(prev.smileProb, next.smileProb, 0.45f),
        faceW = lerpF(prev.faceW, next.faceW, t),
        faceH = lerpF(prev.faceH, next.faceH, t),
        noseX = lerpF(prev.noseX, next.noseX, t),
        noseY = lerpF(prev.noseY, next.noseY, t),
        mouthX = lerpF(prev.mouthX, next.mouthX, t),
        mouthY = lerpF(prev.mouthY, next.mouthY, t),
        foreheadY = lerpF(prev.foreheadY, next.foreheadY, t),
        cheekLX = lerpF(prev.cheekLX, next.cheekLX, t),
        cheekLY = lerpF(prev.cheekLY, next.cheekLY, t),
        cheekRX = lerpF(prev.cheekRX, next.cheekRX, t),
        cheekRY = lerpF(prev.cheekRY, next.cheekRY, t),
        leftEyeX = lerpF(prev.leftEyeX, next.leftEyeX, t),
        leftEyeY = lerpF(prev.leftEyeY, next.leftEyeY, t),
        rightEyeX = lerpF(prev.rightEyeX, next.rightEyeX, t),
        rightEyeY = lerpF(prev.rightEyeY, next.rightEyeY, t),
    )
}

/** Captures an aspect-ratio-matched frame from TextureView matching the exact screen preview coordinates (zero landmark drift). */
private fun captureDetectionFrame(tv: TextureView): Bitmap? {
    if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return null
    val fullW = tv.width
    val fullH = tv.height
    val detW = 280
    val detH = ((detW.toFloat() * fullH.toFloat()) / fullW.toFloat()).toInt().coerceIn(240, 640)
    val raw = runCatching { tv.getBitmap(detW, detH) }.getOrNull() ?: return null
    return runCatching {
        val m = android.graphics.Matrix()
        tv.getTransform(m)
        if (m.isIdentity) return raw
        val sx = detW.toFloat() / fullW.toFloat()
        val sy = detH.toFloat() / fullH.toFloat()
        val scaled = android.graphics.Matrix(m)
        scaled.postScale(sx, sy)
        scaled.preScale(1f / sx, 1f / sy)
        val out = Bitmap.createBitmap(detW, detH, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(out).drawBitmap(raw, scaled, Paint(Paint.FILTER_BITMAP_FLAG))
        if (out != raw) raw.recycle()
        out
    }.getOrDefault(raw)
}

private fun starPathAndroid(cx: Float, cy: Float, rOuter: Float, rInner: Float): Path = Path().apply {
    moveTo(cx, cy - rOuter)
    lineTo(cx + rInner, cy - rInner)
    lineTo(cx + rOuter, cy)
    lineTo(cx + rInner, cy + rInner)
    lineTo(cx, cy + rOuter)
    lineTo(cx - rInner, cy + rInner)
    lineTo(cx - rOuter, cy)
    lineTo(cx - rInner, cy - rInner)
    close()
}

private fun starPathCompose(cx: Float, cy: Float, rOuter: Float, rInner: Float): androidx.compose.ui.graphics.Path =
    androidx.compose.ui.graphics.Path().apply {
        moveTo(cx, cy - rOuter)
        lineTo(cx + rInner, cy - rInner)
        lineTo(cx + rOuter, cy)
        lineTo(cx + rInner, cy + rInner)
        lineTo(cx, cy + rOuter)
        lineTo(cx - rInner, cy + rInner)
        lineTo(cx - rOuter, cy)
        lineTo(cx - rInner, cy - rInner)
        close()
    }

private fun heartPathCompose(cx: Float, cy: Float, s: Float): androidx.compose.ui.graphics.Path =
    androidx.compose.ui.graphics.Path().apply {
        moveTo(cx, cy + s * 0.65f)
        cubicTo(cx - s * 1.1f, cy + s * 0.05f, cx - s * 0.95f, cy - s * 0.78f, cx, cy - s * 0.25f)
        cubicTo(cx + s * 0.95f, cy - s * 0.78f, cx + s * 1.1f, cy + s * 0.05f, cx, cy + s * 0.65f)
        close()
    }

private fun heartPathAndroid(cx: Float, cy: Float, s: Float): Path = Path().apply {
    moveTo(cx, cy + s * 0.65f)
    cubicTo(cx - s * 1.1f, cy + s * 0.05f, cx - s * 0.95f, cy - s * 0.78f, cx, cy - s * 0.25f)
    cubicTo(cx + s * 0.95f, cy - s * 0.78f, cx + s * 1.1f, cy + s * 0.05f, cx, cy + s * 0.65f)
    close()
}

private fun bakeLensOntoBitmap(source: Bitmap, lens: KruzArLens, anchor: FaceAnchorNorm?): Bitmap {
    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val w = out.width.toFloat()
    val h = out.height.toFloat()

    val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val cm = buildColorMatrixForLens(lens.id)
    if (cm != null) basePaint.colorFilter = ColorMatrixColorFilter(cm)
    canvas.drawBitmap(source, 0f, 0f, basePaint)

    if (lens.scanlines) {
        val slPaint = Paint().apply { color = 0x18000000; strokeWidth = 2f }
        var y = 0f
        while (y < h) {
            canvas.drawLine(0f, y, w, y, slPaint)
            y += 7f
        }
    }

    if (!lens.isAr || anchor == null) return out

    val cx = anchor.cx * w
    val cy = anchor.cy * h
    val ed = (anchor.eyeDist * w).coerceAtLeast(28f)
    val yawScale = abs(cos(anchor.yawDeg * PI / 180.0)).toFloat().coerceIn(0.64f, 1f)
    val noseDx = (anchor.noseX - anchor.cx) * w
    val noseDy = (anchor.noseY - anchor.cy) * h
    val mouthDy = (anchor.mouthY - anchor.cy) * h
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(anchor.angleDeg)
    canvas.scale(yawScale, 1f)
    when (lens.id) {
        "y2k_shades" -> {
            val lLens = Path().apply {
                moveTo(-ed * 0.98f, -ed * 0.14f)
                cubicTo(-ed * 0.92f, -ed * 0.36f, -ed * 0.28f, -ed * 0.36f, -ed * 0.08f, -ed * 0.12f)
                cubicTo(-ed * 0.08f, ed * 0.14f, -ed * 0.28f, ed * 0.28f, -ed * 0.56f, ed * 0.25f)
                cubicTo(-ed * 0.85f, ed * 0.22f, -ed * 0.98f, ed * 0.06f, -ed * 0.98f, -ed * 0.14f)
                close()
            }
            val rLens = Path().apply {
                moveTo(ed * 0.98f, -ed * 0.14f)
                cubicTo(ed * 0.92f, -ed * 0.36f, ed * 0.28f, -ed * 0.36f, ed * 0.08f, -ed * 0.12f)
                cubicTo(ed * 0.08f, ed * 0.14f, ed * 0.28f, ed * 0.28f, ed * 0.56f, ed * 0.25f)
                cubicTo(ed * 0.85f, ed * 0.22f, ed * 0.98f, ed * 0.06f, ed * 0.98f, -ed * 0.14f)
                close()
            }
            paint.shader = LinearGradient(0f, -ed * 0.35f, 0f, ed * 0.26f, intArrayOf(0xF01E293B.toInt(), 0xF507070B.toInt(), 0xEB312E81.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(lLens, paint)
            canvas.drawPath(rLens, paint)
            paint.shader = null
            val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x52FFFFFF; strokeWidth = ed * 0.085f; strokeCap = Paint.Cap.ROUND }
            canvas.drawLine(-ed * 0.72f, -ed * 0.2f, -ed * 0.48f, ed * 0.16f, shine)
            canvas.drawLine(ed * 0.26f, -ed * 0.2f, ed * 0.5f, ed * 0.16f, shine)
            val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (ed * 0.055f).coerceAtLeast(3.5f)
                strokeJoin = Paint.Join.ROUND
                shader = LinearGradient(-ed, -ed * 0.3f, ed, ed * 0.3f, intArrayOf(0xFFFFFFFF.toInt(), 0xFF94A3B8.toInt(), 0xFFFFFFFF.toInt(), 0xFF64748B.toInt()), null, Shader.TileMode.CLAMP)
            }
            canvas.drawPath(lLens, rim)
            canvas.drawPath(rLens, rim)
            canvas.drawPath(Path().apply { moveTo(-ed * 0.1f, -ed * 0.12f); quadTo(0f, -ed * 0.22f, ed * 0.1f, -ed * 0.12f) }, rim)
        }
        "cyber_visor" -> {
            val visor = Path().apply {
                moveTo(-ed * 1.04f, -ed * 0.18f); lineTo(-ed * 0.85f, -ed * 0.32f); lineTo(ed * 0.85f, -ed * 0.32f)
                lineTo(ed * 1.04f, -ed * 0.18f); lineTo(ed * 0.94f, ed * 0.2f); lineTo(ed * 0.28f, ed * 0.25f)
                quadTo(0f, ed * 0.05f, -ed * 0.28f, ed * 0.25f); lineTo(-ed * 0.94f, ed * 0.2f); close()
            }
            paint.shader = LinearGradient(-ed, -ed * 0.25f, ed, ed * 0.25f, intArrayOf(0xAA06B6D4.toInt(), 0xAAA855F7.toInt(), 0xAAEC4899.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(visor, paint)
            paint.shader = null
            canvas.drawPath(visor, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = (ed * 0.042f).coerceAtLeast(2.5f); color = 0xEEFFFFFF.toInt() })
        }
        "sparkle_blush" -> {
            val bRad = ed * 0.38f
            for (sx in listOf(-ed * 0.56f, ed * 0.56f)) {
                paint.shader = RadialGradient(sx, noseDy * 0.9f, bRad, intArrayOf(0x99FF6B8B.toInt(), 0x44FF8FA3.toInt(), 0x00FF8FA3), null, Shader.TileMode.CLAMP)
                canvas.drawCircle(sx, noseDy * 0.9f, bRad, paint)
            }
            paint.shader = null
            paint.color = 0x886B4226.toInt()
            listOf(-0.24f to 0.24f, -0.14f to 0.19f, -0.34f to 0.28f, 0.16f to 0.2f, 0.28f to 0.24f, 0.38f to 0.29f).forEach { (fx, fy) ->
                canvas.drawCircle(ed * fx, ed * fy, ed * 0.017f, paint)
            }
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawPath(starPathAndroid(-ed * 0.72f, ed * 0.05f, ed * 0.16f, ed * 0.036f), paint)
            paint.color = 0xEEFEF08A.toInt()
            canvas.drawPath(starPathAndroid(ed * 0.68f, ed * 0.01f, ed * 0.13f, ed * 0.03f), paint)
        }
        "heart_eyes" -> {
            paint.shader = LinearGradient(0f, -ed * 0.25f, 0f, ed * 0.25f, intArrayOf(0xFFFF4D6D.toInt(), 0xFFC9184A.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(heartPathAndroid(-ed * 0.5f, 0f, ed * 0.29f), paint)
            canvas.drawPath(heartPathAndroid(ed * 0.5f, 0f, ed * 0.29f), paint)
            paint.shader = null
            paint.color = 0xBBFFFFFF.toInt()
            canvas.drawCircle(-ed * 0.58f, -ed * 0.08f, ed * 0.045f, paint)
            canvas.drawCircle(ed * 0.42f, -ed * 0.08f, ed * 0.045f, paint)
        }
        "royal_crown" -> {
            val cyTop = -ed * 1.15f
            val crown = Path().apply {
                moveTo(-ed * 0.72f, cyTop)
                lineTo(-ed * 0.84f, cyTop - ed * 0.62f)
                lineTo(-ed * 0.36f, cyTop - ed * 0.28f)
                lineTo(0f, cyTop - ed * 0.78f)
                lineTo(ed * 0.36f, cyTop - ed * 0.28f)
                lineTo(ed * 0.84f, cyTop - ed * 0.62f)
                lineTo(ed * 0.72f, cyTop)
                close()
            }
            paint.shader = LinearGradient(0f, cyTop - ed * 0.78f, 0f, cyTop, intArrayOf(0xFFFEF08A.toInt(), 0xFFFACC15.toInt(), 0xFFEA580C.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(crown, paint)
            paint.shader = null
            canvas.drawPath(crown, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ed * 0.035f; color = 0xFFFFFFFF.toInt() })
            paint.color = 0xFFFF2D55.toInt()
            canvas.drawCircle(0f, cyTop - ed * 0.16f, ed * 0.075f, paint)
        }
        "cat_glam" -> {
            for (side in listOf(-1f, 1f)) {
                val ear = Path().apply {
                    moveTo(side * ed * 0.38f, -ed * 0.96f)
                    quadTo(side * ed * 0.62f, -ed * 1.78f, side * ed * 0.82f, -ed * 1.66f)
                    quadTo(side * ed * 1.06f, -ed * 1.38f, side * ed * 1.06f, -ed * 0.82f)
                    close()
                }
                paint.shader = LinearGradient(0f, -ed * 1.7f, 0f, -ed * 0.85f, intArrayOf(0xFF3F3F46.toInt(), 0xFF18181B.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(ear, paint)
                val inner = Path().apply {
                    moveTo(side * ed * 0.52f, -ed * 0.98f)
                    quadTo(side * ed * 0.68f, -ed * 1.48f, side * ed * 0.8f, -ed * 1.42f)
                    quadTo(side * ed * 0.94f, -ed * 1.2f, side * ed * 0.94f, -ed * 0.9f)
                    close()
                }
                paint.shader = LinearGradient(0f, -ed * 1.45f, 0f, -ed * 0.9f, intArrayOf(0xEEFBCFE8.toInt(), 0xCCF472B6.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(inner, paint)
            }
            paint.shader = null
            val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = (ed * 0.024f).coerceAtLeast(2f); color = 0xCCFFFFFF.toInt(); strokeCap = Paint.Cap.ROUND }
            for (side in listOf(-1f, 1f)) {
                canvas.drawLine(noseDx + side * ed * 0.28f, noseDy + 2f, noseDx + side * ed * 0.94f, noseDy - ed * 0.08f, wp)
                canvas.drawLine(noseDx + side * ed * 0.30f, noseDy + ed * 0.1f, noseDx + side * ed * 1.0f, noseDy + ed * 0.14f, wp)
            }
            paint.color = 0xFFF472B6.toInt()
            canvas.drawOval(RectF(noseDx - ed * 0.13f, noseDy - ed * 0.06f, noseDx + ed * 0.13f, noseDy + ed * 0.08f), paint)
        }
        "puppy" -> {
            for (side in listOf(-1f, 1f)) {
                val ear = Path().apply {
                    moveTo(side * ed * 0.66f, -ed * 1.08f)
                    cubicTo(side * ed * 1.24f, -ed * 1.18f, side * ed * 1.38f, -ed * 0.56f, side * ed * 1.06f, -ed * 0.14f)
                    cubicTo(side * ed * 0.88f, -ed * 0.02f, side * ed * 0.68f, -ed * 0.24f, side * ed * 0.7f, -ed * 0.62f)
                    close()
                }
                paint.shader = LinearGradient(0f, -ed * 1.1f, 0f, -ed * 0.12f, intArrayOf(0xFFA16207.toInt(), 0xFF713F12.toInt(), 0xFF422006.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(ear, paint)
            }
            paint.shader = null
            paint.color = 0xFF1C1410.toInt()
            canvas.drawOval(RectF(noseDx - ed * 0.2f, noseDy - ed * 0.11f, noseDx + ed * 0.2f, noseDy + ed * 0.13f), paint)
            paint.color = 0x88FFFFFF.toInt()
            canvas.drawOval(RectF(noseDx - ed * 0.11f, noseDy - ed * 0.07f, noseDx + ed * 0.02f, noseDy), paint)
            val tongueLen = ed * (0.28f + anchor.smileProb * 0.16f)
            val tongue = Path().apply {
                moveTo(-ed * 0.14f, mouthDy - ed * 0.02f)
                cubicTo(-ed * 0.17f, mouthDy + tongueLen, ed * 0.17f, mouthDy + tongueLen, ed * 0.14f, mouthDy - ed * 0.02f)
                close()
            }
            paint.shader = LinearGradient(0f, mouthDy, 0f, mouthDy + tongueLen, intArrayOf(0xFFFB7185.toInt(), 0xFFF43F5E.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(tongue, paint)
        }
        "kruz_flame" -> {
            for ((ox, sc) in listOf(-0.56f to 0.78f, 0f to 1.08f, 0.56f to 0.78f)) {
                val fx = ed * ox
                val fy = -ed * 1.08f
                val flame = Path().apply {
                    moveTo(fx - ed * 0.22f * sc, fy)
                    cubicTo(fx - ed * 0.26f * sc, fy - ed * 0.36f * sc, fx - ed * 0.04f * sc, fy - ed * 0.58f * sc, fx, fy - ed * 0.68f * sc)
                    cubicTo(fx + ed * 0.08f * sc, fy - ed * 0.52f * sc, fx + ed * 0.28f * sc, fy - ed * 0.32f * sc, fx + ed * 0.22f * sc, fy)
                    close()
                }
                paint.shader = LinearGradient(fx, fy - ed * 0.68f * sc, fx, fy, intArrayOf(0xEEFEF08A.toInt(), 0xEEFF8A00.toInt(), 0xEEFF4F04.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(flame, paint)
            }
        }
        "angel_halo" -> {
            val oval = RectF(-ed * 0.9f, -ed * 1.56f, ed * 0.9f, -ed * 1.18f)
            canvas.drawOval(oval, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = (ed * 0.2f).coerceAtLeast(10f); color = 0x55FACC15 })
            canvas.drawOval(oval, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = (ed * 0.075f).coerceAtLeast(5f); color = 0xFFFFFCE0.toInt() })
        }
        "butterfly_glow" -> {
            listOf(
                Triple(-0.68f, -1.24f, 1.0f) to 0xE6FF4F04.toInt(),
                Triple(0.70f, -1.16f, 0.92f) to 0xE6C084FC.toInt(),
                Triple(0f, -1.56f, 0.78f) to 0xE6FACC15.toInt(),
            ).forEach { (cfg, col) ->
                val x = ed * cfg.first
                val y = ed * cfg.second
                val s = ed * 0.24f * cfg.third
                paint.color = col
                for (side in listOf(-1f, 1f)) {
                    canvas.drawPath(
                        Path().apply {
                            moveTo(x, y)
                            cubicTo(x + side * s * 1.3f, y - s * 1.2f, x + side * s * 1.7f, y + s * 0.1f, x + side * s * 0.85f, y + s * 0.4f)
                            cubicTo(x + side * s * 1.1f, y + s * 0.9f, x + side * s * 0.4f, y + s * 1.1f, x, y + s * 0.25f)
                            close()
                        },
                        paint,
                    )
                }
                paint.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(x - s * 0.9f, y - s * 0.35f, s * 0.11f, paint)
                canvas.drawCircle(x + s * 0.9f, y - s * 0.35f, s * 0.11f, paint)
            }
        }
        else -> Unit
    }
    canvas.restore()
    return out
}

/**
 * Full-screen Kruz Direct AR Camera with Snapchat-style circular lens carousel,
 * adaptive velocity-smoothed ML Kit landmark tracking, 3D head-yaw foreshortening,
 * live subtle animations (butterfly flutter, twinkling sparkles, flame pulse),
 * real GPU ColorMatrix photographic grades, and baked JPEG capture.
 */
@Composable
fun KruzArCameraSheet(
    initialFrontCamera: Boolean = true,
    onPhotoCaptured: (uri: Uri, filterId: String) -> Unit = { _, _ -> },
    onCaptureFilterSelected: (filterId: String) -> Unit = {},
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    var front by remember { mutableStateOf(initialFrontCamera) }
    var activeLensId by remember { mutableStateOf("none") }
    var textureView by remember { mutableStateOf<TextureView?>(null) }
    var shutterFlash by remember { mutableStateOf(false) }
    var faceAnchor by remember { mutableStateOf<FaceAnchorNorm?>(null) }
    var lastSeenMs by remember { mutableLongStateOf(0L) }
    val controller = remember { KruzCameraController() }
    val activeLens = remember(activeLensId) { KRUZ_AR_LENSES.firstOrNull { it.id == activeLensId } ?: KRUZ_AR_LENSES.first() }

    // Continuous smooth animation phase for AR effects (butterflies, sparkles, flame glow)
    val infinite = rememberInfiniteTransition(label = "kruzArAnim")
    val animPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 2200, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        label = "arPhase",
    )

    val detector = remember {
        val opts = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .enableTracking()
            .setMinFaceSize(0.14f)
            .build()
        FaceDetection.getClient(opts)
    }

    DisposableEffect(detector) {
        onDispose { runCatching { detector.close() } }
    }

    // Apply real GPU ColorMatrix grade directly to live TextureView
    LaunchedEffect(activeLensId, textureView) {
        val tv = textureView ?: return@LaunchedEffect
        val cm = buildColorMatrixForLens(activeLensId)
        val filter = cm?.let { ColorMatrixColorFilter(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { tv.setRenderEffect(filter?.let { RenderEffect.createColorFilterEffect(it) }) }
        } else {
            runCatching {
                if (filter != null) tv.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = filter })
                else tv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            }
        }
    }

    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(140L)
            shutterFlash = false
        }
    }

    // High-accuracy aspect-ratio-matched ML Kit face tracking loop
    LaunchedEffect(activeLensId, front, textureView) {
        if (!activeLens.isAr) {
            faceAnchor = null
            return@LaunchedEffect
        }
        while (true) {
            val tv = textureView
            val bmp = if (tv != null) captureDetectionFrame(tv) else null
            if (bmp != null) {
                val img = InputImage.fromBitmap(bmp, 0)
                val detected = suspendCancellableCoroutine<FaceAnchorNorm?> { cont ->
                    detector.process(img)
                        .addOnSuccessListener { faces ->
                            val f = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                            if (f == null) {
                                cont.resume(null)
                                return@addOnSuccessListener
                            }
                            val w = bmp.width.toFloat().coerceAtLeast(1f)
                            val h = bmp.height.toFloat().coerceAtLeast(1f)
                            val lEye = f.getLandmark(FaceLandmark.LEFT_EYE)?.position
                            val rEye = f.getLandmark(FaceLandmark.RIGHT_EYE)?.position
                            val nose = f.getLandmark(FaceLandmark.NOSE_BASE)?.position
                            val mouth = f.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position
                            val lCheek = f.getLandmark(FaceLandmark.LEFT_CHEEK)?.position
                            val rCheek = f.getLandmark(FaceLandmark.RIGHT_CHEEK)?.position
                            if (lEye != null && rEye != null) {
                                val pA = if (lEye.x <= rEye.x) lEye else rEye
                                val pB = if (lEye.x <= rEye.x) rEye else lEye
                                val ed = hypot((pB.x - pA.x).toDouble(), (pB.y - pA.y).toDouble()).toFloat() / w
                                val ang = (atan2((pB.y - pA.y).toDouble(), (pB.x - pA.x).toDouble()) * 180.0 / PI).toFloat()
                                val cx = ((pA.x + pB.x) * 0.5f) / w
                                val cy = ((pA.y + pB.y) * 0.5f) / h
                                cont.resume(
                                    FaceAnchorNorm(
                                        cx = cx,
                                        cy = cy,
                                        eyeDist = ed.coerceAtLeast(0.08f),
                                        angleDeg = ang,
                                        yawDeg = f.headEulerAngleY,
                                        smileProb = f.smilingProbability?.coerceIn(0f, 1f) ?: 0f,
                                        faceW = (f.boundingBox.width().toFloat() / w).coerceIn(0.14f, 0.9f),
                                        faceH = (f.boundingBox.height().toFloat() / h).coerceIn(0.14f, 0.9f),
                                        noseX = (nose?.x ?: ((pA.x + pB.x) * 0.5f)) / w,
                                        noseY = (nose?.y ?: (cy * h + ed * w * 0.35f)) / h,
                                        mouthX = (mouth?.x ?: ((pA.x + pB.x) * 0.5f)) / w,
                                        mouthY = (mouth?.y ?: (cy * h + ed * w * 0.78f)) / h,
                                        foreheadY = (f.boundingBox.top.toFloat() / h).coerceIn(0f, 1f),
                                        cheekLX = (lCheek?.x ?: pA.x) / w,
                                        cheekLY = (lCheek?.y ?: (pA.y + ed * w * 0.4f)) / h,
                                        cheekRX = (rCheek?.x ?: pB.x) / w,
                                        cheekRY = (rCheek?.y ?: (pB.y + ed * w * 0.4f)) / h,
                                        leftEyeX = pA.x / w,
                                        leftEyeY = pA.y / h,
                                        rightEyeX = pB.x / w,
                                        rightEyeY = pB.y / h,
                                    ),
                                )
                            } else {
                                cont.resume(null)
                            }
                        }
                        .addOnFailureListener { cont.resume(null) }
                }
                bmp.recycle()
                if (detected != null) {
                    faceAnchor = smoothAnchor(faceAnchor, detected)
                    lastSeenMs = System.currentTimeMillis()
                } else if (System.currentTimeMillis() - lastSeenMs > 420L) {
                    faceAnchor = null
                }
            }
            delay(28L)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        KruzLiveCameraView(
            frontCamera = front,
            onTextureViewReady = { textureView = it },
            controller = controller,
            modifier = Modifier.fillMaxSize(),
        )

        if (activeLens.scanlines) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                var y = 0f
                while (y < size.height) {
                    drawLine(Color(0x16000000), Offset(0f, y), Offset(size.width, y), strokeWidth = 2f)
                    y += 8f
                }
            }
        }

        // Animated studio-grade AR vector overlay locked directly to ML Kit face landmarks
        if (activeLens.isAr && faceAnchor != null) {
            val anchor = faceAnchor!!
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = anchor.cx * size.width
                val cy = anchor.cy * size.height
                val ed = (anchor.eyeDist * size.width).coerceAtLeast(32f)
                val yawScale = abs(cos(anchor.yawDeg * PI / 180.0)).toFloat().coerceIn(0.64f, 1f)
                val noseDx = (anchor.noseX - anchor.cx) * size.width
                val noseDy = (anchor.noseY - anchor.cy) * size.height
                val mouthDy = (anchor.mouthY - anchor.cy) * size.height
                val pulse = 0.88f + 0.14f * sin(animPhase)

                withTransform({
                    translate(left = cx, top = cy)
                    rotate(degrees = anchor.angleDeg, pivot = Offset.Zero)
                    scale(scaleX = yawScale, scaleY = 1f, pivot = Offset.Zero)
                }) {
                    when (activeLens.id) {
                        "y2k_shades" -> {
                            val leftLens = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.98f, -ed * 0.14f)
                                cubicTo(-ed * 0.92f, -ed * 0.36f, -ed * 0.28f, -ed * 0.36f, -ed * 0.08f, -ed * 0.12f)
                                cubicTo(-ed * 0.08f, ed * 0.14f, -ed * 0.28f, ed * 0.28f, -ed * 0.56f, ed * 0.25f)
                                cubicTo(-ed * 0.85f, ed * 0.22f, -ed * 0.98f, ed * 0.06f, -ed * 0.98f, -ed * 0.14f)
                                close()
                            }
                            val rightLens = androidx.compose.ui.graphics.Path().apply {
                                moveTo(ed * 0.98f, -ed * 0.14f)
                                cubicTo(ed * 0.92f, -ed * 0.36f, ed * 0.28f, -ed * 0.36f, ed * 0.08f, -ed * 0.12f)
                                cubicTo(ed * 0.08f, ed * 0.14f, ed * 0.28f, ed * 0.28f, ed * 0.56f, ed * 0.25f)
                                cubicTo(ed * 0.85f, ed * 0.22f, ed * 0.98f, ed * 0.06f, ed * 0.98f, -ed * 0.14f)
                                close()
                            }
                            val lensBrush = Brush.verticalGradient(listOf(Color(0xF01E293B), Color(0xF507070B), Color(0xEB312E81)))
                            drawPath(leftLens, brush = lensBrush)
                            drawPath(rightLens, brush = lensBrush)
                            drawLine(Color(0x52FFFFFF), Offset(-ed * 0.72f, -ed * 0.2f), Offset(-ed * 0.48f, ed * 0.16f), strokeWidth = ed * 0.085f, cap = StrokeCap.Round)
                            drawLine(Color(0x52FFFFFF), Offset(ed * 0.26f, -ed * 0.2f), Offset(ed * 0.5f, ed * 0.16f), strokeWidth = ed * 0.085f, cap = StrokeCap.Round)
                            val chromeBrush = Brush.linearGradient(listOf(Color.White, Color(0xFF94A3B8), Color.White, Color(0xFF64748B)))
                            val strokeStyle = Stroke(width = (ed * 0.055f).coerceAtLeast(3.5f), join = StrokeJoin.Round)
                            drawPath(leftLens, brush = chromeBrush, style = strokeStyle)
                            drawPath(rightLens, brush = chromeBrush, style = strokeStyle)
                            val bridge = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.1f, -ed * 0.12f)
                                quadraticTo(0f, -ed * 0.22f, ed * 0.1f, -ed * 0.12f)
                            }
                            drawPath(bridge, brush = chromeBrush, style = strokeStyle)
                        }
                        "cyber_visor" -> {
                            val visor = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 1.04f, -ed * 0.18f); lineTo(-ed * 0.85f, -ed * 0.32f); lineTo(ed * 0.85f, -ed * 0.32f)
                                lineTo(ed * 1.04f, -ed * 0.18f); lineTo(ed * 0.94f, ed * 0.2f); lineTo(ed * 0.28f, ed * 0.25f)
                                quadraticTo(0f, ed * 0.05f, -ed * 0.28f, ed * 0.25f); lineTo(-ed * 0.94f, ed * 0.2f); close()
                            }
                            drawPath(visor, brush = Brush.linearGradient(listOf(Color(0xAA06B6D4), Color(0xAAA855F7), Color(0xAAEC4899))))
                            drawPath(visor, color = Color(0xEEFFFFFF), style = Stroke(width = (ed * 0.042f).coerceAtLeast(2.5f)))
                            val scanX = lerpF(-ed * 0.72f, ed * 0.72f, (sin(animPhase) + 1f) * 0.5f)
                            drawLine(Color(0x99FFFFFF), Offset(scanX, -ed * 0.26f), Offset(scanX - ed * 0.14f, ed * 0.18f), strokeWidth = ed * 0.06f, cap = StrokeCap.Round)
                        }
                        "sparkle_blush" -> {
                            val bRad = ed * 0.38f
                            drawCircle(
                                brush = Brush.radialGradient(listOf(Color(0x99FF6B8B), Color(0x44FF8FA3), Color.Transparent), center = Offset(-ed * 0.56f, noseDy * 0.9f), radius = bRad),
                                radius = bRad,
                                center = Offset(-ed * 0.56f, noseDy * 0.9f),
                            )
                            drawCircle(
                                brush = Brush.radialGradient(listOf(Color(0x99FF6B8B), Color(0x44FF8FA3), Color.Transparent), center = Offset(ed * 0.56f, noseDy * 0.9f), radius = bRad),
                                radius = bRad,
                                center = Offset(ed * 0.56f, noseDy * 0.9f),
                            )
                            listOf(-0.24f to 0.24f, -0.14f to 0.19f, -0.34f to 0.28f, 0.16f to 0.2f, 0.28f to 0.24f, 0.38f to 0.29f).forEach { (fx, fy) ->
                                drawCircle(Color(0x886B4226), radius = ed * 0.017f, center = Offset(ed * fx, ed * fy))
                            }
                            drawPath(starPathCompose(-ed * 0.72f, ed * 0.05f, ed * 0.16f * pulse, ed * 0.036f), color = Color.White)
                            drawPath(starPathCompose(ed * 0.68f, ed * 0.01f, ed * 0.13f * (1.12f - (pulse - 0.88f)), ed * 0.03f), color = Color(0xEEFEF08A))
                        }
                        "heart_eyes" -> {
                            val hb = Brush.verticalGradient(listOf(Color(0xFFFF4D6D), Color(0xFFC9184A)))
                            val hs = ed * 0.29f * (0.94f + 0.08f * sin(animPhase * 2f))
                            drawPath(heartPathCompose(-ed * 0.5f, 0f, hs), brush = hb)
                            drawPath(heartPathCompose(ed * 0.5f, 0f, hs), brush = hb)
                            drawCircle(Color(0xBBFFFFFF), radius = ed * 0.045f, center = Offset(-ed * 0.58f, -ed * 0.08f))
                            drawCircle(Color(0xBBFFFFFF), radius = ed * 0.045f, center = Offset(ed * 0.42f, -ed * 0.08f))
                        }
                        "royal_crown" -> {
                            val cyTop = -ed * 1.15f
                            val crown = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.72f, cyTop)
                                lineTo(-ed * 0.84f, cyTop - ed * 0.62f)
                                lineTo(-ed * 0.36f, cyTop - ed * 0.28f)
                                lineTo(0f, cyTop - ed * 0.78f)
                                lineTo(ed * 0.36f, cyTop - ed * 0.28f)
                                lineTo(ed * 0.84f, cyTop - ed * 0.62f)
                                lineTo(ed * 0.72f, cyTop)
                                close()
                            }
                            drawPath(crown, brush = Brush.verticalGradient(listOf(Color(0xFFFEF08A), Color(0xFFFACC15), Color(0xFFEA580C))))
                            drawPath(crown, color = Color(0xEEFFFFFF), style = Stroke(width = ed * 0.035f, join = StrokeJoin.Round))
                            drawCircle(Color(0xFFFF2D55), radius = ed * 0.075f, center = Offset(0f, cyTop - ed * 0.16f))
                            drawCircle(Color(0xFF38BDF8), radius = ed * 0.052f, center = Offset(-ed * 0.44f, cyTop - ed * 0.14f))
                            drawCircle(Color(0xFF38BDF8), radius = ed * 0.052f, center = Offset(ed * 0.44f, cyTop - ed * 0.14f))
                        }
                        "cat_glam" -> {
                            for (side in listOf(-1f, 1f)) {
                                val ear = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(side * ed * 0.38f, -ed * 0.96f)
                                    quadraticTo(side * ed * 0.62f, -ed * 1.78f, side * ed * 0.82f, -ed * 1.66f)
                                    quadraticTo(side * ed * 1.06f, -ed * 1.38f, side * ed * 1.06f, -ed * 0.82f)
                                    close()
                                }
                                drawPath(ear, brush = Brush.verticalGradient(listOf(Color(0xFF3F3F46), Color(0xFF18181B))))
                                val inner = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(side * ed * 0.52f, -ed * 0.98f)
                                    quadraticTo(side * ed * 0.68f, -ed * 1.48f, side * ed * 0.8f, -ed * 1.42f)
                                    quadraticTo(side * ed * 0.94f, -ed * 1.2f, side * ed * 0.94f, -ed * 0.9f)
                                    close()
                                }
                                drawPath(inner, brush = Brush.verticalGradient(listOf(Color(0xEEFBCFE8), Color(0xCCF472B6))))
                                drawLine(Color(0xCCFFFFFF), Offset(noseDx + side * ed * 0.28f, noseDy + 2f), Offset(noseDx + side * ed * 0.94f, noseDy - ed * 0.08f), strokeWidth = 3f, cap = StrokeCap.Round)
                                drawLine(Color(0xCCFFFFFF), Offset(noseDx + side * ed * 0.30f, noseDy + ed * 0.1f), Offset(noseDx + side * ed * 1.0f, noseDy + ed * 0.14f), strokeWidth = 3f, cap = StrokeCap.Round)
                            }
                            drawOval(color = Color(0xFFF472B6), topLeft = Offset(noseDx - ed * 0.13f, noseDy - ed * 0.06f), size = Size(ed * 0.26f, ed * 0.14f))
                        }
                        "puppy" -> {
                            for (side in listOf(-1f, 1f)) {
                                val ear = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(side * ed * 0.66f, -ed * 1.08f)
                                    cubicTo(side * ed * 1.24f, -ed * 1.18f, side * ed * 1.38f, -ed * 0.56f, side * ed * 1.06f, -ed * 0.14f)
                                    cubicTo(side * ed * 0.88f, -ed * 0.02f, side * ed * 0.68f, -ed * 0.24f, side * ed * 0.7f, -ed * 0.62f)
                                    close()
                                }
                                drawPath(ear, brush = Brush.verticalGradient(listOf(Color(0xFFA16207), Color(0xFF713F12), Color(0xFF422006))))
                            }
                            drawOval(color = Color(0xFF1C1410), topLeft = Offset(noseDx - ed * 0.2f, noseDy - ed * 0.11f), size = Size(ed * 0.4f, ed * 0.24f))
                            drawOval(color = Color(0x88FFFFFF), topLeft = Offset(noseDx - ed * 0.11f, noseDy - ed * 0.07f), size = Size(ed * 0.13f, ed * 0.07f))
                            val tongueLen = ed * (0.28f + anchor.smileProb * 0.18f + 0.04f * sin(animPhase * 2f))
                            val tongue = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.14f, mouthDy - ed * 0.02f)
                                cubicTo(-ed * 0.17f, mouthDy + tongueLen, ed * 0.17f, mouthDy + tongueLen, ed * 0.14f, mouthDy - ed * 0.02f)
                                close()
                            }
                            drawPath(tongue, brush = Brush.verticalGradient(listOf(Color(0xFFFB7185), Color(0xFFF43F5E))))
                        }
                        "kruz_flame" -> {
                            listOf(-0.56f to 0.78f, 0f to 1.08f, 0.56f to 0.78f).forEachIndexed { idx, (ox, sc) ->
                                val fx = ed * ox
                                val fy = -ed * 1.08f
                                val fPulse = sc * (0.94f + 0.09f * sin(animPhase * 2f + idx))
                                val flame = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(fx - ed * 0.22f * fPulse, fy)
                                    cubicTo(fx - ed * 0.26f * fPulse, fy - ed * 0.36f * fPulse, fx - ed * 0.04f * fPulse, fy - ed * 0.58f * fPulse, fx, fy - ed * 0.68f * fPulse)
                                    cubicTo(fx + ed * 0.08f * fPulse, fy - ed * 0.52f * fPulse, fx + ed * 0.28f * fPulse, fy - ed * 0.32f * fPulse, fx + ed * 0.22f * fPulse, fy)
                                    close()
                                }
                                drawPath(flame, brush = Brush.verticalGradient(listOf(Color(0xEEFEF08A), Color(0xEEFF8A00), Color(0xEEFF4F04))))
                            }
                        }
                        "angel_halo" -> {
                            val hover = ed * 0.04f * sin(animPhase)
                            drawOval(
                                color = Color(0x55FACC15),
                                topLeft = Offset(-ed * 0.9f, -ed * 1.56f + hover),
                                size = Size(ed * 1.8f, ed * 0.38f),
                                style = Stroke(width = (ed * 0.2f).coerceAtLeast(10f)),
                            )
                            drawOval(
                                color = Color(0xFFFFFCE0),
                                topLeft = Offset(-ed * 0.9f, -ed * 1.56f + hover),
                                size = Size(ed * 1.8f, ed * 0.38f),
                                style = Stroke(width = (ed * 0.075f).coerceAtLeast(5f)),
                            )
                        }
                        "butterfly_glow" -> {
                            val flap = 0.72f + 0.28f * abs(sin(animPhase * 2f))
                            listOf(
                                Triple(-0.68f, -1.24f, 1.0f) to Color(0xE6FF4F04),
                                Triple(0.70f, -1.16f, 0.92f) to Color(0xE6C084FC),
                                Triple(0f, -1.56f, 0.78f) to Color(0xE6FACC15),
                            ).forEach { (cfg, col) ->
                                val x = ed * cfg.first
                                val y = ed * cfg.second + ed * 0.04f * sin(animPhase + cfg.first)
                                val s = ed * 0.24f * cfg.third
                                for (side in listOf(-1f, 1f)) {
                                    val wing = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(x, y)
                                        cubicTo(x + side * s * 1.3f * flap, y - s * 1.2f, x + side * s * 1.7f * flap, y + s * 0.1f, x + side * s * 0.85f * flap, y + s * 0.4f)
                                        cubicTo(x + side * s * 1.1f * flap, y + s * 0.9f, x + side * s * 0.4f * flap, y + s * 1.1f, x, y + s * 0.25f)
                                        close()
                                    }
                                    drawPath(wing, color = col)
                                }
                                drawCircle(Color.White, radius = s * 0.11f, center = Offset(x - s * 0.9f * flap, y - s * 0.35f))
                                drawCircle(Color.White, radius = s * 0.11f, center = Offset(x + s * 0.9f * flap, y - s * 0.35f))
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }

        if (shutterFlash) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.82f)))
        }

        // Clean top bar: Close | Active Lens Status Pill | Flip Camera
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x990C0C0E))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(KruzIcons.XBold, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp)) }

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0x990C0C0E))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (activeLens.isAr) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (faceAnchor != null) Color(0xFF22C55E) else Color(0xFFFF4F04)))
                }
                Text(
                    if (activeLens.isAr && faceAnchor == null) "Align your face" else if (activeLens.id == "none") "Kruz Lenses" else activeLens.label,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }

            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0x990C0C0E))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable { front = !front },
                contentAlignment = Alignment.Center,
            ) { Icon(KruzIcons.CameraRotateFill, contentDescription = "Flip camera", tint = Color.White, modifier = Modifier.size(18.dp)) }
        }

        // Snapchat-style bottom glossy lens medallion carousel + centered shutter
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xB3000000), Color(0xE608090C))))
                .navigationBarsPadding()
                .padding(top = 18.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KRUZ_AR_LENSES.forEach { lens ->
                    val active = lens.id == activeLensId
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.clickable { activeLensId = lens.id },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (active) 60.dp else 50.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(Color(lens.swatchA), Color(lens.swatchB))))
                                .border(
                                    width = if (active) 3.dp else 1.5.dp,
                                    color = if (active) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.45f),
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(lens.badge, fontSize = if (active) 24.sp else 20.sp)
                        }
                        Text(
                            lens.label,
                            color = if (active) Color.White else Color.White.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Medium,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(4.5.dp, if (activeLensId != "none") Color(0xFFFF4F04) else Color.White.copy(alpha = 0.45f), CircleShape)
                    .clickable {
                        val rawBmp = captureCameraFrame(textureView)
                        if (rawBmp != null) {
                            shutterFlash = true
                            val savedFile = runCatching {
                                val baked = bakeLensOntoBitmap(rawBmp, activeLens, faceAnchor)
                                val outFile = File(ctx.cacheDir, "kruz_cam_${System.currentTimeMillis()}.jpg")
                                FileOutputStream(outFile).use { fos ->
                                    baked.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                                }
                                if (baked != rawBmp) baked.recycle()
                                rawBmp.recycle()
                                outFile
                            }.getOrNull()
                            if (savedFile != null) {
                                onPhotoCaptured(Uri.fromFile(savedFile), activeLensId)
                            }
                            onCaptureFilterSelected(activeLensId)
                        } else {
                            onCaptureFilterSelected(activeLensId)
                            onClose()
                        }
                    },
            )
        }
    }
}
