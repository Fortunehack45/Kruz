package com.kruz.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Two-tier <10ms cache for instant Kruz loads:
 * - L1: ConcurrentHashMap in-memory caches (<0.1ms) for profiles, relationships, monetization.
 * - L2: Per-user JSON disk snapshot in cacheDir (<5ms read, written strictly on Dispatchers.IO).
 */
object KruzFastCache {
    private const val TTL_MS = 5 * 60_000L
    private const val SNAP_PREFIX = "kruz_snap_v2_"
    private const val MOD_SNAP_PREFIX = "kruz_mod_v1_"
    private const val FEED_SNAP_PREFIX = "kruz_feed_v1_"

    private data class TimedEntry<T>(val value: T, val tsMs: Long)

    private val profileByHandle = ConcurrentHashMap<String, TimedEntry<JSONObject>>()
    private val relationshipByHandle = ConcurrentHashMap<String, TimedEntry<JSONObject>>()
    private val monetizationByHandle = ConcurrentHashMap<String, TimedEntry<JSONObject>>()
    private val achievementsSummaryByHandle = ConcurrentHashMap<String, TimedEntry<JSONObject>>()
    private val _followingHandles = MutableStateFlow<Set<String>>(emptySet())
    val followingHandlesFlow: StateFlow<Set<String>> = _followingHandles.asStateFlow()

    private fun norm(handle: String): String = handle.trim().removePrefix("@").lowercase()

    private fun evictOldestIfNeeded(map: ConcurrentHashMap<String, TimedEntry<JSONObject>>) {
        val cap = com.kruz.app.util.KruzMemoryBudget.current.fastCacheMaxEntries.coerceAtLeast(16)
        if (map.size < cap) return
        val overflow = map.size - cap + 1
        map.entries.sortedBy { it.value.tsMs }.take(overflow).forEach { map.remove(it.key) }
    }

    internal fun trimMemory(aggressive: Boolean) {
        if (aggressive) {
            profileByHandle.clear()
            relationshipByHandle.clear()
            monetizationByHandle.clear()
            achievementsSummaryByHandle.clear()
        } else {
            val half = (com.kruz.app.util.KruzMemoryBudget.current.fastCacheMaxEntries / 2).coerceAtLeast(16)
            listOf(profileByHandle, relationshipByHandle, monetizationByHandle, achievementsSummaryByHandle).forEach { map ->
                if (map.size > half) {
                    map.entries.sortedBy { it.value.tsMs }.take(map.size - half).forEach { map.remove(it.key) }
                }
            }
        }
    }

    internal fun approxEntryCount(): Int =
        profileByHandle.size + relationshipByHandle.size + monetizationByHandle.size + achievementsSummaryByHandle.size

    fun isFollowing(handle: String): Boolean {
        val key = norm(handle)
        return key.isNotEmpty() && _followingHandles.value.contains(key)
    }

    fun setFollowingHandles(handles: Collection<String>) {
        val normalized = handles.map { norm(it) }.filter { it.isNotEmpty() }.toSet()
        _followingHandles.value = normalized
    }

    fun setFollowState(handle: String, following: Boolean, followersCount: Int? = null) {
        val key = norm(handle)
        if (key.isEmpty()) return
        val current = _followingHandles.value
        _followingHandles.value = if (following) current + key else current - key
        val existing = relationshipByHandle[key]?.value?.let { runCatching { JSONObject(it.toString()) }.getOrNull() }
            ?: JSONObject()
        existing.put("following", following)
        if (followersCount != null && followersCount >= 0) {
            existing.put("followers_count", followersCount)
        }
        relationshipByHandle[key] = TimedEntry(existing, System.currentTimeMillis())
    }

    fun getProfile(handle: String): JSONObject? {
        val key = norm(handle)
        if (key.isEmpty()) return null
        val entry = profileByHandle[key] ?: return null
        if (System.currentTimeMillis() - entry.tsMs > TTL_MS) {
            profileByHandle.remove(key)
            return null
        }
        return runCatching { JSONObject(entry.value.toString()) }.getOrNull()
    }

    fun putProfile(profile: JSONObject?) {
        if (profile == null) return
        val handle = KruzSupabaseClient.optClean(profile, "handle") ?: return
        val key = norm(handle)
        if (key.isEmpty()) return
        evictOldestIfNeeded(profileByHandle)
        profileByHandle[key] = TimedEntry(JSONObject(profile.toString()), System.currentTimeMillis())
    }

    fun putProfileIfAbsent(handle: String, profile: JSONObject) {
        val key = norm(handle)
        if (key.isEmpty()) return
        evictOldestIfNeeded(profileByHandle)
        profileByHandle.putIfAbsent(key, TimedEntry(JSONObject(profile.toString()), System.currentTimeMillis()))
    }

    fun getRelationship(handle: String): JSONObject? {
        val key = norm(handle)
        if (key.isEmpty()) return null
        val entry = relationshipByHandle[key] ?: return null
        if (System.currentTimeMillis() - entry.tsMs > TTL_MS) {
            relationshipByHandle.remove(key)
            return null
        }
        return runCatching { JSONObject(entry.value.toString()) }.getOrNull()
    }

    fun putRelationship(handle: String, rel: JSONObject?) {
        if (rel == null) return
        val key = norm(handle)
        if (key.isEmpty()) return
        evictOldestIfNeeded(relationshipByHandle)
        relationshipByHandle[key] = TimedEntry(JSONObject(rel.toString()), System.currentTimeMillis())
    }

    fun getMonetization(handle: String): JSONObject? {
        val key = norm(handle)
        if (key.isEmpty()) return null
        val entry = monetizationByHandle[key] ?: return null
        if (System.currentTimeMillis() - entry.tsMs > TTL_MS) {
            monetizationByHandle.remove(key)
            return null
        }
        return runCatching { JSONObject(entry.value.toString()) }.getOrNull()
    }

    fun putMonetization(handle: String, mon: JSONObject?) {
        if (mon == null) return
        val key = norm(handle)
        if (key.isEmpty()) return
        evictOldestIfNeeded(monetizationByHandle)
        monetizationByHandle[key] = TimedEntry(JSONObject(mon.toString()), System.currentTimeMillis())
    }

    fun getAchievementsSummary(handle: String): JSONObject? {
        val key = norm(handle)
        if (key.isEmpty()) return null
        val entry = achievementsSummaryByHandle[key] ?: return null
        if (System.currentTimeMillis() - entry.tsMs > TTL_MS) {
            achievementsSummaryByHandle.remove(key)
            return null
        }
        return runCatching { JSONObject(entry.value.toString()) }.getOrNull()
    }

    fun putAchievementsSummary(handle: String, summary: JSONObject?) {
        if (summary == null) return
        val key = norm(handle)
        if (key.isEmpty()) return
        evictOldestIfNeeded(achievementsSummaryByHandle)
        achievementsSummaryByHandle[key] = TimedEntry(JSONObject(summary.toString()), System.currentTimeMillis())
    }

    private fun safeKey(userId: String): String = userId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

    private fun writeAtomic(context: Context, name: String, payload: JSONObject) {
        runCatching {
            val target = File(context.cacheDir, name)
            val tmp = File(context.cacheDir, "$name.tmp")
            tmp.writeText(payload.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(payload.toString())
                tmp.delete()
            }
        }
    }

    private fun readJson(context: Context, name: String): JSONObject? = runCatching {
        val file = File(context.cacheDir, name)
        if (!file.exists()) return@runCatching null
        val raw = file.readText()
        if (raw.isBlank()) return@runCatching null
        JSONObject(raw)
    }.getOrNull()

    fun saveSnapshot(context: Context, userId: String, payload: JSONObject) {
        if (userId.isBlank()) return
        writeAtomic(context, "${SNAP_PREFIX}${safeKey(userId)}.json", payload)
    }

    fun loadSnapshot(context: Context, userId: String): JSONObject? {
        if (userId.isBlank()) return null
        return readJson(context, "${SNAP_PREFIX}${safeKey(userId)}.json")
    }

    fun saveModerationSnapshot(context: Context, userId: String, payload: JSONObject) {
        if (userId.isBlank()) return
        writeAtomic(context, "${MOD_SNAP_PREFIX}${safeKey(userId)}.json", payload)
    }

    fun loadModerationSnapshot(context: Context, userId: String): JSONObject? {
        if (userId.isBlank()) return null
        return readJson(context, "${MOD_SNAP_PREFIX}${safeKey(userId)}.json")
    }

    fun saveFeedSnapshot(context: Context, userId: String, payload: JSONObject) {
        if (userId.isBlank()) return
        writeAtomic(context, "${FEED_SNAP_PREFIX}${safeKey(userId)}.json", payload)
    }

    fun loadFeedSnapshot(context: Context, userId: String): JSONObject? {
        if (userId.isBlank()) return null
        return readJson(context, "${FEED_SNAP_PREFIX}${safeKey(userId)}.json")
    }

    fun clearAll(context: Context? = null, userId: String? = null) {
        profileByHandle.clear()
        relationshipByHandle.clear()
        monetizationByHandle.clear()
        achievementsSummaryByHandle.clear()
        _followingHandles.value = emptySet()
        if (context != null) {
            runCatching {
                val prefixes = listOf(SNAP_PREFIX, MOD_SNAP_PREFIX, FEED_SNAP_PREFIX)
                if (!userId.isNullOrBlank()) {
                    val safeId = safeKey(userId)
                    prefixes.forEach { prefix -> File(context.cacheDir, "${prefix}${safeId}.json").delete() }
                } else {
                    context.cacheDir.listFiles { _, name ->
                        prefixes.any { name.startsWith(it) }
                    }?.forEach { it.delete() }
                }
            }
        }
    }
}
