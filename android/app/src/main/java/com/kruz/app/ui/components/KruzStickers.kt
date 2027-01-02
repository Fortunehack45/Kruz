package com.kruz.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.KruzStickerItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.min

/**
 * Global in-memory store for WhatsApp-style Stickers — 100% FREE for all users.
 */
object KruzStickerRegistry {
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
        _myStickers.value = mine
        _discoverStickers.value = discover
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
}

/**
 * Renders a 512x512 WhatsApp-spec transparent PNG sticker with optional shape cutout,
 * crisp white WhatsApp sticker outline, and optional bottom caption text.
 */
private suspend fun renderStickerPngBytes(
    ctx: Context,
    sourceUri: Uri,
    shape: String, // "rounded" | "circle" | "square"
    whiteBorder: Boolean,
    captionText: String,
): ByteArray? = withContext(Dispatchers.IO) {
    runCatching {
        val rawBytes = ctx.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() } ?: return@runCatching null
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null

        val outSize = 512
        val margin = 20f
        val borderStroke = if (whiteBorder) 14f else 0f
        val contentInset = margin + borderStroke

        val out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val clipRect = RectF(contentInset, contentInset, outSize - contentInset, outSize - contentInset)
        val borderRect = RectF(margin, margin, outSize - margin, outSize - margin)

        fun buildShapePath(r: RectF): Path = Path().apply {
            when (shape) {
                "circle" -> addOval(r, Path.Direction.CW)
                "square" -> addRoundRect(r, 18f, 18f, Path.Direction.CW)
                else -> addRoundRect(r, 76f, 76f, Path.Direction.CW)
            }
        }

        if (whiteBorder) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                style = Paint.Style.FILL
                setShadowLayer(12f, 0f, 4f, android.graphics.Color.argb(90, 0, 0, 0))
            }
            canvas.drawPath(buildShapePath(borderRect), borderPaint)
        }

        // Center-crop source bitmap into clipRect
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
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 54f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.BLACK
                style = Paint.Style.STROKE
                strokeWidth = 10f
                strokeJoin = Paint.Join.ROUND
                textSize = 54f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val y = outSize - margin - 26f
            canvas.drawText(cleanCaption, outSize / 2f, y, strokePaint)
            canvas.drawText(cleanCaption, outSize / 2f, y, textPaint)
        }

        val baos = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.PNG, 95, baos)
        out.recycle()
        decoded.recycle()
        baos.toByteArray()
    }.getOrNull()
}

@Composable
fun KruzStickerTabContent(
    searchQuery: String,
    onSelectSticker: (KruzStickerItem) -> Unit,
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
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
        if (q.isEmpty()) myStickers
        else myStickers.filter {
            it.title.lowercase().contains(q) || it.packName.lowercase().contains(q) || (it.creatorHandle?.lowercase()?.contains(q) == true)
        }
    }
    val filteredDiscover = remember(discoverStickers, myStickers, q) {
        val myIds = myStickers.map { it.id }.toSet()
        discoverStickers.filter { it.id !in myIds }.filter {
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
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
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
                    Text("Turn any photo into a sticker — free for everyone", color = p.inkMuted, fontSize = 11.5.sp)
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
                        KruzAnimatedImage(
                            url = sticker.imageUrl,
                            contentDescription = sticker.title.ifBlank { "Sticker" },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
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
                                scope.launch {
                                    KruzSupabaseClient.saveStickerToCollection(stickerId = sticker.id).onSuccess {
                                        KruzStickerRegistry.addLocal(it)
                                    }
                                }
                            }
                            .padding(6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        KruzAnimatedImage(
                            url = sticker.imageUrl,
                            contentDescription = sticker.title.ifBlank { "Sticker" },
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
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
    var shape by remember { mutableStateOf("rounded") }
    var whiteBorder by remember { mutableStateOf(true) }
    var caption by remember { mutableStateOf("") }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var saving by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pickedUri = uri
    }

    LaunchedEffect(pickedUri, shape, whiteBorder, caption) {
        val uri = pickedUri ?: run {
            previewBmp = null
            return@LaunchedEffect
        }
        val bytes = renderStickerPngBytes(ctx, uri, shape, whiteBorder, caption)
        previewBmp = if (bytes != null) {
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
        } else null
    }

    Dialog(onDismissRequest = { if (!saving) onDismiss() }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(p.bgSubtle)
                .border(1.dp, p.borderHairline, RoundedCornerShape(22.dp))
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
                    .clickable {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBmp
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Sticker preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                    )
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(KruzIcons.Image, contentDescription = null, tint = p.brand, modifier = Modifier.size(30.dp))
                        Text("Tap to pick photo", color = p.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                            .clickable { shape = id }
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
                    .clickable { whiteBorder = !whiteBorder }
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
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
                    cursorBrush = SolidColor(p.brand),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val canCreate = pickedUri != null && !saving
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(if (canCreate) p.brand else p.bgCard)
                    .clickable(enabled = canCreate) {
                        val uri = pickedUri ?: return@clickable
                        saving = true
                        scope.launch {
                            val pngBytes = renderStickerPngBytes(ctx, uri, shape, whiteBorder, caption)
                            if (pngBytes == null) {
                                saving = false
                                onToast("Could not process image")
                                return@launch
                            }
                            val url = KruzSupabaseClient.uploadMedia(
                                folder = "stickers",
                                fileName = "sticker_${System.currentTimeMillis()}.png",
                                bytes = pngBytes,
                                contentType = "image/png",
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
                                isAnimated = false,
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
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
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
        defaultHeightFraction = 0.44f,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(156.dp),
                contentAlignment = Alignment.Center,
            ) {
                KruzAnimatedImage(
                    url = imageUrl,
                    contentDescription = title.ifBlank { "Sticker" },
                    contentScale = ContentScale.Fit,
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
