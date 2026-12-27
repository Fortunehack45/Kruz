package com.kruz.app.media

import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.StorySharedPostData
import org.json.JSONObject

fun storyHexLongToCss(color: Long): String {
    val rgb = color and 0xFFFFFFL
    return String.format("#%06X", rgb)
}

fun parseStoryCssHex(raw: String?, fallback: Long): Long {
    val s = raw?.trim().orEmpty().removePrefix("#")
    if (s.isEmpty()) return fallback
    return runCatching {
        val parsed = s.toLong(16)
        if (s.length <= 6) 0xFF000000L or parsed else parsed
    }.getOrDefault(fallback)
}

fun storySharedPostToJson(sp: StorySharedPostData): JSONObject =
    JSONObject()
        .put("post_id", sp.postId)
        .put("post_kind", sp.postKind)
        .put("author_name", sp.authorName)
        .put("author_handle", sp.authorHandle)
        .put("author_avatar_url", sp.authorAvatarUrl ?: JSONObject.NULL)
        .put("author_is_square", sp.authorIsSquare)
        .put("author_verified", sp.authorVerified)
        .put("author_is_gov", sp.authorIsGov)
        .put("author_affiliated_org", sp.authorAffiliatedOrg ?: JSONObject.NULL)
        .put("author_affiliated_org_avatar_url", sp.authorAffiliatedOrgAvatarUrl ?: JSONObject.NULL)
        .put("community", sp.community ?: JSONObject.NULL)
        .put("title", sp.title)
        .put("body", sp.body)
        .put("media_url", sp.mediaUrl ?: JSONObject.NULL)
        .put("thumbnail_url", sp.thumbnailUrl ?: JSONObject.NULL)
        .put("is_video", sp.isVideo)
        .put("offset_x", sp.offsetX.toDouble())
        .put("offset_y", sp.offsetY.toDouble())
        .put("scale", sp.scale.toDouble())

fun parseStorySharedPostJson(obj: JSONObject?): StorySharedPostData? {
    if (obj == null) return null
    val pid = KruzSupabaseClient.optClean(obj, "post_id")
        ?: KruzSupabaseClient.optClean(obj, "postId")
        ?: return null
    return StorySharedPostData(
        postId = pid,
        postKind = KruzSupabaseClient.optClean(obj, "post_kind")
            ?: KruzSupabaseClient.optClean(obj, "postKind")
            ?: "pulse",
        authorName = KruzSupabaseClient.optClean(obj, "author_name")
            ?: KruzSupabaseClient.optClean(obj, "authorName").orEmpty(),
        authorHandle = KruzSupabaseClient.optClean(obj, "author_handle")
            ?: KruzSupabaseClient.optClean(obj, "authorHandle").orEmpty(),
        authorAvatarUrl = KruzSupabaseClient.optClean(obj, "author_avatar_url")
            ?: KruzSupabaseClient.optClean(obj, "authorAvatarUrl"),
        authorIsSquare = obj.optBoolean("author_is_square", obj.optBoolean("authorIsSquare", false)),
        authorVerified = obj.optBoolean("author_verified", obj.optBoolean("authorVerified", false)),
        authorIsGov = obj.optBoolean("author_is_gov", obj.optBoolean("authorIsGov", false)),
        authorAffiliatedOrg = KruzSupabaseClient.optClean(obj, "author_affiliated_org")
            ?: KruzSupabaseClient.optClean(obj, "authorAffiliatedOrg"),
        authorAffiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(obj, "author_affiliated_org_avatar_url")
            ?: KruzSupabaseClient.optClean(obj, "authorAffiliatedOrgAvatarUrl"),
        community = KruzSupabaseClient.optClean(obj, "community"),
        title = KruzSupabaseClient.optClean(obj, "title").orEmpty(),
        body = KruzSupabaseClient.optClean(obj, "body").orEmpty(),
        mediaUrl = KruzSupabaseClient.optClean(obj, "media_url")
            ?: KruzSupabaseClient.optClean(obj, "mediaUrl"),
        thumbnailUrl = KruzSupabaseClient.optClean(obj, "thumbnail_url")
            ?: KruzSupabaseClient.optClean(obj, "thumbnailUrl"),
        isVideo = obj.optBoolean("is_video", obj.optBoolean("isVideo", false)),
        offsetX = obj.optDouble("offset_x", obj.optDouble("offsetX", 0.0)).toFloat(),
        offsetY = obj.optDouble("offset_y", obj.optDouble("offsetY", 0.0)).toFloat(),
        scale = obj.optDouble("scale", 1.0).toFloat(),
    )
}
