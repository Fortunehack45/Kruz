package com.kruz.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Production Supabase REST + Auth + RPC + Storage client for Kruz Android.
 * Uses the public publishable key ONLY — never embed service_role secrets in APK builds.
 */
object KruzSupabaseClient {
    const val SUPABASE_URL = "https://zdtajtdueppkadhjqvgb.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy"

    fun optClean(obj: JSONObject?, key: String): String? {
        if (obj == null || !obj.has(key) || obj.isNull(key)) return null
        val v = obj.optString(key, "").trim()
        return if (v.isEmpty() || v.equals("null", ignoreCase = true)) null else v
    }

    private const val PREFS_NAME = "kruz_auth_session"
    private const val KEY_ACCESS = "access_token"
    private const val KEY_REFRESH = "refresh_token"
    private const val KEY_USER_ID = "user_id"
    private const val KEY_EMAIL = "email"
    private const val KEY_CACHED_PROFILE = "cached_profile_json"
    private const val KEY_SAVED_ACCOUNTS = "saved_accounts_v1"
    const val MAX_SAVED_ACCOUNTS = 10

    data class SavedAccountSession(
        val userId: String,
        val email: String,
        val displayName: String,
        val handle: String,
        val avatarUrl: String?,
        val accessToken: String,
        val refreshToken: String,
    )

    @Volatile var accessToken: String? = null
    @Volatile var refreshToken: String? = null
    @Volatile var currentUserId: String? = null
    @Volatile var currentEmail: String? = null

    val isSignedIn: Boolean get() = !accessToken.isNullOrBlank() && !currentUserId.isNullOrBlank()

    fun listSavedAccounts(context: Context): List<SavedAccountSession> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_ACCOUNTS, null) ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val uid = o.optString("user_id")
                val at = o.optString("access_token")
                if (uid.isBlank() || at.isBlank()) continue
                add(
                    SavedAccountSession(
                        userId = uid,
                        email = o.optString("email"),
                        displayName = o.optString("display_name", "Kruz User"),
                        handle = o.optString("handle", "kruz_user"),
                        avatarUrl = optClean(o, "avatar_url"),
                        accessToken = at,
                        refreshToken = o.optString("refresh_token"),
                    ),
                )
            }
        }
    }

    fun upsertSavedAccount(
        context: Context,
        displayName: String? = null,
        handle: String? = null,
        avatarUrl: String? = null,
    ) {
        val uid = currentUserId ?: return
        val at = accessToken ?: return
        val existing = listSavedAccounts(context).toMutableList()
        val prev = existing.find { it.userId == uid }
        existing.removeAll { it.userId == uid }
        if (existing.size >= MAX_SAVED_ACCOUNTS) return
        existing.add(
            0,
            SavedAccountSession(
                userId = uid,
                email = currentEmail ?: prev?.email ?: "",
                displayName = displayName?.takeIf { it.isNotBlank() } ?: prev?.displayName ?: "Kruz User",
                handle = handle?.takeIf { it.isNotBlank() } ?: prev?.handle ?: "kruz_user",
                avatarUrl = avatarUrl ?: prev?.avatarUrl,
                accessToken = at,
                refreshToken = refreshToken ?: prev?.refreshToken ?: "",
            ),
        )
        val arr = JSONArray()
        existing.take(MAX_SAVED_ACCOUNTS).forEach { acc ->
            arr.put(
                JSONObject()
                    .put("user_id", acc.userId)
                    .put("email", acc.email)
                    .put("display_name", acc.displayName)
                    .put("handle", acc.handle)
                    .put("avatar_url", acc.avatarUrl ?: JSONObject.NULL)
                    .put("access_token", acc.accessToken)
                    .put("refresh_token", acc.refreshToken),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_ACCOUNTS, arr.toString())
            .apply()
    }

    fun switchAccount(context: Context, userId: String): Boolean {
        val target = listSavedAccounts(context).find { it.userId == userId } ?: return false
        accessToken = target.accessToken
        refreshToken = target.refreshToken.ifBlank { null }
        currentUserId = target.userId
        currentEmail = target.email.ifBlank { null }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_ACCESS, target.accessToken)
            .putString(KEY_REFRESH, target.refreshToken)
            .putString(KEY_USER_ID, target.userId)
            .putString(KEY_EMAIL, target.email)
            .remove(KEY_CACHED_PROFILE)
            .apply()
        return true
    }

    fun removeSavedAccount(context: Context, userId: String) {
        val remaining = listSavedAccounts(context).filterNot { it.userId == userId }
        val arr = JSONArray()
        remaining.forEach { acc ->
            arr.put(
                JSONObject()
                    .put("user_id", acc.userId)
                    .put("email", acc.email)
                    .put("display_name", acc.displayName)
                    .put("handle", acc.handle)
                    .put("avatar_url", acc.avatarUrl ?: JSONObject.NULL)
                    .put("access_token", acc.accessToken)
                    .put("refresh_token", acc.refreshToken),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_ACCOUNTS, arr.toString())
            .apply()
    }

    fun saveCachedProfile(context: Context, profile: JSONObject) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CACHED_PROFILE, profile.toString())
            .apply()
    }

    fun loadCachedProfile(context: Context): JSONObject? {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CACHED_PROFILE, null)
            ?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    fun restoreSession(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        accessToken = prefs.getString(KEY_ACCESS, null)
        refreshToken = prefs.getString(KEY_REFRESH, null)
        currentUserId = prefs.getString(KEY_USER_ID, null)
        currentEmail = prefs.getString(KEY_EMAIL, null)
        return isSignedIn
    }

    private fun saveSession(context: Context, json: JSONObject) {
        val access = json.optString("access_token").ifBlank { null }
        val refresh = json.optString("refresh_token").ifBlank { null }
        val userObj = json.optJSONObject("user")
        val uid = userObj?.optString("id")?.ifBlank { null }
        val email = userObj?.optString("email")?.ifBlank { null }
        if (access != null && uid != null) {
            accessToken = access
            refreshToken = refresh
            currentUserId = uid
            currentEmail = email
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_ACCESS, access)
                .putString(KEY_REFRESH, refresh)
                .putString(KEY_USER_ID, uid)
                .putString(KEY_EMAIL, email)
                .apply()
        }
    }

    fun signOut(context: Context) {
        accessToken = null
        refreshToken = null
        currentUserId = null
        currentEmail = null
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
    }

    suspend fun signUpWithEmail(context: Context, email: String, password: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("email", email.trim()).put("password", password)
                val redirect = URLEncoder.encode("https://app.kruzsocial.xyz", "UTF-8")
                val res = request("POST", "$SUPABASE_URL/auth/v1/signup?redirect_to=$redirect", body.toString(), null)
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Sign up failed (${res.first})"))
                }
                val json = JSONObject(res.second)
                saveSession(context, json)
                json
            }
        }

    suspend fun signInWithEmail(context: Context, email: String, password: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("email", email.trim()).put("password", password)
                val res = request("POST", "$SUPABASE_URL/auth/v1/token?grant_type=password", body.toString(), null)
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Invalid email or password"))
                }
                val json = JSONObject(res.second)
                saveSession(context, json)
                json
            }
        }

    suspend fun refreshSession(context: Context): Boolean = withContext(Dispatchers.IO) {
        val rt = refreshToken
        if (rt.isNullOrBlank()) return@withContext false
        runCatching {
            val body = JSONObject().put("refresh_token", rt).toString()
            val res = request("POST", "$SUPABASE_URL/auth/v1/token?grant_type=refresh_token", body, null)
            if (res.first in 200..299) {
                val json = JSONObject(res.second)
                saveSession(context, json)
                isSignedIn
            } else {
                false
            }
        }.getOrDefault(false)
    }

    suspend fun validateSession(context: Context): Boolean = withContext(Dispatchers.IO) {
        val token = accessToken
        if (token.isNullOrBlank()) return@withContext false
        runCatching {
            val res = request("GET", "$SUPABASE_URL/auth/v1/user", null, token)
            if (res.first == 401 || res.first == 403) {
                // Attempt silent refresh with refresh_token before signing out
                if (refreshSession(context)) {
                    true
                } else {
                    signOut(context)
                    false
                }
            } else {
                res.first in 200..299
            }
        }.getOrDefault(true)
    }

    suspend fun resetPassword(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("email", email.trim())
            val redirect = URLEncoder.encode("https://app.kruzsocial.xyz?reset_password=1", "UTF-8")
            val res = request("POST", "$SUPABASE_URL/auth/v1/recover?redirect_to=$redirect", body.toString(), null)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not send reset email (${res.first})"))
            }
        }
    }

    suspend fun resendConfirmationEmail(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("type", "signup").put("email", email.trim())
            val redirect = URLEncoder.encode("https://app.kruzsocial.xyz", "UTF-8")
            val res = request("POST", "$SUPABASE_URL/auth/v1/resend?redirect_to=$redirect", body.toString(), null)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not resend confirmation (${res.first})"))
            }
        }
    }

    data class HandleCheckResult(
        val handle: String,
        val valid: Boolean,
        val available: Boolean,
        val reason: String, // "available" | "taken" | "reserved" | "invalid"
    )

    suspend fun checkHandleStatus(handle: String): Result<HandleCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = handle.trim().removePrefix("@").lowercase().replace(Regex("[^a-z0-9_]"), "")
            val body = JSONObject().put("p_handle", clean).toString()
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/check_handle_availability", body, accessToken)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Username check failed (${res.first})"))
            }
            val obj = JSONObject(res.second)
            HandleCheckResult(
                handle = obj.optString("handle", clean),
                valid = obj.optBoolean("valid", false),
                available = obj.optBoolean("available", false),
                reason = obj.optString("reason", "error"),
            )
        }
    }

    suspend fun checkHandleAvailable(handle: String): Result<Boolean> =
        checkHandleStatus(handle).map { it.available }

    suspend fun suggestAvailableHandles(
        base: String,
        exclude: String? = null,
        limit: Int = 5,
    ): Result<List<String>> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_base", base)
                .put("p_exclude", exclude?.trim()?.removePrefix("@")?.lowercase() ?: JSONObject.NULL)
                .put("p_limit", limit.coerceIn(1, 8))
                .toString()
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/suggest_available_handles", body, accessToken)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not fetch suggestions (${res.first})"))
            }
            val arr = JSONArray(res.second)
            buildList {
                for (i in 0 until arr.length()) {
                    val h = arr.optString(i)
                    if (h.isNotBlank()) add(h)
                }
            }
        }
    }

    suspend fun upsertProfile(
        handle: String,
        displayName: String,
        campus: String,
        homeHub: String,
        interests: List<String>,
        bio: String = "",
        website: String = "",
        location: String = "",
        dobIso: String? = null,
        avatarUrl: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext false
        val safeHandle = handle.lowercase().replace(Regex("[^a-z0-9_]"), "").take(24).ifBlank { "kruz_${uid.take(6)}" }
        val payload = JSONObject()
            .put("id", uid)
            .put("handle", safeHandle)
            .put("display_name", displayName.trim().take(16).ifBlank { "Kruz User" })
            .put("campus", campus.ifBlank { "ALL" })
            .put("home_hub", homeHub.ifBlank { "Lagos" })
            .put("bio", bio.take(160))
            .put("website", website.take(120))
            .put("location", location.take(80))
            .put("interests", JSONArray(interests))
        if (!dobIso.isNullOrBlank()) payload.put("dob", dobIso)
        if (!avatarUrl.isNullOrBlank()) payload.put("avatar_url", avatarUrl)

        val headers = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")
        val res = request("POST", "$SUPABASE_URL/rest/v1/profiles", payload.toString(), accessToken, headers)
        res.first in 200..299
    }

    suspend fun updateProfile(fields: JSONObject): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext false
        val headers = mapOf("Prefer" to "return=minimal")
        val res = request("PATCH", "$SUPABASE_URL/rest/v1/profiles?id=eq.$uid", fields.toString(), accessToken, headers)
        res.first in 200..299
    }

    suspend fun deleteRow(table: String, query: String): Boolean = withContext(Dispatchers.IO) {
        val qs = if (query.isBlank()) return@withContext false else "?${query.trimStart('?')}"
        val res = request("DELETE", "$SUPABASE_URL/rest/v1/$table$qs", null, accessToken)
        res.first in 200..299
    }

    suspend fun fetchTable(table: String, query: String = ""): JSONArray = withContext(Dispatchers.IO) {
        val qs = if (query.isBlank()) "" else "?${query.trimStart('?')}"
        val res = request("GET", "$SUPABASE_URL/rest/v1/$table$qs", null, accessToken)
        if (res.first in 200..299) runCatching { JSONArray(res.second) }.getOrDefault(JSONArray()) else JSONArray()
    }

    suspend fun insertRow(table: String, payload: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        val headers = mapOf("Prefer" to "return=representation")
        val res = request("POST", "$SUPABASE_URL/rest/v1/$table", payload.toString(), accessToken, headers)
        if (res.first in 200..299) {
            runCatching { JSONArray(res.second).optJSONObject(0) }.getOrNull()
        } else null
    }

    suspend fun rpc(fnName: String, params: JSONObject = JSONObject()): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(fnName, "UTF-8")
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/$encoded", params.toString(), accessToken)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "RPC $fnName failed (${res.first})"))
            }
            res.second
        }
    }

    suspend fun uploadMedia(folder: String, fileName: String, bytes: ByteArray, contentType: String = "image/jpeg"): String? =
        withContext(Dispatchers.IO) {
            val uid = currentUserId ?: return@withContext null
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val path = "$uid/$folder/${System.currentTimeMillis()}_$safeName"
            val url = URL("$SUPABASE_URL/storage/v1/object/kruz-media/$path")
            runCatching {
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 10_000
                    readTimeout = 20_000
                    setRequestProperty("apikey", PUBLISHABLE_KEY)
                    setRequestProperty("Authorization", "Bearer ${accessToken ?: PUBLISHABLE_KEY}")
                    setRequestProperty("Content-Type", contentType)
                    setRequestProperty("x-upsert", "true")
                }
                conn.outputStream.use { it.write(bytes) }
                if (conn.responseCode in 200..299) {
                    "$SUPABASE_URL/storage/v1/object/public/kruz-media/$path"
                } else null
            }.getOrNull()
        }

    suspend fun checkCommunitySlugAvailable(slug: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = slug.trim().lowercase().removePrefix("k/").replace(Regex("[^a-z0-9_-]"), "")
            val fullSlug = URLEncoder.encode("k/$clean", "UTF-8")
            val res = request("GET", "$SUPABASE_URL/rest/v1/communities?select=slug&slug=eq.$fullSlug&limit=1", null, accessToken)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Slug check failed (${res.first})"))
            }
            JSONArray(res.second).length() == 0
        }
    }

    suspend fun fetchCommunities(limit: Int = 60): JSONArray =
        fetchTable("communities", "select=slug,name,description,campus,accent_color,icon_url,banner_url,rules,is_private,creator_id,members_count&order=members_count.desc&limit=$limit")

    suspend fun fetchPublicGroups(limit: Int = 40): JSONArray =
        fetchTable("conversations", "select=id,title,description,avatar_url,banner_url,accent_color,invite_code,members_count,is_public&kind=eq.group&is_public=eq.true&order=members_count.desc&limit=$limit")

    suspend fun inviteOrgAffiliate(handle: String): Result<JSONObject> =
        rpc("invite_org_affiliate", JSONObject().put("p_handle", handle.trim().removePrefix("@"))).mapCatching { JSONObject(it) }

    suspend fun removeOrgAffiliate(handle: String): Result<JSONObject> =
        rpc("remove_org_affiliate", JSONObject().put("p_handle", handle.trim().removePrefix("@"))).mapCatching { JSONObject(it) }

    suspend fun respondOrgAffiliateInvite(orgId: String, accept: Boolean): Result<JSONObject> =
        rpc("respond_org_affiliate_invite", JSONObject().put("p_org_id", orgId).put("p_accept", accept)).mapCatching { JSONObject(it) }

    suspend fun listOrgAffiliates(): Result<JSONArray> =
        rpc("list_org_affiliates", JSONObject()).mapCatching { JSONArray(it) }

    suspend fun editOwnPost(postId: String, body: String, title: String? = null): Result<JSONObject> =
        rpc(
            "edit_own_post",
            JSONObject()
                .put("p_post_id", postId)
                .put("p_body", body)
                .apply { if (title != null) put("p_title", title) },
        ).mapCatching { JSONObject(it) }

    suspend fun editOwnComment(commentId: String, body: String): Result<JSONObject> =
        rpc(
            "edit_own_comment",
            JSONObject()
                .put("p_comment_id", commentId)
                .put("p_body", body),
        ).mapCatching { JSONObject(it) }

    suspend fun deleteOwnComment(commentId: String): Result<JSONObject> =
        rpc(
            "delete_own_comment",
            JSONObject().put("p_comment_id", commentId),
        ).mapCatching { JSONObject(it) }

    suspend fun fetchJoinedCommunitySlugs(): Set<String> = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext emptySet()
        val arr = fetchTable("community_members", "select=community_slug&user_id=eq.$uid")
        buildSet {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.optString("community_slug")?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }

    suspend fun createCommunity(
        slug: String,
        name: String,
        description: String,
        campus: String,
        accentColor: String,
        iconUrl: String?,
        bannerUrl: String?,
        rules: List<String>,
        isPrivate: Boolean,
    ): Result<JSONObject> = rpc(
        "create_community",
        JSONObject()
            .put("p_slug", slug)
            .put("p_name", name)
            .put("p_description", description)
            .put("p_campus", campus)
            .put("p_accent_color", accentColor)
            .put("p_icon_url", iconUrl ?: JSONObject.NULL)
            .put("p_banner_url", bannerUrl ?: JSONObject.NULL)
            .put("p_rules", JSONArray(rules))
            .put("p_is_private", isPrivate),
    ).mapCatching { JSONObject(it) }

    suspend fun updateCommunity(
        slug: String,
        name: String,
        description: String,
        iconUrl: String?,
        bannerUrl: String?,
        rules: List<String>,
        isPrivate: Boolean,
    ): Result<JSONObject> = rpc(
        "update_community",
        JSONObject()
            .put("p_slug", slug)
            .put("p_name", name)
            .put("p_description", description)
            .put("p_icon_url", iconUrl ?: JSONObject.NULL)
            .put("p_banner_url", bannerUrl ?: JSONObject.NULL)
            .put("p_rules", JSONArray(rules))
            .put("p_is_private", isPrivate),
    ).mapCatching { JSONObject(it) }

    suspend fun joinCommunity(slug: String): Result<JSONObject> =
        rpc("join_community", JSONObject().put("p_slug", slug)).mapCatching { JSONObject(it) }

    suspend fun leaveCommunity(slug: String): Result<JSONObject> =
        rpc("leave_community", JSONObject().put("p_slug", slug)).mapCatching { JSONObject(it) }

    suspend fun fetchPublicGroups(query: String = ""): JSONArray = withContext(Dispatchers.IO) {
        val base = "select=id,title,description,rules,avatar_url,banner_url,accent_color,invite_code,is_public,members_count,created_by&kind=eq.group&is_public=eq.true&order=members_count.desc&limit=40"
        val arr = fetchTable("conversations", base)
        val q = query.trim().lowercase()
        if (q.isEmpty()) arr
        else {
            val out = JSONArray()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val hay = "${obj.optString("title")} ${obj.optString("description")} ${obj.optString("invite_code")}".lowercase()
                if (hay.contains(q)) out.put(obj)
            }
            out
        }
    }

    suspend fun createGroupChat(
        title: String,
        description: String,
        rules: List<String>,
        avatarUrl: String?,
        bannerUrl: String?,
        accentColor: String,
        isPublic: Boolean,
    ): Result<JSONObject> = rpc(
        "create_group_chat",
        JSONObject()
            .put("p_title", title)
            .put("p_description", description)
            .put("p_rules", JSONArray(rules))
            .put("p_avatar_url", avatarUrl ?: JSONObject.NULL)
            .put("p_banner_url", bannerUrl ?: JSONObject.NULL)
            .put("p_accent_color", accentColor)
            .put("p_is_public", isPublic),
    ).mapCatching { JSONObject(it) }

    suspend fun joinGroupChat(conversationId: String? = null, inviteCode: String? = null): Result<JSONObject> = rpc(
        "join_group_chat",
        JSONObject()
            .put("p_conversation_id", conversationId ?: JSONObject.NULL)
            .put("p_invite_code", inviteCode ?: JSONObject.NULL),
    ).mapCatching { JSONObject(it) }

    suspend fun leaveGroupChat(conversationId: String): Result<JSONObject> =
        rpc("leave_group_chat", JSONObject().put("p_conversation_id", conversationId)).mapCatching { JSONObject(it) }

    suspend fun updateGroupChat(
        conversationId: String,
        title: String,
        description: String,
        rules: List<String>,
        avatarUrl: String?,
        bannerUrl: String?,
        isPublic: Boolean,
    ): Result<JSONObject> = rpc(
        "update_group_chat",
        JSONObject()
            .put("p_conversation_id", conversationId)
            .put("p_title", title)
            .put("p_description", description)
            .put("p_rules", JSONArray(rules))
            .put("p_avatar_url", avatarUrl ?: JSONObject.NULL)
            .put("p_banner_url", bannerUrl ?: JSONObject.NULL)
            .put("p_is_public", isPublic),
    ).mapCatching { JSONObject(it) }

    suspend fun searchProfiles(query: String, limit: Int = 20): JSONArray = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase().removePrefix("@")
        if (q.isEmpty()) {
            return@withContext fetchTable("profiles", "select=id,handle,display_name,campus,avatar_url,avatar_shape,account_tier,affiliated_org&order=created_at.desc&limit=$limit")
        }
        val enc = URLEncoder.encode("*$q*", "UTF-8")
        fetchTable("profiles", "select=id,handle,display_name,campus,avatar_url,avatar_shape,account_tier,affiliated_org&or=(handle.ilike.$enc,display_name.ilike.$enc)&limit=$limit")
    }

    suspend fun startOrGetDm(otherUserId: String): Result<String> =
        rpc("start_or_get_dm", JSONObject().put("p_other_user_id", otherUserId)).map { it.trim().trim('"') }

    suspend fun fetchMyConversations(): Triple<JSONArray, JSONArray, JSONArray> = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext Triple(JSONArray(), JSONArray(), JSONArray())
        val memberships = fetchTable("conversation_members", "select=conversation_id,unread_count,role&user_id=eq.$uid")
        val ids = buildList {
            for (i in 0 until memberships.length()) {
                memberships.optJSONObject(i)?.optString("conversation_id")?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        if (ids.isEmpty()) return@withContext Triple(memberships, JSONArray(), JSONArray())
        val inList = ids.joinToString(",")
        val convs = fetchTable(
            "conversations",
            "select=id,kind,title,description,rules,avatar_url,banner_url,accent_color,invite_code,is_public,members_count,created_by&id=in.($inList)",
        )
        val msgs = fetchTable(
            "messages",
            "select=id,conversation_id,sender_id,body,is_voice_note,voice_duration,edited_at,unsent_at,status,created_at&conversation_id=in.($inList)&order=created_at.asc",
        )
        Triple(memberships, convs, msgs)
    }

    suspend fun submitVerificationRequest(
        requestedTier: String,
        orgName: String,
        category: String,
        officialEmail: String,
        websiteUrl: String,
        campus: String,
        proofUrl: String,
        notes: String,
        billingCycle: String,
    ): Result<JSONObject> = rpc(
        "submit_verification_request",
        JSONObject()
            .put("p_requested_tier", requestedTier)
            .put("p_org_name", orgName)
            .put("p_category", category)
            .put("p_official_email", officialEmail)
            .put("p_website_url", websiteUrl)
            .put("p_campus", campus)
            .put("p_proof_url", proofUrl)
            .put("p_notes", notes)
            .put("p_billing_cycle", billingCycle),
    ).mapCatching { JSONObject(it) }

    suspend fun fetchMyVerificationRequests(): JSONArray = withContext(Dispatchers.IO) {
        rpc("my_verification_requests", JSONObject())
            .mapCatching { JSONArray(it) }
            .getOrDefault(JSONArray())
    }

    suspend fun fetchPostMarket(postId: String): Result<JSONObject> = rpc(
        "fetch_post_market",
        JSONObject().put("p_post_id", postId),
    ).mapCatching { JSONObject(it) }

    suspend fun executeKzTradeV2(
        postId: String,
        side: String,
        amountKz: Double?,
        sharesToSell: Double?,
        idempotencyKey: String,
    ): Result<JSONObject> = rpc(
        "execute_kz_trade_v2",
        JSONObject()
            .put("p_post_id", postId)
            .put("p_side", side)
            .put("p_amount_kz", amountKz ?: JSONObject.NULL)
            .put("p_shares_to_sell", sharesToSell ?: JSONObject.NULL)
            .put("p_idempotency_key", idempotencyKey),
    ).mapCatching { JSONObject(it) }

    suspend fun deleteOwnPost(postId: String): Result<JSONObject> = rpc(
        "delete_own_post",
        JSONObject().put("p_post_id", postId),
    ).mapCatching { JSONObject(it) }

    suspend fun fetchMyAnalytics(range: String = "28D"): Result<JSONObject> = rpc(
        "fetch_my_analytics",
        JSONObject().put("p_range", range),
    ).mapCatching { JSONObject(it) }

    suspend fun registerPushToken(token: String, deviceLabel: String = android.os.Build.MODEL ?: "Android"): Boolean =
        withContext(Dispatchers.IO) {
            val uid = currentUserId ?: return@withContext false
            val access = accessToken ?: return@withContext false
            runCatching {
                val body = JSONObject()
                    .put("user_id", uid)
                    .put("token", token)
                    .put("platform", "android")
                    .put("device_label", deviceLabel)
                val res = request(
                    "POST",
                    "$SUPABASE_URL/rest/v1/device_push_tokens?on_conflict=user_id,token",
                    body.toString(),
                    access,
                    extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
                )
                res.first in 200..299
            }.getOrDefault(false)
        }

    suspend fun setPinnedPost(postId: String?): Boolean {
        val patch = JSONObject().put("pinned_post_id", postId ?: JSONObject.NULL)
        return updateProfile(patch)
    }

    suspend fun setPostReplyPolicy(postId: String, policy: String): Boolean = withContext(Dispatchers.IO) {
        val access = accessToken ?: return@withContext false
        runCatching {
            val body = JSONObject().put("reply_policy", policy).toString()
            val res = request("PATCH", "$SUPABASE_URL/rest/v1/posts?id=eq.$postId", body, access)
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun listMutualFriends(): JSONArray =
        rpc("list_mutual_friends", JSONObject()).mapCatching { JSONArray(it) }.getOrDefault(JSONArray())

    suspend fun listMyCalls(): JSONArray =
        rpc("list_my_calls", JSONObject()).mapCatching { JSONArray(it) }.getOrDefault(JSONArray())

    suspend fun createCall(
        callType: String,
        title: String,
        inviteeIds: List<String>,
        scheduledForIso: String? = null,
    ): Result<JSONObject> {
        val arr = JSONArray()
        inviteeIds.forEach { arr.put(it) }
        return rpc(
            "create_call",
            JSONObject()
                .put("p_call_type", callType)
                .put("p_title", title)
                .put("p_invitee_ids", arr)
                .put("p_scheduled_for", scheduledForIso ?: JSONObject.NULL),
        ).mapCatching { JSONObject(it) }
    }

    suspend fun inviteToCall(callId: String, inviteeId: String): Result<JSONObject> = rpc(
        "invite_to_call",
        JSONObject().put("p_call_id", callId).put("p_invitee_id", inviteeId),
    ).mapCatching { JSONObject(it) }

    suspend fun respondToCall(callId: String, action: String): Result<JSONObject> = rpc(
        "respond_to_call",
        JSONObject().put("p_call_id", callId).put("p_action", action),
    ).mapCatching { JSONObject(it) }

    suspend fun joinCallByCode(code: String): Result<JSONObject> = rpc(
        "join_call_by_code",
        JSONObject().put("p_invite_code", code),
    ).mapCatching { JSONObject(it) }

    suspend fun uploadMediaUri(
        context: Context,
        folder: String,
        uriString: String,
        isVideo: Boolean,
    ): String? = withContext(Dispatchers.IO) {
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) return@withContext uriString
        runCatching {
            val uri = android.net.Uri.parse(uriString)
            val mime = context.contentResolver.getType(uri)
                ?: if (isVideo) "video/mp4" else "image/jpeg"
            val ext = when {
                mime.contains("webm") -> "webm"
                mime.contains("quicktime") -> "mov"
                mime.contains("mp4") -> "mp4"
                mime.contains("png") -> "png"
                mime.contains("webp") -> "webp"
                isVideo -> "mp4"
                else -> "jpg"
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null || bytes.isEmpty()) return@runCatching null
            uploadMedia(folder, "media.$ext", bytes, mime)
        }.getOrNull()
    }

    private fun parseErrorMessage(raw: String, fallback: String): String =
        runCatching {
            val obj = JSONObject(raw)
            obj.optString("msg").ifBlank { obj.optString("error_description").ifBlank { obj.optString("message").ifBlank { fallback } } }
        }.getOrDefault(fallback)

    private fun request(
        method: String,
        urlString: String,
        jsonBody: String?,
        bearerToken: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Pair<Int, String> {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("apikey", PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${bearerToken ?: PUBLISHABLE_KEY}")
            setRequestProperty("Content-Type", "application/json")
            extraHeaders.forEach { (k, v) -> setRequestProperty(k, v) }
            if (jsonBody != null) doOutput = true
        }
        if (jsonBody != null) {
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        return code to text
    }
}
