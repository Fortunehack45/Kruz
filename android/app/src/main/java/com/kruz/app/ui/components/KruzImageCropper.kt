package com.kruz.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

enum class KruzCropAspect {
    AVATAR_CIRCLE,
    AVATAR_SQUARE,
    BANNER_3_1,
}

data class KruzCroppedImage(
    val bitmap: ImageBitmap,
    val jpegBytes: ByteArray,
)

/**
 * Reusable X-style full-screen interactive image crop & adjust editor.
 * Used identically for User Profile, Community, and Group Chat avatars & banners.
 */
@Composable
fun KruzImageCropperOverlay(
    sourceUri: Uri?,
    previewBitmap: Bitmap? = null,
    aspect: KruzCropAspect,
    title: String = "Move and scale",
    onCancel: () -> Unit,
    onApply: (KruzCroppedImage) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    var loadedBmp by remember(sourceUri, previewBitmap) { mutableStateOf(previewBitmap) }
    var loadError by remember(sourceUri) { mutableStateOf(false) }
    var applying by remember { mutableStateOf(false) }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var showGrid by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUri, previewBitmap) {
        if (previewBitmap != null) {
            loadedBmp = previewBitmap
            loadError = false
            return@LaunchedEffect
        }
        if (sourceUri == null) {
            loadError = true
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sample = 1
                val maxSide = max(bounds.outWidth, bounds.outHeight)
                while (maxSide / sample > 1600) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                val raw = ctx.contentResolver.openInputStream(sourceUri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: return@runCatching null

                val rotation = runCatching {
                    ctx.contentResolver.openInputStream(sourceUri)?.use { stream ->
                        when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                            else -> 0f
                        }
                    } ?: 0f
                }.getOrDefault(0f)

                if (rotation != 0f) {
                    val m = Matrix().apply { postRotate(rotation) }
                    Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also {
                        if (it !== raw) raw.recycle()
                    }
                } else {
                    raw
                }
            }.getOrNull()
        }
        loadedBmp = decoded
        loadError = decoded == null
    }

    val cropRect: Rect = remember(viewportSize, aspect, density) {
        if (viewportSize.width == 0 || viewportSize.height == 0) {
            Rect.Zero
        } else {
            val padPx = with(density) { 24.dp.toPx() }
            val vw = viewportSize.width.toFloat()
            val vh = viewportSize.height.toFloat()
            when (aspect) {
                KruzCropAspect.AVATAR_CIRCLE, KruzCropAspect.AVATAR_SQUARE -> {
                    val side = (minOf(vw, vh) - padPx * 2f).coerceAtLeast(120f)
                    val left = (vw - side) / 2f
                    val top = (vh - side) / 2f
                    Rect(left, top, left + side, top + side)
                }
                KruzCropAspect.BANNER_3_1 -> {
                    val maxW = (vw - padPx * 2f).coerceAtLeast(160f)
                    val maxHBasedW = ((vh - padPx * 2f) * 3f).coerceAtLeast(160f)
                    val w = minOf(maxW, maxHBasedW)
                    val h = (w / 3f).coerceAtLeast(minOf(60f, vh))
                    val left = (vw - w) / 2f
                    val top = (vh - h) / 2f
                    Rect(left, top, left + w, top + h)
                }
            }
        }
    }

    fun clampOffsets(rawBmp: Bitmap, targetZoom: Float, rawX: Float, rawY: Float): Offset {
        if (cropRect.isEmpty) return Offset.Zero
        val baseScale = max(cropRect.width / rawBmp.width.toFloat(), cropRect.height / rawBmp.height.toFloat())
        val totalScale = baseScale * targetZoom
        val drawW = rawBmp.width * totalScale
        val drawH = rawBmp.height * totalScale
        val maxX = ((drawW - cropRect.width) / 2f).coerceAtLeast(0f)
        val maxY = ((drawH - cropRect.height) / 2f).coerceAtLeast(0f)
        return Offset(rawX.coerceIn(-maxX, maxX), rawY.coerceIn(-maxY, maxY))
    }

    LaunchedEffect(cropRect, loadedBmp) {
        val bmp = loadedBmp ?: return@LaunchedEffect
        if (!cropRect.isEmpty) {
            val c = clampOffsets(bmp, zoom, offsetX, offsetY)
            offsetX = c.x
            offsetY = c.y
        }
    }

    val canApply = loadedBmp != null && !applying && !cropRect.isEmpty

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xE6000000))
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Cancel",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable(enabled = !applying, onClick = onCancel),
                )
                Text(
                    title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (canApply) Color.White else Color(0xFF3A3A40))
                        .clickable(enabled = canApply) {
                            val bmp = loadedBmp ?: return@clickable
                            applying = true
                            val capturedZoom = zoom
                            val capturedX = offsetX
                            val capturedY = offsetY
                            val capturedCrop = cropRect
                            val capturedVp = viewportSize
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    renderCroppedBitmap(
                                        src = bmp,
                                        aspect = aspect,
                                        cropRect = capturedCrop,
                                        viewportSize = capturedVp,
                                        zoom = capturedZoom,
                                        offsetX = capturedX,
                                        offsetY = capturedY,
                                    )
                                }
                                applying = false
                                onApply(result)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (applying) "Saving..." else "Apply",
                        color = if (canApply) Color(0xFF0B0B0D) else Color(0xFF8C8C94),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Gesture Viewport + Mask Cutout
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(loadedBmp, cropRect) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            val bmp = loadedBmp ?: return@detectTransformGestures
                            showGrid = true
                            val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                            val clamped = clampOffsets(bmp, nextZoom, offsetX + pan.x, offsetY + pan.y)
                            zoom = nextZoom
                            offsetX = clamped.x
                            offsetY = clamped.y
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = loadedBmp
                if (bmp != null && !cropRect.isEmpty) {
                    val baseScale = max(cropRect.width / bmp.width.toFloat(), cropRect.height / bmp.height.toFloat())
                    val totalScale = baseScale * zoom
                    val imgDpW = with(density) { (bmp.width * totalScale).toDp() }
                    val imgDpH = with(density) { (bmp.height * totalScale).toDp() }

                    Image(
                        bitmap = remember(bmp) { bmp.asImageBitmap() },
                        contentDescription = "Adjust image",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .requiredSize(imgDpW, imgDpH)
                            .graphicsLayer {
                                translationX = offsetX
                                translationY = offsetY
                            },
                    )
                } else if (loadError) {
                    Text("Could not load photo", color = Color(0xFF9CA3AF), fontSize = 14.sp)
                } else {
                    Text("Loading photo...", color = Color(0xFF9CA3AF), fontSize = 14.sp)
                }

                // Cutout scrim + crisp border + 3x3 rule-of-thirds grid
                val sqRadiusPx = with(density) { 28.dp.toPx() }
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (cropRect.isEmpty) return@Canvas
                    val cutout = Path().apply {
                        when (aspect) {
                            KruzCropAspect.AVATAR_CIRCLE -> addOval(cropRect)
                            KruzCropAspect.AVATAR_SQUARE -> addRoundRect(
                                RoundRect(
                                    rect = cropRect,
                                    cornerRadius = CornerRadius(sqRadiusPx, sqRadiusPx),
                                ),
                            )
                            KruzCropAspect.BANNER_3_1 -> addRect(cropRect)
                        }
                    }

                    clipPath(cutout, clipOp = ClipOp.Difference) {
                        drawRect(color = Color(0xB8000000))
                    }

                    if (showGrid || zoom > 1.02f) {
                        val gridColor = Color.White.copy(alpha = 0.28f)
                        for (i in 1..2) {
                            val gx = cropRect.left + cropRect.width * (i / 3f)
                            val gy = cropRect.top + cropRect.height * (i / 3f)
                            drawLine(gridColor, Offset(gx, cropRect.top), Offset(gx, cropRect.bottom), strokeWidth = 1f)
                            drawLine(gridColor, Offset(cropRect.left, gy), Offset(cropRect.right, gy), strokeWidth = 1f)
                        }
                    }

                    when (aspect) {
                        KruzCropAspect.AVATAR_CIRCLE -> drawOval(
                            color = Color.White,
                            topLeft = cropRect.topLeft,
                            size = Size(cropRect.width, cropRect.height),
                            style = Stroke(width = 1.6.dp.toPx()),
                        )
                        KruzCropAspect.AVATAR_SQUARE -> drawRoundRect(
                            color = Color.White,
                            topLeft = cropRect.topLeft,
                            size = Size(cropRect.width, cropRect.height),
                            cornerRadius = CornerRadius(sqRadiusPx, sqRadiusPx),
                            style = Stroke(width = 1.6.dp.toPx()),
                        )
                        KruzCropAspect.BANNER_3_1 -> drawRect(
                            color = Color.White,
                            topLeft = cropRect.topLeft,
                            size = Size(cropRect.width, cropRect.height),
                            style = Stroke(width = 1.6.dp.toPx()),
                        )
                    }
                }
            }

            // Bottom Zoom Track + Reset
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xE6000000))
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    if (aspect == KruzCropAspect.BANNER_3_1) "Drag and pinch to frame banner" else "Drag and pinch to frame photo",
                    color = Color(0xFFB3B3BC),
                    fontSize = 12.5.sp,
                )
                Row(
                    modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        "−",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            val bmp = loadedBmp ?: return@clickable
                            val nextZoom = (zoom - 0.25f).coerceIn(1f, 4f)
                            val clamped = clampOffsets(bmp, nextZoom, offsetX, offsetY)
                            zoom = nextZoom
                            offsetX = clamped.x
                            offsetY = clamped.y
                        },
                    )
                    val trackWidthState = remember { mutableFloatStateOf(1f) }
                    val frac = ((zoom - 1f) / 3f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .onSizeChanged { trackWidthState.floatValue = it.width.toFloat().coerceAtLeast(1f) }
                            .pointerInput(loadedBmp, cropRect) {
                                detectTapGestures { pos ->
                                    val bmp = loadedBmp ?: return@detectTapGestures
                                    val f = (pos.x / trackWidthState.floatValue).coerceIn(0f, 1f)
                                    val nextZoom = 1f + f * 3f
                                    val clamped = clampOffsets(bmp, nextZoom, offsetX, offsetY)
                                    zoom = nextZoom
                                    offsetX = clamped.x
                                    offsetY = clamped.y
                                }
                            }
                            .pointerInput(loadedBmp, cropRect) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    val bmp = loadedBmp ?: return@detectHorizontalDragGestures
                                    val f = (change.position.x / trackWidthState.floatValue).coerceIn(0f, 1f)
                                    val nextZoom = 1f + f * 3f
                                    val clamped = clampOffsets(bmp, nextZoom, offsetX, offsetY)
                                    zoom = nextZoom
                                    offsetX = clamped.x
                                    offsetY = clamped.y
                                    showGrid = true
                                }
                            },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF3A3A40)),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frac.coerceAtLeast(0.01f))
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF4F04)),
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width * frac
                            drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(cx, size.height / 2f))
                        }
                    }
                    Text(
                        "+",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable {
                            val bmp = loadedBmp ?: return@clickable
                            val nextZoom = (zoom + 0.25f).coerceIn(1f, 4f)
                            val clamped = clampOffsets(bmp, nextZoom, offsetX, offsetY)
                            zoom = nextZoom
                            offsetX = clamped.x
                            offsetY = clamped.y
                        },
                    )
                }
                AnimatedVisibility(visible = zoom > 1.02f || offsetX != 0f || offsetY != 0f, enter = fadeIn(), exit = fadeOut()) {
                    Text(
                        "Reset",
                        color = Color(0xFFFF4F04),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                zoom = 1f
                                offsetX = 0f
                                offsetY = 0f
                                showGrid = false
                            }
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                    )
                }
            }
        }
    }
}

private fun renderCroppedBitmap(
    src: Bitmap,
    aspect: KruzCropAspect,
    cropRect: Rect,
    viewportSize: IntSize,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
): KruzCroppedImage {
    val outW = if (aspect == KruzCropAspect.BANNER_3_1) 1800 else 1080
    val outH = if (aspect == KruzCropAspect.BANNER_3_1) 600 else 1080

    val baseScale = max(cropRect.width / src.width.toFloat(), cropRect.height / src.height.toFloat())
    val totalScale = baseScale * zoom
    val drawW = src.width * totalScale
    val drawH = src.height * totalScale

    val vpCenterX = viewportSize.width / 2f
    val vpCenterY = viewportSize.height / 2f
    val imgLeft = vpCenterX - drawW / 2f + offsetX
    val imgTop = vpCenterY - drawH / 2f + offsetY

    val srcLeft = ((cropRect.left - imgLeft) / totalScale).coerceIn(0f, (src.width - 1).toFloat())
    val srcTop = ((cropRect.top - imgTop) / totalScale).coerceIn(0f, (src.height - 1).toFloat())
    val srcW = (cropRect.width / totalScale).coerceIn(1f, src.width - srcLeft)
    val srcH = (cropRect.height / totalScale).coerceIn(1f, src.height - srcTop)

    val cropped = Bitmap.createBitmap(
        src,
        srcLeft.roundToInt().coerceIn(0, src.width - 1),
        srcTop.roundToInt().coerceIn(0, src.height - 1),
        srcW.roundToInt().coerceAtLeast(1).coerceAtMost(src.width - srcLeft.roundToInt().coerceIn(0, src.width - 1)),
        srcH.roundToInt().coerceAtLeast(1).coerceAtMost(src.height - srcTop.roundToInt().coerceIn(0, src.height - 1)),
    )
    val scaled = Bitmap.createScaledBitmap(cropped, outW, outH, true)
    if (scaled !== cropped && cropped !== src) cropped.recycle()

    val baos = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, 92, baos)
    return KruzCroppedImage(bitmap = scaled.asImageBitmap(), jpegBytes = baos.toByteArray())
}
