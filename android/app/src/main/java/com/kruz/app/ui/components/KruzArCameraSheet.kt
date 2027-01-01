package com.kruz.app.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.view.TextureView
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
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
    val tintHex: Long = 0x00000000L,
)

data class FaceAnchorNorm(
    val cx: Float,
    val cy: Float,
    val eyeDist: Float,
    val angleDeg: Float,
    val noseX: Float,
    val noseY: Float,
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
    KruzArLens("golden_hour", "Golden Hour", tintHex = 0x24F59E0BL),
    KruzArLens("lagos_neon", "Lagos Neon", tintHex = 0x24EC4899L),
    KruzArLens("vhs_90s", "90s VHS", tintHex = 0x1A22C55EL),
    KruzArLens("soft_glow", "Soft Glow", tintHex = 0x1CF9A8D4L),
    KruzArLens("editorial_bw", "Noir B&W", tintHex = 0x44000000L),
    KruzArLens("digicam_2005", "Digicam 05", tintHex = 0x1E60A5FAL),
)

private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun smoothAnchor(prev: FaceAnchorNorm?, next: FaceAnchorNorm, t: Float = 0.48f): FaceAnchorNorm {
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
        foreheadY = lerpF(prev.foreheadY, next.foreheadY, t),
        cheekLX = lerpF(prev.cheekLX, next.cheekLX, t),
        cheekLY = lerpF(prev.cheekLY, next.cheekLY, t),
        cheekRX = lerpF(prev.cheekRX, next.cheekRX, t),
        cheekRY = lerpF(prev.cheekRY, next.cheekRY, t),
    )
}

private fun bakeLensOntoBitmap(source: Bitmap, lens: KruzArLens, anchor: FaceAnchorNorm?): Bitmap {
    val out = source.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = android.graphics.Canvas(out)
    val w = out.width.toFloat()
    val h = out.height.toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    if (lens.tintHex != 0L) {
        paint.style = Paint.Style.FILL
        paint.color = lens.tintHex.toInt()
        canvas.drawRect(0f, 0f, w, h, paint)
    }
    if (!lens.isAr || anchor == null) return out

    val cx = anchor.cx * w
    val cy = anchor.cy * h
    val ed = (anchor.eyeDist * w).coerceAtLeast(24f)

    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(anchor.angleDeg)
    when (lens.id) {
        "y2k_shades" -> {
            val lw = ed * 0.72f
            val lh = ed * 0.4f
            paint.style = Paint.Style.FILL
            paint.color = 0xE60F172A.toInt()
            canvas.drawRoundRect(RectF(-lw - ed * 0.04f, -lh * 0.5f, -ed * 0.04f, lh * 0.5f), lh * 0.42f, lh * 0.42f, paint)
            canvas.drawRoundRect(RectF(ed * 0.04f, -lh * 0.5f, lw + ed * 0.04f, lh * 0.5f), lh * 0.42f, lh * 0.42f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (ed * 0.045f).coerceAtLeast(3f)
            paint.color = 0xFFE2E8F0.toInt()
            canvas.drawRoundRect(RectF(-lw - ed * 0.04f, -lh * 0.5f, -ed * 0.04f, lh * 0.5f), lh * 0.42f, lh * 0.42f, paint)
            canvas.drawRoundRect(RectF(ed * 0.04f, -lh * 0.5f, lw + ed * 0.04f, lh * 0.5f), lh * 0.42f, lh * 0.42f, paint)
            canvas.drawLine(-ed * 0.04f, -lh * 0.1f, ed * 0.04f, -lh * 0.1f, paint)
        }
        "cyber_visor" -> {
            paint.style = Paint.Style.FILL
            paint.color = 0x88A855F7.toInt()
            canvas.drawRoundRect(RectF(-ed * 0.94f, -ed * 0.24f, ed * 0.94f, ed * 0.22f), ed * 0.12f, ed * 0.12f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (ed * 0.03f).coerceAtLeast(2f)
            paint.color = 0xEEFFFFFF.toInt()
            canvas.drawRoundRect(RectF(-ed * 0.94f, -ed * 0.24f, ed * 0.94f, ed * 0.22f), ed * 0.12f, ed * 0.12f, paint)
        }
        "sparkle_blush" -> {
            paint.style = Paint.Style.FILL
            paint.color = 0x55FF7285.toInt()
            canvas.drawOval(RectF(-ed * 0.85f, ed * 0.16f, -ed * 0.25f, ed * 0.52f), paint)
            canvas.drawOval(RectF(ed * 0.25f, ed * 0.16f, ed * 0.85f, ed * 0.52f), paint)
        }
        "cat_glam" -> {
            for (side in listOf(-1f, 1f)) {
                val p = Path().apply {
                    moveTo(side * ed * 0.42f, -ed * 0.96f)
                    lineTo(side * ed * 0.78f, -ed * 1.68f)
                    lineTo(side * ed * 1.04f, -ed * 0.88f)
                    close()
                }
                paint.style = Paint.Style.FILL
                paint.color = 0xEE1C1917.toInt()
                canvas.drawPath(p, paint)
                val inner = Path().apply {
                    moveTo(side * ed * 0.56f, -ed * 0.98f)
                    lineTo(side * ed * 0.76f, -ed * 1.44f)
                    lineTo(side * ed * 0.92f, -ed * 0.92f)
                    close()
                }
                paint.color = 0xCCF472B6.toInt()
                canvas.drawPath(inner, paint)
            }
        }
        "puppy" -> {
            paint.style = Paint.Style.FILL
            paint.color = 0xDD784724.toInt()
            canvas.drawOval(RectF(-ed * 1.16f, -ed * 1.15f, -ed * 0.62f, -ed * 0.35f), paint)
            canvas.drawOval(RectF(ed * 0.62f, -ed * 1.15f, ed * 1.16f, -ed * 0.35f), paint)
            paint.color = 0xFF1E1410.toInt()
            canvas.drawOval(RectF(-ed * 0.18f, ed * 0.26f, ed * 0.18f, ed * 0.48f), paint)
        }
        "kruz_flame" -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (ed * 0.08f).coerceAtLeast(5f)
            paint.color = 0xEEFF4F04.toInt()
            canvas.drawOval(RectF(-ed * 0.88f, -ed * 1.38f, ed * 0.88f, -ed * 1.02f), paint)
        }
        "angel_halo" -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (ed * 0.08f).coerceAtLeast(5f)
            paint.color = 0xFFFDE047.toInt()
            canvas.drawOval(RectF(-ed * 0.86f, -ed * 1.36f, ed * 0.86f, -ed * 1.0f), paint)
        }
        "butterfly_glow" -> {
            paint.style = Paint.Style.FILL
            paint.color = 0xB8C084FC.toInt()
            canvas.drawOval(RectF(-ed * 0.9f, -ed * 1.36f, -ed * 0.38f, -ed * 0.96f), paint)
            canvas.drawOval(RectF(ed * 0.38f, -ed * 1.36f, ed * 0.9f, -ed * 0.96f), paint)
            paint.color = 0xCCFF4F04.toInt()
            canvas.drawOval(RectF(-ed * 0.26f, -ed * 1.56f, ed * 0.26f, -ed * 1.16f), paint)
        }
        else -> Unit
    }
    canvas.restore()
    return out
}

/**
 * Full-screen Kruz Direct In-App Camera with real-time ML Kit Face Detection landmark tracking,
 * EMA smoothing, sculpted vector AR overlays, and baked JPEG capture.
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
            .setMinFaceSize(0.18f)
            .build()
        FaceDetection.getClient(opts)
    }

    DisposableEffect(detector) {
        onDispose { runCatching { detector.close() } }
    }

    LaunchedEffect(shutterFlash) {
        if (shutterFlash) {
            delay(140L)
            shutterFlash = false
        }
    }

    // Live ML Kit face detection loop when an AR lens is active
    LaunchedEffect(activeLensId, front, textureView) {
        if (!activeLens.isAr) {
            faceAnchor = null
            return@LaunchedEffect
        }
        while (true) {
            val tv = textureView
            val bmp = if (tv != null && tv.isAvailable) runCatching { tv.getBitmap(360, 640) }.getOrNull() else null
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
                                        foreheadY = (f.boundingBox.top.toFloat() / h).coerceIn(0f, 1f),
                                        cheekLX = (lCheek?.x ?: (pA.x)) / w,
                                        cheekLY = (lCheek?.y ?: (pA.y + ed * w * 0.4f)) / h,
                                        cheekRX = (rCheek?.x ?: (pB.x)) / w,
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
                    faceAnchor = smoothAnchor(faceAnchor, detected)
                    lastSeenMs = System.currentTimeMillis()
                } else if (System.currentTimeMillis() - lastSeenMs > 400L) {
                    faceAnchor = null
                }
            }
            delay(85L)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        KruzLiveCameraView(
            frontCamera = front,
            onTextureViewReady = { textureView = it },
            controller = controller,
            modifier = Modifier.fillMaxSize(),
        )
        if (activeLens.tintHex != 0L) {
            Box(modifier = Modifier.fillMaxSize().background(Color(activeLens.tintHex)))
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
                            val lw = ed * 0.72f
                            val lh = ed * 0.4f
                            drawRoundRect(
                                color = Color(0xE60F172A),
                                topLeft = Offset(-lw - ed * 0.04f, -lh * 0.5f),
                                size = Size(lw, lh),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(lh * 0.42f),
                            )
                            drawRoundRect(
                                color = Color(0xE60F172A),
                                topLeft = Offset(ed * 0.04f, -lh * 0.5f),
                                size = Size(lw, lh),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(lh * 0.42f),
                            )
                            drawRoundRect(
                                color = Color(0xFFE2E8F0),
                                topLeft = Offset(-lw - ed * 0.04f, -lh * 0.5f),
                                size = Size(lw, lh),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(lh * 0.42f),
                                style = Stroke(width = (ed * 0.045f).coerceAtLeast(3f)),
                            )
                            drawRoundRect(
                                color = Color(0xFFE2E8F0),
                                topLeft = Offset(ed * 0.04f, -lh * 0.5f),
                                size = Size(lw, lh),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(lh * 0.42f),
                                style = Stroke(width = (ed * 0.045f).coerceAtLeast(3f)),
                            )
                            drawLine(
                                color = Color(0xFFE2E8F0),
                                start = Offset(-ed * 0.04f, -lh * 0.1f),
                                end = Offset(ed * 0.04f, -lh * 0.1f),
                                strokeWidth = 5f,
                            )
                        }
                        "cyber_visor" -> {
                            drawRoundRect(
                                color = Color(0x88A855F7),
                                topLeft = Offset(-ed * 0.94f, -ed * 0.24f),
                                size = Size(ed * 1.88f, ed * 0.46f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(ed * 0.12f),
                            )
                            drawRoundRect(
                                color = Color(0xEEFFFFFF),
                                topLeft = Offset(-ed * 0.94f, -ed * 0.24f),
                                size = Size(ed * 1.88f, ed * 0.46f),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(ed * 0.12f),
                                style = Stroke(width = 3f),
                            )
                        }
                        "sparkle_blush" -> {
                            drawOval(color = Color(0x55FF7285), topLeft = Offset(-ed * 0.85f, ed * 0.16f), size = Size(ed * 0.6f, ed * 0.36f))
                            drawOval(color = Color(0x55FF7285), topLeft = Offset(ed * 0.25f, ed * 0.16f), size = Size(ed * 0.6f, ed * 0.36f))
                            drawCircle(color = Color(0xEEFFFFFF), radius = ed * 0.06f, center = Offset(-ed * 0.68f, -ed * 0.02f))
                            drawCircle(color = Color(0xEEFEF9C3), radius = ed * 0.05f, center = Offset(ed * 0.68f, -ed * 0.06f))
                        }
                        "cat_glam" -> {
                            val earL = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.42f, -ed * 0.96f)
                                lineTo(-ed * 0.78f, -ed * 1.68f)
                                lineTo(-ed * 1.04f, -ed * 0.88f)
                                close()
                            }
                            val earR = androidx.compose.ui.graphics.Path().apply {
                                moveTo(ed * 0.42f, -ed * 0.96f)
                                lineTo(ed * 0.78f, -ed * 1.68f)
                                lineTo(ed * 1.04f, -ed * 0.88f)
                                close()
                            }
                            drawPath(earL, color = Color(0xEE1C1917))
                            drawPath(earR, color = Color(0xEE1C1917))
                            val innerL = androidx.compose.ui.graphics.Path().apply {
                                moveTo(-ed * 0.56f, -ed * 0.98f)
                                lineTo(-ed * 0.76f, -ed * 1.44f)
                                lineTo(-ed * 0.92f, -ed * 0.92f)
                                close()
                            }
                            val innerR = androidx.compose.ui.graphics.Path().apply {
                                moveTo(ed * 0.56f, -ed * 0.98f)
                                lineTo(ed * 0.76f, -ed * 1.44f)
                                lineTo(ed * 0.92f, -ed * 0.92f)
                                close()
                            }
                            drawPath(innerL, color = Color(0xCCF472B6))
                            drawPath(innerR, color = Color(0xCCF472B6))
                        }
                        "puppy" -> {
                            drawOval(color = Color(0xDD784724), topLeft = Offset(-ed * 1.16f, -ed * 1.15f), size = Size(ed * 0.54f, ed * 0.8f))
                            drawOval(color = Color(0xDD784724), topLeft = Offset(ed * 0.62f, -ed * 1.15f), size = Size(ed * 0.54f, ed * 0.8f))
                            drawOval(color = Color(0xFF1E1410), topLeft = Offset(-ed * 0.18f, ed * 0.26f), size = Size(ed * 0.36f, ed * 0.22f))
                        }
                        "kruz_flame" -> {
                            drawOval(
                                color = Color(0xEEFF4F04),
                                topLeft = Offset(-ed * 0.88f, -ed * 1.38f),
                                size = Size(ed * 1.76f, ed * 0.36f),
                                style = Stroke(width = (ed * 0.08f).coerceAtLeast(6f)),
                            )
                        }
                        "angel_halo" -> {
                            drawOval(
                                color = Color(0xFFFDE047),
                                topLeft = Offset(-ed * 0.86f, -ed * 1.36f),
                                size = Size(ed * 1.72f, ed * 0.36f),
                                style = Stroke(width = (ed * 0.08f).coerceAtLeast(6f)),
                            )
                        }
                        "butterfly_glow" -> {
                            drawOval(color = Color(0xB8C084FC), topLeft = Offset(-ed * 0.9f, -ed * 1.36f), size = Size(ed * 0.52f, ed * 0.4f))
                            drawOval(color = Color(0xB8C084FC), topLeft = Offset(ed * 0.38f, -ed * 1.36f), size = Size(ed * 0.52f, ed * 0.4f))
                            drawOval(color = Color(0xCCFF4F04), topLeft = Offset(-ed * 0.26f, -ed * 1.56f), size = Size(ed * 0.52f, ed * 0.4f))
                        }
                        else -> Unit
                    }
                }
            }
        }
        if (shutterFlash) {
            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.8f)))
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
                        val rawBmp = runCatching { textureView?.bitmap }.getOrNull()
                        if (rawBmp != null) {
                            shutterFlash = true
                            val savedFile = runCatching {
                                val baked = bakeLensOntoBitmap(rawBmp, activeLens, faceAnchor)
                                val outFile = File(ctx.cacheDir, "kruz_cam_${System.currentTimeMillis()}.jpg")
                                FileOutputStream(outFile).use { fos ->
                                    baked.compress(Bitmap.CompressFormat.JPEG, 92, fos)
                                }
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
