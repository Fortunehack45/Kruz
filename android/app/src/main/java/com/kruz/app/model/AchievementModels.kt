package com.kruz.app.model

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class AchievementTierItem(
    val tier: Int,
    val label: String,
    val threshold: Int,
    val rim: String,
    val title: String,
)

@Immutable
data class AchievementBadgeSummaryItem(
    val slug: String,
    val name: String,
    val difficulty: String,
    val difficultyRank: Int,
    val emblemKey: String,
    val enamelTopHex: Long,
    val enamelBottomHex: Long,
    val rim: String,
    val tierLevel: Int,
    val isPinned: Boolean,
)

@Immutable
data class ProfileAchievementsSummary(
    val totalCatalog: Int = 29,
    val unlockedCount: Int = 0,
    val pinned: List<AchievementBadgeSummaryItem> = emptyList(),
)

@Immutable
data class AchievementItem(
    val slug: String,
    val name: String,
    val category: String,
    val difficulty: String,
    val difficultyRank: Int,
    val description: String,
    val emblemKey: String,
    val enamelTopHex: Long,
    val enamelBottomHex: Long,
    val baseRim: String,
    val isStacked: Boolean,
    val tiers: List<AchievementTierItem>,
    val rewardKz: Double,
    val sortOrder: Int,
    val unlocked: Boolean,
    val tierLevel: Int,
    val rim: String,
    val progress: Int,
    val target: Int,
    val unlockedAt: String?,
    val isPinned: Boolean,
    val earnedMeta: Map<String, String> = emptyMap(),
) {
    val tierLabel: String?
        get() = if (unlocked && (isStacked || tierLevel >= 2)) {
            tiers.firstOrNull { it.tier == tierLevel }?.label ?: "x$tierLevel"
        } else null
}

fun parseHexColorLong(hex: String?, fallback: Long): Long {
    val clean = hex?.trim()?.removePrefix("#").orEmpty()
    return when (clean.length) {
        6 -> clean.toLongOrNull(16)?.or(0xFF000000L) ?: fallback
        8 -> clean.toLongOrNull(16) ?: fallback
        else -> fallback
    }
}

fun parseAchievementsSummary(obj: JSONObject?): ProfileAchievementsSummary {
    if (obj == null) return ProfileAchievementsSummary()
    val total = obj.optInt("total_catalog", 29).coerceAtLeast(0)
    val unlocked = obj.optInt("unlocked_count", 0).coerceAtLeast(0)
    val arr = obj.optJSONArray("pinned") ?: JSONArray()
    val pinned = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            add(
                AchievementBadgeSummaryItem(
                    slug = o.optString("slug"),
                    name = o.optString("name"),
                    difficulty = o.optString("difficulty", "starter"),
                    difficultyRank = o.optInt("difficulty_rank", 1),
                    emblemKey = o.optString("emblem_key", "star"),
                    enamelTopHex = parseHexColorLong(o.optString("enamel_top"), 0xFF475569L),
                    enamelBottomHex = parseHexColorLong(o.optString("enamel_bottom"), 0xFF1E293BL),
                    rim = o.optString("rim", "steel"),
                    tierLevel = o.optInt("tier_level", 1),
                    isPinned = o.optBoolean("is_pinned", false),
                ),
            )
        }
    }
    return ProfileAchievementsSummary(total, unlocked, pinned)
}

fun parseProfileAchievements(obj: JSONObject?): List<AchievementItem> {
    val arr = obj?.optJSONArray("items") ?: return emptyList()
    return buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val tArr = o.optJSONArray("tier_thresholds") ?: JSONArray()
            val tiers = buildList {
                for (j in 0 until tArr.length()) {
                    val t = tArr.optJSONObject(j) ?: continue
                    add(
                        AchievementTierItem(
                            tier = t.optInt("tier", j + 1),
                            label = t.optString("label", "x${j + 1}"),
                            threshold = t.optInt("threshold", 1),
                            rim = t.optString("rim", "steel"),
                            title = t.optString("title", o.optString("name")),
                        ),
                    )
                }
            }
            val metaObj = o.optJSONObject("earned_meta")
            val meta = buildMap {
                if (metaObj != null) {
                    val keys = metaObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = metaObj.optString(k)
                        if (v.isNotBlank() && v != "null") put(k, v)
                    }
                }
            }
            val unlockedAtRaw = o.optString("unlocked_at").takeIf { it.isNotBlank() && it != "null" }
            add(
                AchievementItem(
                    slug = o.optString("slug"),
                    name = o.optString("name"),
                    category = o.optString("category", "started"),
                    difficulty = o.optString("difficulty", "starter"),
                    difficultyRank = o.optInt("difficulty_rank", 1),
                    description = o.optString("description"),
                    emblemKey = o.optString("emblem_key", "star"),
                    enamelTopHex = parseHexColorLong(o.optString("enamel_top"), 0xFF475569L),
                    enamelBottomHex = parseHexColorLong(o.optString("enamel_bottom"), 0xFF1E293BL),
                    baseRim = o.optString("base_rim", "steel"),
                    isStacked = o.optBoolean("is_stacked", false),
                    tiers = tiers,
                    rewardKz = o.optDouble("reward_kz", 0.0),
                    sortOrder = o.optInt("sort_order", 100),
                    unlocked = o.optBoolean("unlocked", false),
                    tierLevel = o.optInt("tier_level", 0),
                    rim = o.optString("rim", "locked"),
                    progress = o.optInt("progress", 0),
                    target = o.optInt("target", 1).coerceAtLeast(1),
                    unlockedAt = unlockedAtRaw,
                    isPinned = o.optBoolean("is_pinned", false),
                    earnedMeta = meta,
                ),
            )
        }
    }
}

fun formatProfileDayMonthYear(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    val clean = iso.trim()
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss",
        "yyyy-MM-dd",
    )
    for (pat in patterns) {
        val parsed = runCatching {
            val parser = java.text.SimpleDateFormat(pat, java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }
            val sliceLen = if (pat.length > 10) 19 else 10
            if (clean.length < sliceLen) null else parser.parse(clean.take(sliceLen))
        }.getOrNull()
        if (parsed != null) {
            return java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.US).apply {
                timeZone = java.util.TimeZone.getTimeZone("UTC")
            }.format(parsed)
        }
    }
    return clean
}
