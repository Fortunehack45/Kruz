package com.kruz.app.util

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class KruzEmojiEntry(
    val emoji: String,
    val name: String,
    val supportsSkinTone: Boolean = false,
)

data class KruzEmojiCategory(
    val id: String,
    val label: String,
    val items: List<KruzEmojiEntry>,
)

/**
 * Loads the complete official Unicode 16.0 emoji catalog bundled in assets/kruz_emojis.json,
 * provides WhatsApp-style Fitzpatrick skin-tone composition (including ZWJ sequences),
 * and persists Recent emojis + per-emoji remembered skin tone in SharedPreferences.
 */
object KruzEmojiCatalog {
    private const val PREFS = "kruz_emoji_prefs"
    private const val KEY_RECENTS = "recent_emojis_v1"
    private const val KEY_SKIN_TONES = "skin_tones_v1"
    private const val MAX_RECENTS = 32

    val SKIN_TONE_MODIFIERS = listOf(
        "",         // default yellow/neutral
        "\uD83C\uDFFB", // light
        "\uD83C\uDFFC", // medium-light
        "\uD83C\uDFFD", // medium
        "\uD83C\uDFFE", // medium-dark
        "\uD83C\uDFFF", // dark
    )

    @Volatile
    private var cachedCategories: List<KruzEmojiCategory>? = null

    suspend fun load(context: Context): List<KruzEmojiCategory> {
        cachedCategories?.let { return it }
        return withContext(Dispatchers.IO) {
            cachedCategories?.let { return@withContext it }
            val parsed = runCatching {
                val raw = context.assets.open("kruz_emojis.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = JSONObject(raw)
                val cats = root.optJSONArray("c") ?: JSONArray()
                buildList {
                    for (ci in 0 until cats.length()) {
                        val c = cats.optJSONObject(ci) ?: continue
                        val id = c.optString("id")
                        val label = c.optString("label")
                        val arr = c.optJSONArray("i") ?: continue
                        val entries = ArrayList<KruzEmojiEntry>(arr.length())
                        for (ei in 0 until arr.length()) {
                            val tuple = arr.optJSONArray(ei) ?: continue
                            val em = tuple.optString(0)
                            val nm = tuple.optString(1)
                            val skin = tuple.length() >= 3 && tuple.optInt(2, 0) == 1
                            if (em.isNotEmpty()) entries.add(KruzEmojiEntry(em, nm, skin))
                        }
                        if (id.isNotBlank() && entries.isNotEmpty()) {
                            add(KruzEmojiCategory(id, label, entries))
                        }
                    }
                }
            }.getOrDefault(emptyList())
            if (parsed.isNotEmpty()) cachedCategories = parsed
            parsed
        }
    }

    /** Applies a Fitzpatrick skin-tone index (0..5) to a base emoji, respecting ZWJ sequences. */
    fun applySkinTone(baseEmoji: String, toneIndex: Int): String {
        val mod = SKIN_TONE_MODIFIERS.getOrNull(toneIndex).orEmpty()
        if (mod.isEmpty()) return baseEmoji
        val zwjIdx = baseEmoji.indexOf('\u200D')
        return if (zwjIdx > 0) {
            val head = baseEmoji.substring(0, zwjIdx).trimEnd('\uFE0F')
            val tail = baseEmoji.substring(zwjIdx)
            head + mod + tail
        } else {
            baseEmoji.trimEnd('\uFE0F') + mod
        }
    }

    fun getVariants(baseEmoji: String): List<String> =
        SKIN_TONE_MODIFIERS.indices.map { applySkinTone(baseEmoji, it) }

    @Volatile
    private var cachedRecents: List<String>? = null
    private val recentsLock = Any()

    @Volatile
    private var cachedSkinTones: Map<String, Int>? = null
    private val skinToneLock = Any()

    fun getRecentEmojis(context: Context): List<String> {
        cachedRecents?.let { return it }
        return synchronized(recentsLock) {
            cachedRecents?.let { return@synchronized it }
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECENTS, null)
            val parsed = if (raw == null) emptyList() else runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }.getOrDefault(emptyList())
            cachedRecents = parsed
            parsed
        }
    }

    fun recordRecentEmoji(context: Context, emoji: String): List<String> {
        if (emoji.isBlank()) return getRecentEmojis(context)
        val next = (listOf(emoji) + getRecentEmojis(context).filterNot { it == emoji }).take(MAX_RECENTS)
        synchronized(recentsLock) {
            cachedRecents = next
        }
        val arr = JSONArray()
        next.forEach { arr.put(it) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_RECENTS, arr.toString())
            .apply()
        return next
    }

    fun getAllSkinTones(context: Context): Map<String, Int> {
        cachedSkinTones?.let { return it }
        return synchronized(skinToneLock) {
            cachedSkinTones?.let { return@synchronized it }
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SKIN_TONES, null)
            val parsed = if (raw == null) emptyMap() else runCatching {
                val obj = JSONObject(raw)
                val map = HashMap<String, Int>(obj.length())
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optInt(k, 0).coerceIn(0, 5)
                    if (v > 0) map[k] = v
                }
                map
            }.getOrDefault(emptyMap())
            cachedSkinTones = parsed
            parsed
        }
    }

    fun getSkinToneFor(context: Context, baseEmoji: String): Int =
        getAllSkinTones(context)[baseEmoji] ?: 0

    fun saveSkinToneFor(context: Context, baseEmoji: String, toneIndex: Int) {
        val nextMap = HashMap<String, Int>(getAllSkinTones(context))
        if (toneIndex <= 0) nextMap.remove(baseEmoji) else nextMap[baseEmoji] = toneIndex.coerceIn(1, 5)
        synchronized(skinToneLock) {
            cachedSkinTones = nextMap
        }
        val obj = JSONObject()
        nextMap.forEach { (k, v) -> obj.put(k, v) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SKIN_TONES, obj.toString())
            .apply()
    }
}
