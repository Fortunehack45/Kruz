package com.kruz.app.util

import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

const val KRUZ_EDIT_WINDOW_MS: Long = 15L * 60L * 1000L

private val isoPatterns = listOf(
    "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
    "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
    "yyyy-MM-dd'T'HH:mm:ssXXX",
    "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
    "yyyy-MM-dd'T'HH:mm:ss'Z'",
)

fun parseKruzIsoMillis(raw: String?): Long? {
    val clean = raw?.trim().orEmpty()
    if (clean.isEmpty()) return null
    val normalized = clean.replace("+00:00", "Z")
    for (pattern in isoPatterns) {
        try {
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = true
            }
            val parsed = sdf.parse(if (pattern.endsWith("XXX")) clean else normalized)
            if (parsed != null) return parsed.time
        } catch (_: Throwable) {
        }
    }
    return null
}

/**
 * Returns true if the item is still within the 15-minute edit window.
 */
fun isWithinKruzEditWindow(createdAtIso: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
    val ts = parseKruzIsoMillis(createdAtIso) ?: return false
    val elapsed = nowMs - ts
    return elapsed >= -60_000L && elapsed < KRUZ_EDIT_WINDOW_MS
}

fun isWithinKruzEditWindowMs(createdAtMs: Long?, nowMs: Long = System.currentTimeMillis()): Boolean {
    if (createdAtMs == null || createdAtMs <= 0L) return false
    val elapsed = nowMs - createdAtMs
    return elapsed >= -60_000L && elapsed < KRUZ_EDIT_WINDOW_MS
}

@Composable
fun rememberEditWindowNowMs(intervalMs: Long = 15_000L): Long {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(intervalMs) {
        while (true) {
            delay(intervalMs)
            nowMs = System.currentTimeMillis()
        }
    }
    return nowMs
}
