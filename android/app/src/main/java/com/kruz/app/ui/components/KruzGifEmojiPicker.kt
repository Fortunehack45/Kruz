package com.kruz.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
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
import com.kruz.app.model.CustomEmojiItem
import com.kruz.app.model.KruzGifItem
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.util.KruzGifEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val CUSTOM_EMOJI_TOKEN_REGEX = Regex("<(a?):([a-zA-Z0-9_]{2,32}):([0-9a-fA-F-]{36})>")
private val TRAILING_SHORTCODE_REGEX = Regex("(?:^|\\s):([a-zA-Z0-9_]{1,24})$")

fun formatCustomEmojiToken(emoji: CustomEmojiItem): String =
    "<${if (emoji.isAnimated) "a" else ""}:${emoji.shortcode}:${emoji.id}>"

fun activeEmojiShortcodeQuery(text: String): String? {
    val m = TRAILING_SHORTCODE_REGEX.find(text) ?: return null
    return m.groupValues.getOrNull(1)
}

fun insertCustomEmojiTokenAtTail(text: String, emoji: CustomEmojiItem): String {
    val token = formatCustomEmojiToken(emoji)
    val m = TRAILING_SHORTCODE_REGEX.find(text) ?: return "$text$token "
    val startIdx = m.range.first
    val prefix = if (startIdx == 0) "" else text.substring(0, startIdx)
    val lead = if (m.value.firstOrNull()?.isWhitespace() == true) m.value.first().toString() else ""
    return "$prefix$lead$token "
}

fun isEmojiOnlyShortMessage(text: String): Boolean {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.length > 160) return false
    var remaining = CUSTOM_EMOJI_TOKEN_REGEX.replace(trimmed) { " \u0001 " }
    val customCount = CUSTOM_EMOJI_TOKEN_REGEX.findAll(trimmed).count()
    remaining = remaining.replace(Regex("\\s+"), "")
    val withoutCustomTokens = remaining.replace("\u0001", "")
    // Check if remaining unicode chars are emoji-like (non-ASCII symbols)
    var unicodeCount = 0
    var i = 0
    while (i < withoutCustomTokens.length) {
        val cp = withoutCustomTokens.codePointAt(i)
        i += Character.charCount(cp)
        if (cp == 0xFE0F || cp == 0x200D) continue
        if (cp < 0x2000) return false
        unicodeCount++
    }
    val total = customCount + unicodeCount
    return total in 1..3
}

/**
 * Global in-memory registry for Discord-style static & animated custom emojis.
 */
object KruzCustomEmojiRegistry {
    private val _byId = MutableStateFlow<Map<String, CustomEmojiItem>>(emptyMap())
    val byId: StateFlow<Map<String, CustomEmojiItem>> = _byId

    private val _mine = MutableStateFlow<List<CustomEmojiItem>>(emptyList())
    val mine: StateFlow<List<CustomEmojiItem>> = _mine

    private val _saved = MutableStateFlow<List<CustomEmojiItem>>(emptyList())
    val saved: StateFlow<List<CustomEmojiItem>> = _saved

    private val _community = MutableStateFlow<List<CustomEmojiItem>>(emptyList())
    val community: StateFlow<List<CustomEmojiItem>> = _community

    private val pendingIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    @Volatile private var hydrated = false

    fun allKnown(): List<CustomEmojiItem> =
        (_mine.value + _saved.value + _community.value).distinctBy { it.id.lowercase() }

    suspend fun refresh(query: String = "") {
        val (m, s, c) = KruzSupabaseClient.listCustomEmojis(query)
        if (query.isBlank()) {
            _mine.value = m
            _saved.value = s
            _community.value = c
            hydrated = true
        }
        val merged = LinkedHashMap<String, CustomEmojiItem>(_byId.value)
        (m + s + c).forEach { merged[it.id.lowercase()] = it }
        _byId.value = merged
    }

    fun ensureHydrated() {
        if (hydrated) return
        scope.launch { runCatching { refresh() } }
    }

    fun registerLocal(item: CustomEmojiItem) {
        _byId.value = _byId.value + (item.id.lowercase() to item)
        _mine.value = (listOf(item) + _mine.value.filterNot { it.id == item.id })
    }

    fun removeLocal(emojiId: String) {
        _mine.value = _mine.value.filterNot { it.id == emojiId }
        _saved.value = _saved.value.filterNot { it.id == emojiId }
        _community.value = _community.value.filterNot { it.id == emojiId }
        _byId.value = _byId.value - emojiId.lowercase()
    }

    fun requestMissing(id: String) {
        val key = id.lowercase()
        if (_byId.value.containsKey(key) || !pendingIds.add(key)) return
        scope.launch {
            delay(80)
            val batch = synchronized(pendingIds) {
                val list = pendingIds.toList()
                pendingIds.clear()
                list
            }
            if (batch.isNotEmpty()) {
                val fetched = KruzSupabaseClient.getCustomEmojisByIds(batch)
                if (fetched.isNotEmpty()) {
                    val merged = LinkedHashMap<String, CustomEmojiItem>(_byId.value)
                    fetched.forEach { merged[it.id.lowercase()] = it }
                    _byId.value = merged
                }
            }
        }
    }

    fun trackUsageInText(text: String) {
        val ids = CUSTOM_EMOJI_TOKEN_REGEX.findAll(text).map { it.groupValues[3] }.distinct().toList()
        if (ids.isEmpty()) return
        scope.launch {
            ids.forEach { KruzSupabaseClient.incrementCustomEmojiUsage(it) }
        }
    }
}

private val STANDARD_EMOJIS = listOf(
    "😂", "😭", "🔥", "❤️", "💀", "✨", "🙌", "👏",
    "😍", "🥹", "😮", "🤔", "😎", "🥳", "🎉", "💯",
    "🙏", "👍", "👎", "👀", "🤝", "🫶", "💔", "😅",
    "🤣", "😤", "🫡", "🤡", "🥶", "🥵", "😴", "🤯",
    "⚡", "🚀", "💎", "👑", "🎯", "🏆", "🎵", "📸",
)

/** Inline autocomplete bar shown above composers when user types `:query`. */
@Composable
fun KruzEmojiShortcodeSuggestions(
    query: String,
    onSelect: (CustomEmojiItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    LaunchedEffect(Unit) { KruzCustomEmojiRegistry.ensureHydrated() }
    val mine by KruzCustomEmojiRegistry.mine.collectAsState()
    val saved by KruzCustomEmojiRegistry.saved.collectAsState()
    val community by KruzCustomEmojiRegistry.community.collectAsState()
    val q = query.trim().lowercase()
    val matches = remember(mine, saved, community, q) {
        (mine + saved + community)
            .distinctBy { it.id.lowercase() }
            .filter { it.shortcode.lowercase().contains(q) }
            .take(8)
    }
    if (matches.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.sheetBg)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp)),
    ) {
        matches.forEachIndexed { idx, em ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(em) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                KruzMediaImage(
                    resId = null,
                    url = em.imageUrl,
                    contentDescription = em.shortcode,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)),
                )
                Text(":${em.shortcode}:", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                if (em.isAnimated) {
                    Text(
                        "GIF",
                        color = p.brand,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(p.brand.copy(alpha = 0.14f))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
            if (idx < matches.lastIndex) HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
        }
    }
}

/**
 * Unified 3-tab Discord-style drawer: GIFs | Custom | Emoji
 */
@Composable
fun KruzGifEmojiSheet(
    initialTab: String = "gif",
    allowGif: Boolean = true,
    onSelectGif: (KruzGifItem) -> Unit,
    onSelectEmoji: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(if (!allowGif && initialTab == "gif") "custom" else initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("trending") }
    var categories by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var gifs by remember { mutableStateOf<List<KruzGifItem>>(emptyList()) }
    var loadingGifs by remember { mutableStateOf(false) }
    var showStudio by remember { mutableStateOf(false) }

    val mine by KruzCustomEmojiRegistry.mine.collectAsState()
    val saved by KruzCustomEmojiRegistry.saved.collectAsState()
    val community by KruzCustomEmojiRegistry.community.collectAsState()

    LaunchedEffect(Unit) {
        KruzCustomEmojiRegistry.refresh()
        if (allowGif) {
            categories = KruzSupabaseClient.fetchGifCategories()
        }
    }

    LaunchedEffect(activeTab, searchQuery, selectedCategory) {
        if (activeTab != "gif" || !allowGif) return@LaunchedEffect
        loadingGifs = true
        if (searchQuery.isNotBlank()) delay(220)
        gifs = KruzSupabaseClient.fetchGifs(query = searchQuery, category = selectedCategory, limit = 30)
        loadingGifs = false
    }

    KruzDraggableSheet(
        defaultHeightFraction = 0.62f,
        onDismiss = onDismiss,
        headerContent = {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val tabs = buildList {
                        if (allowGif) add("gif" to "GIFs")
                        add("custom" to "Custom")
                        add("emoji" to "Emoji")
                    }
                    tabs.forEach { (id, label) ->
                        val active = activeTab == id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) p.brand else p.bgSubtle)
                                .clickable { activeTab = id }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text(
                                label,
                                color = if (active) Color.White else p.inkSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkSecondary, modifier = Modifier.size(14.dp))
                    }
                }
                if (activeTab == "gif" || activeTab == "custom") {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgInput)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        if (activeTab == "gif") "Search animated GIFs..." else "Search custom emojis...",
                                        color = p.inkMuted,
                                        fontSize = 14.sp,
                                    )
                                }
                                inner()
                            },
                        )
                        if (searchQuery.isNotEmpty()) {
                            Icon(
                                KruzIcons.XBold,
                                contentDescription = "Clear",
                                tint = p.inkMuted,
                                modifier = Modifier.size(14.dp).clickable { searchQuery = "" },
                            )
                        }
                    }
                }
            }
        },
    ) {
        when (activeTab) {
            "gif" -> {
                if (categories.isNotEmpty() && searchQuery.isBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        categories.forEach { (id, label) ->
                            val active = selectedCategory == id
                            Text(
                                label,
                                color = if (active) Color.White else p.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (active) p.inkPrimary else p.bgSubtle)
                                    .clickable { selectedCategory = id }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
                if (loadingGifs) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = p.brand, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    }
                } else if (gifs.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("No GIFs found", color = p.inkMuted, fontSize = 13.5.sp)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(gifs, key = { it.id }) { gif ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(126.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.bgSubtle)
                                    .clickable { onSelectGif(gif) },
                            ) {
                                KruzAnimatedImage(
                                    url = gif.previewUrl.ifBlank { gif.url },
                                    contentDescription = gif.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Text(
                                    "GIF",
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0x99000000))
                                        .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                )
                            }
                        }
                    }
                }
            }

            "custom" -> {
                val q = searchQuery.trim().lowercase()
                val myAll = (mine + saved).distinctBy { it.id.lowercase() }.filter { q.isEmpty() || it.shortcode.lowercase().contains(q) }
                val commAll = community.filter { q.isEmpty() || it.shortcode.lowercase().contains(q) }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.brand.copy(alpha = 0.12f))
                                .border(1.dp, p.brand.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .clickable { showStudio = true }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(KruzIcons.PlusBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Create custom emoji", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("Upload static PNG/GIF or animate with Motion Studio", color = p.inkMuted, fontSize = 11.5.sp)
                            }
                        }
                    }
                    if (myAll.isNotEmpty()) {
                        item {
                            Text("My Emojis", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        item {
                            CustomEmojiGridRows(items = myAll) { em ->
                                scope.launch { KruzSupabaseClient.incrementCustomEmojiUsage(em.id) }
                                onSelectEmoji(formatCustomEmojiToken(em))
                            }
                        }
                    }
                    if (commAll.isNotEmpty()) {
                        item {
                            Text("Campus Public", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        item {
                            CustomEmojiGridRows(items = commAll) { em ->
                                scope.launch { KruzSupabaseClient.incrementCustomEmojiUsage(em.id) }
                                onSelectEmoji(formatCustomEmojiToken(em))
                            }
                        }
                    }
                    if (myAll.isEmpty() && commAll.isEmpty()) {
                        item {
                            Text(
                                "No custom emojis yet. Tap above to create your first static or moving emoji!",
                                color = p.inkMuted,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                            )
                        }
                    }
                }
            }

            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(8),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(STANDARD_EMOJIS) { em ->
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectEmoji(em) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(em, fontSize = 24.sp)
                        }
                    }
                }
            }
        }
    }

    if (showStudio) {
        KruzCustomEmojiStudioSheet(
            onCreated = { created ->
                KruzCustomEmojiRegistry.registerLocal(created)
                showStudio = false
                onSelectEmoji(formatCustomEmojiToken(created))
            },
            onDismiss = { showStudio = false },
        )
    }
}

@Composable
private fun CustomEmojiGridRows(
    items: List<CustomEmojiItem>,
    onPick: (CustomEmojiItem) -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(5).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { em ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgSubtle)
                            .clickable { onPick(em) }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        KruzMediaImage(
                            resId = null,
                            url = em.imageUrl,
                            contentDescription = em.shortcode,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(34.dp),
                        )
                        Text(
                            ":${em.shortcode}:",
                            color = p.inkMuted,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Motion Emoji Studio: pick image/GIF, choose motion preset, validate :shortcode:, upload & save.
 */
@Composable
fun KruzCustomEmojiStudioSheet(
    onCreated: (CustomEmojiItem) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var shortcode by remember { mutableStateOf("") }
    var preset by remember { mutableStateOf("bounce") }
    var isPublic by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            pickedUri = uri
            errorMsg = null
            scope.launch(Dispatchers.IO) {
                val bmp = runCatching {
                    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
                withContext(Dispatchers.Main) { previewBmp = bmp }
            }
        }
    }

    KruzDraggableSheet(
        defaultHeightFraction = 0.72f,
        onDismiss = onDismiss,
        headerContent = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Emoji Studio", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkSecondary, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Preview dark & light chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(Color(0xFF14161B) to "Dark", Color(0xFFF3F4F6) to "Light").forEach { (bg, label) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                            .clickable {
                                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            }
                            .padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val b = previewBmp
                        if (b != null) {
                            androidx.compose.foundation.Image(
                                bitmap = b.asImageBitmap(),
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                            )
                        } else {
                            Icon(KruzIcons.Image, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(30.dp))
                        }
                        Text(label, color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // Pick button
            Text(
                if (pickedUri == null) "Choose PNG, JPG, WebP or GIF" else "Change image",
                color = p.brand,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.brand.copy(alpha = 0.12f))
                    .clickable {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    .padding(vertical = 10.dp),
            )

            // Motion preset chips
            Text("Motion Preset", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                KruzGifEncoder.MOTION_PRESETS.forEach { (id, label) ->
                    val active = preset == id
                    Text(
                        label,
                        color = if (active) Color.White else p.inkSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (active) p.brand else p.bgSubtle)
                            .clickable { preset = id }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }

            // Shortcode input
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Shortcode", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bgInput)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(":", color = p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    BasicTextField(
                        value = shortcode,
                        onValueChange = { raw ->
                            shortcode = raw.lowercase().replace(Regex("[^a-z0-9_]"), "").take(24)
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (shortcode.isEmpty()) Text("campus_vibe", color = p.inkMuted, fontSize = 14.sp)
                            inner()
                        },
                    )
                    Text(":", color = p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Public on campus", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                    Text("Let others discover and save this emoji", color = p.inkMuted, fontSize = 11.5.sp)
                }
                Switch(checked = isPublic, onCheckedChange = { isPublic = it })
            }

            errorMsg?.let { Text(it, color = p.crimson, fontSize = 12.sp) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (!busy && previewBmp != null && shortcode.length >= 2) p.brand else p.bgSubtle)
                    .clickable(enabled = !busy && previewBmp != null && shortcode.length >= 2) {
                        val bmp = previewBmp ?: return@clickable
                        busy = true
                        errorMsg = null
                        scope.launch {
                            val (bytes, mime, isAnim) = withContext(Dispatchers.Default) {
                                KruzGifEncoder.encodeMotionEmoji(bmp, preset)
                            }
                            val ext = if (isAnim) "gif" else "png"
                            val uploaded = KruzSupabaseClient.uploadCustomEmojiBytes(bytes, mime, "${shortcode}.$ext")
                            if (uploaded.isNullOrBlank()) {
                                errorMsg = "Upload failed. Try again."
                                busy = false
                                return@launch
                            }
                            val created = KruzSupabaseClient.createCustomEmoji(shortcode, uploaded, isAnim, isPublic)
                            busy = false
                            created.onSuccess { onCreated(it) }
                                .onFailure { errorMsg = it.message ?: "Could not save emoji" }
                        }
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (busy) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Text("Create Emoji", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Tap-to-inspect custom emoji modal with Save / Delete action. */
@Composable
fun KruzEmojiInspectorDialog(
    emoji: CustomEmojiItem,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var saved by remember(emoji.id) { mutableStateOf(emoji.saved) }
    val isMine = KruzSupabaseClient.currentUserId?.let { it == emoji.creatorId } == true

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(p.sheetBg)
                .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KruzMediaImage(
                resId = null,
                url = emoji.imageUrl,
                contentDescription = emoji.shortcode,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(92.dp),
            )
            Text(":${emoji.shortcode}:", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            if (!emoji.creatorHandle.isNullOrBlank()) {
                Text("by @${emoji.creatorHandle}", color = p.inkMuted, fontSize = 12.5.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (isMine) {
                    Text(
                        "Delete",
                        color = p.crimson,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(p.crimson.copy(alpha = 0.14f))
                            .clickable {
                                scope.launch {
                                    if (KruzSupabaseClient.deleteCustomEmoji(emoji.id)) {
                                        KruzCustomEmojiRegistry.removeLocal(emoji.id)
                                    }
                                    onDismiss()
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                } else {
                    Text(
                        if (saved) "Saved" else "Save Emoji",
                        color = if (saved) p.inkPrimary else Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (saved) p.bgSubtle else p.brand)
                            .clickable {
                                scope.launch {
                                    val res = KruzSupabaseClient.toggleSaveCustomEmoji(emoji.id)
                                    if (res != null) {
                                        saved = res
                                        KruzCustomEmojiRegistry.refresh()
                                    }
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
                Text(
                    "Close",
                    color = p.inkSecondary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(p.bgSubtle)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }
        }
    }
}
