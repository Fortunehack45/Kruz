package com.kruz.app.core

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class AuthorAffinitySignal(
    val score: Double = 0.0,
    val dwellMs: Long = 0L,
    val views: Int = 0,
    val skips: Int = 0,
    val engagements: Int = 0,
)

@Immutable
data class KruzRankingSignals(
    val interests: List<String> = emptyList(),
    val campus: String = "",
    val homeHub: String = "",
    val followingHandles: Set<String> = emptySet(),
    val joinedSquads: Set<String> = emptySet(),
    val topicWeights: Map<String, Double> = emptyMap(),
    val authorSignals: Map<String, AuthorAffinitySignal> = emptyMap(),
    val blockedUserIds: Set<String> = emptySet(),
    val hiddenPostIds: Set<String> = emptySet(),
)

private val INTEREST_KEYWORDS: List<Pair<String, List<String>>> = listOf(
    "trending ng" to listOf("trending", "nigeria", "naija", "lagos", "abuja", "breaking", "gist", "news"),
    "campus life" to listOf("campus", "lecture", "exam", "hostel", "futa", "unilag", "ui", "oau", "unn", "abu", "cbt", "school", "semester", "student"),
    "afrobeats" to listOf("afrobeats", "music", "song", "album", "concert", "burna", "wizkid", "davido", "asake", "rema", "audio", "track", "beat"),
    "memes" to listOf("meme", "funny", "lmao", "lol", "cruise", "bants", "comedy", "joke", "skit"),
    "nightlife" to listOf("party", "club", "nightlife", "turnup", "event", "festival", "vibes", "weekend", "hangout"),
    "film & tv" to listOf("movie", "film", "series", "netflix", "cinema", "nollywood", "show", "trailer", "episode"),
    "tech & ai" to listOf("tech", "ai", "code", "coding", "app", "dev", "software", "rust", "react", "android", "ios", "gadget", "laptop", "phone", "build"),
    "startups" to listOf("startup", "founder", "pitch", "launch", "product", "vc", "seed", "saas", "builder"),
    "business" to listOf("business", "market", "money", "crypto", "finance", "trade", "deal", "invest", "sales", "naira", "kz"),
    "gaming" to listOf("game", "gaming", "cod", "fc25", "fifa", "ps5", "xbox", "stream", "esports", "valorant"),
    "sports" to listOf("football", "soccer", "match", "goal", "arsenal", "chelsea", "barca", "madrid", "premier", "nba", "sports"),
    "style" to listOf("style", "fashion", "fit", "drip", "outfit", "sneakers", "brand", "wear", "drop"),
    "photography" to listOf("photo", "photography", "camera", "shot", "lens", "edit", "frame", "portrait"),
    "food" to listOf("food", "recipe", "cook", "spot", "restaurant", "suya", "jollof", "lunch", "dinner", "amala", "eat"),
)

fun inferPostTopics(topic: String? = null, community: String? = null, body: String? = null): List<String> {
    val out = linkedSetOf<String>()
    topic?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it.length <= 64 }?.let { out.add(it) }
    community?.trim()?.removePrefix("k/")?.lowercase()?.takeIf { it.isNotEmpty() && it.length <= 64 }?.let { out.add(it) }
    val hay = "${topic.orEmpty()} ${community.orEmpty()} ${body.orEmpty()}".lowercase()
    if (hay.isNotBlank()) {
        for ((bucket, kws) in INTEREST_KEYWORDS) {
            if (kws.any { hay.contains(it) }) out.add(bucket)
        }
    }
    return out.toList()
}

fun computeTopicAffinityInputs(signals: KruzRankingSignals, topics: List<String>): Pair<Double, Double> {
    val interestSet = signals.interests.map { it.trim().lowercase() }.toSet()
    var overlap = 0.0
    var weightSum = 0.0
    var weightCount = 0
    for (raw in topics) {
        val k = raw.trim().lowercase()
        if (k.isEmpty()) continue
        if (interestSet.contains(k)) overlap += 0.85
        val tw = signals.topicWeights[k]
        if (tw != null) {
            weightSum += (tw - 1.0)
            weightCount += 1
        }
    }
    val avgWeight = if (weightCount > 0) (weightSum / weightCount).coerceIn(-1.5, 2.5) else 0.0
    return overlap.coerceAtMost(2.5) to avgWeight
}

fun parseRelativeAgeHours(timeAgo: String): Double {
    val t = timeAgo.trim().lowercase()
    if (t.isEmpty() || t == "now" || t == "just now") return 0.05
    return when {
        t.endsWith("s") -> ((t.dropLast(1).toDoubleOrNull() ?: 30.0) / 3600.0).coerceAtLeast(0.02)
        t.endsWith("m") -> ((t.dropLast(1).toDoubleOrNull() ?: 15.0) / 60.0).coerceAtLeast(0.05)
        t.endsWith("h") -> (t.dropLast(1).toDoubleOrNull() ?: 2.0).coerceAtLeast(0.5)
        t.endsWith("d") -> ((t.dropLast(1).toDoubleOrNull() ?: 1.0) * 24.0).coerceAtLeast(24.0)
        t.endsWith("w") -> ((t.dropLast(1).toDoubleOrNull() ?: 1.0) * 168.0).coerceAtLeast(168.0)
        else -> 2.0
    }
}

private data class VisibleEntry(
    val startMs: Long,
    val authorHandle: String,
    val topics: List<String>,
)

private data class ReelWatchEntry(
    val startMs: Long,
    val authorHandle: String,
    val topics: List<String>,
    var durationMs: Long,
    var maxWatchMs: Long = 0L,
    var rewatches: Int = 0,
)

private data class PendingTelemetryEvent(
    val postId: String,
    var dwellMs: Long = 0L,
    var watchRatio: Double = 0.0,
    var completed: Boolean = false,
    var rewatches: Int = 0,
    var skipped: Boolean = false,
    var detailOpened: Boolean = false,
)

/**
 * Closed-loop Feed Telemetry manager for Android (X impressions + TikTok watch/rewatch/skip + Reddit affinity).
 * Batches updates every 4.5s off the main thread via [Dispatchers.IO].
 */
object KruzFeedTelemetry {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val visible = ConcurrentHashMap<String, VisibleEntry>()
    private val details = ConcurrentHashMap<String, VisibleEntry>()
    private val reels = ConcurrentHashMap<String, ReelWatchEntry>()
    private val pending = ConcurrentHashMap<String, PendingTelemetryEvent>()
    private val countedThisSession = ConcurrentHashMap.newKeySet<String>()

    @Volatile private var flushJob: Job? = null
    @Volatile private var flushHandler: (suspend (JSONArray) -> Map<String, Int>)? = null
    @Volatile private var onViewCallback: ((String, Int?) -> Unit)? = null
    @Volatile private var onLearnCallback: ((String, List<String>, Long, Boolean, Boolean) -> Unit)? = null

    private fun isUuid(id: String): Boolean = id.length == 36 && id.count { it == '-' } == 4

    fun configure(
        flush: suspend (JSONArray) -> Map<String, Int>,
        onView: (String, Int?) -> Unit,
        onLearn: (String, List<String>, Long, Boolean, Boolean) -> Unit,
    ) {
        flushHandler = flush
        onViewCallback = onView
        onLearnCallback = onLearn
    }

    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch {
            delay(4_500L)
            flushNow()
        }
    }

    private fun emitOptimisticView(postId: String) {
        if (countedThisSession.add(postId)) {
            onViewCallback?.invoke(postId, null)
        }
    }

    private fun queue(ev: PendingTelemetryEvent) {
        if (!isUuid(ev.postId)) return
        pending.compute(ev.postId) { _, cur ->
            if (cur == null) ev.copy()
            else {
                cur.dwellMs = maxOf(cur.dwellMs, ev.dwellMs)
                cur.watchRatio = maxOf(cur.watchRatio, ev.watchRatio)
                cur.completed = cur.completed || ev.completed
                cur.rewatches = maxOf(cur.rewatches, ev.rewatches)
                cur.detailOpened = cur.detailOpened || ev.detailOpened
                cur.skipped = if (cur.detailOpened || cur.completed || cur.dwellMs >= 2000L) false else (cur.skipped || ev.skipped)
                cur
            }
        }
        if (pending.size >= 10) {
            scope.launch { flushNow() }
        } else {
            scheduleFlush()
        }
    }

    fun updateVisiblePosts(visibleIds: Map<String, Pair<String, List<String>>>) {
        val now = System.currentTimeMillis()
        // Exited posts
        val exited = visible.keys.filter { !visibleIds.containsKey(it) }
        for (id in exited) {
            val entry = visible.remove(id) ?: continue
            val dwellMs = (now - entry.startMs).coerceAtLeast(0L)
            if (dwellMs >= 900L) emitOptimisticView(id)
            if (dwellMs >= 250L) {
                val skipped = dwellMs < 1200L
                onLearnCallback?.invoke(entry.authorHandle, entry.topics, dwellMs, skipped, dwellMs >= 6000L)
                queue(PendingTelemetryEvent(postId = id, dwellMs = dwellMs.coerceAtMost(600_000L), skipped = skipped))
            }
        }
        // Entered posts
        for ((id, meta) in visibleIds) {
            visible.putIfAbsent(id, VisibleEntry(startMs = now, authorHandle = meta.first, topics = meta.second))
        }
        if (visible.isNotEmpty()) scheduleFlush()
    }

    fun onDetailOpen(postId: String, authorHandle: String, topics: List<String>) {
        if (postId.isBlank()) return
        emitOptimisticView(postId)
        details[postId] = VisibleEntry(System.currentTimeMillis(), authorHandle, topics)
        queue(PendingTelemetryEvent(postId = postId, dwellMs = 1500L, detailOpened = true, skipped = false))
    }

    fun onDetailClose(postId: String) {
        val entry = details.remove(postId) ?: return
        val dwellMs = (System.currentTimeMillis() - entry.startMs).coerceAtLeast(1500L)
        onLearnCallback?.invoke(entry.authorHandle, entry.topics, dwellMs, false, true)
        queue(PendingTelemetryEvent(postId = postId, dwellMs = dwellMs.coerceAtMost(600_000L), detailOpened = true, skipped = false))
    }

    fun onReelEnter(reelId: String, durationMs: Long, authorHandle: String, topics: List<String>) {
        if (reelId.isBlank()) return
        reels.putIfAbsent(reelId, ReelWatchEntry(System.currentTimeMillis(), authorHandle, topics, durationMs.coerceAtLeast(3000L)))
        scheduleFlush()
    }

    fun onReelProgress(reelId: String, posMs: Long, durMs: Long) {
        val st = reels[reelId] ?: return
        if (durMs > 500L) st.durationMs = durMs
        if (posMs >= 900L) emitOptimisticView(reelId)
        if (posMs + 800L < st.maxWatchMs && st.maxWatchMs >= (st.durationMs * 0.7)) {
            st.rewatches += 1
        }
        st.maxWatchMs = maxOf(st.maxWatchMs, posMs)
    }

    fun onReelExit(reelId: String) {
        val st = reels.remove(reelId) ?: return
        val wallMs = (System.currentTimeMillis() - st.startMs).coerceAtLeast(0L)
        val dwellMs = maxOf(wallMs, st.maxWatchMs)
        if (dwellMs >= 900L) emitOptimisticView(reelId)
        val ratio = ((dwellMs.toDouble() / st.durationMs.coerceAtLeast(1000L).toDouble()) + st.rewatches * 0.85).coerceIn(0.0, 5.0)
        val completed = ratio >= 0.85
        val skipped = dwellMs < 1500L && !completed
        onLearnCallback?.invoke(st.authorHandle, st.topics, dwellMs, skipped, completed || st.rewatches > 0)
        queue(
            PendingTelemetryEvent(
                postId = reelId,
                dwellMs = dwellMs.coerceAtMost(600_000L),
                watchRatio = ratio,
                completed = completed,
                rewatches = st.rewatches,
                skipped = skipped,
            ),
        )
    }

    suspend fun flushNow() {
        val handler = flushHandler ?: return
        val now = System.currentTimeMillis()
        for ((id, entry) in visible) {
            val dwellMs = (now - entry.startMs).coerceAtLeast(0L)
            if (dwellMs >= 900L) emitOptimisticView(id)
            if (dwellMs >= 1000L) {
                queue(PendingTelemetryEvent(postId = id, dwellMs = dwellMs.coerceAtMost(600_000L), skipped = false))
            }
        }
        if (pending.isEmpty()) return
        val keys = pending.keys.take(50)
        val arr = JSONArray()
        for (k in keys) {
            val ev = pending.remove(k) ?: continue
            arr.put(
                JSONObject()
                    .put("post_id", ev.postId)
                    .put("dwell_ms", ev.dwellMs)
                    .put("watch_ratio", ev.watchRatio)
                    .put("completed", ev.completed)
                    .put("rewatches", ev.rewatches)
                    .put("skipped", ev.skipped)
                    .put("detail_opened", ev.detailOpened),
            )
        }
        if (arr.length() == 0) return
        val counts = runCatching { handler(arr) }.getOrDefault(emptyMap())
        for ((postId, vc) in counts) {
            onViewCallback?.invoke(postId, vc)
        }
    }
}
