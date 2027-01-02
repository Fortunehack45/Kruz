package com.kruz.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import kotlin.math.atan2
import kotlin.math.hypot

data class KruzArLens(
    val id: String,
    val label: String,
    val isAr: Boolean = false,
    val scanlines: Boolean = false,
)

data class FaceAnchorNorm(
    val cx: Float,
    val cy: Float,
    val eyeDist: Float,
    val angleDeg: Float,
    val noseX: Float,
    val noseY: Float,
    val mouthX: Float,
    val mouthY: Float,
    val foreheadY: Float,
    val cheekLX: Float,
    val cheekLY: Float,
    val cheekRX: Float,
    val cheekRY: Float,
)

val KRUZ_AR_LENSES: List<KruzArLens> = listOf(
    KruzArLens("none", "Natural"),
    KruzArLens("y2k_shades", "Chrome Y2K", isAr = true),
    KruzArLens("cyber_visor", "Cyber Visor", isAr = true),
    KruzArLens("sparkle_blush", "Soft Glam", isAr = true),
    KruzArLens("cat_glam", "Velvet Cat", isAr = true),
    KruzArLens("puppy", "Puppy", isAr = true),
    KruzArLens("kruz_flame", "Kruz Aura", isAr = true),
    KruzArLens("angel_halo", "Golden Halo", isAr = true),
    KruzArLens("butterfly_glow", "Monarch", isAr = true),
    KruzArLens("editorial_bw", "Noir B&W"),
    KruzArLens("golden_hour", "Golden Hour"),
    KruzArLens("lagos_neon", "Lagos Neon"),
    KruzArLens("vhs_90s", "90s VHS", scanlines = true),
    KruzArLens("soft_glow", "Soft Glow"),
    KruzArLens("digicam_2005", "Digicam 05"),
)

/**
 * Real GPU ColorMatrix grades applied directly to the live TextureView (RenderEffect API 31+ / Hardware Layer Paint API 24-30)
 * AND baked into captured JPEGs so Noir B&W is genuinely black & white and color grades look photographic.
 */
fun buildColorMatrixForLens(lensId: String): ColorMatrix? = when (lensId) {
    "editorial_bw" -> {
        val sat = ColorMatrix().apply { setSaturation(0f) }
        val contrast = ColorMatrix(
            floatArrayOf(
                1.28f, 0f, 0f, 0f, -26f,
                0f, 1.28f, 0f, 0f, -26f,
                0f, 0f, 1.28f, 0f, -26f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.postConcat(contrast)
        sat
    }
    "golden_hour" -> {
        val sat = ColorMatrix().apply { setSaturation(1.24f) }
        val warm = ColorMatrix(
            floatArrayOf(
                1.14f, 0f, 0f, 0f, 10f,
                0f, 1.04f, 0f, 0f, 4f,
                0f, 0f, 0.82f, 0f, -8f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.postConcat(warm)
        sat
    }
    "lagos_neon" -> {
        val sat = ColorMatrix().apply { setSaturation(1.38f) }
        val neon = ColorMatrix(
            floatArrayOf(
                1.14f, 0f, 0.06f, 0f, -4f,
                0f, 0.94f, 0.04f, 0f, -4f,
                0.08f, 0f, 1.22f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.postConcat(neon)
        sat
    }
    "vhs_90s" -> {
        val sat = ColorMatrix().apply { setSaturation(0.78f) }
        val fade = ColorMatrix(
            floatArrayOf(
                0.92f, 0.06f, 0f, 0f, 16f,
                0.04f, 0.98f, 0.04f, 0f, 18f,
                0f, 0.06f, 0.84f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.postConcat(fade)
        sat
    }
    "soft_glow" -> {
        val sat = ColorMatrix().apply { setSaturation(1.06f) }
        val soft = ColorMatrix(
            floatArrayOf(
                1.04f, 0f, 0.02f, 0f, 14f,
                0f, 1.01f, 0.01f, 0f, 12f,
                0.02f, 0f, 1.04f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.postConcat(soft)
        sat
    }
    "digicam_2005" -> {
        val sat = ColorMatrix().apply { setSaturation(1.18f) }
        val cool = ColorMatrix(
            floatArrayOf(
                0.94f, 0f, 0f, 0f, -4f,
                0f, 1.05f, 0f, 0f, 2f,
                0f, 0.04f, 1.16f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        sat.postConcat(cool)
        sat
    }
    "y2k_shades" -> ColorMatrix().apply { setSaturation(1.08f) }
    "cyber_visor" -> {
        val sat = ColorMatrix().apply { setSaturation(1.2f) }
        sat.postConcat(
            ColorMatrix(
                floatArrayOf(
                    1.04f, 0f, 0.06f, 0f, -4f,
                    0f, 0.98f, 0.04f, 0f, -2f,
                    0.06f, 0f, 1.12f, 0f, 6f,
                    0f, 0f, 0f, 1f, 0f,
                ),
            ),
        )
        sat
    }
    else -> null
}

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun smoothAnchor(prev: FaceAnchorNorm?, next: FaceAnchorNorm, t: Float = 0.56f): FaceAnchorNorm {
    if (prev == null) return next
    var da = next.angleDeg - prev.angleDeg
    while (da > 180f) da -= 360f
    while (da < -180f) da += 360f
    return FaceAnchorNorm(
        cx = lerpF(prev.cx, next.cx, t),
        cy = lerpF(prev.cy, next.cy, t),
        eyeDist = lerpF(prev.eyeDist, next.eyeDist, t),
        angleDeg = prev.angleDeg + da * t,
        noseX = lerpF(prev.noseX, next.noseX, t),
        noseY = lerpF(prev.noseY, next.noseY, t),
        mouthX = lerpF(prev.mouthX, next.mouthX, t),
        mouthY = lerpF(prev.mouthY, next.mouthY, t),
        foreheadY = lerpF(prev.foreheadY, next.foreheadY, t),
        cheekLX = lerpF(prev.cheekLX, next.cheekLX, t),
        cheekLY = lerpF(prev.cheekLY, next.cheekLY, t),
        cheekRX = lerpF(prev.cheekRX, next.cheekRX, t),
        cheekRY = lerpF(prev.cheekRY, next.cheekRY, t),
    )
}

/** Captures the live TextureView frame with its exact cover-crop transform scaled down for fast zero-drift ML Kit detection. */
private fun captureTransformedFrame(tv: TextureView, outW: Int, outH: Int): Bitmap? {
    if (!tv.isAvailable || tv.width <= 0 || tv.height <= 0) return null
    val raw = runCatching { tv.getBitmap(outW, outH) }.getOrNull() ?: return null
    return runCatching {
        val m = Matrix()
        tv.getTransform(m)
        if (m.isIdentity) return raw
        val sx = outW.toFloat() / tv.width.toFloat().coerceAtLeast(1f)
        val sy = outH.toFloat() / tv.height.toFloat().coerceAtLeast(1f)
        val scaled = Matrix(m)
        scaled.postScale(sx, sy)
        scaled.preScale(1f / sx, 1f / sy)
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawBitmap(raw, scaled, Paint(Paint.FILTER_BITMAP_FLAG))
        if (out != raw) raw.recycle()
        out
    }.getOrDefault(raw)
}

private fun drawStarPathAndroid(cx: Float, cy: Float, rOuter: Float, rInner: Float): Path = Path().apply {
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

private fun drawStarPathCompose(cx: Float, cy: Float, rOuter: Float, rInner: Float): androidx.compose.ui.graphics.Path =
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

private fun bakeLensOntoBitmap(source: Bitmap, lens: KruzArLens, anchor: FaceAnchorNorm?): Bitmap {
    val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val w = out.width.toFloat()
    val h = out.height.toFloat()

    // 1. Draw base photo with REAL ColorMatrixColorFilter (true B&W for Noir B&W, real color grades!)
    val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val cm = buildColorMatrixForLens(lens.id)
    if (cm != null) {
        basePaint.colorFilter = ColorMatrixColorFilter(cm)
    }
    canvas.drawBitmap(source, 0f, 0f, basePaint)

    // Subtle analog CRT scanlines for 90s VHS
    if (lens.scanlines) {
        val slPaint = Paint().apply {
            color = 0x16000000
            strokeWidth = 2f
        }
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
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(anchor.angleDeg)
    when (lens.id) {
        "y2k_shades" -> {
            // Sculpted wraparound Y2K chrome sunglasses
            val leftLens = Path().apply {
                moveTo(-ed * 0.98f, -ed * 0.14f)
                cubicTo(-ed * 0.92f, -ed * 0.34f, -ed * 0.3f, -ed * 0.36f, -ed * 0.08f, -ed * 0.12f)
                cubicTo(-ed * 0.08f, ed * 0.12f, -ed * 0.28f, ed * 0.26f, -ed * 0.56f, ed * 0.24f)
                cubicTo(-ed * 0.84f, ed * 0.22f, -ed * 0.98f, ed * 0.06f, -ed * 0.98f, -ed * 0.14f)
                close()
            }
            val rightLens = Path().apply {
                moveTo(ed * 0.98f, -ed * 0.14f)
                cubicTo(ed * 0.92f, -ed * 0.34f, ed * 0.3f, -ed * 0.36f, ed * 0.08f, -ed * 0.12f)
                cubicTo(ed * 0.08f, ed * 0.12f, ed * 0.28f, ed * 0.26f, ed * 0.56f, ed * 0.24f)
                cubicTo(ed * 0.84f, ed * 0.22f, ed * 0.98f, ed * 0.06f, ed * 0.98f, -ed * 0.14f)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(0f, -ed * 0.32f, 0f, ed * 0.24f, intArrayOf(0xEB1E293B.toInt(), 0xEE09090E.toInt(), 0xE6312E81.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(leftLens, paint)
            canvas.drawPath(rightLens, paint)
            paint.shader = null
            // Glass specular streaks
            paint.color = 0x55FFFFFF
            canvas.drawLine(-ed * 0.72f, -ed * 0.2f, -ed * 0.48f, ed * 0.16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x48FFFFFF; strokeWidth = ed * 0.09f; strokeCap = Paint.Cap.ROUND })
            canvas.drawLine(ed * 0.26f, -ed * 0.2f, ed * 0.5f, ed * 0.16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x48FFFFFF; strokeWidth = ed * 0.09f; strokeCap = Paint.Cap.ROUND })
            // Chrome metallic rims & bridge
            val chromePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (ed * 0.055f).coerceAtLeast(3.5f)
                strokeJoin = Paint.Join.ROUND
                shader = LinearGradient(-ed, -ed * 0.3f, ed, ed * 0.3f, intArrayOf(0xFFFFFFFF.toInt(), 0xFF94A3B8.toInt(), 0xFFFFFFFF.toInt(), 0xFF64748B.toInt()), null, Shader.TileMode.CLAMP)
            }
            canvas.drawPath(leftLens, chromePaint)
            canvas.drawPath(rightLens, chromePaint)
            val bridge = Path().apply {
                moveTo(-ed * 0.1f, -ed * 0.12f)
                quadTo(0f, -ed * 0.22f, ed * 0.1f, -ed * 0.12f)
            }
            canvas.drawPath(bridge, chromePaint)
        }
        "cyber_visor" -> {
            val visor = Path().apply {
                moveTo(-ed * 1.02f, -ed * 0.18f)
                lineTo(-ed * 0.84f, -ed * 0.3f)
                lineTo(ed * 0.84f, -ed * 0.3f)
                lineTo(ed * 1.02f, -ed * 0.18f)
                lineTo(ed * 0.92f, ed * 0.18f)
                lineTo(ed * 0.28f, ed * 0.24f)
                quadTo(0f, ed * 0.04f, -ed * 0.28f, ed * 0.24f)
                lineTo(-ed * 0.92f, ed * 0.18f)
                close()
            }
            paint.style = Paint.Style.FILL
            paint.shader = LinearGradient(-ed, -ed * 0.25f, ed, ed * 0.25f, intArrayOf(0x9906B6D4.toInt(), 0x99A855F7.toInt(), 0x99EC4899.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(visor, paint)
            paint.shader = null
            val neonEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (ed * 0.04f).coerceAtLeast(2.5f)
                color = 0xEEFFFFFF.toInt()
            }
            canvas.drawPath(visor, neonEdge)
            canvas.drawLine(-ed * 0.6f, -ed * 0.18f, ed * 0.6f, -ed * 0.18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55FFFFFF; strokeWidth = ed * 0.05f })
        }
        "sparkle_blush" -> {
            // Soft feathered radial gradient blush (zero hard ovals!)
            val bRad = ed * 0.36f
            for (sx in listOf(-ed * 0.56f, ed * 0.56f)) {
                paint.shader = RadialGradient(sx, ed * 0.34f, bRad, intArrayOf(0x88FF6B8B.toInt(), 0x44FF8FA3.toInt(), 0x00FF8FA3), null, Shader.TileMode.CLAMP)
                canvas.drawCircle(sx, ed * 0.34f, bRad, paint)
            }
            paint.shader = null
            paint.color = 0x886B4226.toInt()
            for ((fx, fy) in listOf(-0.24f to 0.24f, -0.14f to 0.2f, -0.32f to 0.28f, 0.16f to 0.21f, 0.28f to 0.25f, 0.36f to 0.3f)) {
                canvas.drawCircle(ed * fx, ed * fy, ed * 0.018f, paint)
            }
            paint.color = 0xFFFFFFFF.toInt()
            canvas.drawPath(drawStarPathAndroid(-ed * 0.72f, ed * 0.06f, ed * 0.14f, ed * 0.032f), paint)
            paint.color = 0xEEFEF08A.toInt()
            canvas.drawPath(drawStarPathAndroid(ed * 0.68f, ed * 0.02f, ed * 0.11f, ed * 0.026f), paint)
        }
        "cat_glam" -> {
            for (side in listOf(-1f, 1f)) {
                val ear = Path().apply {
                    moveTo(side * ed * 0.38f, -ed * 0.96f)
                    quadTo(side * ed * 0.62f, -ed * 1.78f, side * ed * 0.82f, -ed * 1.66f)
                    quadTo(side * ed * 1.06f, -ed * 1.38f, side * ed * 1.06f, -ed * 0.82f)
                    quadTo(side * ed * 0.72f, -ed * 0.88f, side * ed * 0.38f, -ed * 0.96f)
                    close()
                }
                paint.shader = LinearGradient(side * ed * 0.7f, -ed * 1.7f, side * ed * 0.7f, -ed * 0.85f, intArrayOf(0xFF3F3F46.toInt(), 0xFF18181B.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(ear, paint)
                val inner = Path().apply {
                    moveTo(side * ed * 0.52f, -ed * 0.98f)
                    quadTo(side * ed * 0.68f, -ed * 1.48f, side * ed * 0.8f, -ed * 1.42f)
                    quadTo(side * ed * 0.94f, -ed * 1.2f, side * ed * 0.94f, -ed * 0.9f)
                    close()
                }
                paint.shader = LinearGradient(side * ed * 0.7f, -ed * 1.45f, side * ed * 0.7f, -ed * 0.9f, intArrayOf(0xEEFBCFE8.toInt(), 0xCCF472B6.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(inner, paint)
            }
            paint.shader = null
            val whiskerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (ed * 0.024f).coerceAtLeast(2f)
                color = 0xCCFFFFFF.toInt()
                strokeCap = Paint.Cap.ROUND
            }
            for (side in listOf(-1f, 1f)) {
                canvas.drawLine(side * ed * 0.34f, ed * 0.34f, side * ed * 0.96f, ed * 0.24f, whiskerPaint)
                canvas.drawLine(side * ed * 0.36f, ed * 0.44f, side * ed * 1.02f, ed * 0.46f, whiskerPaint)
                // Winged eyeliner flicks
                val liner = Path().apply {
                    moveTo(side * ed * 0.48f, -ed * 0.02f)
                    quadTo(side * ed * 0.68f, -ed * 0.05f, side * ed * 0.84f, -ed * 0.16f)
                }
                canvas.drawPath(liner, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = ed * 0.04f; color = 0xEE09090B.toInt(); strokeCap = Paint.Cap.ROUND })
            }
            paint.color = 0xFFF472B6.toInt()
            canvas.drawOval(RectF(-ed * 0.13f, ed * 0.28f, ed * 0.13f, ed * 0.42f), paint)
        }
        "puppy" -> {
            for (side in listOf(-1f, 1f)) {
                val ear = Path().apply {
                    moveTo(side * ed * 0.66f, -ed * 1.08f)
                    cubicTo(side * ed * 1.24f, -ed * 1.18f, side * ed * 1.38f, -ed * 0.56f, side * ed * 1.06f, -ed * 0.14f)
                    cubicTo(side * ed * 0.88f, -ed * 0.02f, side * ed * 0.68f, -ed * 0.24f, side * ed * 0.7f, -ed * 0.62f)
                    close()
                }
                paint.shader = LinearGradient(side * ed * 0.95f, -ed * 1.1f, side * ed * 0.95f, -ed * 0.12f, intArrayOf(0xFFA16207.toInt(), 0xFF713F12.toInt(), 0xFF422006.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(ear, paint)
            }
            paint.shader = null
            // Glossy button nose
            paint.color = 0xFF1C1410.toInt()
            canvas.drawOval(RectF(-ed * 0.2f, ed * 0.24f, ed * 0.2f, ed * 0.48f), paint)
            paint.color = 0x88FFFFFF.toInt()
            canvas.drawOval(RectF(-ed * 0.11f, ed * 0.28f, ed * 0.02f, ed * 0.35f), paint)
            // Cute tongue
            val tongue = Path().apply {
                moveTo(-ed * 0.14f, ed * 0.84f)
                cubicTo(-ed * 0.16f, ed * 1.16f, ed * 0.16f, ed * 1.16f, ed * 0.14f, ed * 0.84f)
                close()
            }
            paint.shader = LinearGradient(0f, ed * 0.84f, 0f, ed * 1.16f, intArrayOf(0xFFFB7185.toInt(), 0xFFF43F5E.toInt()), null, Shader.TileMode.CLAMP)
            canvas.drawPath(tongue, paint)
            paint.shader = null
        }
        "kruz_flame" -> {
            // Sculpted multi-tongue flame crown above forehead
            for ((ox, sc) in listOf(-0.56f to 0.78f, 0f to 1.08f, 0.56f to 0.78f)) {
                val fx = ed * ox
                val fy = -ed * 1.08f
                val outer = Path().apply {
                    moveTo(fx - ed * 0.22f * sc, fy)
                    cubicTo(fx - ed * 0.26f * sc, fy - ed * 0.36f * sc, fx - ed * 0.04f * sc, fy - ed * 0.58f * sc, fx, fy - ed * 0.68f * sc)
                    cubicTo(fx + ed * 0.08f * sc, fy - ed * 0.52f * sc, fx + ed * 0.28f * sc, fy - ed * 0.32f * sc, fx + ed * 0.22f * sc, fy)
                    close()
                }
                paint.shader = LinearGradient(fx, fy - ed * 0.68f * sc, fx, fy, intArrayOf(0xEEFEF08A.toInt(), 0xEEFF8A00.toInt(), 0xEEFF4F04.toInt()), null, Shader.TileMode.CLAMP)
                canvas.drawPath(outer, paint)
            }
            paint.shader = null
            paint.color = 0xCCFEF08A.toInt()
            canvas.drawCircle(-ed * 0.74f, -ed * 1.62f, ed * 0.04f, paint)
            canvas.drawCircle(ed * 0.72f, -ed * 1.56f, ed * 0.035f, paint)
            canvas.drawCircle(ed * 0.14f, -ed * 1.92f, ed * 0.03f, paint)
        }
        "angel_halo" -> {
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (ed * 0.18f).coerceAtLeast(10f)
                color = 0x55FACC15
            }
            val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (ed * 0.075f).coerceAtLeast(5f)
                color = 0xFFFFFCE0.toInt()
            }
            val oval = RectF(-ed * 0.9f, -ed * 1.56f, ed * 0.9f, -ed * 1.18f)
            canvas.drawOval(oval, glow)
            canvas.drawOval(oval, core)
        }
        "butterfly_glow" -> {
            for ((bx, by, sc, tint) in listOf(
                Triple(-0.66f, -1.24f, 1.0f) to 0xE6FF4F04.toInt(),
                Triple(0.68f, -1.16f, 0.92f) to 0xE6C084FC.toInt(),
                Triple(0f, -1.56f, 0.78f) to 0xE6FACC15.toInt(),
            ).map { listOf(it.first.first, it.first.second, it.first.third, it.second) }) {
                val x = ed * (bx as Float)
                val y = ed * (by as Float)
                val s = ed * 0.24f * (sc as Float)
                val col = tint as Int
                paint.color = col
                for (side in listOf(-1f, 1f)) {
                    val wing = Path().apply {
                        moveTo(x, y)
                        cubicTo(x + side * s * 1.3f, y - s * 1.2f, x + side * s * 1.7f, y + s * 0.1f, x + side * s * 0.85f, y + s * 0.4f)
                        cubicTo(x + side * s * 1.1f, y + s * 0.9f, x + side * s * 0.4f, y + s * 1.1f, x, y + s * 0.25f)
                        close()
                    }
                    canvas.drawPath(wing, paint)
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
 * Full-screen Kruz Direct In-App Camera with real GPU ColorMatrix color grading
 * (true photographic Noir B&W, Golden Hour, Lagos Neon, VHS, Soft Glow, Digicam 05),
 * cover-crop-matched ML Kit face tracking, studio-grade sculpted vector AR lenses,
 * and baked JPEG capture.
 */
@Composable
fun KruzArCameraSheet(
    onPhotoCaptured: (uri: Uri, filterId: String) -> Unit = { _, _ -> },
    onCaptureFilterSelected: (filterId: String) -> Unit = {},
    onClose: () -> Unit,
) {
    val ctx = LocalContext.current
    var front by remember { mutableStateOf(true) }
    var activeLensId by remember { mutableStateOf("none") }
    var textureView by remember { mutableStateOf<TextureView?>(null) }
    var shutterFlash by remember { mutableStateOf(false) }
    var faceAnchor by remember { mutableStateOf<FaceAnchorNorm?>(null) }
    var lastSeenMs by remember { mutableLongStateOf(0L) }
    val controller = remember { KruzCameraController() }
    val activeLens = remember(activeLensId) { KRUZ_AR_LENSES.firstOrNull { it.id == activeLensId } ?: KRUZ_AR_LENSES.first() }

    val detector = remember {
        val opts = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setMinFaceSize(0.16f)
            .build()
        FaceDetection.getClient(opts)
    }

    DisposableEffect(detector) {
        onDispose { runCatching { detector.close() } }
    }

    // Apply REAL GPU ColorMatrixColorFilter directly to live TextureView (true Noir B&W etc.)
    LaunchedEffect(activeLensId, textureView) {
        val tv = textureView ?: return@LaunchedEffect
        val cm = buildColorMatrixForLens(activeLensId)
        val filter = cm?.let { ColorMatrixColorFilter(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                tv.setRenderEffect(filter?.let { RenderEffect.createColorFilterEffect(it) })
            }
        } else {
            runCatching {
                if (filter != null) {
                    tv.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = filter })
                } else {
                    tv.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                }
            }
        }
    }

    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(140L)
            shutterFlash = false
        }
    }

    // Faster zero-drift ML Kit face detection on transformed cover-cropped frame
    LaunchedEffect(activeLensId, front, textureView) {
        if (!activeLens.isAr) {
            faceAnchor = null
            return@LaunchedEffect
        }
        while (true) {
            val tv = textureView
            val bmp = if (tv != null) captureTransformedFrame(tv, 270, 480) else null
            if (bmp != null) {
                val img = InputImage.fromBitmap(bmp, 0)
                val detected = suspendCancellableCoroutine<FaceAnchorNorm?> { cont ->
                    detector.process(img)
                        .addOnSuccessListener { faces ->
                            val f = faces.firstOrNull()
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
                                        noseX = (nose?.x ?: ((pA.x + pB.x) * 0.5f)) / w,
                                        noseY = (nose?.y ?: (cy * h + ed * w * 0.35f)) / h,
                                        mouthX = (mouth?.x ?: ((pA.x + pB.x) * 0.5f)) / w,
                                        mouthY = (mouth?.y ?: (cy * h + ed * w * 0.78f)) / h,
                                        foreheadY = (f.boundingBox.top.toFloat() / h).coerceIn(0f, 1f),
                                        cheekLX = (lCheek?.x ?: pA.x) / w,
                                        cheekLY = (lCheek?.y ?: (pA.y + ed * w * 0.4f)) / h,
                                        cheekRX = (rCheek?.x ?: pB.x) / w,
                                        cheekRY = (rCheek?.y ?: (pB.y + ed * w * 0.4f)) / h,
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
                    faceAnchor = smoothAnchor(faceAnchor, detected, 0.56f)
                    lastSeenMs = System.currentTimeMillis()
                } else if (System.currentTimeMillis() - lastSeenMs > 380L) {
                    faceAnchor = null
                }
            }
            delay(30L)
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

        if (activeLens.isAr && faceAnchor != null) {
            val anchor = faceAnchor!!
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = anchor.cx * size.width
                val cy = anchor.cy * size.height
                val ed = (anchor.eyeDist * size.width).coerceAtLeast(32f)
                withTransform({
                    translate(left = cx, top = cy)
                    rotate(degrees = anchor.angleDeg, pivot = Offset.Zero)
                }) {
                    when (activeLens.id) {
                        "y2k_shades" -> {
                            val leftLens = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.98f, -ed * 0.14f)
                                cubicTo(-ed * 0.92f, -ed * 0.34f, -ed * 0.3f, -ed * 0.36f, -ed * 0.08f, -ed * 0.12f)
                                cubicTo(-ed * 0.08f, ed * 0.12f, -ed * 0.28f, ed * 0.26f, -ed * 0.56f, ed * 0.24f)
                                cubicTo(-ed * 0.84f, ed * 0.22f, -ed * 0.98f, ed * 0.06f, -ed * 0.98f, -ed * 0.14f)
                                close()
                            }
                            val rightLens = androidx.compose.ui.graphics.Path().apply {
                                moveTo(ed * 0.98f, -ed * 0.14f)
                                cubicTo(ed * 0.92f, -ed * 0.34f, ed * 0.3f, -ed * 0.36f, ed * 0.08f, -ed * 0.12f)
                                cubicTo(ed * 0.08f, ed * 0.12f, ed * 0.28f, ed * 0.26f, ed * 0.56f, ed * 0.24f)
                                cubicTo(ed * 0.84f, ed * 0.22f, ed * 0.98f, ed * 0.06f, ed * 0.98f, -ed * 0.14f)
                                close()
                            }
                            val lensBrush = Brush.verticalGradient(listOf(Color(0xEB1E293B), Color(0xEE09090E), Color(0xE6312E81)))
                            drawPath(leftLens, brush = lensBrush)
                            drawPath(rightLens, brush = lensBrush)
                            drawLine(Color(0x48FFFFFF), Offset(-ed * 0.72f, -ed * 0.2f), Offset(-ed * 0.48f, ed * 0.16f), strokeWidth = ed * 0.09f, cap = StrokeCap.Round)
                            drawLine(Color(0x48FFFFFF), Offset(ed * 0.26f, -ed * 0.2f), Offset(ed * 0.5f, ed * 0.16f), strokeWidth = ed * 0.09f, cap = StrokeCap.Round)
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
                                moveTo(-ed * 1.02f, -ed * 0.18f)
                                lineTo(-ed * 0.84f, -ed * 0.3f)
                                lineTo(ed * 0.84f, -ed * 0.3f)
                                lineTo(ed * 1.02f, -ed * 0.18f)
                                lineTo(ed * 0.92f, ed * 0.18f)
                                lineTo(ed * 0.28f, ed * 0.24f)
                                quadraticTo(0f, ed * 0.04f, -ed * 0.28f, ed * 0.24f)
                                lineTo(-ed * 0.92f, ed * 0.18f)
                                close()
                            }
                            drawPath(visor, brush = Brush.linearGradient(listOf(Color(0x9906B6D4), Color(0x99A855F7), Color(0x99EC4899))))
                            drawPath(visor, color = Color(0xEEFFFFFF), style = Stroke(width = (ed * 0.04f).coerceAtLeast(2.5f)))
                            drawLine(Color(0x55FFFFFF), Offset(-ed * 0.6f, -ed * 0.18f), Offset(ed * 0.6f, -ed * 0.18f), strokeWidth = ed * 0.05f)
                        }
                        "sparkle_blush" -> {
                            val bRad = ed * 0.36f
                            drawCircle(
                                brush = Brush.radialGradient(listOf(Color(0x88FF6B8B), Color(0x44FF8FA3), Color.Transparent), center = Offset(-ed * 0.56f, ed * 0.34f), radius = bRad),
                                radius = bRad,
                                center = Offset(-ed * 0.56f, ed * 0.34f),
                            )
                            drawCircle(
                                brush = Brush.radialGradient(listOf(Color(0x88FF6B8B), Color(0x44FF8FA3), Color.Transparent), center = Offset(ed * 0.56f, ed * 0.34f), radius = bRad),
                                radius = bRad,
                                center = Offset(ed * 0.56f, ed * 0.34f),
                            )
                            listOf(-0.24f to 0.24f, -0.14f to 0.2f, -0.32f to 0.28f, 0.16f to 0.21f, 0.28f to 0.25f, 0.36f to 0.3f).forEach { (fx, fy) ->
                                drawCircle(Color(0x886B4226), radius = ed * 0.018f, center = Offset(ed * fx, ed * fy))
                            }
                            drawPath(drawStarPathCompose(-ed * 0.72f, ed * 0.06f, ed * 0.14f, ed * 0.032f), color = Color.White)
                            drawPath(drawStarPathCompose(ed * 0.68f, ed * 0.02f, ed * 0.11f, ed * 0.026f), color = Color(0xEEFEF08A))
                        }
                        "cat_glam" -> {
                            for (side in listOf(-1f, 1f)) {
                                val ear = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(side * ed * 0.38f, -ed * 0.96f)
                                    quadraticTo(side * ed * 0.62f, -ed * 1.78f, side * ed * 0.82f, -ed * 1.66f)
                                    quadraticTo(side * ed * 1.06f, -ed * 1.38f, side * ed * 1.06f, -ed * 0.82f)
                                    quadraticTo(side * ed * 0.72f, -ed * 0.88f, side * ed * 0.38f, -ed * 0.96f)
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
                                drawLine(Color(0xCCFFFFFF), Offset(side * ed * 0.34f, ed * 0.34f), Offset(side * ed * 0.96f, ed * 0.24f), strokeWidth = 3f, cap = StrokeCap.Round)
                                drawLine(Color(0xCCFFFFFF), Offset(side * ed * 0.36f, ed * 0.44f), Offset(side * ed * 1.02f, ed * 0.46f), strokeWidth = 3f, cap = StrokeCap.Round)
                                val liner = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(side * ed * 0.48f, -ed * 0.02f)
                                    quadraticTo(side * ed * 0.68f, -ed * 0.05f, side * ed * 0.84f, -ed * 0.16f)
                                }
                                drawPath(liner, color = Color(0xEE09090B), style = Stroke(width = ed * 0.04f, cap = StrokeCap.Round))
                            }
                            drawOval(color = Color(0xFFF472B6), topLeft = Offset(-ed * 0.13f, ed * 0.28f), size = Size(ed * 0.26f, ed * 0.14f))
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
                            drawOval(color = Color(0xFF1C1410), topLeft = Offset(-ed * 0.2f, ed * 0.24f), size = Size(ed * 0.4f, ed * 0.24f))
                            drawOval(color = Color(0x88FFFFFF), topLeft = Offset(-ed * 0.11f, ed * 0.28f), size = Size(ed * 0.13f, ed * 0.07f))
                            val tongue = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.14f, ed * 0.84f)
                                cubicTo(-ed * 0.16f, ed * 1.16f, ed * 0.16f, ed * 1.16f, ed * 0.14f, ed * 0.84f)
                                close()
                            }
                            drawPath(tongue, brush = Brush.verticalGradient(listOf(Color(0xFFFB7185), Color(0xFFF43F5E))))
                        }
                        "kruz_flame" -> {
                            listOf(-0.56f to 0.78f, 0f to 1.08f, 0.56f to 0.78f).forEach { (ox, sc) ->
                                val fx = ed * ox
                                val fy = -ed * 1.08f
                                val tongue = androidx.compose.ui.graphics.Path().apply {
                                    moveTo(fx - ed * 0.22f * sc, fy)
                                    cubicTo(fx - ed * 0.26f * sc, fy - ed * 0.36f * sc, fx - ed * 0.04f * sc, fy - ed * 0.58f * sc, fx, fy - ed * 0.68f * sc)
                                    cubicTo(fx + ed * 0.08f * sc, fy - ed * 0.52f * sc, fx + ed * 0.28f * sc, fy - ed * 0.32f * sc, fx + ed * 0.22f * sc, fy)
                                    close()
                                }
                                drawPath(tongue, brush = Brush.verticalGradient(listOf(Color(0xEEFEF08A), Color(0xEEFF8A00), Color(0xEEFF4F04))))
                            }
                            drawCircle(Color(0xCCFEF08A), radius = ed * 0.04f, center = Offset(-ed * 0.74f, -ed * 1.62f))
                            drawCircle(Color(0xCCFEF08A), radius = ed * 0.035f, center = Offset(ed * 0.72f, -ed * 1.56f))
                            drawCircle(Color(0xCCFEF08A), radius = ed * 0.03f, center = Offset(ed * 0.14f, -ed * 1.92f))
                        }
                        "angel_halo" -> {
                            drawOval(
                                color = Color(0x55FACC15),
                                topLeft = Offset(-ed * 0.9f, -ed * 1.56f),
                                size = Size(ed * 1.8f, ed * 0.38f),
                                style = Stroke(width = (ed * 0.18f).coerceAtLeast(10f)),
                            )
                            drawOval(
                                color = Color(0xFFFFFCE0),
                                topLeft = Offset(-ed * 0.9f, -ed * 1.56f),
                                size = Size(ed * 1.8f, ed * 0.38f),
                                style = Stroke(width = (ed * 0.075f).coerceAtLeast(5f)),
                            )
                        }
                        "butterfly_glow" -> {
                            listOf(
                                Triple(-0.66f, -1.24f, 1.0f) to Color(0xE6FF4F04),
                                Triple(0.68f, -1.16f, 0.92f) to Color(0xE6C084FC),
                                Triple(0f, -1.56f, 0.78f) to Color(0xE6FACC15),
                            ).forEach { (cfg, col) ->
                                val x = ed * cfg.first
                                val y = ed * cfg.second
                                val s = ed * 0.24f * cfg.third
                                for (side in listOf(-1f, 1f)) {
                                    val wing = androidx.compose.ui.graphics.Path().apply {
                                        moveTo(x, y)
                                        cubicTo(x + side * s * 1.3f, y - s * 1.2f, x + side * s * 1.7f, y + s * 0.1f, x + side * s * 0.85f, y + s * 0.4f)
                                        cubicTo(x + side * s * 1.1f, y + s * 0.9f, x + side * s * 0.4f, y + s * 1.1f, x, y + s * 0.25f)
                                        close()
                                    }
                                    drawPath(wing, color = col)
                                }
                                drawCircle(Color.White, radius = s * 0.11f, center = Offset(x - s * 0.9f, y - s * 0.35f))
                                drawCircle(Color.White, radius = s * 0.11f, center = Offset(x + s * 0.9f, y - s * 0.35f))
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

        // Top controls + face tracking pill
        Row(
            modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x990C0C0E)).clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(KruzIcons.XBold, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp)) }
            Row(
                modifier = Modifier.clip(CircleShape).background(Color(0x990C0C0E)).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (activeLens.isAr) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (faceAnchor != null) Color(0xFF22C55E) else Color(0xFFFF4F04)))
                }
                Text(
                    if (activeLens.isAr && faceAnchor == null) "Align your face" else if (activeLens.id == "none") "Kruz Camera" else activeLens.label,
                    color = Color.White,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Color(0x990C0C0E)).clickable { front = !front },
                contentAlignment = Alignment.Center,
            ) { Icon(KruzIcons.CameraRotateFill, contentDescription = "Flip camera", tint = Color.White, modifier = Modifier.size(18.dp)) }
        }

        // Bottom lens carousel & shutter
        Column(
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xCC0C0C0E)).navigationBarsPadding().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                KRUZ_AR_LENSES.forEach { lens ->
                    val active = lens.id == activeLensId
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) Color(0xFFFF4F04) else Color.White.copy(alpha = 0.12f))
                            .then(if (active) Modifier.border(1.5.dp, Color.White, CircleShape) else Modifier)
                            .clickable { activeLensId = lens.id }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (lens.isAr) "AR · ${lens.label}" else lens.label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(5.dp, if (activeLensId != "none") Color(0xFFFF4F04) else Color.White.copy(alpha = 0.35f), CircleShape)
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
