package com.kruz.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CustomEmojiItem
import com.kruz.app.model.KruzGifItem
import com.kruz.app.model.UserSearchHistoryItem
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.util.KruzEmojiCatalog
import com.kruz.app.util.KruzEmojiCategory
import com.kruz.app.util.KruzEmojiEntry
import com.kruz.app.util.KruzGifEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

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
    var unicodeCount = 0
    var i = 0
    while (i < withoutCustomTokens.length) {
        val cp = withoutCustomTokens.codePointAt(i)
        i += Character.charCount(cp)
        if (cp == 0xFE0F || cp == 0x200D || cp in 0x1F3FB..0x1F3FF) continue
        if (cp < 0x2000) return false
        unicodeCount++
    }
    val total = customCount + unicodeCount
    return total in 1..3
}

fun sanitizeCustomEmojisForPlainText(text: String): String =
    CUSTOM_EMOJI_TOKEN_REGEX.replace(text) { ":${it.groupValues[2]}:" }

/**
 * Global in-memory registry for Discord-style static & animated custom emojis.
 * Premium+ gating, creator ownership, Copy/Save, and mutual 1:1 DM peer sharing.
 */
object KruzCustomEmojiRegistry {
    private val _byId = MutableStateFlow<Map<String, CustomEmojiItem>>(emptyMap())
    val byId: StateFlow<Map<String, CustomEmojiItem>> = _byId

    private val _isPremium = MutableStateFlow(false)
    val isPremium: StateFlow<Boolean> = _isPremium

    private val _mine = MutableStateFlow<List<CustomEmojiItem>>(emptyList())
    val mine: StateFlow<List<CustomEmojiItem>> = _mine

    private val _saved = MutableStateFlow<List<CustomEmojiItem>>(emptyList())
    val saved: StateFlow<List<CustomEmojiItem>> = _saved

    private val _dmPeerByUserId = MutableStateFlow<Map<String, List<CustomEmojiItem>>>(emptyMap())
    val dmPeerByUserId: StateFlow<Map<String, List<CustomEmojiItem>>> = _dmPeerByUserId

    private val pendingIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    @Volatile private var hydrated = false

    fun allKnown(dmPeerUserId: String? = null): List<CustomEmojiItem> {
        val peerList = dmPeerUserId?.lowercase()?.let { _dmPeerByUserId.value[it] }.orEmpty()
        return (_mine.value + _saved.value + peerList).distinctBy { it.id.lowercase() }
    }

    suspend fun refresh(query: String = "", dmPeerUserId: String? = null) {
        val cleanPeer = dmPeerUserId?.trim()?.takeIf { it.length == 36 }
        val res = KruzSupabaseClient.listCustomEmojis(query = query, dmPeerUserId = cleanPeer)
        _isPremium.value = res.isPremium
        if (query.isBlank()) {
            _mine.value = res.mine
            _saved.value = res.saved
            if (cleanPeer != null) {
                _dmPeerByUserId.value = _dmPeerByUserId.value + (cleanPeer.lowercase() to res.dmPeer)
            }
            hydrated = true
        } else if (cleanPeer != null && res.dmPeer.isNotEmpty()) {
            val prev = _dmPeerByUserId.value[cleanPeer.lowercase()].orEmpty()
            _dmPeerByUserId.value = _dmPeerByUserId.value + (cleanPeer.lowercase() to (res.dmPeer + prev).distinctBy { it.id.lowercase() })
        }
        val merged = LinkedHashMap<String, CustomEmojiItem>(_byId.value)
        (res.mine + res.saved + res.dmPeer).forEach { merged[it.id.lowercase()] = it }
        _byId.value = merged
    }

    fun ensureHydrated(dmPeerUserId: String? = null) {
        val cleanPeer = dmPeerUserId?.trim()?.takeIf { it.length == 36 }
        if (hydrated && (cleanPeer == null || _dmPeerByUserId.value.containsKey(cleanPeer.lowercase()))) return
        scope.launch { runCatching { refresh(dmPeerUserId = cleanPeer) } }
    }

    fun registerLocal(item: CustomEmojiItem) {
        _byId.value = _byId.value + (item.id.lowercase() to item)
        _mine.value = (listOf(item) + _mine.value.filterNot { it.id == item.id })
    }

    fun registerDisplayOnly(item: CustomEmojiItem) {
        if (_byId.value.containsKey(item.id.lowercase())) return
        _byId.value = _byId.value + (item.id.lowercase() to item)
    }

    fun renameLocal(updated: CustomEmojiItem) {
        _byId.value = _byId.value + (updated.id.lowercase() to updated)
        _mine.value = _mine.value.map { if (it.id == updated.id) updated else it }
        _saved.value = _saved.value.map { if (it.id == updated.id) updated else it }
        _dmPeerByUserId.value = _dmPeerByUserId.value.mapValues { (_, list) ->
            list.map { if (it.id == updated.id) updated else it }
        }
    }

    fun removeLocal(emojiId: String) {
        _mine.value = _mine.value.filterNot { it.id == emojiId }
        _saved.value = _saved.value.filterNot { it.id == emojiId }
        _dmPeerByUserId.value = _dmPeerByUserId.value.mapValues { (_, list) ->
            list.filterNot { it.id == emojiId }
        }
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

private fun localGifHistoryKey(): String =
    "kruz_search_hist_${KruzSupabaseClient.currentUserId ?: "guest"}_gif"

private fun loadLocalGifHistory(ctx: Context): List<UserSearchHistoryItem> {
    val raw = ctx.getSharedPreferences("kruz_search_history", Context.MODE_PRIVATE)
        .getString(localGifHistoryKey(), null) ?: return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val q = o.optString("q")
                if (q.isNotBlank()) add(UserSearchHistoryItem(id = id.ifBlank { q }, scope = "gif", query = q))
            }
        }
    }.getOrDefault(emptyList())
}

private fun saveLocalGifHistory(ctx: Context, list: List<UserSearchHistoryItem>) {
    val arr = JSONArray()
    list.take(20).forEach { arr.put(JSONObject().put("id", it.id).put("q", it.query)) }
    ctx.getSharedPreferences("kruz_search_history", Context.MODE_PRIVATE).edit()
        .putString(localGifHistoryKey(), arr.toString())
        .apply()
}

private fun categoryIconFor(id: String): ImageVector = when (id) {
    "recent" -> KruzIcons.Clock
    "smileys" -> KruzIcons.Smiley
    "people" -> KruzIcons.UsersThree
    "animals" -> KruzIcons.Sparkle
    "food" -> KruzIcons.FlameFill
    "travel" -> KruzIcons.Globe
    "activities" -> KruzIcons.Lightning
    "objects" -> KruzIcons.Lightbulb
    "symbols" -> KruzIcons.Heart
    "flags" -> KruzIcons.FlagFill
    else -> KruzIcons.Smiley
}

private fun categoryShortLabelFor(id: String): String = when (id) {
    "recent" -> "Recent"
    "smileys" -> "Smileys"
    "people" -> "People"
    "animals" -> "Nature"
    "food" -> "Food"
    "travel" -> "Travel"
    "activities" -> "Activity"
    "objects" -> "Objects"
    "symbols" -> "Symbols"
    "flags" -> "Flags"
    else -> id.replaceFirstChar { it.uppercase() }
}

private sealed class EmojiGridEntry {
    data class Header(val catId: String, val label: String) : EmojiGridEntry()
    data class Cell(val catId: String, val entry: KruzEmojiEntry, val displayEmoji: String, val isRecent: Boolean = false) : EmojiGridEntry()
}

/** Inline autocomplete bar shown above composers when Premium+ user types `:query`. */
@Composable
fun KruzEmojiShortcodeSuggestions(
    query: String,
    onSelect: (CustomEmojiItem) -> Unit,
    modifier: Modifier = Modifier,
    dmPeerUserId: String? = null,
) {
    val p = LocalKruzPalette.current
    LaunchedEffect(dmPeerUserId) { KruzCustomEmojiRegistry.ensureHydrated(dmPeerUserId) }
    val isPremium by KruzCustomEmojiRegistry.isPremium.collectAsState()
    if (!isPremium) return
    val mine by KruzCustomEmojiRegistry.mine.collectAsState()
    val saved by KruzCustomEmojiRegistry.saved.collectAsState()
    val dmPeerMap by KruzCustomEmojiRegistry.dmPeerByUserId.collectAsState()
    val dmPeer = remember(dmPeerMap, dmPeerUserId) {
        dmPeerUserId?.lowercase()?.let { dmPeerMap[it] }.orEmpty()
    }
    val q = query.trim().lowercase()
    val matches = remember(mine, saved, dmPeer, q) {
        (mine + dmPeer + saved)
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
 * Unified 3-tab drawer:
 *  - GIFs: GIPHY-powered trending/search/categories/autocomplete/infinite-scroll + per-user search history
 *  - Custom: Premium+ creator-owned custom emojis, mutual 1:1 DM peer sharing, Copy/Save & GIPHY Animated Emojis
 *  - Emoji: Complete WhatsApp-style Unicode 16.0 emoji picker with top horizontal category pill bar
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KruzGifEmojiSheet(
    initialTab: String = "gif",
    allowGif: Boolean = true,
    dmPeerUserId: String? = null,
    dmPeerLabel: String? = null,
    isPremiumOverride: Boolean? = null,
    onSelectGif: (KruzGifItem) -> Unit,
    onSelectSticker: ((com.kruz.app.model.KruzStickerItem) -> Unit)? = null,
    onSelectEmoji: (String) -> Unit,
    onToast: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableStateOf(if (!allowGif && initialTab == "gif") "custom" else initialTab) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("trending") }
    var categories by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var gifs by remember { mutableStateOf<List<KruzGifItem>>(emptyList()) }
    var gifNextPos by remember { mutableStateOf("") }
    var gifProvider by remember { mutableStateOf("kruz") }
    var loadingGifs by remember { mutableStateOf(false) }
    var loadingMoreGifs by remember { mutableStateOf(false) }
    var autocompleteTerms by remember { mutableStateOf<List<String>>(emptyList()) }
    var gifHistory by remember { mutableStateOf(loadLocalGifHistory(ctx)) }

    var giphyEmojis by remember { mutableStateOf<List<KruzGifItem>>(emptyList()) }
    var giphyEmojiNextPos by remember { mutableStateOf("") }
    var loadingGiphyEmojis by remember { mutableStateOf(false) }

    var unicodeCats by remember { mutableStateOf<List<KruzEmojiCategory>>(emptyList()) }
    var recentEmojis by remember { mutableStateOf(KruzEmojiCatalog.getRecentEmojis(ctx)) }
    var skinTonePopup by remember { mutableStateOf<KruzEmojiEntry?>(null) }
    var skinToneVersion by remember { mutableIntStateOf(0) }
    var activeEmojiCat by remember { mutableStateOf(if (recentEmojis.isNotEmpty()) "recent" else "smileys") }

    var showStudio by remember { mutableStateOf(false) }
    var inspectedEmoji by remember { mutableStateOf<CustomEmojiItem?>(null) }

    val registryIsPremium by KruzCustomEmojiRegistry.isPremium.collectAsState()
    val effectiveIsPremium = isPremiumOverride ?: registryIsPremium
    val mine by KruzCustomEmojiRegistry.mine.collectAsState()
    val saved by KruzCustomEmojiRegistry.saved.collectAsState()
    val dmPeerMap by KruzCustomEmojiRegistry.dmPeerByUserId.collectAsState()
    val dmPeerEmojis = remember(dmPeerMap, dmPeerUserId) {
        dmPeerUserId?.lowercase()?.let { dmPeerMap[it] }.orEmpty()
    }

    val gifGridState = rememberLazyGridState()
    val emojiGridState = rememberLazyGridState()
    val emojiCatRowState = rememberLazyListState()

    fun recordGifSearch(term: String) {
        val clean = term.trim()
        if (clean.length < 2) return
        val localItem = UserSearchHistoryItem(id = "tmp-${System.currentTimeMillis()}", scope = "gif", query = clean)
        val optimistic = (listOf(localItem) + gifHistory.filterNot { it.query.equals(clean, ignoreCase = true) }).take(16)
        gifHistory = optimistic
        saveLocalGifHistory(ctx, optimistic)
        if (KruzSupabaseClient.isSignedIn) {
            scope.launch {
                val savedItem = KruzSupabaseClient.recordSearchHistory(query = clean, scope = "gif", resultType = "gif")
                if (savedItem != null) {
                    val synced = (listOf(savedItem) + gifHistory.filterNot { it.query.equals(savedItem.query, ignoreCase = true) }).take(16)
                    gifHistory = synced
                    saveLocalGifHistory(ctx, synced)
                }
            }
        }
    }

    LaunchedEffect(dmPeerUserId) {
        KruzCustomEmojiRegistry.refresh(dmPeerUserId = dmPeerUserId)
        if (allowGif) {
            categories = KruzSupabaseClient.fetchGifCategories()
            if (KruzSupabaseClient.isSignedIn) {
                val remote = KruzSupabaseClient.fetchSearchHistory(scope = "gif", limit = 16)
                if (remote.isNotEmpty()) {
                    gifHistory = remote
                    saveLocalGifHistory(ctx, remote)
                }
            }
        }
    }

    LaunchedEffect(activeTab) {
        if (activeTab == "emoji" && unicodeCats.isEmpty()) {
            unicodeCats = KruzEmojiCatalog.load(ctx)
        }
    }

    LaunchedEffect(activeTab, searchQuery, selectedCategory) {
        if (activeTab == "gif" && allowGif) {
            loadingGifs = true
            if (searchQuery.isNotBlank()) delay(220)
            val page = KruzSupabaseClient.fetchGifsPage(query = searchQuery, category = selectedCategory, limit = 28, pos = "")
            gifs = page.items
            gifNextPos = page.nextPos
            gifProvider = page.provider
            loadingGifs = false
            gifGridState.scrollToItem(0)
        } else if (activeTab == "custom" && allowGif) {
            loadingGiphyEmojis = true
            if (searchQuery.isNotBlank()) delay(220)
            val page = KruzSupabaseClient.fetchGiphyEmojis(query = searchQuery, limit = 24, pos = "")
            giphyEmojis = page.items
            giphyEmojiNextPos = page.nextPos
            gifProvider = page.provider
            loadingGiphyEmojis = false
        }
    }

    // Live GIPHY autocomplete suggestions while typing in GIF tab
    LaunchedEffect(activeTab, searchQuery) {
        if (activeTab != "gif" || !allowGif || searchQuery.trim().length < 2) {
            autocompleteTerms = emptyList()
            return@LaunchedEffect
        }
        delay(200)
        autocompleteTerms = KruzSupabaseClient.fetchGifAutocomplete(searchQuery)
            .filterNot { it.equals(searchQuery.trim(), ignoreCase = true) }
    }

    // Infinite scroll pagination for GIF grid
    val shouldLoadMoreGifs by remember {
        derivedStateOf {
            val info = gifGridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 6
        }
    }
    LaunchedEffect(shouldLoadMoreGifs, gifNextPos, activeTab) {
        if (activeTab != "gif" || !shouldLoadMoreGifs || gifNextPos.isBlank() || loadingMoreGifs || loadingGifs) return@LaunchedEffect
        loadingMoreGifs = true
        val page = KruzSupabaseClient.fetchGifsPage(query = searchQuery, category = selectedCategory, limit = 24, pos = gifNextPos)
        if (page.items.isNotEmpty()) {
            val existing = gifs.map { it.id }.toSet()
            gifs = gifs + page.items.filterNot { it.id in existing }
            gifNextPos = page.nextPos
        } else {
            gifNextPos = ""
        }
        loadingMoreGifs = false
    }

    // Build flat emoji grid items + section start indices off the Main Thread (only when Emoji tab is active)
    val emojiQuery = if (activeTab == "emoji") searchQuery.trim().lowercase() else ""
    val emojiGridStatePair by produceState(
        initialValue = emptyList<EmojiGridEntry>() to emptyMap<String, Int>(),
        activeTab,
        unicodeCats,
        recentEmojis,
        emojiQuery,
        skinToneVersion,
    ) {
        if (activeTab != "emoji" || unicodeCats.isEmpty()) {
            value = emptyList<EmojiGridEntry>() to emptyMap()
            return@produceState
        }
        val appCtx = ctx.applicationContext
        val catsSnap = unicodeCats
        val recentsSnap = recentEmojis
        value = withContext(Dispatchers.Default) {
            val skinTones = KruzEmojiCatalog.getAllSkinTones(appCtx)
            val list = ArrayList<EmojiGridEntry>(2100)
            val indices = LinkedHashMap<String, Int>()
            if (emojiQuery.isNotEmpty()) {
                catsSnap.forEach { cat ->
                    cat.items.forEach { entry ->
                        if (entry.name.contains(emojiQuery) || entry.emoji.contains(emojiQuery)) {
                            val tone = if (entry.supportsSkinTone) (skinTones[entry.emoji] ?: 0) else 0
                            list.add(EmojiGridEntry.Cell(cat.id, entry, KruzEmojiCatalog.applySkinTone(entry.emoji, tone)))
                        }
                    }
                }
            } else {
                if (recentsSnap.isNotEmpty()) {
                    indices["recent"] = list.size
                    list.add(EmojiGridEntry.Header("recent", "Recently Used"))
                    recentsSnap.forEach { rec ->
                        list.add(EmojiGridEntry.Cell("recent", KruzEmojiEntry(rec, ""), rec, isRecent = true))
                    }
                }
                catsSnap.forEach { cat ->
                    indices[cat.id] = list.size
                    list.add(EmojiGridEntry.Header(cat.id, cat.label))
                    cat.items.forEach { entry ->
                        val tone = if (entry.supportsSkinTone) (skinTones[entry.emoji] ?: 0) else 0
                        list.add(EmojiGridEntry.Cell(cat.id, entry, KruzEmojiCatalog.applySkinTone(entry.emoji, tone)))
                    }
                }
            }
            list to indices
        }
    }
    val emojiGridItems = emojiGridStatePair.first
    val sectionStartIndex = emojiGridStatePair.second

    // Sync active bottom category indicator as user scrolls Emoji grid
    LaunchedEffect(emojiGridState, emojiGridItems, emojiQuery) {
        if (emojiQuery.isNotEmpty() || emojiGridItems.isEmpty()) return@LaunchedEffect
        snapshotFlow { emojiGridState.firstVisibleItemIndex }.collect { idx ->
            val catId = when (val item = emojiGridItems.getOrNull(idx)) {
                is EmojiGridEntry.Header -> item.catId
                is EmojiGridEntry.Cell -> item.catId
                null -> null
            }
            if (catId != null && catId != activeEmojiCat) activeEmojiCat = catId
        }
    }

    val searchPlaceholder = when (activeTab) {
        "gif" -> "Search GIPHY GIFs..."
        "sticker" -> "Search your stickers..."
        "custom" -> "Search custom & GIPHY emojis..."
        else -> "Search all emojis..."
    }

    KruzDraggableSheet(
        defaultHeightFraction = 0.64f,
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
                        if (onSelectSticker != null) add("sticker" to "Stickers")
                        add("custom" to "Custom")
                        add("emoji" to "Emoji")
                    }
                    tabs.forEach { (id, label) ->
                        val active = activeTab == id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) p.brand else p.bgCard)
                                .clickable {
                                    activeTab = id
                                    skinTonePopup = null
                                }
                                .padding(horizontal = 11.dp, vertical = 7.dp),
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
                            .background(p.bgCard)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkSecondary, modifier = Modifier.size(14.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (activeTab == "gif" && searchQuery.isNotBlank()) recordGifSearch(searchQuery)
                            },
                        ),
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner ->
                            if (searchQuery.isEmpty()) {
                                Text(searchPlaceholder, color = p.inkMuted, fontSize = 14.sp)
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
        },
    ) {
        when (activeTab) {
            "sticker" -> {
                if (onSelectSticker != null) {
                    KruzStickerTabContent(
                        searchQuery = searchQuery,
                        onSelectSticker = onSelectSticker,
                        onToast = onToast,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }
            }
            "gif" -> {
                if (searchQuery.isBlank()) {
                    // Per-user recent GIF searches
                    if (gifHistory.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(KruzIcons.Clock, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                            gifHistory.take(8).forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(p.bgCard)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(99.dp))
                                        .clickable { searchQuery = item.query }
                                        .padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(item.query, color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Icon(
                                        KruzIcons.XBold,
                                        contentDescription = "Remove",
                                        tint = p.inkMuted,
                                        modifier = Modifier.size(10.dp).clickable {
                                            val next = gifHistory.filterNot { it.id == item.id }
                                            gifHistory = next
                                            saveLocalGifHistory(ctx, next)
                                            if (KruzSupabaseClient.isSignedIn && item.id.length == 36) {
                                                scope.launch { KruzSupabaseClient.deleteSearchHistoryItem(item.id) }
                                            }
                                        },
                                    )
                                }
                            }
                            Text(
                                "Clear",
                                color = p.brand,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable {
                                        gifHistory = emptyList()
                                        saveLocalGifHistory(ctx, emptyList())
                                        if (KruzSupabaseClient.isSignedIn) {
                                            scope.launch { KruzSupabaseClient.clearSearchHistory("gif") }
                                        }
                                    }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                    if (categories.isNotEmpty()) {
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
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .then(if (!active) Modifier.border(1.dp, p.borderHairline, RoundedCornerShape(99.dp)) else Modifier)
                                        .clickable { selectedCategory = id }
                                        .padding(horizontal = 12.dp, vertical = 5.5.dp),
                                )
                            }
                        }
                    }
                } else if (autocompleteTerms.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        autocompleteTerms.forEach { term ->
                            Text(
                                term,
                                color = p.inkSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(p.bgCard)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(99.dp))
                                    .clickable {
                                        searchQuery = term
                                        recordGifSearch(term)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.5.dp),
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
                        Text(
                            if (searchQuery.isNotBlank()) "No GIFs found for \"${searchQuery.trim()}\"" else "No GIFs found",
                            color = p.inkMuted,
                            fontSize = 13.5.sp,
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        state = gifGridState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(gifs, key = { it.id }) { gif ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(126.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.bgCard)
                                    .clickable {
                                        if (searchQuery.isNotBlank()) recordGifSearch(searchQuery)
                                        onSelectGif(gif)
                                    },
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
                                        .background(Color(0xA6000000))
                                        .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                )
                            }
                        }
                        if (loadingMoreGifs) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(modifier = Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = p.brand, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                    if (gifProvider == "giphy") {
                        Text(
                            "Powered by GIPHY",
                            color = p.inkMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        )
                    }
                }
            }

            "custom" -> {
                val q = searchQuery.trim().lowercase()
                val myAll = mine.distinctBy { it.id.lowercase() }.filter { q.isEmpty() || it.shortcode.lowercase().contains(q) }
                val dmAll = dmPeerEmojis.distinctBy { it.id.lowercase() }.filter { q.isEmpty() || it.shortcode.lowercase().contains(q) }
                val savedAll = saved.filterNot { it.creatorId == KruzSupabaseClient.currentUserId }.distinctBy { it.id.lowercase() }.filter { q.isEmpty() || it.shortcode.lowercase().contains(q) }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!effectiveIsPremium) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.bgCard)
                                    .border(1.dp, p.brand.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                    .padding(18.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(KruzIcons.Sparkle, contentDescription = null, tint = p.brand, modifier = Modifier.size(28.dp))
                                Text("Custom Emojis · Kruz Premium", color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                                Text(
                                    "Upgrade to Kruz Premium or above to create static & animated custom emojis, copy emojis you see, and share them in 1:1 DMs.",
                                    color = p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    } else {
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
                                    Text("Private to you, open to Premium+ peers in your DMs", color = p.inkMuted, fontSize = 11.5.sp)
                                }
                            }
                        }
                        if (myAll.isNotEmpty()) {
                            item { Text("Your Emojis", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            item {
                                CustomEmojiGridRows(
                                    items = myAll,
                                    onPick = { em ->
                                        scope.launch { KruzSupabaseClient.incrementCustomEmojiUsage(em.id) }
                                        onSelectEmoji(formatCustomEmojiToken(em))
                                    },
                                    onLongPress = { em -> inspectedEmoji = em },
                                )
                            }
                        }
                        if (dmAll.isNotEmpty()) {
                            item {
                                Text(
                                    "${dmPeerLabel?.takeIf { it.isNotBlank() } ?: "Shared in this DM"}'s Emojis",
                                    color = p.brand,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            item {
                                CustomEmojiGridRows(
                                    items = dmAll,
                                    onPick = { em ->
                                        scope.launch { KruzSupabaseClient.incrementCustomEmojiUsage(em.id) }
                                        onSelectEmoji(formatCustomEmojiToken(em))
                                    },
                                    onLongPress = { em -> inspectedEmoji = em },
                                )
                            }
                        }
                        if (savedAll.isNotEmpty()) {
                            item { Text("Copied Emojis", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            item {
                                CustomEmojiGridRows(
                                    items = savedAll,
                                    onPick = { em ->
                                        scope.launch { KruzSupabaseClient.incrementCustomEmojiUsage(em.id) }
                                        onSelectEmoji(formatCustomEmojiToken(em))
                                    },
                                    onLongPress = { em -> inspectedEmoji = em },
                                )
                            }
                        }
                    }
                    if (allowGif) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("GIPHY Animated Emojis", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                if (gifProvider == "giphy") {
                                    Text("Powered by GIPHY", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        if (loadingGiphyEmojis) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = p.brand, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                                }
                            }
                        } else if (giphyEmojis.isNotEmpty()) {
                            val giphyRows = giphyEmojis.chunked(4)
                            itemsIndexed(
                                items = giphyRows,
                                key = { idx, row -> "ge-row-$idx-${row.firstOrNull()?.id.orEmpty()}" },
                            ) { _, rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowItems.forEach { ge ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(p.bgCard)
                                                .clickable { onSelectGif(ge) }
                                                .padding(6.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            KruzAnimatedImage(
                                                url = ge.previewUrl.ifBlank { ge.url },
                                                contentDescription = ge.title,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            if (giphyEmojiNextPos.isNotBlank()) {
                                item(key = "ge-load-more") {
                                    Text(
                                        "Load more animated emojis",
                                        color = p.brand,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(p.bgCard)
                                            .clickable {
                                                scope.launch {
                                                    val more = KruzSupabaseClient.fetchGiphyEmojis(searchQuery, 24, giphyEmojiNextPos)
                                                    val seen = giphyEmojis.map { it.id }.toSet()
                                                    giphyEmojis = giphyEmojis + more.items.filterNot { it.id in seen }
                                                    giphyEmojiNextPos = more.nextPos
                                                }
                                            }
                                            .padding(vertical = 9.dp),
                                    )
                                }
                            }
                        }
                    }
                    if (effectiveIsPremium && myAll.isEmpty() && dmAll.isEmpty() && savedAll.isEmpty() && giphyEmojis.isEmpty() && !loadingGiphyEmojis) {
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
                val catIds = remember(recentEmojis, unicodeCats) {
                    buildList {
                        if (recentEmojis.isNotEmpty()) add("recent")
                        unicodeCats.forEach { add(it.id) }
                    }
                }
                LaunchedEffect(activeEmojiCat, catIds) {
                    val idx = catIds.indexOf(activeEmojiCat)
                    if (idx >= 0) {
                        runCatching { emojiCatRowState.animateScrollToItem(idx) }
                    }
                }
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // WhatsApp-style horizontal category pill bar pinned at the top (never clipped at bottom!)
                        if (emojiQuery.isEmpty() && catIds.isNotEmpty()) {
                            LazyRow(
                                state = emojiCatRowState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(p.sheetBg),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                itemsIndexed(catIds, key = { _, cid -> cid }) { _, cid ->
                                    val selected = activeEmojiCat == cid
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (selected) p.brand else p.bgCard)
                                            .then(if (!selected) Modifier.border(1.dp, p.borderHairline, CircleShape) else Modifier)
                                            .clickable {
                                                activeEmojiCat = cid
                                                skinTonePopup = null
                                                val targetIdx = sectionStartIndex[cid]
                                                if (targetIdx != null) {
                                                    scope.launch { emojiGridState.animateScrollToItem(targetIdx) }
                                                }
                                            }
                                            .padding(horizontal = 11.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            categoryIconFor(cid),
                                            contentDescription = cid,
                                            tint = if (selected) Color.White else p.inkSecondary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            categoryShortLabelFor(cid),
                                            color = if (selected) Color.White else p.inkSecondary,
                                            fontSize = 11.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                        }

                        if (unicodeCats.isEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = p.brand, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                            }
                        } else if (emojiGridItems.isEmpty()) {
                            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                                Text("No emojis matching \"${searchQuery.trim()}\"", color = p.inkMuted, fontSize = 13.sp)
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(8),
                                state = emojiGridState,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 18.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(
                                    count = emojiGridItems.size,
                                    span = { idx ->
                                        if (emojiGridItems[idx] is EmojiGridEntry.Header) GridItemSpan(maxLineSpan)
                                        else GridItemSpan(1)
                                    },
                                    key = { idx ->
                                        when (val it = emojiGridItems[idx]) {
                                            is EmojiGridEntry.Header -> "h-${it.catId}"
                                            is EmojiGridEntry.Cell -> "c-${it.catId}-${if (it.isRecent) "r" else ""}-$idx-${it.displayEmoji}"
                                        }
                                    },
                                ) { idx ->
                                    when (val item = emojiGridItems[idx]) {
                                        is EmojiGridEntry.Header -> {
                                            Text(
                                                item.label.uppercase(),
                                                color = p.inkMuted,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.5.sp,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
                                            )
                                        }
                                        is EmojiGridEntry.Cell -> {
                                            Box(
                                                modifier = Modifier
                                                    .aspectRatio(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .combinedClickable(
                                                        onClick = {
                                                            recentEmojis = KruzEmojiCatalog.recordRecentEmoji(ctx, item.displayEmoji)
                                                            onSelectEmoji(item.displayEmoji)
                                                        },
                                                        onLongClick = if (item.entry.supportsSkinTone && !item.isRecent) {
                                                            { skinTonePopup = item.entry }
                                                        } else null,
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                KruzAppleEmoji(emoji = item.displayEmoji, size = 28.dp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // WhatsApp-style floating Fitzpatrick skin-tone bar on long-press
                    skinTonePopup?.let { baseEntry ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0x44000000))
                                .clickable { skinTonePopup = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgCard)
                                    .border(1.dp, p.borderStrong, RoundedCornerShape(18.dp))
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KruzEmojiCatalog.getVariants(baseEntry.emoji).forEachIndexed { toneIdx, variant ->
                                    Box(
                                        modifier = Modifier
                                            .size(42.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                KruzEmojiCatalog.saveSkinToneFor(ctx, baseEntry.emoji, toneIdx)
                                                skinToneVersion += 1
                                                recentEmojis = KruzEmojiCatalog.recordRecentEmoji(ctx, variant)
                                                skinTonePopup = null
                                                onSelectEmoji(variant)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KruzAppleEmoji(emoji = variant, size = 30.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    inspectedEmoji?.let { target ->
        KruzEmojiInspectorDialog(
            emoji = target,
            onDismiss = { inspectedEmoji = null },
        )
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CustomEmojiGridRows(
    items: List<CustomEmojiItem>,
    onPick: (CustomEmojiItem) -> Unit,
    onLongPress: ((CustomEmojiItem) -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(5).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowItems.forEach { em ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgCard)
                            .combinedClickable(
                                onClick = { onPick(em) },
                                onLongClick = onLongPress?.let { cb -> { cb(em) } },
                            )
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        KruzMediaImage(
                            resId = null,
                            url = em.imageUrl,
                            contentDescription = em.shortcode,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                repeat(5 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Motion Emoji Studio: pick image/GIF, choose motion preset, validate name, upload & save atomically.
 * Creator-owned private by default; automatically opened to Premium+ peers in 1:1 DMs.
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

    val canCreate = !busy && previewBmp != null && shortcode.length >= 2

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        onDismiss = onDismiss,
        headerContent = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Emoji Studio", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkSecondary, modifier = Modifier.size(14.dp))
                }
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Preview dark & light chips with explicit high-contrast icon/label colors
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(
                    Triple(Color(0xFF14161B), Color(0xFF9CA3AF), "Dark"),
                    Triple(Color(0xFFF3F4F6), Color(0xFF4B5563), "Light"),
                ).forEach { (bg, fg, label) ->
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
                            Icon(KruzIcons.Image, contentDescription = null, tint = fg, modifier = Modifier.size(30.dp))
                        }
                        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
                            .background(if (active) p.brand else p.bgCard)
                            .then(if (!active) Modifier.border(1.dp, p.borderHairline, RoundedCornerShape(99.dp)) else Modifier)
                            .clickable { preset = id }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }

            // Name input (only place where shortcode name is edited)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Emoji Name", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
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
                }
                Text(
                    "Owned by you. Automatically opened to Premium+ peers in your 1:1 DMs; other Premium+ users can copy it from posts.",
                    color = p.inkMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                )
            }

            errorMsg?.let { Text(it, color = p.crimson, fontSize = 12.sp, fontWeight = FontWeight.Medium) }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (canCreate) p.brand else p.bgCard)
                    .then(if (!canCreate) Modifier.border(1.dp, p.borderHairline, RoundedCornerShape(14.dp)) else Modifier)
                    .clickable(enabled = canCreate) {
                        val bmp = previewBmp ?: return@clickable
                        busy = true
                        errorMsg = null
                        scope.launch {
                            val (bytes, mime, isAnim) = withContext(Dispatchers.Default) {
                                KruzGifEncoder.encodeMotionEmoji(bmp, preset)
                            }
                            val created = KruzSupabaseClient.uploadAndCreateCustomEmoji(
                                bytes = bytes,
                                mimeType = mime,
                                shortcode = shortcode,
                                isAnimated = isAnim,
                                isPublic = false,
                            )
                            busy = false
                            created.onSuccess { onCreated(it) }
                                .onFailure { errorMsg = it.message ?: "Could not save emoji. Try again." }
                        }
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (busy) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                } else {
                    Text(
                        "Create Emoji",
                        color = if (canCreate) Color.White else p.inkMuted,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/** Tap-to-inspect custom emoji modal with exact name, Rename/Delete (creator), or Copy & Save (Premium+ others). */
@Composable
fun KruzEmojiInspectorDialog(
    emoji: CustomEmojiItem,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val isPremium by KruzCustomEmojiRegistry.isPremium.collectAsState()
    var currentName by remember(emoji.id) { mutableStateOf(emoji.shortcode) }
    var editingName by remember(emoji.id) { mutableStateOf(false) }
    var nameDraft by remember(emoji.id) { mutableStateOf(emoji.shortcode) }
    var saved by remember(emoji.id) { mutableStateOf(emoji.saved) }
    var busy by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    val isMine = KruzSupabaseClient.currentUserId?.let { it == emoji.creatorId } == true

    LaunchedEffect(Unit) { KruzCustomEmojiRegistry.ensureHydrated() }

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
                contentDescription = currentName,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(92.dp),
            )
            if (editingName) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.bgCard)
                        .border(1.dp, p.brand, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BasicTextField(
                        value = nameDraft,
                        onValueChange = { raw ->
                            nameDraft = raw.lowercase().replace(Regex("[^a-z0-9_]"), "").take(32)
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "Save",
                        color = if (nameDraft.length >= 2 && !busy) p.brand else p.inkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.clickable(enabled = nameDraft.length >= 2 && !busy) {
                            busy = true
                            statusMsg = null
                            scope.launch {
                                val res = KruzSupabaseClient.renameCustomEmoji(emoji.id, nameDraft)
                                busy = false
                                res.onSuccess { updated ->
                                    currentName = updated.shortcode
                                    KruzCustomEmojiRegistry.renameLocal(updated)
                                    editingName = false
                                }.onFailure { err ->
                                    statusMsg = err.message ?: "Could not rename emoji."
                                }
                            }
                        },
                    )
                }
            } else {
                Text(currentName, color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            }
            if (!emoji.creatorHandle.isNullOrBlank()) {
                Text("by @${emoji.creatorHandle}", color = p.inkMuted, fontSize = 12.5.sp)
            }
            statusMsg?.let { Text(it, color = p.crimson, fontSize = 12.sp, textAlign = TextAlign.Center) }
            if (!isMine && !isPremium) {
                Text(
                    "Kruz Premium required to copy and use custom emojis",
                    color = p.brand,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (isMine) {
                    Text(
                        if (editingName) "Cancel" else "Rename",
                        color = p.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(p.bgCard)
                            .clickable {
                                editingName = !editingName
                                nameDraft = currentName
                                statusMsg = null
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    )
                    Text(
                        "Delete",
                        color = p.crimson,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(p.crimson.copy(alpha = 0.14f))
                            .clickable(enabled = !busy) {
                                scope.launch {
                                    if (KruzSupabaseClient.deleteCustomEmoji(emoji.id)) {
                                        KruzCustomEmojiRegistry.removeLocal(emoji.id)
                                    }
                                    onDismiss()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    )
                } else if (isPremium) {
                    Text(
                        if (saved) "Saved" else "Copy & Save",
                        color = if (saved) p.inkPrimary else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(if (saved) p.bgCard else p.brand)
                            .clickable(enabled = !busy) {
                                busy = true
                                scope.launch {
                                    val res = KruzSupabaseClient.toggleSaveCustomEmoji(emoji.id)
                                    busy = false
                                    if (res != null) {
                                        saved = res
                                        KruzCustomEmojiRegistry.refresh()
                                    } else {
                                        statusMsg = "Kruz Premium required to copy custom emojis."
                                    }
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    )
                }
                Text(
                    "Close",
                    color = p.inkSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(p.bgCard)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}
