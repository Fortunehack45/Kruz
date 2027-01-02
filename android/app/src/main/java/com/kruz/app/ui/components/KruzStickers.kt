package com.kruz.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Typeface
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.KruzStickerItem
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.util.KruzGifEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.min

/**
 * Global in-memory store for WhatsApp-style Stickers — 100% FREE for all users.
 */
object KruzStickerRegistry {
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _myStickers = MutableStateFlow<List<KruzStickerItem>>(emptyList())
    val myStickers: StateFlow<List<KruzStickerItem>> = _myStickers

    private val _discoverStickers = MutableStateFlow<List<KruzStickerItem>>(emptyList())
    val discoverStickers: StateFlow<List<KruzStickerItem>> = _discoverStickers

    fun isSaved(stickerId: String?, imageUrl: String?): Boolean {
        val list = _myStickers.value
        if (!stickerId.isNullOrBlank() && list.any { it.id == stickerId }) return true
        if (!imageUrl.isNullOrBlank() && list.any { it.imageUrl == imageUrl }) return true
        return false
    }

    suspend fun refresh() {
        if (!KruzSupabaseClient.isSignedIn) return
        val (mine, discover) = KruzSupabaseClient.listMyStickers()
        _myStickers.value = mine.distinctBy { it.id }
        _discoverStickers.value = discover.distinctBy { it.id }
    }

    fun addLocal(item: KruzStickerItem) {
        val savedItem = item.copy(isSaved = true)
        _myStickers.value = listOf(savedItem) + _myStickers.value.filterNot { it.id == savedItem.id || it.imageUrl == savedItem.imageUrl }
        _discoverStickers.value = _discoverStickers.value.map {
            if (it.id == savedItem.id || it.imageUrl == savedItem.imageUrl) it.copy(isSaved = true) else it
        }
    }

    fun removeLocal(stickerId: String) {
        _myStickers.value = _myStickers.value.filterNot { it.id == stickerId }
        _discoverStickers.value = _discoverStickers.value.map {
            if (it.id == stickerId) it.copy(isSaved = false) else it
        }
    }

    /** Survives sheet dismissal so tapping a community sticker reliably saves it. */
    fun saveInBackground(stickerId: String) {
        if (stickerId.isBlank() || !KruzSupabaseClient.isSignedIn) return
        bgScope.launch {
            KruzSupabaseClient.saveStickerToCollection(stickerId = stickerId).onSuccess {
                addLocal(it)
            }
        }
    }
}

/**
 * Crash-safe sticker renderer: static PNG/JPG/WebP stickers use pure Compose [KruzMediaImage]
 * (zero AndroidView / ImageDecoder overhead); animated GIF stickers use off-main-thread
 * [KruzAnimatedImage] with software allocation and transparent background.
 */
@Composable
fun KruzStickerImage(
    url: String,
    isAnimated: Boolean = false,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    if (url.isBlank()) {
        Box(modifier = modifier)
        return
    }
    val looksAnimated = isAnimated ||
        url.substringBefore('?').substringBefore('#').endsWith(".gif", ignoreCase = true)
    if (looksAnimated) {
        KruzAnimatedImage(
            url = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            showPlaceholderBackground = false,
            modifier = modifier,
        )
    } else {
        KruzMediaImage(
            resId = null,
            url = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            maxDecodeDim = 512,
            showPlaceholderBackground = false,
            modifier = modifier,
        )
    }
}

/** Two-pass sampled image decode with EXIF rotation — never calls readBytes() on full photos. */
private fun decodeSampledStickerSource(
    ctx: Context,
    sourceUri: Uri,
    maxDim: Int = 1024,
): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = ctx.contentResolver.openInputStream(sourceUri)?.use {
        BitmapFactory.decodeStream(it, null, opts)
    } ?: return@runCatching null

    val orientation = runCatching {
        ctx.contentResolver.openInputStream(sourceUri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (degrees == 0f) return@runCatching decoded
    val matrix = Matrix().apply { postRotate(degrees) }
    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (rotated !== decoded) decoded.recycle()
    rotated
}.getOrNull()

/**
 * Composites a square WhatsApp-style sticker bitmap with shape cutout, white outline,
 * and proportionally scaled bottom caption text. Works identically at 512px (PNG) and 240px (GIF).
 */
private fun composeStickerBitmap(
    decoded: Bitmap,
    outSize: Int,
    shape: String,
    whiteBorder: Boolean,
    captionText: String,
    reusableTarget: Bitmap? = null,
): Bitmap {
    val scaleFactor = outSize / 512f
    val margin = 20f * scaleFactor
    val borderStroke = if (whiteBorder) 14f * scaleFactor else 0f
    val contentInset = margin + borderStroke

    val out = if (reusableTarget != null && !reusableTarget.isRecycled && reusableTarget.width == outSize && reusableTarget.height == outSize) {
        reusableTarget
    } else {
        Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
    }
    val canvas = Canvas(out)
    canvas.drawColor(android.graphics.Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

    val clipRect = RectF(contentInset, contentInset, outSize - contentInset, outSize - contentInset)
    val borderRect = RectF(margin, margin, outSize - margin, outSize - margin)

    fun buildShapePath(r: RectF): Path = Path().apply {
        when (shape) {
            "circle" -> addOval(r, Path.Direction.CW)
            "square" -> addRoundRect(r, 18f * scaleFactor, 18f * scaleFactor, Path.Direction.CW)
            else -> addRoundRect(r, 76f * scaleFactor, 76f * scaleFactor, Path.Direction.CW)
        }
    }

    if (whiteBorder) {
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
            setShadowLayer(12f * scaleFactor, 0f, 4f * scaleFactor, android.graphics.Color.argb(90, 0, 0, 0))
        }
        canvas.drawPath(buildShapePath(borderRect), borderPaint)
    }

    val minSide = min(decoded.width, decoded.height)
    val srcLeft = (decoded.width - minSide) / 2
    val srcTop = (decoded.height - minSide) / 2
    val srcRect = android.graphics.Rect(srcLeft, srcTop, srcLeft + minSide, srcTop + minSide)

    canvas.save()
    canvas.clipPath(buildShapePath(clipRect))
    canvas.drawBitmap(decoded, srcRect, clipRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    canvas.restore()

    val cleanCaption = captionText.trim().take(26)
    if (cleanCaption.isNotEmpty()) {
        val tSize = outSize * 0.105f
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = tSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = (outSize * 0.02f).coerceAtLeast(2f)
            strokeJoin = Paint.Join.ROUND
            textSize = tSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val y = outSize - margin - (26f * scaleFactor)
        canvas.drawText(cleanCaption, outSize / 2f, y, strokePaint)
        canvas.drawText(cleanCaption, outSize / 2f, y, textPaint)
    }
    return out
}

private fun extractScaledFrame(
    mmr: MediaMetadataRetriever,
    timeUs: Long,
    capDim: Int,
    option: Int = MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
): Bitmap? {
    val safeDim = capDim.coerceIn(128, 640)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
        val scaled = runCatching { mmr.getScaledFrameAtTime(timeUs, option, safeDim, safeDim) }.getOrNull()
        if (scaled != null) return scaled
    }
    val raw = runCatching { mmr.getFrameAtTime(timeUs, option) }.getOrNull() ?: return null
    val maxSide = maxOf(raw.width, raw.height)
    if (maxSide <= safeDim) return raw
    val scale = safeDim.toFloat() / maxSide.toFloat()
    val w = (raw.width * scale).toInt().coerceAtLeast(1)
    val h = (raw.height * scale).toInt().coerceAtLeast(1)
    val resized = Bitmap.createScaledBitmap(raw, w, h, true)
    if (resized !== raw) raw.recycle()
    return resized
}

private suspend fun readVideoStickerInfo(
    ctx: Context,
    uri: Uri,
    frameAtMs: Long = 0L,
): Pair<Long, Bitmap?> = withContext(Dispatchers.IO) {
    val mmr = MediaMetadataRetriever()
    try {
        mmr.setDataSource(ctx, uri)
        val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        val targetUs = (frameAtMs.coerceAtLeast(0L)) * 1000L
        val frame = extractScaledFrame(mmr, targetUs, 512, MediaMetadataRetriever.OPTION_CLOSEST)
            ?: extractScaledFrame(mmr, targetUs, 512, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        durMs to frame
    } catch (_: Throwable) {
        0L to null
    } finally {
        runCatching { mmr.release() }
    }
}

private suspend fun renderVideoStickerGifBytes(
    ctx: Context,
    videoUri: Uri,
    startMs: Long,
    clipDurationMs: Long,
    shape: String,
    whiteBorder: Boolean,
    captionText: String,
    onProgress: (Int) -> Unit,
): ByteArray? = withContext(Dispatchers.IO) {
    val safeClipMs = clipDurationMs.coerceIn(500L, 10_000L)
    val frameCount = (safeClipMs / 160L).toInt().coerceIn(8, 48)
    val delayCs = (safeClipMs / frameCount / 10L).toInt().coerceIn(6, 25)
    val outSize = 240
    val mmr = MediaMetadataRetriever()
    val reusableFrame = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
    try {
        mmr.setDataSource(ctx, videoUri)
        KruzGifEncoder.encodeStreamingAnimatedGif(
            width = outSize,
            height = outSize,
            frameCount = frameCount,
            delayCs = delayCs,
            onProgress = onProgress,
        ) { idx ->
            val tsUs = (startMs.coerceAtLeast(0L) + (idx.toLong() * safeClipMs) / frameCount.toLong()) * 1000L
            val extracted = extractScaledFrame(mmr, tsUs, 280, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: extractScaledFrame(mmr, tsUs, 280, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return@encodeStreamingAnimatedGif null
            val composed = composeStickerBitmap(
                decoded = extracted,
                outSize = outSize,
                shape = shape,
                whiteBorder = whiteBorder,
                captionText = captionText,
                reusableTarget = reusableFrame,
            )
            extracted.recycle()
            composed
        }
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { mmr.release() }
        if (!reusableFrame.isRecycled) reusableFrame.recycle()
    }
}

private fun isVideoUri(ctx: Context, uri: Uri): Boolean {
    val mime = runCatching { ctx.contentResolver.getType(uri).orEmpty().lowercase() }.getOrDefault("")
    if (mime.startsWith("video/")) return true
    val path = uri.toString().substringBefore('?').lowercase()
    return path.endsWith(".mp4") || path.endsWith(".mov") || path.endsWith(".webm") ||
        path.endsWith(".mkv") || path.endsWith(".m4v") || path.endsWith(".3gp")
}

@Composable
fun KruzStickerTabContent(
    searchQuery: String,
    onSelectSticker: (KruzStickerItem) -> Unit,
    onToast: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val myStickers by KruzStickerRegistry.myStickers.collectAsState()
    val discoverStickers by KruzStickerRegistry.discoverStickers.collectAsState()
    var loading by remember { mutableStateOf(myStickers.isEmpty() && discoverStickers.isEmpty()) }
    var showCreator by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        KruzStickerRegistry.refresh()
        loading = false
    }

    val q = searchQuery.trim().lowercase()
    val filteredMine = remember(myStickers, q) {
        val base = myStickers.distinctBy { it.id }
        if (q.isEmpty()) base
        else base.filter {
            it.title.lowercase().contains(q) || it.packName.lowercase().contains(q) || (it.creatorHandle?.lowercase()?.contains(q) == true)
        }
    }
    val filteredDiscover = remember(discoverStickers, myStickers, q) {
        val myIds = myStickers.map { it.id }.toSet()
        discoverStickers.distinctBy { it.id }.filter { it.id !in myIds }.filter {
            q.isEmpty() || it.title.lowercase().contains(q) || it.packName.lowercase().contains(q) || (it.creatorHandle?.lowercase()?.contains(q) == true)
        }
    }

    if (showCreator) {
        KruzStickerCreatorDialog(
            onCreated = { created ->
                KruzStickerRegistry.addLocal(created)
                showCreator = false
                onToast("Sticker added to My Stickers")
            },
            onDismiss = { showCreator = false },
            onToast = onToast,
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = modifier.padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        item(span = { GridItemSpan(4) }) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.brand.copy(alpha = 0.14f))
                    .border(1.dp, p.brand.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .clickable { showCreator = true }
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(p.brand),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.PlusBold, contentDescription = "Create sticker", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Create sticker", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Turn any photo or short video (up to 10s) into a sticker — free for everyone", color = p.inkMuted, fontSize = 11.5.sp)
                }
            }
        }

        if (loading) {
            item(span = { GridItemSpan(4) }) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = p.brand, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                }
            }
        } else {
            item(span = { GridItemSpan(4) }) {
                Text(
                    "My Stickers (${filteredMine.size})",
                    color = p.inkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (filteredMine.isEmpty()) {
                item(span = { GridItemSpan(4) }) {
                    Text(
                        "No stickers yet. Tap Create sticker above or tap any sticker sent in chat to save it here.",
                        color = p.inkMuted,
                        fontSize = 12.5.sp,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            } else {
                items(filteredMine, key = { "my-${it.id}" }) { sticker ->
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgCard.copy(alpha = 0.55f))
                            .clickable { onSelectSticker(sticker) }
                            .padding(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        KruzStickerImage(
                            url = sticker.imageUrl,
                            isAnimated = sticker.isAnimated,
                            contentDescription = sticker.title.ifBlank { "Sticker" },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (sticker.isAnimated) {
                            Text(
                                "GIF",
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xB3000000))
                                    .padding(horizontal = 3.5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }

            if (filteredDiscover.isNotEmpty()) {
                item(span = { GridItemSpan(4) }) {
                    Text(
                        "Community Stickers",
                        color = p.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
                items(filteredDiscover, key = { "disc-${it.id}" }) { sticker ->
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgCard.copy(alpha = 0.45f))
                            .clickable {
                                onSelectSticker(sticker)
                                KruzStickerRegistry.saveInBackground(sticker.id)
                            }
                            .padding(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        KruzStickerImage(
                            url = sticker.imageUrl,
                            isAnimated = sticker.isAnimated,
                            contentDescription = sticker.title.ifBlank { "Sticker" },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (sticker.isAnimated) {
                            Text(
                                "GIF",
                                color = Color.White,
                                fontSize = 8.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xB3000000))
                                    .padding(horizontal = 3.5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun KruzStickerCreatorDialog(
    onCreated: (KruzStickerItem) -> Unit,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit = {},
) {
    val ctx = LocalContext.current
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()

    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var isVideo by remember { mutableStateOf(false) }
    var videoDurationMs by remember { mutableLongStateOf(0L) }
    var trimStartMs by remember { mutableLongStateOf(0L) }
    var clipDurationMs by remember { mutableLongStateOf(5_000L) }
    var sourceBmp by remember { mutableStateOf<Bitmap?>(null) }
    var loadingSource by remember { mutableStateOf(false) }

    var shape by remember { mutableStateOf("rounded") }
    var whiteBorder by remember { mutableStateOf(true) }
    var caption by remember { mutableStateOf("") }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var saving by remember { mutableStateOf(false) }
    var encodeProgressPct by remember { mutableIntStateOf(0) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val videoPicked = isVideoUri(ctx, uri)
            pickedUri = uri
            isVideo = videoPicked
            trimStartMs = 0L
            videoDurationMs = 0L
            clipDurationMs = 10_000L
            sourceBmp = null
            previewBmp = null
        }
    }

    // Load source bitmap ONCE per picked photo or video trim start (never on caption keystrokes!)
    LaunchedEffect(pickedUri, isVideo, trimStartMs) {
        val uri = pickedUri ?: run {
            sourceBmp = null
            return@LaunchedEffect
        }
        loadingSource = true
        if (isVideo) {
            delay(80L)
            val (dur, frame) = readVideoStickerInfo(ctx, uri, trimStartMs)
            if (dur > 0L) {
                videoDurationMs = dur
                val maxClip = minOf(dur, 10_000L)
                if (clipDurationMs > maxClip || (trimStartMs == 0L && clipDurationMs < maxClip)) {
                    clipDurationMs = maxClip
                }
                if (trimStartMs > (dur - clipDurationMs).coerceAtLeast(0L)) {
                    trimStartMs = (dur - clipDurationMs).coerceAtLeast(0L)
                }
            }
            sourceBmp = frame
        } else {
            sourceBmp = withContext(Dispatchers.IO) { decodeSampledStickerSource(ctx, uri, 1024) }
        }
        loadingSource = false
    }

    // Lightweight preview composition (debounced on caption; never recycles bitmap held by Compose state)
    LaunchedEffect(sourceBmp, shape, whiteBorder, caption) {
        val src = sourceBmp ?: run {
            previewBmp = null
            return@LaunchedEffect
        }
        if (caption.isNotEmpty()) delay(100L)
        previewBmp = withContext(Dispatchers.Default) {
            runCatching {
                composeStickerBitmap(
                    decoded = src,
                    outSize = 384,
                    shape = shape,
                    whiteBorder = whiteBorder,
                    captionText = caption,
                )
            }.getOrNull()
        }
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .clickable(enabled = !saving, onClick = onDismiss)
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(22.dp))
                    .clickable(enabled = false) {}
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Create Sticker", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Icon(
                        KruzIcons.XBold,
                        contentDescription = "Close",
                        tint = p.inkSecondary,
                        modifier = Modifier.size(18.dp).clickable { if (!saving) onDismiss() },
                    )
                }

                Box(
                    modifier = Modifier
                        .size(176.dp)
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                        .clickable(enabled = !saving) {
                            runCatching {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = previewBmp
                    when {
                        loadingSource && bmp == null -> {
                            CircularProgressIndicator(color = p.brand, strokeWidth = 2.dp, modifier = Modifier.size(26.dp))
                        }
                        bmp != null && !bmp.isRecycled -> {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Sticker preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().padding(8.dp),
                            )
                            if (isVideo) {
                                Text(
                                    "ANIMATED · ${String.format(Locale.US, "%.1fs", clipDurationMs / 1000f)}",
                                    color = Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = 8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xCC000000))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        else -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(12.dp),
                            ) {
                                Icon(KruzIcons.Image, contentDescription = null, tint = p.brand, modifier = Modifier.size(30.dp))
                                Text(
                                    "Tap to pick photo or video",
                                    color = p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    "Videos up to 10s",
                                    color = p.inkMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }

                if (isVideo && pickedUri != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgCard)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            if (videoDurationMs > 10_000L) "Short video sticker (trim up to 10s)" else "Short video sticker (${String.format(Locale.US, "%.1fs", clipDurationMs / 1000f)} · up to 10s)",
                            color = p.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        if (videoDurationMs > 10_000L) {
                            val maxClipMs = minOf(videoDurationMs, 10_000L).toFloat()
                            val maxStartMs = (videoDurationMs - clipDurationMs).coerceAtLeast(0L).toFloat()
                            Text(
                                "Start: ${String.format(Locale.US, "%.1fs", trimStartMs / 1000f)}",
                                color = p.inkMuted,
                                fontSize = 11.sp,
                            )
                            Slider(
                                value = trimStartMs.toFloat().coerceIn(0f, maxStartMs.coerceAtLeast(1f)),
                                onValueChange = { trimStartMs = it.toLong().coerceIn(0L, maxStartMs.toLong()) },
                                valueRange = 0f..maxStartMs.coerceAtLeast(1f),
                                enabled = !saving,
                                colors = SliderDefaults.colors(thumbColor = p.brand, activeTrackColor = p.brand),
                            )
                            Text(
                                "Length: ${String.format(Locale.US, "%.1fs", clipDurationMs / 1000f)}",
                                color = p.inkMuted,
                                fontSize = 11.sp,
                            )
                            Slider(
                                value = clipDurationMs.toFloat().coerceIn(1000f, maxClipMs),
                                onValueChange = { clipDurationMs = it.toLong().coerceIn(1000L, maxClipMs.toLong()) },
                                valueRange = 1000f..maxClipMs.coerceAtLeast(1001f),
                                enabled = !saving,
                                colors = SliderDefaults.colors(thumbColor = p.brand, activeTrackColor = p.brand),
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("rounded" to "Rounded", "circle" to "Circle", "square" to "Square").forEach { (id, label) ->
                        val active = shape == id
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) p.brand else p.bgCard)
                                .clickable(enabled = !saving) { shape = id }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label, color = if (active) Color.White else p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.bgCard)
                        .clickable(enabled = !saving) { whiteBorder = !whiteBorder }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("White sticker outline", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        if (whiteBorder) "ON" else "OFF",
                        color = if (whiteBorder) p.brand else p.inkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (caption.isEmpty()) {
                        Text("Optional sticker text (e.g. LMAO)", color = p.inkMuted, fontSize = 13.sp)
                    }
                    BasicTextField(
                        value = caption,
                        onValueChange = { caption = it.take(26) },
                        singleLine = true,
                        enabled = !saving,
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                val canCreate = pickedUri != null && sourceBmp != null && !saving && !loadingSource
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(if (canCreate) p.brand else p.bgCard)
                        .clickable(enabled = canCreate) {
                            val uri = pickedUri ?: return@clickable
                            val srcSnapshot = sourceBmp ?: return@clickable
                            saving = true
                            encodeProgressPct = 0
                            scope.launch {
                                val (uploadBytes, ext, mime, animatedFlag) = if (isVideo) {
                                    val gifBytes = renderVideoStickerGifBytes(
                                        ctx = ctx,
                                        videoUri = uri,
                                        startMs = trimStartMs,
                                        clipDurationMs = clipDurationMs,
                                        shape = shape,
                                        whiteBorder = whiteBorder,
                                        captionText = caption,
                                        onProgress = { pct -> encodeProgressPct = pct },
                                    )
                                    if (gifBytes == null || gifBytes.isEmpty()) {
                                        saving = false
                                        onToast("Could not encode video sticker")
                                        return@launch
                                    }
                                    Quad(gifBytes, "gif", "image/gif", true)
                                } else {
                                    val pngBytes = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val outBmp = composeStickerBitmap(
                                                decoded = srcSnapshot,
                                                outSize = 512,
                                                shape = shape,
                                                whiteBorder = whiteBorder,
                                                captionText = caption,
                                            )
                                            val baos = ByteArrayOutputStream()
                                            outBmp.compress(Bitmap.CompressFormat.PNG, 92, baos)
                                            outBmp.recycle()
                                            baos.toByteArray()
                                        }.getOrNull()
                                    }
                                    if (pngBytes == null || pngBytes.isEmpty()) {
                                        saving = false
                                        onToast("Could not process image")
                                        return@launch
                                    }
                                    Quad(pngBytes, "png", "image/png", false)
                                }

                                encodeProgressPct = 100
                                val url = KruzSupabaseClient.uploadMedia(
                                    folder = "stickers",
                                    fileName = "sticker_${System.currentTimeMillis()}.$ext",
                                    bytes = uploadBytes,
                                    contentType = mime,
                                )
                                if (url.isNullOrBlank()) {
                                    saving = false
                                    onToast("Could not upload sticker")
                                    return@launch
                                }
                                KruzSupabaseClient.createSticker(
                                    imageUrl = url,
                                    title = caption.trim(),
                                    packName = "My Stickers",
                                    isAnimated = animatedFlag,
                                ).onSuccess { item ->
                                    saving = false
                                    onCreated(item)
                                }.onFailure { err ->
                                    saving = false
                                    onToast(err.message ?: "Could not save sticker")
                                }
                            }
                        }
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (saving) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Text(
                                if (isVideo && encodeProgressPct in 1..99) "Creating sticker... $encodeProgressPct%" else "Saving...",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    } else {
                        Text(
                            "Save to My Stickers",
                            color = if (canCreate) Color.White else p.inkMuted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

/**
 * WhatsApp-style bottom sheet when a user taps any sticker in chat:
 * lets ANY user add or remove it from their personal "My Stickers" collection.
 */
@Composable
fun KruzStickerInfoSheet(
    stickerId: String?,
    imageUrl: String,
    title: String = "",
    packName: String = "Kruz Stickers",
    creatorHandle: String? = null,
    onDismiss: () -> Unit,
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val myStickers by KruzStickerRegistry.myStickers.collectAsState()
    val existing = remember(myStickers, stickerId, imageUrl) {
        myStickers.firstOrNull {
            (!stickerId.isNullOrBlank() && it.id == stickerId) || it.imageUrl == imageUrl
        }
    }
    var busy by remember { mutableStateOf(false) }

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(156.dp),
                contentAlignment = Alignment.Center,
            ) {
                KruzStickerImage(
                    url = imageUrl,
                    isAnimated = imageUrl.substringBefore('?').substringBefore('#').endsWith(".gif", ignoreCase = true),
                    contentDescription = title.ifBlank { "Sticker" },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                title.ifBlank { packName.ifBlank { "Sticker" } },
                color = p.inkPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (!creatorHandle.isNullOrBlank()) {
                Text(
                    "Created by @$creatorHandle",
                    color = p.inkMuted,
                    fontSize = 12.5.sp,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(if (existing != null) p.bgCard else p.brand)
                    .border(
                        width = if (existing != null) 1.dp else 0.dp,
                        color = if (existing != null) p.borderHairline else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable(enabled = !busy) {
                        busy = true
                        scope.launch {
                            if (existing != null) {
                                KruzSupabaseClient.removeStickerFromCollection(existing.id)
                                    .onSuccess {
                                        KruzStickerRegistry.removeLocal(existing.id)
                                        onToast("Removed from My Stickers")
                                        onDismiss()
                                    }
                                    .onFailure {
                                        onToast(it.message ?: "Could not remove sticker")
                                    }
                            } else {
                                KruzSupabaseClient.saveStickerToCollection(
                                    stickerId = stickerId,
                                    imageUrl = imageUrl,
                                    title = title,
                                    packName = packName,
                                ).onSuccess { saved ->
                                    KruzStickerRegistry.addLocal(saved)
                                    onToast("Added to My Stickers")
                                    onDismiss()
                                }.onFailure {
                                    onToast(it.message ?: "Could not save sticker")
                                }
                            }
                            busy = false
                        }
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        color = if (existing != null) p.inkPrimary else Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp),
                    )
                } else {
                    Text(
                        if (existing != null) "Remove from My Stickers" else "Add to My Stickers",
                        color = if (existing != null) p.crimson else Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}
