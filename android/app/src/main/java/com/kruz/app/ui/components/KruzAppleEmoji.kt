package com.kruz.app.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class EmojiSpanMatch(
    val start: Int,
    val end: Int,
    val emoji: String,
)

/**
 * Telegram/Apple-grade Unicode emoji image cache backed by Apple Color Emoji 64px PNGs
 * (`emoji-datasource-apple@15.1.2`) with memory LRU + persistent disk cache + graceful native fallback.
 */
object KruzAppleEmojiCache {
    private const val CDN_PRIMARY = "https://cdn.jsdelivr.net/npm/emoji-datasource-apple@15.1.2/img/apple/64/"
    private const val CDN_FALLBACK = "https://unpkg.com/emoji-datasource-apple@15.1.2/img/apple/64/"

    private val memory = LruCache<String, ImageBitmap>(512)
    private val failed = ConcurrentHashMap<String, Long>()
    private val inflight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .build()
    }

    fun getMemory(codepoint: String): ImageBitmap? = memory.get(codepoint)

    suspend fun load(context: Context, emoji: String): ImageBitmap? {
        val primaryCode = emojiToAppleCodepoint(emoji)
        if (primaryCode.isBlank()) return null
        memory.get(primaryCode)?.let { return it }
        val lastFail = failed[primaryCode]
        if (lastFail != null && System.currentTimeMillis() - lastFail < 5 * 60_000L) return null

        val existing = inflight[primaryCode]
        if (existing != null) return existing.await()

        val appCtx = context.applicationContext
        val deferred = scope.async {
            try {
                val diskDir = File(appCtx.cacheDir, "kruz_apple_emoji")
                if (!diskDir.exists()) diskDir.mkdirs()
                val diskFile = File(diskDir, "$primaryCode.png")

                // 1) Persistent disk cache hit
                if (diskFile.exists() && diskFile.length() > 64L) {
                    val bmp = runCatching {
                        BitmapFactory.decodeFile(diskFile.absolutePath)?.asImageBitmap()
                    }.getOrNull()
                    if (bmp != null) {
                        memory.put(primaryCode, bmp)
                        return@async bmp
                    }
                    runCatching { diskFile.delete() }
                }

                // 2) Download Apple Color Emoji PNG with -fe0f & unpkg fallbacks
                val urls = appleEmojiUrlCandidates(emoji)
                for (url in urls) {
                    val bytes = runCatching {
                        val req = Request.Builder().url(url).get().build()
                        http.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) null
                            else resp.body?.bytes()?.takeIf { it.size > 64 }
                        }
                    }.getOrNull() ?: continue

                    val bmp = runCatching {
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                    }.getOrNull() ?: continue

                    runCatching { diskFile.writeBytes(bytes) }
                    memory.put(primaryCode, bmp)
                    failed.remove(primaryCode)
                    return@async bmp
                }

                failed[primaryCode] = System.currentTimeMillis()
                null
            } finally {
                inflight.remove(primaryCode)
            }
        }
        val winner = inflight.putIfAbsent(primaryCode, deferred) ?: deferred
        if (winner !== deferred) deferred.cancel()
        return winner.await()
    }

    fun appleEmojiUrlCandidates(emoji: String): List<String> {
        val code = emojiToAppleCodepoint(emoji)
        if (code.isBlank()) return emptyList()
        val variants = linkedSetOf(code)
        if (code.contains("-fe0f")) {
            variants.add(code.replace("-fe0f", ""))
        } else if (!code.contains("-")) {
            variants.add("$code-fe0f")
        }
        val urls = ArrayList<String>(variants.size * 2)
        for (v in variants) urls.add("$CDN_PRIMARY$v.png")
        for (v in variants) urls.add("$CDN_FALLBACK$v.png")
        return urls
    }
}

/** Converts a Unicode emoji sequence to lowercase hex codepoints joined by `-` (zero-padded to 4 digits). */
fun emojiToAppleCodepoint(emoji: String): String {
    if (emoji.isEmpty()) return ""
    val sb = StringBuilder(emoji.length * 3)
    var i = 0
    while (i < emoji.length) {
        val cp = Character.codePointAt(emoji, i)
        if (sb.isNotEmpty()) sb.append('-')
        sb.append(cp.toString(16).padStart(4, '0'))
        i += Character.charCount(cp)
    }
    return sb.toString()
}

private fun isRegionalIndicator(cp: Int): Boolean = cp in 0x1F1E6..0x1F1FF
private fun isSkinTone(cp: Int): Boolean = cp in 0x1F3FB..0x1F3FF
private fun isTagChar(cp: Int): Boolean = cp in 0xE0020..0xE007F
private fun isKeycapBase(cp: Int): Boolean = cp in 0x0030..0x0039 || cp == 0x0023 || cp == 0x002A

private fun isStandardEmojiBase(cp: Int): Boolean =
    cp in 0x1F300..0x1FAFF ||
        cp in 0x1F000..0x1F02F ||
        cp == 0x1F0CF ||
        cp in 0x1F100..0x1F2FF ||
        cp in 0x2600..0x27BF ||
        cp in 0x2300..0x23FF ||
        cp in 0x2B00..0x2BFF ||
        cp in 0x2194..0x21AA ||
        cp in 0x25A0..0x25FF ||
        cp in 0x203C..0x2049 ||
        cp in 0x2122..0x2139 ||
        cp in 0x2934..0x2935 ||
        cp in 0x3030..0x303D ||
        cp == 0x3297 || cp == 0x3299 ||
        cp == 0x00A9 || cp == 0x00AE ||
        cp == 0x200D

private fun isEmojiCandidateStart(cp: Int): Boolean =
    isRegionalIndicator(cp) || isKeycapBase(cp) || (isStandardEmojiBase(cp) && cp != 0x200D)

/** Fast zero-allocation check for whether [text] likely contains any Unicode emoji sequence. */
fun containsUnicodeEmoji(text: String): Boolean {
    var i = 0
    val len = text.length
    while (i < len) {
        val cp = Character.codePointAt(text, i)
        val count = Character.charCount(cp)
        if (isRegionalIndicator(cp)) {
            if (i + count < len && isRegionalIndicator(Character.codePointAt(text, i + count))) return true
        } else if (isKeycapBase(cp)) {
            val nextIdx = i + count
            if (nextIdx < len) {
                val ncp = Character.codePointAt(text, nextIdx)
                if (ncp == 0x20E3) return true
                if (ncp == 0xFE0F) {
                    val afterFe0f = nextIdx + Character.charCount(ncp)
                    if (afterFe0f < len && Character.codePointAt(text, afterFe0f) == 0x20E3) return true
                }
            }
        } else if (isStandardEmojiBase(cp) && cp != 0x200D) {
            return true
        }
        i += count
    }
    return false
}

/**
 * Grapheme-aware Unicode emoji scanner supporting:
 * - Regional indicator flag pairs (e.g. 🇳🇬, 🇺🇸)
 * - Keycap sequences (e.g. 1️⃣, #️⃣)
 * - Fitzpatrick skin-tone modifiers (U+1F3FB..U+1F3FF)
 * - ZWJ (U+200D) multi-person/profession/gender chains
 * - Tag sequences (England/Scotland/Wales flags)
 * Does NOT match plain ASCII digits, letters, or punctuation.
 */
fun findUnicodeEmojis(text: String): List<EmojiSpanMatch> {
    if (text.isEmpty() || !containsUnicodeEmoji(text)) return emptyList()
    val out = ArrayList<EmojiSpanMatch>()
    val len = text.length
    var i = 0

    while (i < len) {
        val cp = Character.codePointAt(text, i)
        val charLen = Character.charCount(cp)

        if (!isEmojiCandidateStart(cp)) {
            i += charLen
            continue
        }

        // 1) Regional indicator flag pair
        if (isRegionalIndicator(cp)) {
            val nextIdx = i + charLen
            if (nextIdx < len) {
                val ncp = Character.codePointAt(text, nextIdx)
                if (isRegionalIndicator(ncp)) {
                    val end = nextIdx + Character.charCount(ncp)
                    out.add(EmojiSpanMatch(i, end, text.substring(i, end)))
                    i = end
                    continue
                }
            }
            i += charLen
            continue
        }

        // 2) Keycap sequence ([0-9#*] + FE0F? + 20E3)
        if (isKeycapBase(cp)) {
            var end = i + charLen
            if (end < len && Character.codePointAt(text, end) == 0xFE0F) {
                end += 1
            }
            if (end < len && Character.codePointAt(text, end) == 0x20E3) {
                end += 1
                out.add(EmojiSpanMatch(i, end, text.substring(i, end)))
                i = end
                continue
            }
            i += charLen
            continue
        }

        // 3) Avoid turning plain ©/®/™/arrow/shape into image emoji unless followed by FE0F/skin/ZWJ
        val ambiguousTextDefault = cp == 0x00A9 || cp == 0x00AE || cp == 0x2122 ||
            cp in 0x2194..0x21AA || cp in 0x25A0..0x25FF || cp in 0x203C..0x2049 || cp == 0x2139
        var end = i + charLen
        var hasPresentationOrJoiner = false

        // Consume optional FE0F / skin-tone / tag sequence
        if (end < len) {
            val nextCp = Character.codePointAt(text, end)
            if (nextCp == 0xFE0F) {
                end += 1
                hasPresentationOrJoiner = true
            } else if (nextCp == 0xFE0E) {
                // Explicit text presentation selector -> skip as plain text
                i = end + 1
                continue
            }
        }
        if (end < len && isSkinTone(Character.codePointAt(text, end))) {
            end += Character.charCount(Character.codePointAt(text, end))
            hasPresentationOrJoiner = true
        }
        // Tag sequences (e.g. England/Scotland/Wales flags)
        if (end < len && isTagChar(Character.codePointAt(text, end))) {
            while (end < len) {
                val tcp = Character.codePointAt(text, end)
                if (!isTagChar(tcp)) break
                end += Character.charCount(tcp)
                hasPresentationOrJoiner = true
                if (tcp == 0xE007F) break
            }
        }
        // ZWJ chains (e.g. families, professions, skin-toned couples)
        while (end < len && Character.codePointAt(text, end) == 0x200D) {
            val afterZwj = end + 1
            if (afterZwj >= len) break
            val zcp = Character.codePointAt(text, afterZwj)
            if (!isStandardEmojiBase(zcp) && !isRegionalIndicator(zcp)) break
            hasPresentationOrJoiner = true
            end = afterZwj + Character.charCount(zcp)
            if (end < len && Character.codePointAt(text, end) == 0xFE0F) {
                end += 1
            }
            if (end < len && isSkinTone(Character.codePointAt(text, end))) {
                end += Character.charCount(Character.codePointAt(text, end))
            }
            if (end < len && Character.codePointAt(text, end) == 0xFE0F) {
                end += 1
            }
        }

        if (ambiguousTextDefault && !hasPresentationOrJoiner) {
            i += charLen
            continue
        }

        out.add(EmojiSpanMatch(i, end, text.substring(i, end)))
        i = end
    }
    return out
}

/**
 * Renders an Apple Color Emoji PNG (Telegram/iOS style) at [size] with instant memory-cache lookup,
 * persistent disk caching, and a graceful native emoji text fallback while loading or offline.
 */
@Composable
fun KruzAppleEmoji(
    emoji: String,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val codepoint = remember(emoji) { emojiToAppleCodepoint(emoji) }
    var bitmap by remember(codepoint) { mutableStateOf(KruzAppleEmojiCache.getMemory(codepoint)) }

    LaunchedEffect(codepoint) {
        if (bitmap == null && codepoint.isNotBlank()) {
            bitmap = KruzAppleEmojiCache.load(ctx, emoji)
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = emoji,
            contentScale = ContentScale.Fit,
            modifier = modifier.size(size),
        )
    } else {
        Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
            Text(
                text = emoji,
                fontSize = (size.value * 0.78f).sp,
                lineHeight = (size.value * 0.92f).sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
