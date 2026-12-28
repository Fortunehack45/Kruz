package com.kruz.app.data

import android.content.Context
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

    private data class TimedEntry<T>(val value: T, val tsMs: Long)

    private val profileByHandle = ConcurrentHashMap<String, TimedEntry<JSONObject>>()
    private val relationshipByHandle = ConcurrentHashMap<String, TimedEntry<JSONObject>>()
    private val monetizationByHandle = ConcurrentHashMap<String, TimedEntry<JSONObject>>()

    private fun norm(handle: String): String = handle.trim().removePrefix("@").lowercase()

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
        profileByHandle[key] = TimedEntry(JSONObject(profile.toString()), System.currentTimeMillis())
    }

    fun putProfileIfAbsent(handle: String, profile: JSONObject) {
        val key = norm(handle)
        if (key.isEmpty()) return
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
        monetizationByHandle[key] = TimedEntry(JSONObject(mon.toString()), System.currentTimeMillis())
    }

    fun saveSnapshot(context: Context, userId: String, payload: JSONObject) {
        if (userId.isBlank()) return
        runCatching {
            val safeId = userId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            val file = File(context.cacheDir, "${SNAP_PREFIX}${safeId}.json")
            file.writeText(payload.toString())
        }
    }

    fun loadSnapshot(context: Context, userId: String): JSONObject? {
        if (userId.isBlank()) return null
        return runCatching {
            val safeId = userId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            val file = File(context.cacheDir, "${SNAP_PREFIX}${safeId}.json")
            if (!file.exists()) return@runCatching null
            val raw = file.readText()
            if (raw.isBlank()) return@runCatching null
            JSONObject(raw)
        }.getOrNull()
    }

    fun clearAll(context: Context? = null, userId: String? = null) {
        profileByHandle.clear()
        relationshipByHandle.clear()
        monetizationByHandle.clear()
        if (context != null) {
            runCatching {
                if (!userId.isNullOrBlank()) {
                    val safeId = userId.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                    File(context.cacheDir, "${SNAP_PREFIX}${safeId}.json").delete()
                } else {
                    context.cacheDir.listFiles { _, name -> name.startsWith(SNAP_PREFIX) }?.forEach { it.delete() }
                }
            }
        }
    }
}
