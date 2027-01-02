package com.kruz.app.data

import android.content.Context
import com.kruz.app.util.KruzHandleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Production Supabase REST + Auth + RPC + Storage client for Kruz Android.
 * Uses the public publishable key ONLY — never embed service_role secrets in APK builds.
 */
object KruzSupabaseClient {
    const val SUPABASE_URL = "https://zdtajtdueppkadhjqvgb.supabase.co"
    const val PUBLISHABLE_KEY = "sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy"

    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val uploadHttpClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS)
            .build()
    }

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
    private const val KEY_FCM_TOKEN = "last_fcm_token"
    const val MAX_SAVED_ACCOUNTS = 10

    data class SavedAccountSession(
        val userId: String,
        val email: String,
        val displayName: String,
        val handle: String,
        val avatarUrl: String?,
        val accessToken: String,
        val refreshToken: String,
        val accountTier: String = "free",
        val avatarShape: String = "circle",
        val affiliatedOrg: String? = null,
        val affiliatedOrgAvatarUrl: String? = null,
    )

    @Volatile var accessToken: String? = null
    @Volatile var refreshToken: String? = null
    @Volatile var currentUserId: String? = null
    @Volatile var currentEmail: String? = null
    @Volatile private var appContextRef: Context? = null
    private val refreshLock = Any()

    private fun isoNowUtc(): String =
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(java.util.Date())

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
                        accountTier = optClean(o, "account_tier") ?: "free",
                        avatarShape = optClean(o, "avatar_shape") ?: "circle",
                        affiliatedOrg = optClean(o, "affiliated_org"),
                        affiliatedOrgAvatarUrl = optClean(o, "affiliated_org_avatar_url"),
                    ),
                )
            }
        }
    }

    private fun writeSavedAccounts(context: Context, list: List<SavedAccountSession>) {
        val arr = JSONArray()
        list.take(MAX_SAVED_ACCOUNTS).forEach { acc ->
            arr.put(
                JSONObject()
                    .put("user_id", acc.userId)
                    .put("email", acc.email)
                    .put("display_name", acc.displayName)
                    .put("handle", acc.handle)
                    .put("avatar_url", acc.avatarUrl ?: JSONObject.NULL)
                    .put("access_token", acc.accessToken)
                    .put("refresh_token", acc.refreshToken)
                    .put("account_tier", acc.accountTier)
                    .put("avatar_shape", acc.avatarShape)
                    .put("affiliated_org", acc.affiliatedOrg ?: JSONObject.NULL)
                    .put("affiliated_org_avatar_url", acc.affiliatedOrgAvatarUrl ?: JSONObject.NULL),
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SAVED_ACCOUNTS, arr.toString())
            .apply()
    }

    fun upsertSavedAccount(
        context: Context,
        displayName: String? = null,
        handle: String? = null,
        avatarUrl: String? = null,
        accountTier: String? = null,
        avatarShape: String? = null,
        affiliatedOrg: String? = null,
        affiliatedOrgAvatarUrl: String? = null,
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
                accountTier = accountTier?.takeIf { it.isNotBlank() } ?: prev?.accountTier ?: "free",
                avatarShape = avatarShape?.takeIf { it.isNotBlank() } ?: prev?.avatarShape ?: "circle",
                affiliatedOrg = if (affiliatedOrg != null) affiliatedOrg.takeIf { it.isNotBlank() } else prev?.affiliatedOrg,
                affiliatedOrgAvatarUrl = if (affiliatedOrgAvatarUrl != null) affiliatedOrgAvatarUrl.takeIf { it.isNotBlank() } else prev?.affiliatedOrgAvatarUrl,
            ),
        )
        writeSavedAccounts(context, existing)
    }

    fun refreshSavedAccountProfiles(context: Context, rows: JSONArray) {
        if (rows.length() == 0) return
        val byId = mutableMapOf<String, JSONObject>()
        for (i in 0 until rows.length()) {
            val r = rows.optJSONObject(i) ?: continue
            val id = optClean(r, "id") ?: continue
            byId[id] = r
        }
        val updated = listSavedAccounts(context).map { acc ->
            val r = byId[acc.userId] ?: return@map acc
            acc.copy(
                displayName = optClean(r, "display_name") ?: acc.displayName,
                handle = optClean(r, "handle") ?: acc.handle,
                avatarUrl = optClean(r, "avatar_url"),
                accountTier = optClean(r, "account_tier") ?: acc.accountTier,
                avatarShape = optClean(r, "avatar_shape") ?: acc.avatarShape,
                affiliatedOrg = optClean(r, "affiliated_org"),
                affiliatedOrgAvatarUrl = optClean(r, "affiliated_org_avatar_url"),
            )
        }
        writeSavedAccounts(context, updated)
    }

    fun switchAccount(context: Context, userId: String): Boolean {
        appContextRef = context.applicationContext
        val target = listSavedAccounts(context).find { it.userId == userId } ?: return false
        accessToken = target.accessToken
        refreshToken = target.refreshToken.ifBlank { null }
        currentUserId = target.userId
        currentEmail = target.email.ifBlank { null }
        KruzFastCache.clearAll(context)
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
        writeSavedAccounts(context, remaining)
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
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val cachedId = obj.optString("id")
        val uid = currentUserId ?: context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_USER_ID, null)
        if (!uid.isNullOrBlank() && cachedId.isNotBlank() && cachedId != uid) {
            return null
        }
        return obj
    }

    fun restoreSession(context: Context): Boolean {
        appContextRef = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        accessToken = prefs.getString(KEY_ACCESS, null)
        refreshToken = prefs.getString(KEY_REFRESH, null)
        currentUserId = prefs.getString(KEY_USER_ID, null)
        currentEmail = prefs.getString(KEY_EMAIL, null)
        return isSignedIn
    }

    private fun saveSession(context: Context, json: JSONObject) {
        appContextRef = context.applicationContext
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
                .remove(KEY_CACHED_PROFILE)
                .apply()
            // Keep rotated access/refresh tokens in sync inside the multi-account vault
            val existing = listSavedAccounts(context)
            if (existing.any { it.userId == uid }) {
                val updated = existing.map { acc ->
                    if (acc.userId == uid) {
                        acc.copy(
                            accessToken = access,
                            refreshToken = refresh ?: acc.refreshToken,
                            email = email ?: acc.email,
                        )
                    } else acc
                }
                writeSavedAccounts(context, updated)
            }
        }
    }

    fun signOut(context: Context) {
        accessToken = null
        refreshToken = null
        currentUserId = null
        currentEmail = null
        KruzFastCache.clearAll(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove(KEY_ACCESS)
            .remove(KEY_REFRESH)
            .remove(KEY_USER_ID)
            .remove(KEY_EMAIL)
            .remove(KEY_CACHED_PROFILE)
            .remove("kruz_pkce_verifier")
            .apply()
    }

    suspend fun signUpWithEmail(
        context: Context,
        email: String,
        password: String,
        metadata: JSONObject? = null,
    ): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("email", email.trim().lowercase()).put("password", password)
                if (metadata != null && metadata.length() > 0) {
                    body.put("data", metadata)
                }
                val redirect = URLEncoder.encode("https://app.kruzsocial.xyz", "UTF-8")
                val fbBody = JSONObject()
                    .put("email", email.trim().lowercase())
                    .put("password", password)
                    .put("redirectTo", "https://app.kruzsocial.xyz")
                if (metadata != null && metadata.length() > 0) fbBody.put("data", metadata)
                val res = try {
                    // Prefer backend signup (auto-confirms email and returns live session immediately)
                    val srv = requestRailwayRaw("POST", "/v1/auth/signup", fbBody.toString(), null)
                    if (srv.first in 200..299 || srv.first in 400..499) {
                        srv
                    } else {
                        request("POST", "$SUPABASE_URL/auth/v1/signup?redirect_to=$redirect", body.toString(), null)
                    }
                } catch (netErr: Exception) {
                    if (isNetworkError(netErr)) {
                        request("POST", "$SUPABASE_URL/auth/v1/signup?redirect_to=$redirect", body.toString(), null)
                    } else {
                        throw netErr
                    }
                }
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Could not create your account. Please try again."))
                }
                val json = JSONObject(res.second)
                saveSession(context, json)
                json
            }.recoverCatching { throw IllegalStateException(toFriendlyErrorMessage(it, "Could not create account. Check your connection.")) }
        }

    const val APPLE_OAUTH_ENABLED: Boolean = false

    data class OAuthOnboardingState(
        val onboardingCompleted: Boolean,
        val provider: String,
        val isOAuth: Boolean,
        val email: String,
        val displayName: String,
        val avatarUrl: String?,
        val handle: String,
        val campus: String,
        val homeHub: String,
        val hasPhone: Boolean,
    )

    suspend fun isOAuthProviderEnabled(provider: String): Boolean = withContext(Dispatchers.IO) {
        val clean = provider.trim().lowercase()
        if (clean == "apple" && !APPLE_OAUTH_ENABLED) return@withContext false
        runCatching {
            val res = request("GET", "$SUPABASE_URL/auth/v1/settings", null, null)
            if (res.first !in 200..299) return@runCatching false
            val external = JSONObject(res.second).optJSONObject("external")
            external?.optBoolean(clean, false) == true
        }.getOrDefault(false)
    }

    suspend fun isGoogleOAuthEnabled(): Boolean = isOAuthProviderEnabled("google")

    fun startOAuthUrl(context: Context, provider: String = "google"): String {
        val clean = provider.trim().lowercase()
        val randomBytes = ByteArray(48)
        java.security.SecureRandom().nextBytes(randomBytes)
        val verifier = android.util.Base64.encodeToString(
            randomBytes,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP,
        )
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("kruz_pkce_verifier", verifier)
            .apply()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        val challenge = android.util.Base64.encodeToString(
            digest,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP,
        )
        val redirect = URLEncoder.encode("kruz://auth/callback", "UTF-8")
        val promptParam = if (clean == "google") "&prompt=select_account" else ""
        return "$SUPABASE_URL/auth/v1/authorize?provider=${URLEncoder.encode(clean, "UTF-8")}&redirect_to=$redirect&code_challenge=$challenge&code_challenge_method=S256$promptParam"
    }

    fun startGoogleOAuthUrl(context: Context): String = startOAuthUrl(context, "google")

    suspend fun fetchMyOnboardingState(): Result<OAuthOnboardingState> = withContext(Dispatchers.IO) {
        runCatching {
            val token = accessToken ?: throw IllegalStateException("Please sign in first.")
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/get_my_onboarding_state", "{}", token)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not load account setup status."))
            }
            val json = JSONObject(res.second)
            if (!json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("error").ifBlank { "Could not load account setup status." })
            }
            OAuthOnboardingState(
                onboardingCompleted = json.optBoolean("onboarding_completed", true),
                provider = json.optString("provider", "email").lowercase(),
                isOAuth = json.optBoolean("is_oauth", false),
                email = json.optString("email", ""),
                displayName = json.optString("display_name", ""),
                avatarUrl = optClean(json, "avatar_url"),
                handle = json.optString("handle", ""),
                campus = json.optString("campus", "ALL"),
                homeHub = json.optString("home_hub", "Lagos"),
                hasPhone = json.optBoolean("has_phone", false),
            )
        }
    }

    suspend fun completeOAuthOnboarding(
        displayName: String,
        handle: String,
        phoneE164: String,
        countryCode: String = "NG",
        dobIso: String,
        gender: String,
        campus: String,
        homeHub: String,
        interests: List<String>,
        avatarUrl: String? = null,
        clearAvatar: Boolean = false,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val token = accessToken ?: throw IllegalStateException("Please sign in first.")
            val body = JSONObject()
                .put("p_display_name", displayName.trim().take(50))
                .put("p_handle", handle.trim().lowercase())
                .put("p_phone_e164", phoneE164)
                .put("p_country_code", countryCode.ifBlank { "NG" })
                .put("p_dob", dobIso)
                .put("p_gender", gender.lowercase())
                .put("p_campus", campus.ifBlank { "ALL" })
                .put("p_home_hub", homeHub.ifBlank { campus.ifBlank { "Lagos" } })
                .put("p_interests", JSONArray(interests))
                .put("p_avatar_url", avatarUrl?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                .put("p_clear_avatar", clearAvatar)
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/complete_oauth_onboarding", body.toString(), token)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not finish account setup."))
            }
            JSONObject(res.second)
        }
    }

    suspend fun exchangeOAuthCode(context: Context, code: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val verifier = prefs.getString("kruz_pkce_verifier", null)
                    ?: throw IllegalStateException("Google sign-in expired. Please try again.")
                val body = JSONObject()
                    .put("auth_code", code)
                    .put("code_verifier", verifier)
                val res = request("POST", "$SUPABASE_URL/auth/v1/token?grant_type=pkce", body.toString(), null)
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Google sign-in failed. Please try again."))
                }
                val json = JSONObject(res.second)
                saveSession(context, json)
                prefs.edit().remove("kruz_pkce_verifier").apply()
                json
            }
        }

    suspend fun completeOAuthImplicit(
        context: Context,
        token: String,
        refresh: String? = null,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val res = request("GET", "$SUPABASE_URL/auth/v1/user", null, token)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not verify Google session"))
            }
            val userObj = JSONObject(res.second)
            val combined = JSONObject()
                .put("access_token", token)
                .put("refresh_token", refresh ?: "")
                .put("user", userObj)
            saveSession(context, combined)
            combined
        }
    }

    suspend fun signInWithEmail(context: Context, email: String, password: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject().put("email", email.trim()).put("password", password)
                val res = try {
                    request("POST", "$SUPABASE_URL/auth/v1/token?grant_type=password", body.toString(), null)
                } catch (netErr: Exception) {
                    if (isNetworkError(netErr)) {
                        requestRailwayRaw("POST", "/v1/auth/login", body.toString(), null)
                    } else {
                        throw netErr
                    }
                }
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Invalid email or password"))
                }
                val json = JSONObject(res.second)
                saveSession(context, json)
                json
            }.recoverCatching { throw IllegalStateException(toFriendlyErrorMessage(it, "Could not sign in. Check your connection.")) }
        }

    suspend fun signUpWithPhone(
        context: Context,
        phone: String,
        dialCode: String,
        countryCode: String,
        password: String,
        email: String? = null,
        metadata: JSONObject? = null,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val e164 = KruzContactsManager.normalizePhoneE164(phone, dialCode)
                ?: throw IllegalStateException("Enter a valid phone number.")
            val body = JSONObject()
                .put("phone", e164)
                .put("dial_code", dialCode)
                .put("country_code", countryCode)
                .put("password", password)
            val cleanEmail = email?.trim()?.lowercase().orEmpty()
            if (cleanEmail.isBlank() || !cleanEmail.contains("@")) {
                throw IllegalStateException("Enter a valid email address.")
            }
            body.put("email", cleanEmail)
            if (metadata != null && metadata.length() > 0) {
                body.put("data", metadata)
            }
            val res = requestRailwayRaw("POST", "/v1/auth/phone-signup", body.toString(), null)
            val json = runCatching { JSONObject(res.second) }.getOrNull() ?: JSONObject()
            if (res.first !in 200..299 || json.optBoolean("ok", true).not()) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not create your account. Please try again."))
            }
            saveSession(context, json)
            json
        }.recoverCatching { throw IllegalStateException(toFriendlyErrorMessage(it, "Could not create account. Check your connection.")) }
    }

    suspend fun signInWithPhone(
        context: Context,
        phone: String,
        dialCode: String = "+234",
        password: String,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val e164 = KruzContactsManager.normalizePhoneE164(phone, dialCode)
                ?: throw IllegalStateException("Enter a valid phone number.")
            val body = JSONObject()
                .put("phone", e164)
                .put("dial_code", dialCode)
                .put("password", password)
            val res = requestRailwayRaw("POST", "/v1/auth/phone-login", body.toString(), null)
            val json = runCatching { JSONObject(res.second) }.getOrNull() ?: JSONObject()
            if (res.first !in 200..299 || json.optBoolean("ok", true).not()) {
                throw IllegalStateException(parseErrorMessage(res.second, "Incorrect phone number or password."))
            }
            saveSession(context, json)
            json
        }.recoverCatching { throw IllegalStateException(toFriendlyErrorMessage(it, "Could not sign in. Check your connection.")) }
    }

    suspend fun registerUserPhone(
        phoneE164: String,
        countryCode: String = "NG",
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val token = accessToken ?: throw IllegalStateException("Please sign in first.")
            val body = JSONObject()
                .put("p_phone_e164", phoneE164)
                .put("p_country_code", countryCode)
                .put("p_verified", false)
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/register_user_phone", body.toString(), token)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not save your phone number."))
            }
            JSONObject(res.second)
        }
    }

    suspend fun syncUserContacts(entries: List<HashedContactEntry>): Result<List<MatchedContactFriend>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = accessToken ?: throw IllegalStateException("Please sign in first.")
                val arr = JSONArray()
                entries.take(2000).forEach { e ->
                    arr.put(
                        JSONObject()
                            .put("phone_hash", e.phoneHash)
                            .put("contact_name", e.contactName),
                    )
                }
                val body = JSONObject().put("p_contacts", arr)
                val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/sync_user_contacts", body.toString(), token)
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Could not sync your contacts right now."))
                }
                val json = JSONObject(res.second)
                if (!json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "Could not sync your contacts right now." })
                }
                val matches = json.optJSONArray("matches") ?: JSONArray()
                buildList {
                    for (i in 0 until matches.length()) {
                        val o = matches.optJSONObject(i) ?: continue
                        val id = optClean(o, "id") ?: continue
                        val handle = optClean(o, "handle") ?: continue
                        add(
                            MatchedContactFriend(
                                id = id,
                                handle = handle,
                                displayName = optClean(o, "display_name") ?: handle,
                                avatarUrl = optClean(o, "avatar_url"),
                                avatarShape = optClean(o, "avatar_shape") ?: "circle",
                                accountTier = optClean(o, "account_tier") ?: "free",
                                contactName = optClean(o, "contact_name") ?: handle,
                                isFollowing = o.optBoolean("is_following", false),
                            ),
                        )
                    }
                }
            }
        }

    suspend fun deleteSyncedContacts(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val token = accessToken ?: throw IllegalStateException("Please sign in first.")
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/delete_synced_contacts", "{}", token)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not remove synced contacts."))
            }
            JSONObject(res.second).optInt("deleted_count", 0)
        }
    }

    suspend fun getPhoneAndContactsStatus(): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val token = accessToken ?: throw IllegalStateException("Please sign in first.")
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/get_my_phone_and_contacts_status", "{}", token)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not load contacts status."))
            }
            JSONObject(res.second)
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

    fun isAccessTokenFresh(minRemainingSec: Long = 60L): Boolean {
        val token = accessToken ?: return false
        return runCatching {
            val parts = token.split(".")
            if (parts.size < 2) return@runCatching false
            val b64 = parts[1].replace('-', '+').replace('_', '/')
            val padded = b64 + "=".repeat((4 - b64.length % 4) % 4)
            val decoded = java.util.Base64.getDecoder().decode(padded)
            val exp = JSONObject(String(decoded, Charsets.UTF_8)).optLong("exp", 0L)
            if (exp <= 0L) false else (exp - System.currentTimeMillis() / 1000L) > minRemainingSec
        }.getOrDefault(false)
    }

    suspend fun validateSession(context: Context): Boolean = withContext(Dispatchers.IO) {
        appContextRef = context.applicationContext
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

    suspend fun resetPassword(identifier: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = identifier.trim()
            val payload = JSONObject().put("identifier", clean).toString()
            val beRes = runCatching {
                request("POST", "$RAILWAY_API_URL/v1/auth/forgot-password", payload, null)
            }.getOrNull()
            if (beRes != null && beRes.first in 200..299) {
                return@runCatching
            }
            if (beRes != null && (beRes.first == 503 || beRes.first == 429)) {
                throw IllegalStateException(parseErrorMessage(beRes.second, "Password reset email is temporarily unavailable."))
            }
            if (!clean.contains("@") || clean.startsWith("@")) {
                throw IllegalStateException("Enter your account email to receive a reset link.")
            }
            val body = JSONObject().put("email", clean)
            val redirect = URLEncoder.encode("https://app.kruzsocial.xyz?reset_password=1", "UTF-8")
            val res = request("POST", "$SUPABASE_URL/auth/v1/recover?redirect_to=$redirect", body.toString(), null)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not send password reset email. Please try again."))
            }
        }
    }

    suspend fun resendConfirmationEmail(email: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("type", "signup").put("email", email.trim())
            val redirect = URLEncoder.encode("https://app.kruzsocial.xyz", "UTF-8")
            val res = request("POST", "$SUPABASE_URL/auth/v1/resend?redirect_to=$redirect", body.toString(), null)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not resend confirmation email. Please try again."))
            }
        }
    }

    data class HandleCheckResult(
        val handle: String,
        val valid: Boolean,
        val available: Boolean,
        val reason: String, // "available" | "reserved_for_you" | "waitlist_reserved" | "taken" | "reserved" | "invalid"
        val reservedForYou: Boolean = false,
        val message: String? = null,
    )

    suspend fun checkHandleStatus(
        handle: String,
        email: String? = null,
        phoneE164: String? = null,
    ): Result<HandleCheckResult> = withContext(Dispatchers.IO) {
        val check = KruzHandleValidator.validate(handle)
        if (!check.valid) {
            return@withContext Result.success(
                HandleCheckResult(
                    handle = check.handle,
                    valid = false,
                    available = false,
                    reason = "invalid",
                    reservedForYou = false,
                    message = check.error,
                ),
            )
        }
        runCatching {
            val clean = check.handle
            val payload = JSONObject().put("p_handle", clean)
            if (!email.isNullOrBlank()) payload.put("p_email", email.trim().lowercase())
            if (!phoneE164.isNullOrBlank()) payload.put("p_phone_e164", phoneE164.trim())
            val body = payload.toString()
            val res = try {
                request("POST", "$SUPABASE_URL/rest/v1/rpc/check_handle_availability", body, accessToken)
            } catch (netErr: Exception) {
                if (isNetworkError(netErr)) {
                    val qs = buildString {
                        append("handle=${URLEncoder.encode(clean, "UTF-8")}")
                        if (!email.isNullOrBlank()) append("&email=${URLEncoder.encode(email.trim().lowercase(), "UTF-8")}")
                        if (!phoneE164.isNullOrBlank()) append("&phone_e164=${URLEncoder.encode(phoneE164.trim(), "UTF-8")}")
                    }
                    requestRailwayRaw("GET", "/v1/auth/check-handle?$qs", null, accessToken)
                } else {
                    throw netErr
                }
            }
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not check username right now. Please try again."))
            }
            val obj = JSONObject(res.second)
            HandleCheckResult(
                handle = obj.optString("handle", clean),
                valid = obj.optBoolean("valid", false),
                available = obj.optBoolean("available", false),
                reason = obj.optString("reason", "error"),
                reservedForYou = obj.optBoolean("reserved_for_you", false),
                message = obj.optString("message").takeIf { it.isNotBlank() },
            )
        }.recoverCatching { throw IllegalStateException(toFriendlyErrorMessage(it, "Could not check username.")) }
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
            val res = try {
                request("POST", "$SUPABASE_URL/rest/v1/rpc/suggest_available_handles", body, accessToken)
            } catch (netErr: Exception) {
                if (isNetworkError(netErr)) {
                    val qs = buildString {
                        append("base=${URLEncoder.encode(base, "UTF-8")}")
                        if (!exclude.isNullOrBlank()) append("&exclude=${URLEncoder.encode(exclude, "UTF-8")}")
                        append("&limit=${limit.coerceIn(1, 8)}")
                    }
                    requestRailwayRaw("GET", "/v1/auth/suggest-handles?$qs", null, accessToken)
                } else {
                    throw netErr
                }
            }
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not load username suggestions right now."))
            }
            val trimmed = res.second.trim()
            val arr = if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optJSONArray("suggestions") ?: JSONArray()
            } else {
                JSONArray(trimmed)
            }
            buildList {
                for (i in 0 until arr.length()) {
                    val h = arr.optString(i)
                    if (h.isNotBlank()) add(h)
                }
            }
        }.recoverCatching { throw IllegalStateException(toFriendlyErrorMessage(it, "Could not load username suggestions.")) }
    }

    suspend fun fetchOnboardingSuggestions(
        limitSquads: Int = 12,
        limitCreators: Int = 10,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_limit_squads", limitSquads)
                .put("p_limit_creators", limitCreators)
                .toString()
            val res = try {
                request("POST", "$SUPABASE_URL/rest/v1/rpc/get_onboarding_suggestions", body, accessToken)
            } catch (netErr: Exception) {
                if (isNetworkError(netErr)) {
                    requestRailwayRaw(
                        "GET",
                        "/v1/onboarding/suggestions?limitSquads=$limitSquads&limitCreators=$limitCreators",
                        null,
                        accessToken,
                    )
                } else {
                    throw netErr
                }
            }
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not load favorites"))
            }
            JSONObject(res.second)
        }.recoverCatching { throw IllegalStateException(toFriendlyErrorMessage(it, "Could not load favorites. Tap Retry.")) }
    }

    suspend fun fetchSuggestedCreators(limit: Int = 10): Result<JSONArray> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("p_limit", limit).toString()
            val res = try {
                request("POST", "$SUPABASE_URL/rest/v1/rpc/get_suggested_creators", body, accessToken)
            } catch (netErr: Exception) {
                if (isNetworkError(netErr)) {
                    requestRailwayRaw("GET", "/v1/creators/suggested?limit=$limit", null, accessToken)
                } else {
                    throw netErr
                }
            }
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not load suggested creators"))
            }
            val trimmed = res.second.trim()
            if (trimmed.startsWith("{")) {
                JSONObject(trimmed).optJSONArray("creators") ?: JSONArray()
            } else {
                JSONArray(trimmed)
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
        gender: String? = null,
        avatarUrl: String? = null,
        onboardingCompleted: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext false
        runCatching {
            val check = KruzHandleValidator.validate(handle)
            val uidFallback = uid.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.lowercase().take(6).ifBlank { "user01" }
            val safeHandle = if (check.valid) check.handle else "kruz_$uidFallback"
            val payload = JSONObject()
                .put("id", uid)
                .put("handle", safeHandle)
                .put("display_name", displayName.trim().take(50).ifBlank { "Kruz User" })
                .put("campus", campus.ifBlank { "ALL" })
                .put("home_hub", homeHub.ifBlank { "Lagos" })
                .put("bio", bio.take(160))
                .put("website", website.take(120))
                .put("location", location.take(80))
                .put("interests", JSONArray(interests))
            if (!dobIso.isNullOrBlank()) payload.put("dob", dobIso)
            if (!gender.isNullOrBlank()) payload.put("gender", gender.lowercase())
            if (!avatarUrl.isNullOrBlank()) payload.put("avatar_url", avatarUrl)
            if (onboardingCompleted) payload.put("onboarding_completed", true)

            val headers = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")
            val res = request("POST", "$SUPABASE_URL/rest/v1/profiles", payload.toString(), accessToken, headers)
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun updateProfile(fields: JSONObject): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext false
        runCatching {
            val headers = mapOf("Prefer" to "return=minimal")
            val res = request("PATCH", "$SUPABASE_URL/rest/v1/profiles?id=eq.$uid", fields.toString(), accessToken, headers)
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun deleteRow(table: String, query: String): Boolean = withContext(Dispatchers.IO) {
        val qs = if (query.isBlank()) return@withContext false else "?${query.trimStart('?')}"
        runCatching {
            val res = request("DELETE", "$SUPABASE_URL/rest/v1/$table$qs", null, accessToken)
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun fetchTable(table: String, query: String = ""): JSONArray = withContext(Dispatchers.IO) {
        val qs = if (query.isBlank()) "" else "?${query.trimStart('?')}"
        runCatching {
            val res = request("GET", "$SUPABASE_URL/rest/v1/$table$qs", null, accessToken)
            if (res.first in 200..299) JSONArray(res.second) else JSONArray()
        }.getOrDefault(JSONArray())
    }

    suspend fun insertRow(
        table: String,
        payload: JSONObject,
        bearerOverride: String? = null,
    ): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val headers = mapOf("Prefer" to "return=representation")
            val res = request("POST", "$SUPABASE_URL/rest/v1/$table", payload.toString(), bearerOverride ?: accessToken, headers)
            if (res.first in 200..299) JSONArray(res.second).optJSONObject(0) else null
        }.getOrNull()
    }

    suspend fun rpc(
        fnName: String,
        params: JSONObject = JSONObject(),
        bearerOverride: String? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(fnName, "UTF-8")
            val res = request("POST", "$SUPABASE_URL/rest/v1/rpc/$encoded", params.toString(), bearerOverride ?: accessToken)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Something went wrong. Please try again."))
            }
            res.second
        }
    }

    suspend fun uploadMediaStream(
        folder: String,
        fileName: String,
        contentType: String,
        contentLength: Long = -1L,
        onProgress: ((Int) -> Unit)? = null,
        openStream: () -> java.io.InputStream?,
    ): String? = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext null
        val safeName = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val path = "$uid/$folder/${System.currentTimeMillis()}_$safeName"
        val rawMime = contentType.substringBefore(';').trim().lowercase()
        val allowed = setOf(
            "video/mp4", "video/webm", "video/quicktime",
            "audio/mp4", "audio/webm", "audio/mpeg", "audio/ogg",
            "image/jpeg", "image/png", "image/webp", "image/gif",
        )
        val cleanMime = when {
            rawMime in allowed -> rawMime
            rawMime.startsWith("video/") -> "video/mp4"
            rawMime.startsWith("audio/") -> "audio/mp4"
            rawMime == "image/jpg" -> "image/jpeg"
            rawMime.startsWith("image/") -> "image/jpeg"
            else -> "image/jpeg"
        }
        val uploadUrl = "$SUPABASE_URL/storage/v1/object/kruz-media/$path"
        val mediaType = cleanMime.toMediaType()
        runCatching {
            val stream = openStream() ?: return@runCatching null
            stream.use { input ->
                val body = object : RequestBody() {
                    override fun contentType() = mediaType
                    override fun contentLength(): Long =
                        if (contentLength in 1L..(100L * 1024L * 1024L)) contentLength else -1L

                    override fun writeTo(sink: BufferedSink) {
                        var sentBytes = 0L
                        var lastReportedPct = 0
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            sink.write(buf, 0, n)
                            sentBytes += n
                            if (onProgress != null) {
                                val pct = if (contentLength > 0L) {
                                    ((sentBytes * 95L) / contentLength).toInt().coerceIn(5, 95)
                                } else {
                                    (lastReportedPct + 12).coerceAtMost(90)
                                }
                                if (pct >= lastReportedPct + 8 || (lastReportedPct == 0 && pct > 0)) {
                                    lastReportedPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                val req = Request.Builder()
                    .url(uploadUrl)
                    .post(body)
                    .header("apikey", PUBLISHABLE_KEY)
                    .header("Authorization", "Bearer ${accessToken ?: PUBLISHABLE_KEY}")
                    .header("x-upsert", "true")
                    .build()
                uploadHttpClient.newCall(req).execute().use { resp ->
                    onProgress?.invoke(98)
                    if (resp.isSuccessful) {
                        "$SUPABASE_URL/storage/v1/object/public/kruz-media/$path"
                    } else null
                }
            }
        }.getOrNull()
    }

    suspend fun uploadMedia(
        folder: String,
        fileName: String,
        bytes: ByteArray,
        contentType: String = "image/jpeg",
        context: Context? = null,
        uploadLabel: String? = null,
    ): String? {
        val uploadId = if (context != null) "${folder}_${System.currentTimeMillis()}_${fileName.hashCode()}" else null
        val label = uploadLabel ?: if (folder == "voice-notes") "Sending voice note..." else "Uploading media..."
        if (context != null && uploadId != null) {
            com.kruz.app.push.KruzLiveCapsuleHelper.updateUploadProgress(context, uploadId, label, 10)
        }
        var uploaded: String? = null
        return try {
            uploaded = uploadMediaStream(
                folder = folder,
                fileName = fileName,
                contentType = contentType,
                contentLength = bytes.size.toLong(),
                onProgress = { pct ->
                    if (context != null && uploadId != null) {
                        com.kruz.app.push.KruzLiveCapsuleHelper.updateUploadProgress(context, uploadId, label, pct)
                    }
                },
            ) { java.io.ByteArrayInputStream(bytes) }
            uploaded
        } finally {
            if (context != null && uploadId != null) {
                com.kruz.app.push.KruzLiveCapsuleHelper.finishUpload(
                    context = context,
                    uploadId = uploadId,
                    title = if (uploaded != null) "Upload complete" else "Upload failed",
                    success = uploaded != null,
                )
            }
        }
    }

    suspend fun checkCommunitySlugAvailable(slug: String): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = slug.trim().lowercase().removePrefix("k/").replace(Regex("[^a-z0-9_-]"), "")
            val fullSlug = URLEncoder.encode("k/$clean", "UTF-8")
            val res = request("GET", "$SUPABASE_URL/rest/v1/communities?select=slug&slug=eq.$fullSlug&limit=1", null, accessToken)
            if (res.first !in 200..299) {
                throw IllegalStateException(parseErrorMessage(res.second, "Could not check community name right now."))
            }
            JSONArray(res.second).length() == 0
        }
    }

    suspend fun fetchCommunities(limit: Int = 60): JSONArray =
        fetchTable("communities", "select=slug,name,description,campus,accent_color,icon_url,banner_url,rules,is_private,require_post_flair,creator_id,members_count&order=members_count.desc&limit=$limit")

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

    suspend fun listProfileOrgAffiliates(orgHandle: String): Result<JSONArray> =
        rpc(
            "list_profile_org_affiliates",
            JSONObject().put("p_org_handle", orgHandle.trim().removePrefix("@")),
        ).mapCatching { JSONArray(it) }

    suspend fun leaveOrgAffiliation(): Result<JSONObject> =
        rpc("leave_org_affiliation", JSONObject()).mapCatching { JSONObject(it) }

    suspend fun editOwnPost(
        postId: String,
        body: String? = null,
        title: String? = null,
        mediaJson: JSONArray? = null,
        flair: String? = null,
        flairId: String? = null,
        soundTitle: String? = null,
        linkPreviewJson: JSONObject? = null,
        clearLinkPreview: Boolean = false,
    ): Result<JSONObject> =
        rpc(
            "edit_own_post",
            JSONObject()
                .put("p_post_id", postId)
                .apply {
                    if (body != null) put("p_body", body)
                    if (title != null) put("p_title", title)
                    if (mediaJson != null) put("p_media_json", mediaJson)
                    if (flair != null) put("p_flair", flair)
                    if (flairId != null) put("p_flair_id", flairId)
                    if (soundTitle != null) put("p_sound_title", soundTitle)
                    when {
                        clearLinkPreview -> put("p_link_preview_json", JSONObject())
                        linkPreviewJson != null -> put("p_link_preview_json", linkPreviewJson)
                    }
                },
        ).mapCatching { JSONObject(it) }

    suspend fun fetchLinkPreview(url: String): com.kruz.app.ui.components.KruzLinkPreview? =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val enc = java.net.URLEncoder.encode(url.trim(), "UTF-8")
                val endpoint = "$RAILWAY_API_URL/v1/link-preview?url=$enc"
                val req = Request.Builder().url(endpoint).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val body = resp.body?.string().orEmpty()
                    val obj = JSONObject(body)
                    if (!obj.optBoolean("ok", false)) return@use null
                    com.kruz.app.ui.components.KruzLinkPreview.fromJson(obj)
                }
            }.getOrNull()
        }

    suspend fun editOwnComment(
        commentId: String,
        body: String? = null,
        mediaUrl: String? = null,
        clearMedia: Boolean = false,
    ): Result<JSONObject> =
        rpc(
            "edit_own_comment",
            JSONObject()
                .put("p_comment_id", commentId)
                .apply {
                    if (body != null) put("p_body", body)
                    if (mediaUrl != null && !clearMedia) put("p_media_url", mediaUrl)
                    put("p_clear_media", clearMedia)
                },
        ).mapCatching { JSONObject(it) }

    suspend fun getPostEditHistory(postId: String): Result<JSONObject> =
        rpc("get_post_edit_history", JSONObject().put("p_post_id", postId)).mapCatching { JSONObject(it) }

    suspend fun getCommentEditHistory(commentId: String): Result<JSONObject> =
        rpc("get_comment_edit_history", JSONObject().put("p_comment_id", commentId)).mapCatching { JSONObject(it) }

    // ── Active Device Sessions & Instant Login Security Alerts ──────────────
    fun getOrCreateDeviceKey(context: android.content.Context): String {
        val prefs = context.getSharedPreferences("kruz_device_security", android.content.Context.MODE_PRIVATE)
        val existing = prefs.getString("device_key", null)
        if (!existing.isNullOrBlank() && existing.length >= 8) return existing
        val created = "android-${java.util.UUID.randomUUID()}"
        prefs.edit().putString("device_key", created).apply()
        return created
    }

    private fun androidDeviceMetadata(): Map<String, String> {
        val maker = android.os.Build.MANUFACTURER.orEmpty().trim()
        val model = android.os.Build.MODEL.orEmpty().trim()
        val prettyName = if (model.startsWith(maker, ignoreCase = true)) model else "$maker $model".trim().ifBlank { "Android phone" }
        val osVer = android.os.Build.VERSION.RELEASE.orEmpty().ifBlank { android.os.Build.VERSION.SDK_INT.toString() }
        return mapOf(
            "platform" to "android",
            "device_name" to prettyName,
            "os_name" to "Android",
            "os_version" to osVer,
            "browser_or_app" to "Kruz Android",
            "app_version" to com.kruz.app.update.KruzAppUpdater.currentVersionName,
        )
    }

    suspend fun registerLoginSession(
        context: android.content.Context,
        isNewLogin: Boolean = true,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val key = getOrCreateDeviceKey(context)
        val meta = androidDeviceMetadata()
        val token = accessToken
        if (!token.isNullOrBlank()) {
            val backendAttempt = runCatching {
                val payload = JSONObject()
                    .put("device_key", key)
                    .put("platform", meta["platform"])
                    .put("device_name", meta["device_name"])
                    .put("os_name", meta["os_name"])
                    .put("os_version", meta["os_version"])
                    .put("browser_or_app", meta["browser_or_app"])
                    .put("app_version", meta["app_version"])
                    .put("is_new_login", isNewLogin)
                val (code, body) = requestRailwayRaw("POST", "/v1/auth/register-session", payload.toString(), token)
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                val parsed = JSONObject(body)
                parsed.optJSONObject("session") ?: parsed
            }
            if (backendAttempt.isSuccess) return@withContext backendAttempt
        }
        rpc(
            "register_login_session",
            JSONObject()
                .put("p_device_key", key)
                .put("p_platform", meta["platform"])
                .put("p_device_name", meta["device_name"])
                .put("p_os_name", meta["os_name"])
                .put("p_os_version", meta["os_version"])
                .put("p_browser_or_app", meta["browser_or_app"])
                .put("p_app_version", meta["app_version"])
                .put("p_is_new_login", isNewLogin),
        ).mapCatching { JSONObject(it) }
    }

    suspend fun listMyDeviceSessions(context: android.content.Context): Result<List<com.kruz.app.model.KruzDeviceSessionItem>> {
        val key = getOrCreateDeviceKey(context)
        return rpc("list_my_device_sessions", JSONObject().put("p_current_device_key", key)).mapCatching { raw ->
            val trimmed = raw.trim()
            val arr = JSONArray()
            if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                root.optJSONArray("active")?.let { act ->
                    for (i in 0 until act.length()) act.optJSONObject(i)?.let { arr.put(it) }
                }
                root.optJSONArray("recent_revoked")?.let { rev ->
                    for (i in 0 until rev.length()) rev.optJSONObject(i)?.let { arr.put(it) }
                }
            } else if (trimmed.startsWith("[")) {
                val parsed = JSONArray(trimmed)
                for (i in 0 until parsed.length()) parsed.optJSONObject(i)?.let { arr.put(it) }
            }
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        com.kruz.app.model.KruzDeviceSessionItem(
                            id = o.optString("id"),
                            deviceKey = optClean(o, "device_key").orEmpty(),
                            platform = optClean(o, "platform") ?: "android",
                            deviceName = optClean(o, "device_name") ?: "Device",
                            osName = optClean(o, "os_name").orEmpty(),
                            osVersion = optClean(o, "os_version").orEmpty(),
                            appOrBrowser = optClean(o, "browser_or_app") ?: optClean(o, "app_or_browser").orEmpty(),
                            ipAddress = optClean(o, "ip_address").orEmpty(),
                            locationLabel = optClean(o, "location_label").orEmpty(),
                            status = optClean(o, "status") ?: "active",
                            verifiedByUser = o.optBoolean("verified_by_user", false),
                            isCurrent = o.optBoolean("is_current", false),
                            createdAt = optClean(o, "created_at").orEmpty(),
                            lastSeenAt = optClean(o, "last_active_at") ?: optClean(o, "last_seen_at").orEmpty(),
                            revokedAt = optClean(o, "revoked_at"),
                        ),
                    )
                }
            }
        }
    }

    suspend fun checkMyDeviceSession(context: android.content.Context): Result<Boolean> {
        val key = getOrCreateDeviceKey(context)
        return rpc("check_my_device_session", JSONObject().put("p_device_key", key)).mapCatching { raw ->
            val o = JSONObject(raw)
            o.optBoolean("revoked", false) || o.optString("status").equals("revoked", ignoreCase = true)
        }
    }

    suspend fun confirmLoginSession(sessionId: String): Result<JSONObject> =
        rpc("confirm_login_session", JSONObject().put("p_session_id", sessionId)).mapCatching { JSONObject(it) }

    suspend fun revokeDeviceSession(sessionId: String): Result<JSONObject> =
        rpc("revoke_device_session", JSONObject().put("p_session_id", sessionId)).mapCatching { JSONObject(it) }

    suspend fun revokeAllOtherDeviceSessions(
        context: android.content.Context,
        includeCurrent: Boolean = false,
    ): Result<JSONObject> =
        rpc(
            "revoke_all_other_device_sessions",
            JSONObject()
                .put("p_keep_device_key", getOrCreateDeviceKey(context))
                .put("p_include_current", includeCurrent),
        ).mapCatching { JSONObject(it) }

    suspend fun deleteOwnComment(commentId: String): Result<JSONObject> =
        rpc(
            "delete_own_comment",
            JSONObject().put("p_comment_id", commentId),
        ).mapCatching { JSONObject(it) }

    data class FeedPageResult(
        val items: JSONArray,
        val nextCursorTs: String?,
        val nextCursorId: String?,
        val hasMore: Boolean,
    )

    suspend fun fetchFeedPage(
        kind: String = "pulse",
        tab: String = "for-you",
        campus: String = "ALL",
        cursorTs: String? = null,
        cursorId: String? = null,
        limit: Int = 30,
    ): Result<FeedPageResult> = rpc(
        "fetch_feed_page",
        JSONObject().apply {
            put("p_kind", kind)
            put("p_tab", tab)
            put("p_campus", campus)
            put("p_cursor_ts", cursorTs ?: JSONObject.NULL)
            put("p_cursor_id", cursorId ?: JSONObject.NULL)
            put("p_limit", limit.coerceIn(1, 60))
        },
    ).mapCatching { raw ->
        val obj = JSONObject(raw)
        FeedPageResult(
            items = obj.optJSONArray("items") ?: JSONArray(),
            nextCursorTs = optClean(obj, "next_cursor_ts"),
            nextCursorId = optClean(obj, "next_cursor_id"),
            hasMore = obj.optBoolean("has_more", false),
        )
    }

    suspend fun fetchPublishedPosts(limit: Int = 80): JSONArray = fetchTable(
        "posts",
        "select=*,author:profiles!posts_author_id_fkey(*)&status=eq.published&deleted_at=is.null&order=created_at.desc&limit=${limit.coerceIn(1, 150)}",
    )

    suspend fun fetchPostDrafts(limit: Int = 50): List<com.kruz.app.model.PostDraftItem> = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext emptyList()
        val arr = fetchTable(
            "post_drafts",
            "select=*&user_id=eq.$uid&order=updated_at.desc&limit=${limit.coerceIn(1, 100)}",
        )
        buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(com.kruz.app.model.PostDraftItem.fromJson(it)) }
            }
        }
    }

    suspend fun fetchPostDraftById(draftId: String): com.kruz.app.model.PostDraftItem? = withContext(Dispatchers.IO) {
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(draftId)) return@withContext null
        val arr = fetchTable("post_drafts", "select=*&id=eq.$draftId&limit=1")
        arr.optJSONObject(0)?.let { com.kruz.app.model.PostDraftItem.fromJson(it) }
    }

    suspend fun savePostDraft(
        draftId: String? = null,
        kind: String = "pulse",
        title: String? = null,
        body: String = "",
        communitySlug: String? = null,
        flair: String? = null,
        flairId: String? = null,
        replyPolicy: String = "everyone",
        mediaUrls: List<String> = emptyList(),
        threadItems: List<com.kruz.app.model.DraftThreadItemPayload> = emptyList(),
        pollJson: JSONObject? = null,
        reminderAt: String? = null,
        linkPreviewJson: JSONObject? = null,
    ): Result<com.kruz.app.model.PostDraftItem> = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext Result.failure(IllegalStateException("Sign in required"))
        runCatching {
            val cleanKind = when (kind.trim().lowercase()) {
                "squad", "reel" -> kind.trim().lowercase()
                else -> "pulse"
            }
            val effectiveThreadItems = if (threadItems.isNotEmpty()) {
                threadItems
            } else {
                listOf(com.kruz.app.model.DraftThreadItemPayload(body = body, mediaUrls = mediaUrls))
            }
            val threadJsonArr = JSONArray().apply {
                effectiveThreadItems.forEach { item ->
                    val mediaItemsArr = JSONArray().apply {
                        item.mediaUrls.forEach { url ->
                            val isVid = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(url)
                            put(
                                JSONObject()
                                    .put("url", url)
                                    .put("type", if (isVid) "video" else "image")
                                    .put("alt_text", JSONObject.NULL),
                            )
                        }
                    }
                    put(
                        JSONObject()
                            .put("text", item.body)
                            .put("media_items", mediaItemsArr),
                    )
                }
            }
            val mediaJsonArr = JSONArray().apply {
                mediaUrls.forEach { url ->
                    val isVid = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(url)
                    put(
                        JSONObject()
                            .put("url", url)
                            .put("type", if (isVid) "video" else "image"),
                    )
                }
            }
            val payload = JSONObject()
                .put("user_id", uid)
                .put("kind", cleanKind)
                .put("thread_items_json", threadJsonArr)
                .put("title", title?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                .put("community_slug", communitySlug?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                .put("flair", flair?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                .put("flair_id", flairId?.trim()?.takeIf { Regex("^[0-9a-fA-F-]{36}$").matches(it) } ?: JSONObject.NULL)
                .put("reply_policy", com.kruz.app.model.PostDraftItem.normalizeDraftReplyPolicy(replyPolicy))
                .put("media_json", mediaJsonArr)
                .put("poll_json", pollJson ?: JSONObject.NULL)
                .put("link_preview_json", linkPreviewJson ?: JSONObject.NULL)
                .put("reminder_at", reminderAt?.trim()?.takeIf { it.isNotEmpty() } ?: JSONObject.NULL)
                .put("updated_at", isoNowUtc())

            val headers = mapOf("Prefer" to "return=representation")
            val validId = draftId?.takeIf { Regex("^[0-9a-fA-F-]{36}$").matches(it) }
            val savedObj = if (validId != null) {
                val res = request(
                    "PATCH",
                    "$SUPABASE_URL/rest/v1/post_drafts?id=eq.$validId&user_id=eq.$uid",
                    payload.toString(),
                    accessToken,
                    headers,
                )
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Could not update draft."))
                }
                JSONArray(res.second).optJSONObject(0)
                    ?: insertRow("post_drafts", payload)
                    ?: throw IllegalStateException("Could not save draft.")
            } else {
                val res = request("POST", "$SUPABASE_URL/rest/v1/post_drafts", payload.toString(), accessToken, headers)
                if (res.first !in 200..299) {
                    throw IllegalStateException(parseErrorMessage(res.second, "Could not save draft."))
                }
                JSONArray(res.second).optJSONObject(0) ?: throw IllegalStateException("Could not save draft.")
            }
            com.kruz.app.model.PostDraftItem.fromJson(savedObj)
        }
    }

    suspend fun deletePostDraft(draftId: String): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext false
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(draftId)) return@withContext false
        deleteRow("post_drafts", "id=eq.$draftId&user_id=eq.$uid")
    }

    suspend fun fetchMyScheduledPosts(limit: Int = 50): List<com.kruz.app.model.ScheduledPostItem> = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext emptyList()
        val arr = fetchTable(
            "posts",
            "select=id,kind,title,body,community_slug,flair,flair_id,anonymous_mask,reply_policy,media_json,poll_json,link_preview_json,sound_title,scheduled_for,status,created_at&author_id=eq.$uid&status=eq.scheduled&deleted_at=is.null&thread_root_id=is.null&order=scheduled_for.asc&limit=${limit.coerceIn(1, 100)}",
        )
        val roots = buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(com.kruz.app.model.ScheduledPostItem.fromJson(it)) }
            }
        }
        if (roots.isEmpty()) return@withContext emptyList()
        val rootIds = roots.map { it.id }.filter { Regex("^[0-9a-fA-F-]{36}$").matches(it) }
        val childrenByRoot = mutableMapOf<String, MutableList<com.kruz.app.model.DraftThreadItemPayload>>()
        if (rootIds.isNotEmpty()) {
            val childArr = runCatching {
                fetchTable(
                    "posts",
                    "select=id,thread_root_id,thread_position,body,media_json&author_id=eq.$uid&status=eq.scheduled&deleted_at=is.null&thread_root_id=in.(${rootIds.joinToString(",")})&order=thread_position.asc",
                )
            }.getOrDefault(JSONArray())
            val videoExt = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE)
            for (i in 0 until childArr.length()) {
                val c = childArr.optJSONObject(i) ?: continue
                val rid = c.optString("thread_root_id")
                if (rid.isBlank()) continue
                val mArr = c.optJSONArray("media_json")
                val mUrls = buildList {
                    if (mArr != null) {
                        for (j in 0 until mArr.length()) {
                            val entry = mArr.opt(j)
                            val u = when (entry) {
                                is JSONObject -> entry.optString("url").orEmpty().trim()
                                is String -> entry.trim()
                                else -> ""
                            }
                            if (u.isNotEmpty() && (u.startsWith("http") || !videoExt.containsMatchIn(u) || u.isNotEmpty())) add(u)
                        }
                    }
                }
                childrenByRoot.getOrPut(rid) { mutableListOf() }.add(
                    com.kruz.app.model.DraftThreadItemPayload(
                        body = c.optString("body", ""),
                        mediaUrls = mUrls,
                    ),
                )
            }
        }
        roots.map { r ->
            val children = childrenByRoot[r.id].orEmpty()
            val combined = buildList {
                add(com.kruz.app.model.DraftThreadItemPayload(body = r.body, mediaUrls = r.mediaUrls))
                addAll(children)
            }
            r.copy(threadItems = combined)
        }
    }

    suspend fun updateOwnScheduledPost(
        postId: String,
        body: String? = null,
        title: String? = null,
        scheduledForIso: String? = null,
        mediaJson: JSONArray? = null,
        pollJson: JSONObject? = null,
        replyPolicy: String? = null,
        communitySlug: String? = null,
        flair: String? = null,
        linkPreviewJson: JSONObject? = null,
        clearLinkPreview: Boolean = false,
        threadItemsJson: JSONArray? = null,
    ): Result<JSONObject> = rpc(
        "update_own_scheduled_post",
        JSONObject().apply {
            put("p_post_id", postId)
            put("p_body", body ?: JSONObject.NULL)
            put("p_title", title ?: JSONObject.NULL)
            put("p_scheduled_for", scheduledForIso ?: JSONObject.NULL)
            put("p_media_json", mediaJson ?: JSONObject.NULL)
            put("p_poll_json", pollJson ?: JSONObject.NULL)
            put(
                "p_reply_policy",
                replyPolicy?.let { com.kruz.app.model.PostDraftItem.normalizeDraftReplyPolicy(it) } ?: JSONObject.NULL,
            )
            put("p_community_slug", communitySlug ?: JSONObject.NULL)
            put("p_flair", flair ?: JSONObject.NULL)
            put("p_link_preview_json", if (clearLinkPreview) JSONObject() else (linkPreviewJson ?: JSONObject.NULL))
            put("p_thread_items_json", threadItemsJson ?: JSONObject.NULL)
        },
    ).mapCatching { JSONObject(it) }

    suspend fun publishScheduledPostNow(postId: String): Result<JSONObject> = rpc(
        "publish_scheduled_post_now",
        JSONObject().put("p_post_id", postId),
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

    fun resolveEffectiveAccountStatus(obj: JSONObject?): String {
        if (obj == null) return "active"
        val raw = (optClean(obj, "account_status") ?: "active").lowercase()
        if (obj.optBoolean("is_banned", false) || raw == "suspended") return "suspended"
        if (raw == "restricted") {
            val until = optClean(obj, "restricted_until")
            if (!until.isNullOrBlank()) {
                val expired = runCatching {
                    java.time.Instant.parse(until).toEpochMilli() <= System.currentTimeMillis()
                }.getOrDefault(false)
                if (expired) return "active"
            }
            return "restricted"
        }
        return "active"
    }

    suspend fun fetchProfileByHandle(handle: String): JSONObject? = withContext(Dispatchers.IO) {
        val clean = handle.trim().removePrefix("@").lowercase()
        if (clean.isBlank()) return@withContext null
        val enc = URLEncoder.encode(clean, "UTF-8")
        val fresh = fetchTable("profiles", "select=*&handle=ilike.$enc&limit=1").optJSONObject(0)
        if (fresh != null) {
            KruzFastCache.putProfile(fresh)
            return@withContext fresh
        }
        KruzFastCache.getProfile(clean)
    }

    suspend fun getProfileRelationship(targetHandle: String): Result<JSONObject> =
        rpc("get_profile_relationship", JSONObject().put("p_target_handle", targetHandle.trim().removePrefix("@")))
            .mapCatching { JSONObject(it) }
            .onSuccess { obj ->
                KruzFastCache.putRelationship(targetHandle, obj)
                KruzFastCache.setFollowState(
                    handle = targetHandle,
                    following = obj.optBoolean("following", false),
                    followersCount = if (obj.has("followers_count")) obj.optInt("followers_count", -1) else null,
                )
            }

    suspend fun fetchMyFollowingHandles(): Set<String> =
        rpc("get_my_following_handles", JSONObject())
            .mapCatching { raw ->
                val arr = JSONArray(raw)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val h = arr.optString(i).trim().removePrefix("@").lowercase()
                        if (h.isNotEmpty()) add(h)
                    }
                }
            }
            .onSuccess { KruzFastCache.setFollowingHandles(it) }
            .getOrDefault(emptySet())

    suspend fun getMyModerationStatus(): Result<JSONObject> =
        rpc("get_my_account_moderation_status", JSONObject()).mapCatching { JSONObject(it) }

    suspend fun submitAccountAppeal(message: String): Result<JSONObject> =
        rpc("submit_account_appeal", JSONObject().put("p_message", message.trim())).mapCatching { JSONObject(it) }

    suspend fun fetchAchievementsSummary(handle: String): Result<JSONObject> =
        rpc("get_profile_achievements_summary", JSONObject().put("p_handle", handle.trim().removePrefix("@")))
            .mapCatching { JSONObject(it) }

    suspend fun fetchProfileAchievements(handle: String): Result<JSONObject> =
        rpc("list_profile_achievements", JSONObject().put("p_handle", handle.trim().removePrefix("@")))
            .mapCatching { JSONObject(it) }

    suspend fun togglePinAchievement(slug: String): Result<JSONObject> =
        rpc("toggle_pin_achievement", JSONObject().put("p_slug", slug.trim()))
            .mapCatching { JSONObject(it) }

    suspend fun toggleFollow(targetHandle: String): Result<JSONObject> =
        rpc("toggle_follow", JSONObject().put("p_target_handle", targetHandle.trim().removePrefix("@")))
            .mapCatching { JSONObject(it) }
            .onSuccess { obj ->
                KruzFastCache.setFollowState(
                    handle = targetHandle,
                    following = obj.optBoolean("following", false),
                    followersCount = if (obj.has("followers_count")) obj.optInt("followers_count", -1) else null,
                )
            }

    suspend fun setPostNotificationMode(targetHandle: String, mode: String): Result<JSONObject> =
        rpc(
            "set_post_notification_mode",
            JSONObject()
                .put("p_target_handle", targetHandle.trim().removePrefix("@"))
                .put("p_mode", mode),
        ).mapCatching { JSONObject(it) }

    suspend fun fetchNotifications(limit: Int = 50): JSONArray = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext JSONArray()
        runCatching {
            val select = URLEncoder.encode(
                "*,actor:profiles!notifications_actor_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url),target_post:posts!notifications_target_post_id_fkey(media_json)",
                "UTF-8",
            )
            fetchTable(
                "notifications",
                "select=$select&user_id=eq.$uid&order=created_at.desc&limit=${limit.coerceIn(1, 100)}",
            )
        }.getOrDefault(JSONArray())
    }

    suspend fun markNotificationsRead(notificationId: String? = null): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn) return@withContext false
        val body = JSONObject().put(
            "p_notification_id",
            if (!notificationId.isNullOrBlank() && Regex("^[0-9a-fA-F-]{36}$").matches(notificationId)) notificationId else JSONObject.NULL,
        )
        rpc("mark_notifications_read", body).isSuccess
    }

    suspend fun fetchCurrentAuthEmail(context: Context? = null): String? = withContext(Dispatchers.IO) {
        val token = accessToken ?: return@withContext currentEmail
        runCatching {
            val res = request("GET", "$SUPABASE_URL/auth/v1/user", null, token)
            if (res.first in 200..299) {
                val email = optClean(JSONObject(res.second), "email")
                if (!email.isNullOrBlank()) {
                    currentEmail = email
                    if (context != null) {
                        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                            .edit()
                            .putString(KEY_EMAIL, email)
                            .apply()
                    }
                    return@runCatching email
                }
            }
            currentEmail
        }.getOrDefault(currentEmail)
    }

    suspend fun fetchProfilesByIds(userIds: List<String>): JSONArray = withContext(Dispatchers.IO) {
        runCatching {
            val clean = userIds.filter { Regex("^[0-9a-fA-F-]{36}$").matches(it) }.distinct().take(40)
            if (clean.isEmpty()) return@runCatching JSONArray()
            val inList = clean.joinToString(",")
            fetchTable(
                "profiles",
                "select=id,handle,display_name,bio,campus,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url&id=in.($inList)",
            )
        }.getOrDefault(JSONArray())
    }

    suspend fun listProfileConnections(handle: String, kind: String = "followers", limit: Int = 60): JSONArray {
        val cleanHandle = handle.trim().removePrefix("@")
        val normKind = kind.lowercase()
        val rpcRes = rpc(
            "list_profile_connections",
            JSONObject()
                .put("p_handle", cleanHandle)
                .put("p_kind", normKind)
                .put("p_limit", limit),
        ).mapCatching { JSONArray(it) }
        if (rpcRes.isSuccess) return rpcRes.getOrDefault(JSONArray())
        // Direct REST fallback in case RPC fails transiently
        return withContext(Dispatchers.IO) {
            runCatching {
                val prof = fetchProfileByHandle(cleanHandle) ?: return@runCatching JSONArray()
                val targetId = optClean(prof, "id") ?: return@runCatching JSONArray()
                val followsArr = if (normKind == "following") {
                    fetchTable("follows", "select=followee_id&follower_id=eq.$targetId&order=created_at.desc&limit=$limit")
                } else {
                    fetchTable("follows", "select=follower_id&followee_id=eq.$targetId&order=created_at.desc&limit=$limit")
                }
                val ids = buildList {
                    for (i in 0 until followsArr.length()) {
                        val o = followsArr.optJSONObject(i) ?: continue
                        val id = optClean(o, if (normKind == "following") "followee_id" else "follower_id")
                        if (id != null) add(id)
                    }
                }
                if (ids.isEmpty()) JSONArray() else fetchProfilesByIds(ids)
            }.getOrDefault(JSONArray())
        }
    }

    suspend fun fetchJoinedCommunityRoles(): Map<String, String> = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext emptyMap()
        runCatching {
            val arr = fetchTable("community_members", "select=community_slug,role&user_id=eq.$uid")
            buildMap {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val slug = optClean(o, "community_slug") ?: continue
                    val role = optClean(o, "role") ?: "member"
                    put(slug.lowercase(), role.lowercase())
                }
            }
        }.getOrDefault(emptyMap())
    }

    suspend fun listCommunityMembers(slug: String, limit: Int = 50): JSONArray =
        rpc(
            "list_community_members",
            JSONObject()
                .put("p_slug", slug.trim())
                .put("p_limit", limit),
        ).mapCatching { JSONArray(it) }.getOrDefault(JSONArray())

    suspend fun setCommunityMemberRole(slug: String, targetUserId: String, role: String): Result<JSONObject> =
        rpc(
            "set_community_member_role",
            JSONObject()
                .put("p_slug", slug.trim())
                .put("p_target_user_id", targetUserId)
                .put("p_role", role.trim().lowercase()),
        ).mapCatching { JSONObject(it) }

    suspend fun listGroupMembers(conversationId: String, limit: Int = 60): JSONArray =
        rpc(
            "list_group_members",
            JSONObject()
                .put("p_conversation_id", conversationId.trim())
                .put("p_limit", limit),
        ).mapCatching { JSONArray(it) }.getOrDefault(JSONArray())

    suspend fun setGroupMemberRole(conversationId: String, targetUserId: String, role: String): Result<JSONObject> =
        rpc(
            "set_group_member_role",
            JSONObject()
                .put("p_conversation_id", conversationId.trim())
                .put("p_target_user_id", targetUserId)
                .put("p_role", role.trim().lowercase()),
        ).mapCatching { JSONObject(it) }

    suspend fun sendPasswordResetEmail(email: String): Boolean = withContext(Dispatchers.IO) {
        val clean = email.trim()
        if (clean.isBlank() || !clean.contains("@")) return@withContext false
        runCatching {
            val body = JSONObject().put("email", clean).toString()
            val redirect = URLEncoder.encode("https://app.kruzsocial.xyz?reset_password=1", "UTF-8")
            val res = request("POST", "$SUPABASE_URL/auth/v1/recover?redirect_to=$redirect", body, null)
            res.first in 200..299
        }.getOrDefault(false)
    }

    fun isCommentDeleteConfirmed(res: Result<JSONObject>): Boolean {
        val obj = res.getOrNull() ?: return false
        val raw = obj.opt("deleted") ?: return false
        return when (raw) {
            is Number -> raw.toInt() > 0
            is Boolean -> raw
            is String -> raw.trim().toIntOrNull()?.let { it > 0 } ?: raw.equals("true", ignoreCase = true)
            else -> false
        }
    }

    suspend fun deleteOwnCommentAny(
        commentId: String? = null,
        postId: String? = null,
        body: String? = null,
    ): Result<JSONObject> = rpc(
        "delete_own_comment_any",
        JSONObject()
            .put("p_comment_id", commentId ?: JSONObject.NULL)
            .put("p_post_id", postId ?: JSONObject.NULL)
            .put("p_body", body ?: JSONObject.NULL),
    ).mapCatching { JSONObject(it) }

    suspend fun insertComment(
        postId: String,
        body: String,
        parentId: String? = null,
        anonymousMask: Boolean = false,
        mediaUrl: String? = null,
        userIdOverride: String? = null,
        bearerOverride: String? = null,
        linkPreviewJson: JSONObject? = null,
    ): JSONObject? = withContext(Dispatchers.IO) {
        val uid = userIdOverride ?: currentUserId ?: return@withContext null
        val uuidRe = Regex("^[0-9a-fA-F-]{36}$")
        if (!uuidRe.matches(postId)) return@withContext null
        val payload = JSONObject()
            .put("post_id", postId)
            .put("author_id", uid)
            .put("body", body)
            .put("anonymous_mask", anonymousMask)
        if (!parentId.isNullOrBlank() && uuidRe.matches(parentId)) {
            payload.put("parent_comment_id", parentId)
        }
        if (!mediaUrl.isNullOrBlank()) {
            payload.put("media_url", mediaUrl)
        }
        if (linkPreviewJson != null) {
            payload.put("link_preview_json", linkPreviewJson)
        }
        insertRow("post_comments", payload, bearerOverride = bearerOverride)
    }

    suspend fun fetchCommentsForPosts(postIds: List<String>): JSONArray = withContext(Dispatchers.IO) {
        val clean = postIds.filter { Regex("^[0-9a-fA-F-]{36}$").matches(it) }.distinct().take(60)
        if (clean.isEmpty()) return@withContext JSONArray()
        val inList = clean.joinToString(",")
        fetchTable(
            "post_comments",
            "select=id,post_id,parent_comment_id,author_id,body,media_url,link_preview_json,anonymous_mask,likes_count,reposts_count,bookmarks_count,quotes_count,upvotes_count,downvotes_count,liked_by_creator,created_at,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url)&post_id=in.($inList)&order=created_at.asc",
        )
    }

    suspend fun fetchCommentsByIds(commentIds: List<String>): JSONArray = withContext(Dispatchers.IO) {
        val clean = commentIds.filter { Regex("^[0-9a-fA-F-]{36}$").matches(it) }.distinct().take(60)
        if (clean.isEmpty()) return@withContext JSONArray()
        val inList = clean.joinToString(",")
        fetchTable(
            "post_comments",
            "select=id,post_id,parent_comment_id,author_id,body,media_url,link_preview_json,anonymous_mask,likes_count,reposts_count,bookmarks_count,quotes_count,created_at,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url),post:posts!post_comments_post_id_fkey(id,kind,community_slug)&id=in.($inList)",
        )
    }

    suspend fun fetchPostsByIds(postIds: List<String>): JSONArray = withContext(Dispatchers.IO) {
        val clean = postIds.filter { Regex("^[0-9a-fA-F-]{36}$").matches(it) }.distinct().take(60)
        if (clean.isEmpty()) return@withContext JSONArray()
        val inList = clean.joinToString(",")
        fetchTable(
            "posts",
            "select=*,author:profiles!posts_author_id_fkey(*),space:audio_spaces!posts_space_id_fkey(*,host:profiles!audio_spaces_host_id_fkey(*))&status=eq.published&deleted_at=is.null&id=in.($inList)",
        )
    }

    suspend fun fetchThreadChildren(rootIds: List<String>): JSONArray = withContext(Dispatchers.IO) {
        val clean = rootIds.filter { Regex("^[0-9a-fA-F-]{36}$").matches(it) }.distinct().take(60)
        if (clean.isEmpty()) return@withContext JSONArray()
        val inList = clean.joinToString(",")
        fetchTable(
            "posts",
            "select=*,author:profiles!posts_author_id_fkey(*),space:audio_spaces!posts_space_id_fkey(*,host:profiles!audio_spaces_host_id_fkey(*))&status=eq.published&deleted_at=is.null&thread_root_id=in.($inList)&order=thread_position.asc,created_at.asc",
        )
    }

    suspend fun fetchActiveStories(): JSONArray = withContext(Dispatchers.IO) {
        fetchTable("v_active_stories", "select=*&order=created_at.asc")
    }

    suspend fun fetchMyStoryViews(): JSONArray = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext JSONArray()
        fetchTable("story_views", "select=story_id,liked,viewed_at&viewer_id=eq.$uid")
    }

    suspend fun recordStoryView(storyId: String): Result<JSONObject> =
        rpc("record_story_view", JSONObject().put("p_story_id", storyId))
            .mapCatching { JSONObject(it) }

    suspend fun batchRecordPostViews(events: JSONArray): Map<String, Int> =
        rpc("batch_record_post_views", JSONObject().put("p_events", events))
            .mapCatching { raw ->
                val obj = JSONObject(raw)
                val counts = obj.optJSONObject("counts") ?: return@mapCatching emptyMap()
                val out = mutableMapOf<String, Int>()
                val keys = counts.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = counts.optInt(k, -1)
                    if (v >= 0) out[k] = v
                }
                out
            }
            .getOrDefault(emptyMap())

    suspend fun fetchMyRankingSignals(): com.kruz.app.core.KruzRankingSignals? =
        rpc("get_my_ranking_signals", JSONObject())
            .mapCatching { raw ->
                val obj = JSONObject(raw)
                if (!obj.optBoolean("ok", false)) return@mapCatching null
                val ints = buildList {
                    val arr = obj.optJSONArray("interests")
                    if (arr != null) for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
                val following = buildSet {
                    val arr = obj.optJSONArray("following_handles")
                    if (arr != null) for (i in 0 until arr.length()) {
                        arr.optString(i).trim().lowercase().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
                val squads = buildSet {
                    val arr = obj.optJSONArray("joined_squads")
                    if (arr != null) for (i in 0 until arr.length()) {
                        arr.optString(i).trim().lowercase().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
                val topics = mutableMapOf<String, Double>()
                obj.optJSONObject("topic_weights")?.let { tw ->
                    val keys = tw.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = tw.optDouble(k, Double.NaN)
                        if (v.isFinite()) topics[k.lowercase()] = v
                    }
                }
                val authors = mutableMapOf<String, com.kruz.app.core.AuthorAffinitySignal>()
                obj.optJSONObject("author_signals")?.let { au ->
                    val keys = au.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val r = au.optJSONObject(k) ?: continue
                        authors[k.lowercase()] = com.kruz.app.core.AuthorAffinitySignal(
                            score = r.optDouble("score", 0.0),
                            dwellMs = r.optLong("dwell_ms", 0L),
                            views = r.optInt("views", 0),
                            skips = r.optInt("skips", 0),
                            engagements = r.optInt("engagements", 0),
                        )
                    }
                }
                val blockedUsers = buildSet {
                    val arr = obj.optJSONArray("blocked_user_ids")
                    if (arr != null) for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
                val hiddenPosts = buildSet {
                    val arr = obj.optJSONArray("hidden_post_ids")
                    if (arr != null) for (i in 0 until arr.length()) {
                        arr.optString(i).trim().takeIf { it.isNotEmpty() }?.let(::add)
                    }
                }
                com.kruz.app.core.KruzRankingSignals(
                    interests = ints,
                    campus = obj.optString("campus", ""),
                    homeHub = obj.optString("home_hub", ""),
                    followingHandles = following,
                    joinedSquads = squads,
                    topicWeights = topics,
                    authorSignals = authors,
                    blockedUserIds = blockedUsers,
                    hiddenPostIds = hiddenPosts,
                )
            }
            .getOrNull()

    suspend fun seedOnboardingInterestSignals(interests: List<String>): Boolean {
        val clean = interests.map { it.trim() }.filter { it.isNotEmpty() }
        if (clean.isEmpty()) return true
        return rpc("seed_onboarding_interest_signals", JSONObject().put("p_interests", JSONArray(clean)))
            .mapCatching { JSONObject(it).optBoolean("ok", false) }
            .getOrDefault(false)
    }

    suspend fun toggleStoryLike(storyId: String): Result<JSONObject> =
        rpc("toggle_story_like", JSONObject().put("p_story_id", storyId))
            .mapCatching { JSONObject(it) }

    suspend fun listStoryViewers(storyId: String): JSONArray =
        rpc("list_story_viewers", JSONObject().put("p_story_id", storyId))
            .mapCatching { JSONArray(it) }
            .getOrDefault(JSONArray())

    suspend fun deleteOwnStory(storyId: String): Result<JSONObject> =
        rpc("delete_own_story", JSONObject().put("p_story_id", storyId))
            .mapCatching { JSONObject(it) }

    suspend fun claimDailyKzReward(): Result<JSONObject> =
        rpc("claim_daily_kz_reward", JSONObject())
            .mapCatching { JSONObject(it) }

    suspend fun fetchWalletTransactions(limit: Int = 40): JSONArray = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext JSONArray()
        fetchTable("wallet_transactions", "select=id,title,subtitle,amount_kz,category,status,created_at&user_id=eq.$uid&order=created_at.desc&limit=$limit")
    }

    suspend fun fetchMyPostEngagements(): JSONArray = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext JSONArray()
        fetchTable("post_engagements", "select=post_id,kind,note&user_id=eq.$uid")
    }

    suspend fun fetchMySquadVotes(): JSONArray = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext JSONArray()
        fetchTable("squad_votes", "select=post_id,vote&user_id=eq.$uid")
    }

    suspend fun fetchMyPollVotes(): JSONArray = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext JSONArray()
        fetchTable("poll_votes", "select=post_id,option_id&user_id=eq.$uid")
    }

    suspend fun fetchMyCommentEngagements(): JSONArray = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext JSONArray()
        fetchTable("comment_engagements", "select=comment_id,kind&user_id=eq.$uid")
    }

    suspend fun toggleCommentEngagement(commentId: String, kind: String): Result<JSONObject> =
        rpc(
            "toggle_comment_engagement",
            JSONObject()
                .put("p_comment_id", commentId)
                .put("p_kind", kind),
        ).mapCatching { JSONObject(it) }

    suspend fun likeComment(
        commentId: String,
        userIdOverride: String? = null,
        bearerOverride: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val uid = userIdOverride ?: currentUserId ?: return@withContext false
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(commentId)) return@withContext false
        runCatching {
            val payload = JSONObject()
                .put("comment_id", commentId)
                .put("user_id", uid)
                .put("kind", "like")
            val headers = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal")
            val res = request(
                "POST",
                "$SUPABASE_URL/rest/v1/comment_engagements?on_conflict=comment_id,user_id,kind",
                payload.toString(),
                bearerOverride ?: accessToken,
                headers,
            )
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun listBookmarkedComments(limit: Int = 50): JSONArray =
        rpc("list_bookmarked_comments", JSONObject().put("p_limit", limit))
            .mapCatching { JSONArray(it) }
            .getOrDefault(JSONArray())

    suspend fun listProfileRepostedComments(handle: String, limit: Int = 40): JSONArray =
        rpc(
            "list_profile_reposted_comments",
            JSONObject()
                .put("p_handle", handle.trim().removePrefix("@"))
                .put("p_limit", limit),
        ).mapCatching { JSONArray(it) }.getOrDefault(JSONArray())

    suspend fun listFeedRepostedComments(limit: Int = 20): JSONArray =
        rpc(
            "list_feed_reposted_comments",
            JSONObject().put("p_limit", limit),
        ).mapCatching { JSONArray(it) }.getOrDefault(JSONArray())

    data class EngagementResult(
        val ok: Boolean,
        val active: Boolean = false,
        val code: String? = null,
        val deletedReason: String? = null,
        val message: String? = null,
    )

    suspend fun fetchPostAvailability(postId: String): JSONObject? =
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(postId)) null
        else rpc("get_post_availability", JSONObject().put("p_post_id", postId))
            .mapCatching { JSONObject(it) }
            .getOrNull()

    suspend fun togglePostEngagementDetailed(
        postId: String,
        kind: String,
        note: String? = null,
        bearerOverride: String? = null,
    ): EngagementResult = withContext(Dispatchers.IO) {
        val token = bearerOverride ?: accessToken
        if (token.isNullOrBlank() || !Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
            return@withContext EngagementResult(ok = false, code = "INVALID")
        }
        val body = JSONObject()
            .put("p_post_id", postId)
            .put("p_kind", kind)
            .put("p_note", if (note != null) note.trim().take(280) else JSONObject.NULL)
        val res = rpc("toggle_post_engagement", body, bearerOverride = token).mapCatching { JSONObject(it) }
        val obj = res.getOrNull() ?: return@withContext EngagementResult(ok = false, code = "NETWORK")
        val ok = obj.optBoolean("ok", false)
        EngagementResult(
            ok = ok,
            active = obj.optBoolean("active", false),
            code = optClean(obj, "code"),
            deletedReason = optClean(obj, "deleted_reason"),
            message = optClean(obj, "message"),
        )
    }

    suspend fun togglePostEngagement(
        postId: String,
        kind: String,
        active: Boolean,
        note: String? = null,
        bearerOverride: String? = null,
    ): Boolean = togglePostEngagementDetailed(postId, kind, note, bearerOverride = bearerOverride).ok

    data class ReelRepostResult(
        val ok: Boolean,
        val active: Boolean = false,
        val note: String = "",
        val repostsCount: Int = -1,
        val code: String? = null,
        val message: String? = null,
    )

    suspend fun setPostRepost(
        postId: String,
        active: Boolean,
        note: String? = null,
        bearerOverride: String? = null,
    ): ReelRepostResult = withContext(Dispatchers.IO) {
        val token = bearerOverride ?: accessToken
        if (token.isNullOrBlank() || !Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
            return@withContext ReelRepostResult(ok = false, code = "INVALID")
        }
        val body = JSONObject()
            .put("p_post_id", postId)
            .put("p_active", active)
            .put("p_note", if (note != null) note.trim().take(120) else JSONObject.NULL)
        val obj = rpc("set_post_repost", body, bearerOverride = token)
            .mapCatching { JSONObject(it) }
            .getOrNull() ?: return@withContext ReelRepostResult(ok = false, code = "NETWORK")
        ReelRepostResult(
            ok = obj.optBoolean("ok", false),
            active = obj.optBoolean("active", active),
            note = optClean(obj, "note").orEmpty(),
            repostsCount = if (obj.has("reposts_count") && !obj.isNull("reposts_count")) obj.optInt("reposts_count", -1) else -1,
            code = optClean(obj, "code"),
            message = optClean(obj, "message"),
        )
    }

    suspend fun listReelFriendReposts(postIds: List<String>): JSONArray = withContext(Dispatchers.IO) {
        val valid = postIds.filter { Regex("^[0-9a-fA-F-]{36}$").matches(it) }.distinct().take(100)
        if (valid.isEmpty()) return@withContext JSONArray()
        val arr = JSONArray()
        valid.forEach { arr.put(it) }
        rpc("list_reel_friend_reposts", JSONObject().put("p_post_ids", arr))
            .mapCatching { JSONArray(it) }
            .getOrDefault(JSONArray())
    }

    suspend fun listProfileRepostedReels(handle: String, limit: Int = 40): JSONArray = withContext(Dispatchers.IO) {
        val clean = handle.trim().removePrefix("@")
        if (clean.isBlank()) return@withContext JSONArray()
        rpc(
            "list_profile_reposted_reels",
            JSONObject()
                .put("p_handle", clean)
                .put("p_limit", limit.coerceIn(1, 100)),
        ).mapCatching { JSONArray(it) }
            .getOrDefault(JSONArray())
    }

    suspend fun setSquadVoteRpc(postId: String, vote: Int): Result<JSONObject> =
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(postId)) {
            Result.failure(IllegalArgumentException("Invalid post id"))
        } else {
            rpc(
                "set_squad_vote",
                JSONObject()
                    .put("p_post_id", postId)
                    .put("p_direction", vote.coerceIn(-1, 1)),
            ).mapCatching { JSONObject(it) }
        }

    suspend fun setSquadVote(postId: String, vote: Int): Boolean =
        setSquadVoteRpc(postId, vote).isSuccess

    suspend fun togglePollVote(postId: String, optionId: String): Result<JSONObject> =
        rpc("toggle_poll_vote", JSONObject().put("p_post_id", postId).put("p_option_id", optionId))
            .mapCatching { JSONObject(it) }

    suspend fun listShareRecipients(query: String, limit: Int = 20): JSONArray =
        rpc(
            "list_share_recipients",
            JSONObject()
                .put("p_query", query.trim().removePrefix("@"))
                .put("p_limit", limit.coerceIn(1, 60)),
        ).mapCatching { JSONArray(it) }.getOrDefault(JSONArray())

    suspend fun searchProfiles(query: String, limit: Int = 20): JSONArray = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase().removePrefix("@")
        val rpcArr = rpc(
            "search_profiles_with_follow_state",
            JSONObject().put("p_query", q).put("p_limit", limit.coerceIn(1, 60)),
        ).mapCatching { JSONArray(it) }.getOrNull()
        if (rpcArr != null) return@withContext rpcArr
        val cols = "id,handle,display_name,campus,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url,followers_count"
        if (q.isEmpty()) {
            return@withContext fetchTable("profiles", "select=$cols&order=followers_count.desc,created_at.desc&limit=$limit")
        }
        val enc = URLEncoder.encode("*$q*", "UTF-8")
        fetchTable("profiles", "select=$cols&or=(handle.ilike.$enc,display_name.ilike.$enc)&order=followers_count.desc&limit=$limit")
    }

    suspend fun startOrGetDm(otherUserId: String): Result<String> =
        rpc("start_or_get_dm", JSONObject().put("p_other_user_id", otherUserId)).map { it.trim().trim('"') }

    data class DmPrivacySettings(
        val dmPolicy: String = "everyone",
        val minAccountAgeDays: Int = 0,
        val routeNonMutualsToRequests: Boolean = true,
        val allowMediaInRequests: Boolean = false,
        val readReceiptsInRequests: Boolean = false,
        val allowGroupInvites: String = "following",
    )

    data class MessageRequestItem(
        val conversationId: String,
        val otherUserId: String,
        val displayName: String,
        val handle: String,
        val avatarUrl: String?,
        val accountTier: String,
        val verified: Boolean,
        val campus: String?,
        val affiliatedOrg: String?,
        val accountAgeDays: Int,
        val reason: String,
        val lastMessageBody: String,
        val lastMessageAt: String,
        val lastMessageHasMedia: Boolean,
    )

    suspend fun getDmPrivacySettings(): Result<DmPrivacySettings> =
        rpc("get_dm_privacy_settings", JSONObject()).mapCatching { raw ->
            val obj = JSONObject(raw)
            DmPrivacySettings(
                dmPolicy = obj.optString("dm_policy", "everyone").ifBlank { "everyone" },
                minAccountAgeDays = obj.optInt("dm_min_account_age_days", 0),
                routeNonMutualsToRequests = obj.optBoolean("dm_route_non_mutuals_to_requests", true),
                allowMediaInRequests = obj.optBoolean("dm_allow_media_in_requests", false),
                readReceiptsInRequests = obj.optBoolean("dm_read_receipts_in_requests", false),
                allowGroupInvites = obj.optString("dm_allow_group_invites", "following").ifBlank { "following" },
            )
        }

    suspend fun updateDmPrivacySettings(settings: DmPrivacySettings): Result<DmPrivacySettings> =
        rpc(
            "update_dm_privacy_settings",
            JSONObject()
                .put("p_dm_policy", settings.dmPolicy)
                .put("p_min_account_age_days", settings.minAccountAgeDays)
                .put("p_route_non_mutuals", settings.routeNonMutualsToRequests)
                .put("p_allow_media_in_requests", settings.allowMediaInRequests)
                .put("p_read_receipts_in_requests", settings.readReceiptsInRequests)
                .put("p_allow_group_invites", settings.allowGroupInvites),
        ).mapCatching { settings }

    suspend fun listMessageRequests(): Result<Pair<Boolean, List<MessageRequestItem>>> =
        rpc("list_message_requests", JSONObject()).mapCatching { raw ->
            val obj = JSONObject(raw)
            val allowMedia = obj.optBoolean("allow_media", false)
            val arr = obj.optJSONArray("requests") ?: JSONArray()
            val out = buildList {
                for (i in 0 until arr.length()) {
                    val r = arr.optJSONObject(i) ?: continue
                    val cid = r.optString("conversation_id")
                    if (cid.isBlank()) continue
                    add(
                        MessageRequestItem(
                            conversationId = cid,
                            otherUserId = r.optString("other_user_id"),
                            displayName = r.optString("display_name", "Kruz user"),
                            handle = r.optString("handle"),
                            avatarUrl = r.optString("avatar_url").takeIf { it.isNotBlank() && it != "null" },
                            accountTier = r.optString("account_tier", "free"),
                            verified = r.optBoolean("verified", false),
                            campus = r.optString("campus").takeIf { it.isNotBlank() && it != "null" },
                            affiliatedOrg = r.optString("affiliated_org").takeIf { it.isNotBlank() && it != "null" },
                            accountAgeDays = r.optInt("account_age_days", 0),
                            reason = r.optString("dm_request_reason", "not_following"),
                            lastMessageBody = r.optString("last_message_body", "Wants to send you a message"),
                            lastMessageAt = r.optString("last_message_at"),
                            lastMessageHasMedia = r.optBoolean("last_message_has_media", false),
                        ),
                    )
                }
            }
            allowMedia to out
        }

    suspend fun respondToMessageRequest(conversationId: String, action: String): Result<String> =
        rpc(
            "respond_to_message_request",
            JSONObject()
                .put("p_conversation_id", conversationId)
                .put("p_action", action),
        ).mapCatching { raw ->
            JSONObject(raw).optString("request_status", action)
        }

    data class ConversationHydration(
        val memberships: JSONArray,
        val conversations: JSONArray,
        val messages: JSONArray,
        val peerProfilesByConvId: Map<String, JSONObject>,
        val pinnedMsgIdsByConvId: Map<String, List<String>> = emptyMap(),
        val profilesByUserId: Map<String, JSONObject> = emptyMap(),
    )

    suspend fun fetchMyConversations(): ConversationHydration = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext ConversationHydration(JSONArray(), JSONArray(), JSONArray(), emptyMap())
        runCatching {
            runCatching { rpc("ensure_the_square_membership", JSONObject()) }
            val memberships = fetchTable("conversation_members", "select=conversation_id,unread_count,role,pinned,pinned_at,muted,snoozed_until,muted_until,notify_member_joins&user_id=eq.$uid")
            val ids = buildList {
                for (i in 0 until memberships.length()) {
                    memberships.optJSONObject(i)?.optString("conversation_id")?.takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
            if (ids.isEmpty()) return@runCatching ConversationHydration(memberships, JSONArray(), JSONArray(), emptyMap())
            val inList = ids.joinToString(",")
            val convs = fetchTable(
                "conversations",
                "select=id,kind,title,description,rules,avatar_url,banner_url,accent_color,invite_code,is_public,is_global_square,slow_mode_seconds,is_read_only,members_count,created_by,last_message_at,updated_at,created_at&id=in.($inList)",
            )
            val allMembers = fetchTable(
                "conversation_members",
                "select=conversation_id,user_id,role&conversation_id=in.($inList)",
            )
            val convSortMap = mutableMapOf<String, String>()
            for (i in 0 until convs.length()) {
                val c = convs.optJSONObject(i) ?: continue
                val cid = c.optString("id")
                if (cid.isNotBlank()) {
                    convSortMap[cid] = optClean(c, "last_message_at")
                        ?: optClean(c, "updated_at")
                        ?: optClean(c, "created_at")
                        ?: ""
                }
            }
            val boundedIds = if (ids.size <= 25) {
                ids
            } else {
                ids.sortedByDescending { convSortMap[it].orEmpty() }.take(25)
            }
            val perConvLists = coroutineScope {
                boundedIds.map { cid ->
                    async(Dispatchers.IO) {
                        runCatching {
                            val arr = fetchTable(
                                "messages",
                                "select=id,conversation_id,sender_id,body,media_url,media_type,is_voice_note,voice_duration,attachment,story_reply,reply_to_id,link_preview_json,edited_at,unsent_at,status,created_at&conversation_id=eq.$cid&order=created_at.desc&limit=40",
                            )
                            buildList {
                                for (j in (arr.length() - 1) downTo 0) {
                                    arr.optJSONObject(j)?.let { add(it) }
                                }
                            }
                        }.getOrDefault(emptyList())
                    }
                }.awaitAll()
            }
            val msgs = JSONArray()
            perConvLists.forEach { list ->
                list.forEach { msgs.put(it) }
            }
            val pinnedArr = runCatching {
                fetchTable("pinned_messages", "select=conversation_id,message_id,pinned_at&conversation_id=in.($inList)&order=pinned_at.desc")
            }.getOrDefault(JSONArray())
            val pinnedMsgIdsByConvId = mutableMapOf<String, MutableList<String>>()
            for (i in 0 until pinnedArr.length()) {
                val pm = pinnedArr.optJSONObject(i) ?: continue
                val cid = pm.optString("conversation_id")
                val mid = pm.optString("message_id")
                if (cid.isNotBlank() && mid.isNotBlank()) {
                    pinnedMsgIdsByConvId.getOrPut(cid) { mutableListOf() }.add(mid)
                }
            }
            val peerIdByConv = mutableMapOf<String, String>()
            val peerIds = linkedSetOf<String>()
            for (i in 0 until allMembers.length()) {
                val m = allMembers.optJSONObject(i) ?: continue
                val cid = m.optString("conversation_id")
                val memberUid = m.optString("user_id")
                if (cid.isNotBlank() && memberUid.isNotBlank() && memberUid != uid) {
                    if (!peerIdByConv.containsKey(cid)) peerIdByConv[cid] = memberUid
                    peerIds.add(memberUid)
                }
            }
            for (i in 0 until msgs.length()) {
                val m = msgs.optJSONObject(i) ?: continue
                val sUid = m.optString("sender_id")
                if (sUid.isNotBlank()) peerIds.add(sUid)
            }
            val profileById = mutableMapOf<String, JSONObject>()
            if (peerIds.isNotEmpty()) {
                val pIn = peerIds.joinToString(",")
                val pArr = fetchTable(
                    "profiles",
                    "select=id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url,is_online&id=in.($pIn)",
                )
                for (i in 0 until pArr.length()) {
                    val pObj = pArr.optJSONObject(i) ?: continue
                    val pid = pObj.optString("id")
                    if (pid.isNotBlank()) profileById[pid] = pObj
                }
            }
            val peerProfilesByConvId = buildMap {
                peerIdByConv.forEach { (cid, pid) ->
                    profileById[pid]?.let { put(cid, it) }
                }
            }
            ConversationHydration(memberships, convs, msgs, peerProfilesByConvId, pinnedMsgIdsByConvId, profileById)
        }.getOrDefault(ConversationHydration(JSONArray(), JSONArray(), JSONArray(), emptyMap()))
    }

    suspend fun getTheSquareOverview(
        msgLimit: Int = 40,
        memberQuery: String = "",
        memberLimit: Int = 80,
    ): Result<JSONObject> = rpc(
        "get_the_square_admin_overview",
        JSONObject()
            .put("p_msg_limit", msgLimit)
            .put("p_member_query", memberQuery)
            .put("p_member_limit", memberLimit),
    ).mapCatching { JSONObject(it) }

    suspend fun updateTheSquareSettings(
        title: String? = null,
        description: String? = null,
        avatarUrl: String? = null,
        slowModeSeconds: Int? = null,
        isReadOnly: Boolean? = null,
    ): Result<JSONObject> = rpc(
        "update_the_square_settings",
        JSONObject().apply {
            put("p_title", title ?: JSONObject.NULL)
            put("p_description", description ?: JSONObject.NULL)
            put("p_avatar_url", avatarUrl ?: JSONObject.NULL)
            put("p_slow_mode_seconds", slowModeSeconds ?: JSONObject.NULL)
            put("p_is_read_only", isReadOnly ?: JSONObject.NULL)
        },
    ).mapCatching { JSONObject(it) }

    suspend fun manageSquareMember(
        targetUserId: String,
        action: String,
        durationMinutes: Int? = null,
        reason: String = "",
    ): Result<JSONObject> = rpc(
        "manage_square_member",
        JSONObject().apply {
            put("p_target_user_id", targetUserId)
            put("p_action", action)
            put("p_duration_minutes", durationMinutes ?: JSONObject.NULL)
            put("p_reason", reason)
        },
    ).mapCatching { JSONObject(it) }

    suspend fun squareDeleteMessage(messageId: String): Result<JSONObject> = rpc(
        "square_delete_message",
        JSONObject().put("p_message_id", messageId),
    ).mapCatching { JSONObject(it) }

    suspend fun squarePinMessage(messageId: String, pin: Boolean? = null): Result<JSONObject> = rpc(
        "square_pin_message",
        JSONObject().apply {
            put("p_message_id", messageId)
            put("p_pin", pin ?: JSONObject.NULL)
        },
    ).mapCatching { JSONObject(it) }

    suspend fun setGroupJoinNotifications(conversationId: String, enabled: Boolean): Result<JSONObject> = rpc(
        "set_group_join_notifications",
        JSONObject()
            .put("p_conversation_id", conversationId)
            .put("p_enabled", enabled),
    ).mapCatching { JSONObject(it) }

    suspend fun setGroupSlowMode(conversationId: String, seconds: Int): Result<JSONObject> = rpc(
        "set_group_slow_mode",
        JSONObject()
            .put("p_conversation_id", conversationId)
            .put("p_seconds", seconds),
    ).mapCatching { JSONObject(it) }

    suspend fun sendMessageDetailed(
        conversationId: String,
        body: String,
        replyToId: String? = null,
        storyReply: JSONObject? = null,
        mediaUrl: String? = null,
        mediaType: String? = null,
        isVoiceNote: Boolean = false,
        voiceDuration: String? = null,
        attachment: JSONObject? = null,
        userIdOverride: String? = null,
        bearerOverride: String? = null,
        linkPreviewJson: JSONObject? = null,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val uid = userIdOverride ?: currentUserId ?: throw IllegalStateException("Not signed in")
            if (!Regex("^[0-9a-fA-F-]{36}$").matches(conversationId)) {
                throw IllegalArgumentException("Invalid conversation")
            }
            val payload = JSONObject()
                .put("conversation_id", conversationId)
                .put("sender_id", uid)
                .put("body", body)
                .put("status", "sent")
            if (!replyToId.isNullOrBlank() && Regex("^[0-9a-fA-F-]{36}$").matches(replyToId)) {
                payload.put("reply_to_id", replyToId)
            }
            if (storyReply != null) payload.put("story_reply", storyReply)
            if (!mediaUrl.isNullOrBlank()) payload.put("media_url", mediaUrl)
            if (!mediaType.isNullOrBlank()) payload.put("media_type", mediaType)
            if (isVoiceNote) {
                payload.put("is_voice_note", true)
                if (!voiceDuration.isNullOrBlank()) payload.put("voice_duration", voiceDuration)
            }
            if (attachment != null) payload.put("attachment", attachment)
            if (linkPreviewJson != null) payload.put("link_preview_json", linkPreviewJson)
            val token = bearerOverride ?: accessToken ?: throw IllegalStateException("Not signed in")
            val (code, resp) = request(
                "POST",
                "$SUPABASE_URL/rest/v1/messages",
                payload.toString(),
                token,
                mapOf("Prefer" to "return=representation"),
            )
            if (code !in 200..299) {
                throw IllegalStateException(parseErrorMessage(resp, "Message could not be sent."))
            }
            JSONArray(resp).optJSONObject(0) ?: throw IllegalStateException("Message could not be sent.")
        }
    }

    suspend fun sendMessage(
        conversationId: String,
        body: String,
        replyToId: String? = null,
        storyReply: JSONObject? = null,
        mediaUrl: String? = null,
        mediaType: String? = null,
        isVoiceNote: Boolean = false,
        voiceDuration: String? = null,
        attachment: JSONObject? = null,
        userIdOverride: String? = null,
        bearerOverride: String? = null,
        linkPreviewJson: JSONObject? = null,
    ): JSONObject? = sendMessageDetailed(
        conversationId = conversationId,
        body = body,
        replyToId = replyToId,
        storyReply = storyReply,
        mediaUrl = mediaUrl,
        mediaType = mediaType,
        isVoiceNote = isVoiceNote,
        voiceDuration = voiceDuration,
        attachment = attachment,
        userIdOverride = userIdOverride,
        bearerOverride = bearerOverride,
        linkPreviewJson = linkPreviewJson,
    ).getOrNull()

    suspend fun editChatMessage(messageId: String, newBody: String): Result<JSONObject> =
        rpc(
            "edit_chat_message",
            JSONObject()
                .put("p_message_id", messageId)
                .put("p_body", newBody),
        ).mapCatching { JSONObject(it) }

    suspend fun editMessage(messageId: String, newBody: String): Boolean =
        editChatMessage(messageId, newBody).isSuccess

    suspend fun unsendMessage(messageId: String): Boolean = withContext(Dispatchers.IO) {
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(messageId)) return@withContext false
        runCatching {
            val body = JSONObject()
                .put("body", "")
                .put("unsent_at", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.format(java.util.Date()))
            val res = request("PATCH", "$SUPABASE_URL/rest/v1/messages?id=eq.$messageId", body.toString(), accessToken)
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun markConversationRead(
        conversationId: String,
        userIdOverride: String? = null,
        bearerOverride: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val uid = userIdOverride ?: currentUserId ?: return@withContext false
        val token = bearerOverride ?: accessToken
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(conversationId)) return@withContext false
        val rpcRes = rpc("mark_conversation_messages_read", JSONObject().put("p_conversation_id", conversationId), bearerOverride = token)
        if (rpcRes.isSuccess) return@withContext true
        runCatching {
            val body = JSONObject().put("unread_count", 0)
            val res = request(
                "PATCH",
                "$SUPABASE_URL/rest/v1/conversation_members?conversation_id=eq.$conversationId&user_id=eq.$uid",
                body.toString(),
                token,
            )
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun markConversationDelivered(conversationId: String): Boolean = withContext(Dispatchers.IO) {
        if (currentUserId == null) return@withContext false
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(conversationId)) return@withContext false
        rpc("mark_conversation_messages_delivered", JSONObject().put("p_conversation_id", conversationId)).isSuccess
    }

    suspend fun markConversationUnread(conversationId: String): Boolean = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext false
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(conversationId)) return@withContext false
        val rpcRes = rpc("mark_conversation_unread", JSONObject().put("p_conversation_id", conversationId))
        if (rpcRes.isSuccess) return@withContext true
        runCatching {
            val body = JSONObject().put("unread_count", 1)
            val res = request(
                "PATCH",
                "$SUPABASE_URL/rest/v1/conversation_members?conversation_id=eq.$conversationId&user_id=eq.$uid",
                body.toString(),
                accessToken,
            )
            res.first in 200..299
        }.getOrDefault(false)
    }

    suspend fun setConversationMuted(
        conversationId: String,
        muted: Boolean = true,
        snoozeHours: Int? = null,
        bearerOverride: String? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val token = bearerOverride ?: accessToken
        if (token.isNullOrBlank()) return@withContext false
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(conversationId)) return@withContext false
        val params = JSONObject()
            .put("p_conversation_id", conversationId)
            .put("p_muted", muted)
        if (snoozeHours != null) {
            params.put("p_snooze_hours", snoozeHours)
        } else {
            params.put("p_snooze_hours", JSONObject.NULL)
        }
        rpc("set_conversation_muted", params, bearerOverride = token).isSuccess
    }

    suspend fun updateNotificationPreferences(prefsJson: JSONObject): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn) return@withContext false
        rpc(
            "update_notification_preferences",
            JSONObject().put("p_prefs", prefsJson),
        ).isSuccess
    }

    suspend fun togglePinMessage(conversationId: String, messageId: String): Result<JSONObject> =
        rpc(
            "toggle_pin_message",
            JSONObject()
                .put("p_conversation_id", conversationId)
                .put("p_message_id", messageId),
        ).mapCatching { JSONObject(it) }

    suspend fun togglePinConversation(conversationId: String): Result<JSONObject> =
        rpc(
            "toggle_pin_conversation",
            JSONObject().put("p_conversation_id", conversationId),
        ).mapCatching { JSONObject(it) }

    suspend fun listMessageReaders(messageId: String): Result<Pair<Int, JSONArray>> =
        rpc("list_message_readers", JSONObject().put("p_message_id", messageId)).mapCatching { raw ->
            val obj = JSONObject(raw)
            obj.optInt("total_members", 0) to (obj.optJSONArray("readers") ?: JSONArray())
        }

    suspend fun recordProfileVisit(targetHandle: String?, targetUserId: String? = null): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn) return@withContext false
        val clean = targetHandle?.trim()?.removePrefix("@").orEmpty()
        if (clean.isBlank() && targetUserId.isNullOrBlank()) return@withContext false
        rpc(
            "record_profile_visit",
            JSONObject()
                .put("p_target_handle", if (clean.isNotBlank()) clean else JSONObject.NULL)
                .put("p_target_user_id", if (!targetUserId.isNullOrBlank()) targetUserId else JSONObject.NULL),
        ).isSuccess
    }

    suspend fun extractVideoThumbnailJpeg(context: Context, uriString: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val mmr = android.media.MediaMetadataRetriever()
            try {
                if (uriString.startsWith("http://") || uriString.startsWith("https://")) {
                    mmr.setDataSource(uriString, HashMap())
                } else {
                    mmr.setDataSource(context, android.net.Uri.parse(uriString))
                }
                val raw = mmr.getFrameAtTime(1_000_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: mmr.getFrameAtTime(0L)
                    ?: return@runCatching null
                val maxDim = 1080
                val scale = if (maxOf(raw.width, raw.height) > maxDim) {
                    maxDim.toFloat() / maxOf(raw.width, raw.height).toFloat()
                } else 1f
                val bmp = if (scale < 1f) {
                    android.graphics.Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * scale).toInt().coerceAtLeast(1),
                        (raw.height * scale).toInt().coerceAtLeast(1),
                        true,
                    )
                } else raw
                val out = java.io.ByteArrayOutputStream()
                bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
                if (bmp !== raw) bmp.recycle()
                raw.recycle()
                out.toByteArray()
            } finally {
                runCatching { mmr.release() }
            }
        }.getOrNull()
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

    suspend fun fetchPostAnalytics(postId: String): Result<com.kruz.app.model.PostAnalyticsModel> = rpc(
        "fetch_post_analytics",
        JSONObject().put("p_post_id", postId),
    ).mapCatching { com.kruz.app.model.PostAnalyticsModel.fromJson(JSONObject(it)) }

    suspend fun recordPostAnalyticsEvent(postId: String, kind: String) {
        if (!isSignedIn || postId.isBlank()) return
        if (!Regex("^[0-9a-fA-F-]{36}$").matches(postId)) return
        runCatching {
            rpc(
                "record_post_analytics_event",
                JSONObject().put("p_post_id", postId).put("p_kind", kind),
            )
        }
    }

    suspend fun listProfileReplies(handle: String, limit: Int = 40): List<com.kruz.app.model.ProfileReplyThreadItem> =
        withContext(Dispatchers.IO) {
            val clean = handle.trim().removePrefix("@")
            if (clean.isEmpty()) return@withContext emptyList()
            rpc(
                "list_profile_replies",
                JSONObject().put("p_handle", clean).put("p_limit", limit.coerceIn(1, 100)),
            ).getOrNull()?.let { raw ->
                runCatching {
                    val arr = JSONArray(raw)
                    buildList {
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { com.kruz.app.model.ProfileReplyThreadItem.fromJson(it)?.let(::add) }
                        }
                    }
                }.getOrDefault(emptyList())
            }.orEmpty()
        }

    data class CommunityFlairsResult(
        val communitySlug: String,
        val requirePostFlair: Boolean,
        val isAdmin: Boolean,
        val flairs: List<com.kruz.app.model.CommunityFlairItem>,
    )

    suspend fun listCommunityFlairs(slug: String): Result<CommunityFlairsResult> = rpc(
        "list_community_flairs",
        JSONObject().put("p_community_slug", slug),
    ).mapCatching { raw ->
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) throw IllegalStateException(obj.optString("error", "Could not load tags"))
        val arr = obj.optJSONArray("flairs") ?: JSONArray()
        val list = buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(com.kruz.app.model.CommunityFlairItem.fromJson(it)) }
            }
        }
        CommunityFlairsResult(
            communitySlug = obj.optString("community_slug", slug),
            requirePostFlair = obj.optBoolean("require_post_flair", false),
            isAdmin = obj.optBoolean("is_admin", false),
            flairs = list,
        )
    }

    suspend fun createCommunityFlair(
        slug: String,
        name: String,
        bgColor: String = "#FF4F04",
        textColor: String = "#FFFFFF",
        emoji: String? = null,
        modOnly: Boolean = false,
    ): Result<com.kruz.app.model.CommunityFlairItem> = rpc(
        "create_community_flair",
        JSONObject()
            .put("p_community_slug", slug)
            .put("p_name", name)
            .put("p_bg_color", bgColor)
            .put("p_text_color", textColor)
            .put("p_emoji", emoji ?: JSONObject.NULL)
            .put("p_mod_only", modOnly),
    ).mapCatching { raw ->
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) throw IllegalStateException(obj.optString("error", "Could not create tag"))
        com.kruz.app.model.CommunityFlairItem.fromJson(obj.getJSONObject("flair"))
    }

    suspend fun updateCommunityFlair(
        flairId: String,
        name: String? = null,
        bgColor: String? = null,
        textColor: String? = null,
        emoji: String? = null,
        modOnly: Boolean? = null,
    ): Result<com.kruz.app.model.CommunityFlairItem> = rpc(
        "update_community_flair",
        JSONObject()
            .put("p_flair_id", flairId)
            .put("p_name", name ?: JSONObject.NULL)
            .put("p_bg_color", bgColor ?: JSONObject.NULL)
            .put("p_text_color", textColor ?: JSONObject.NULL)
            .put("p_emoji", emoji ?: JSONObject.NULL)
            .put("p_mod_only", modOnly ?: JSONObject.NULL),
    ).mapCatching { raw ->
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) throw IllegalStateException(obj.optString("error", "Could not update tag"))
        com.kruz.app.model.CommunityFlairItem.fromJson(obj.getJSONObject("flair"))
    }

    suspend fun deleteCommunityFlair(flairId: String): Result<JSONObject> = rpc(
        "delete_community_flair",
        JSONObject().put("p_flair_id", flairId),
    ).mapCatching { raw ->
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) throw IllegalStateException(obj.optString("error", "Could not delete tag"))
        obj
    }

    suspend fun setCommunityFlairSettings(slug: String, requirePostFlair: Boolean): Result<JSONObject> = rpc(
        "set_community_flair_settings",
        JSONObject()
            .put("p_community_slug", slug)
            .put("p_require_post_flair", requirePostFlair),
    ).mapCatching { raw ->
        val obj = JSONObject(raw)
        if (!obj.optBoolean("ok", false)) throw IllegalStateException(obj.optString("error", "Could not update tag setting"))
        obj
    }

    suspend fun registerPushToken(token: String, deviceLabel: String = android.os.Build.MODEL ?: "Android"): Boolean =
        withContext(Dispatchers.IO) {
            appContextRef?.let { ctx ->
                ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_FCM_TOKEN, token)
                    .apply()
            }
            val uid = currentUserId ?: return@withContext false
            val access = accessToken ?: return@withContext false
            registerPushTokenForAccount(uid, access, token, deviceLabel)
        }

    private suspend fun registerPushTokenForAccount(
        userId: String,
        bearerToken: String,
        token: String,
        deviceLabel: String = android.os.Build.MODEL ?: "Android",
    ): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("user_id", userId)
                .put("token", token)
                .put("platform", "android")
                .put("device_label", deviceLabel)
                .put("updated_at", isoNowUtc())
            val res = request(
                "POST",
                "$SUPABASE_URL/rest/v1/device_push_tokens?on_conflict=user_id,token",
                body.toString(),
                bearerToken,
                extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
            )
            res.first in 200..299
        }.getOrDefault(false)
    }

    /**
     * Resolves a valid `(userId, accessToken)` for a saved account without disturbing the active UI session.
     * Refreshes via the saved account's refreshToken if needed and writes rotated tokens back to `saved_accounts_v1`.
     */
    suspend fun resolveAuthForSavedAccount(context: Context, targetUserId: String): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            appContextRef = context.applicationContext
            val cleanTarget = targetUserId.trim()
            if (cleanTarget.isBlank() || cleanTarget == currentUserId) {
                val valid = isSignedIn && validateSession(context)
                if (!valid) return@withContext null
                val uid = currentUserId ?: return@withContext null
                val tok = accessToken ?: return@withContext null
                return@withContext uid to tok
            }
            val accounts = listSavedAccounts(context)
            val acc = accounts.firstOrNull { it.userId == cleanTarget } ?: return@withContext null
            val probe = runCatching {
                request("GET", "$SUPABASE_URL/auth/v1/user", null, acc.accessToken)
            }.getOrNull()
            if (probe != null && probe.first in 200..299) {
                return@withContext acc.userId to acc.accessToken
            }
            if (probe != null && (probe.first == 401 || probe.first == 403) && acc.refreshToken.isNotBlank()) {
                val refreshed = runCatching {
                    val body = JSONObject().put("refresh_token", acc.refreshToken).toString()
                    request("POST", "$SUPABASE_URL/auth/v1/token?grant_type=refresh_token", body, null)
                }.getOrNull()
                if (refreshed != null && refreshed.first in 200..299) {
                    val json = runCatching { JSONObject(refreshed.second) }.getOrNull()
                    val newAccess = json?.optString("access_token").orEmpty()
                    val newRefresh = json?.optString("refresh_token").orEmpty().ifBlank { acc.refreshToken }
                    if (newAccess.isNotBlank()) {
                        val updated = listSavedAccounts(context).map { item ->
                            if (item.userId == acc.userId) item.copy(accessToken = newAccess, refreshToken = newRefresh) else item
                        }
                        writeSavedAccounts(context, updated)
                        return@withContext acc.userId to newAccess
                    }
                }
                return@withContext null
            }
            // Offline/transient error: return existing token best-effort
            acc.userId to acc.accessToken
        }

    /**
     * Registers the device's FCM token for the active account AND every saved account in the vault
     * so background accounts keep receiving real-time notifications on this phone.
     */
    suspend fun syncPushTokenForAllSavedAccounts(
        context: Context,
        token: String,
        deviceLabel: String = android.os.Build.MODEL ?: "Android",
    ): Int = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext 0
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FCM_TOKEN, token)
            .apply()
        val targetIds = LinkedHashSet<String>()
        currentUserId?.takeIf { it.isNotBlank() }?.let { targetIds.add(it) }
        listSavedAccounts(context).forEach { targetIds.add(it.userId) }
        var okCount = 0
        for (uid in targetIds) {
            val auth = resolveAuthForSavedAccount(context, uid) ?: continue
            if (registerPushTokenForAccount(auth.first, auth.second, token, deviceLabel)) {
                okCount += 1
            }
        }
        okCount
    }

    /** Removes ONLY the specified user's `(user_id, token)` row on explicit sign-out. */
    suspend fun unregisterPushTokenForUser(
        context: Context,
        userId: String?,
        bearerToken: String?,
    ): Boolean = withContext(Dispatchers.IO) {
        val uid = userId?.takeIf { it.isNotBlank() } ?: return@withContext false
        val tok = bearerToken?.takeIf { it.isNotBlank() } ?: return@withContext false
        val fcmToken = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FCM_TOKEN, null)
            ?.takeIf { it.isNotBlank() } ?: return@withContext false
        runCatching {
            val encTok = URLEncoder.encode(fcmToken, "UTF-8")
            val res = request(
                "DELETE",
                "$SUPABASE_URL/rest/v1/device_push_tokens?user_id=eq.$uid&token=eq.$encTok",
                null,
                tok,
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
        conversationId: String? = null,
    ): Result<JSONObject> {
        val arr = JSONArray()
        inviteeIds.forEach { arr.put(it) }
        val payload = JSONObject()
            .put("p_call_type", callType)
            .put("p_title", title)
            .put("p_invitee_ids", arr)
            .put("p_scheduled_for", scheduledForIso ?: JSONObject.NULL)
        if (!conversationId.isNullOrBlank()) {
            payload.put("p_conversation_id", conversationId)
        }
        return rpc("create_call", payload).mapCatching { JSONObject(it) }
    }

    suspend fun inviteToCall(callId: String, inviteeId: String): Result<JSONObject> = rpc(
        "invite_to_call",
        JSONObject().put("p_call_id", callId).put("p_invitee_id", inviteeId),
    ).mapCatching { JSONObject(it) }

    suspend fun respondToCall(
        callId: String,
        action: String,
        bearerOverride: String? = null,
    ): Result<JSONObject> = rpc(
        "respond_to_call",
        JSONObject().put("p_call_id", callId).put("p_action", action),
        bearerOverride = bearerOverride,
    ).mapCatching { JSONObject(it) }

    suspend fun joinCallByCode(code: String): Result<JSONObject> = rpc(
        "join_call_by_code",
        JSONObject().put("p_invite_code", code),
    ).mapCatching { JSONObject(it) }

    suspend fun cancelCall(callId: String): Result<JSONObject> =
        rpc("cancel_call", JSONObject().put("p_call_id", callId))
            .mapCatching { JSONObject(it) }
            .recoverCatching { respondToCall(callId, "end").getOrThrow() }

    suspend fun markCallMissed(callId: String): Result<JSONObject> =
        rpc("mark_call_missed", JSONObject().put("p_call_id", callId))
            .mapCatching { if (it.isBlank()) JSONObject().put("ok", true) else JSONObject(it) }

    suspend fun joinVibeQueue(
        mode: String,
        campus: String = "ALL",
        topic: String = "Any",
        verifiedOnly: Boolean = false,
        anonymous: Boolean = false,
    ): Result<JSONObject> = rpc(
        "join_vibe_queue",
        JSONObject()
            .put("p_mode", mode)
            .put("p_campus", campus)
            .put("p_topic", topic)
            .put("p_verified_only", verifiedOnly)
            .put("p_anonymous", anonymous),
    ).mapCatching { JSONObject(it) }

    suspend fun heartbeatVibeQueue(): Result<JSONObject> =
        rpc("heartbeat_vibe_queue", JSONObject()).mapCatching {
            if (it.isBlank()) JSONObject().put("ok", true) else JSONObject(it)
        }

    suspend fun leaveVibeQueue(): Result<JSONObject> =
        rpc("leave_vibe_queue", JSONObject()).mapCatching {
            if (it.isBlank()) JSONObject().put("ok", true) else JSONObject(it)
        }

    suspend fun endVibeSession(sessionId: String, reason: String = "ended"): Result<JSONObject> = rpc(
        "end_vibe_session",
        JSONObject().put("p_session_id", sessionId).put("p_reason", reason),
    ).mapCatching {
        if (it.isBlank()) JSONObject().put("ok", true) else JSONObject(it)
    }

    suspend fun reportVibeSession(sessionId: String, reason: String = "inappropriate"): Result<JSONObject> = rpc(
        "report_vibe_session",
        JSONObject().put("p_session_id", sessionId).put("p_reason", reason),
    ).mapCatching {
        if (it.isBlank()) JSONObject().put("ok", true) else JSONObject(it)
    }

    suspend fun sendVibeMessage(sessionId: String, body: String): Result<JSONObject> = rpc(
        "send_vibe_message",
        JSONObject().put("p_session_id", sessionId).put("p_body", body),
    ).mapCatching {
        if (it.isBlank()) JSONObject().put("ok", true) else JSONObject(it)
    }

    suspend fun uploadMediaUri(
        context: Context,
        folder: String,
        uriString: String,
        isVideo: Boolean,
        uploadLabel: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        if (uriString.startsWith("http://") || uriString.startsWith("https://")) return@withContext uriString
        val uploadId = "${folder}_${System.currentTimeMillis()}_${uriString.hashCode()}"
        val label = uploadLabel ?: when (folder) {
            "reels" -> "Uploading reel..."
            "stories" -> "Uploading story..."
            "squads" -> if (isVideo) "Uploading squad video..." else "Uploading squad media..."
            "chat" -> if (isVideo) "Sending video..." else "Sending photo..."
            else -> if (isVideo) "Uploading video..." else "Uploading media..."
        }
        com.kruz.app.push.KruzLiveCapsuleHelper.updateUploadProgress(context, uploadId, label, 5)
        var uploadedUrl: String? = null
        try {
            uploadedUrl = runCatching {
                val uri = android.net.Uri.parse(uriString)
                val rawMime = context.contentResolver.getType(uri)
                    ?: when {
                        uriString.lowercase().endsWith(".webm") -> if (isVideo) "video/webm" else "image/webp"
                        uriString.lowercase().endsWith(".mov") -> "video/quicktime"
                        uriString.lowercase().endsWith(".png") -> "image/png"
                        uriString.lowercase().endsWith(".webp") -> "image/webp"
                        isVideo -> "video/mp4"
                        else -> "image/jpeg"
                    }
                val mime = rawMime.substringBefore(';').trim().lowercase()
                val ext = when {
                    mime.contains("webm") -> "webm"
                    mime.contains("quicktime") -> "mov"
                    mime.contains("mp4") -> "mp4"
                    mime.contains("png") -> "png"
                    mime.contains("webp") -> "webp"
                    isVideo -> "mp4"
                    else -> "jpg"
                }
                val isFileUri = uri.scheme.equals("file", ignoreCase = true) || uriString.startsWith("/")
                val localFile = if (isFileUri) {
                    val fPath = if (uri.scheme.equals("file", ignoreCase = true)) uri.path else uriString
                    fPath?.let { java.io.File(it) }?.takeIf { it.exists() && it.length() > 0L }
                } else null
                val contentLength = localFile?.length() ?: runCatching {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c ->
                        if (c.moveToFirst()) c.getLong(0) else -1L
                    } ?: -1L
                }.getOrDefault(-1L)
                uploadMediaStream(
                    folder = folder,
                    fileName = "media.$ext",
                    contentType = mime,
                    contentLength = contentLength,
                    onProgress = { pct ->
                        com.kruz.app.push.KruzLiveCapsuleHelper.updateUploadProgress(context, uploadId, label, pct)
                    },
                ) {
                    localFile?.inputStream() ?: context.contentResolver.openInputStream(uri)
                }
            }.getOrNull()
            uploadedUrl
        } finally {
            com.kruz.app.push.KruzLiveCapsuleHelper.finishUpload(
                context = context,
                uploadId = uploadId,
                title = if (uploadedUrl != null) "Upload complete" else "Upload cancelled",
                success = uploadedUrl != null,
            )
        }
    }

    suspend fun fetchSpaces(limit: Int = 40): JSONArray =
        fetchTable(
            "audio_spaces",
            "select=*,host:profiles!audio_spaces_host_id_fkey(*)&order=started_at.desc&limit=$limit",
        )

    suspend fun fetchMySpaceReminderIds(): Set<String> = withContext(Dispatchers.IO) {
        val uid = currentUserId ?: return@withContext emptySet()
        val arr = fetchTable("space_reminders", "select=space_id&user_id=eq.$uid")
        buildSet {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.optString("space_id")?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
    }

    suspend fun createSpace(
        title: String,
        topic: String,
        campus: String,
        scheduledForIso: String?,
        recordSpace: Boolean,
        postBody: String?,
    ): Result<JSONObject> {
        val payload = JSONObject()
            .put("p_title", title)
            .put("p_topic", topic)
            .put("p_campus", campus)
            .put("p_scheduled_for", scheduledForIso ?: JSONObject.NULL)
            .put("p_record_space", recordSpace)
            .put("p_post_body", postBody ?: JSONObject.NULL)
        return rpc("create_space", payload).mapCatching { JSONObject(it) }
    }

    suspend fun startScheduledSpace(spaceId: String): Result<JSONObject> =
        rpc("start_scheduled_space", JSONObject().put("p_space_id", spaceId)).mapCatching { JSONObject(it) }

    suspend fun endSpace(spaceId: String): Result<JSONObject> =
        rpc("end_space", JSONObject().put("p_space_id", spaceId)).mapCatching { JSONObject(it) }

    suspend fun joinSpace(spaceId: String): Result<JSONObject> =
        rpc("join_space", JSONObject().put("p_space_id", spaceId)).mapCatching { JSONObject(it) }

    suspend fun leaveSpace(spaceId: String): Result<JSONObject> =
        rpc("leave_space", JSONObject().put("p_space_id", spaceId)).mapCatching { JSONObject(it) }

    suspend fun toggleSpaceReminder(spaceId: String): Result<JSONObject> =
        rpc("toggle_space_reminder", JSONObject().put("p_space_id", spaceId)).mapCatching { JSONObject(it) }

    suspend fun getSpaceRoomState(spaceId: String): Result<JSONObject> =
        rpc("get_space_room_state", JSONObject().put("p_space_id", spaceId)).mapCatching { JSONObject(it) }

    suspend fun setSpaceMute(spaceId: String, muted: Boolean, targetUserId: String? = null): Result<JSONObject> =
        rpc(
            "set_space_mute",
            JSONObject()
                .put("p_space_id", spaceId)
                .put("p_muted", muted)
                .apply { if (!targetUserId.isNullOrBlank()) put("p_target_user_id", targetUserId) },
        ).mapCatching { JSONObject(it) }

    suspend fun toggleSpaceHand(spaceId: String, raised: Boolean): Result<JSONObject> =
        rpc("toggle_space_hand", JSONObject().put("p_space_id", spaceId).put("p_raised", raised)).mapCatching { JSONObject(it) }

    suspend fun moderateSpaceParticipant(spaceId: String, targetUserId: String?, action: String): Result<JSONObject> =
        rpc(
            "moderate_space_participant",
            JSONObject()
                .put("p_space_id", spaceId)
                .put("p_target_user_id", targetUserId ?: JSONObject.NULL)
                .put("p_action", action),
        ).mapCatching { JSONObject(it) }

    suspend fun sendSpaceMessage(spaceId: String, body: String): Result<JSONObject> =
        rpc("send_space_message", JSONObject().put("p_space_id", spaceId).put("p_body", body)).mapCatching { JSONObject(it) }

    suspend fun sendSpaceReaction(spaceId: String, emoji: String): Result<JSONObject> =
        rpc("send_space_reaction", JSONObject().put("p_space_id", spaceId).put("p_emoji", emoji)).mapCatching { JSONObject(it) }

    suspend fun saveSpaceRecording(spaceId: String, audioUrl: String, durationSec: Int?): Result<JSONObject> =
        rpc(
            "save_space_recording",
            JSONObject()
                .put("p_space_id", spaceId)
                .put("p_audio_url", audioUrl)
                .apply { if (durationSec != null && durationSec >= 0) put("p_duration_sec", durationSec) },
        ).mapCatching { JSONObject(it) }

    suspend fun getPostMarketActivity(postId: String): Result<JSONObject> =
        rpc("get_post_market_activity", JSONObject().put("p_post_id", postId)).mapCatching { JSONObject(it) }

    // ─── Paystack Payments, Monetization & Creator Payouts (via Railway API) ──
    private const val RAILWAY_API_URL = "https://kruz-production.up.railway.app"

    private suspend fun railwayRequest(
        method: String,
        path: String,
        body: JSONObject? = null,
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        val token = accessToken ?: return@withContext Result.failure(IllegalStateException("Sign in required"))
        try {
            val reqBody = when {
                body != null -> body.toString().toRequestBody(JSON_MEDIA_TYPE)
                method.equals("POST", true) || method.equals("PUT", true) || method.equals("PATCH", true) ->
                    "".toRequestBody(JSON_MEDIA_TYPE)
                else -> null
            }
            val req = Request.Builder()
                .url("$RAILWAY_API_URL$path")
                .method(method, reqBody)
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
                if (!resp.isSuccessful || !json.optBoolean("ok", true)) {
                    return@withContext Result.failure(
                        IllegalStateException(
                            com.kruz.app.util.KruzErrorFormatter.friendly(
                                json.optString("error"),
                                "Something went wrong. Please try again.",
                            ),
                        ),
                    )
                }
                Result.success(json)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchMonetizationStatus(): Result<JSONObject> =
        rpc("get_my_monetization_status", JSONObject()).mapCatching { JSONObject(it) }

    suspend fun enrollCreatorProgram(program: String): Result<JSONObject> =
        railwayRequest("POST", "/v1/monetization/enroll", JSONObject().put("program", program))

    suspend fun initializePaystackCheckout(
        kind: String,
        billingCycle: String = "monthly",
        verificationRequestId: String? = null,
        amountKobo: Long? = null,
        recipientId: String? = null,
    ): Result<JSONObject> {
        val payload = JSONObject()
            .put("kind", kind)
            .put("billingCycle", billingCycle)
            .put("source", "android")
            .put("callbackUrl", "kruz://payment/callback")
        if (!verificationRequestId.isNullOrBlank()) payload.put("verificationRequestId", verificationRequestId)
        if (amountKobo != null && amountKobo > 0L) payload.put("amountKobo", amountKobo)
        if (!recipientId.isNullOrBlank()) payload.put("recipientId", recipientId)
        return railwayRequest("POST", "/v1/payments/paystack/initialize", payload)
    }

    suspend fun verifyPaystackPayment(reference: String): Result<JSONObject> =
        railwayRequest("GET", "/v1/payments/paystack/verify?reference=${java.net.URLEncoder.encode(reference, "UTF-8")}")

    suspend fun sendTestPushNotification(): Result<JSONObject> =
        railwayRequest("POST", "/v1/push/test", JSONObject())

    suspend fun listNigerianBanks(): Result<org.json.JSONArray> =
        railwayRequest("GET", "/v1/payouts/banks").mapCatching { it.optJSONArray("data") ?: org.json.JSONArray() }

    suspend fun resolveBankAccount(accountNumber: String, bankCode: String): Result<String> =
        railwayRequest(
            "POST",
            "/v1/payouts/resolve-account",
            JSONObject().put("accountNumber", accountNumber).put("bankCode", bankCode),
        ).mapCatching { it.optJSONObject("data")?.optString("account_name").orEmpty() }

    suspend fun saveBankAccount(bankCode: String, bankName: String, accountNumber: String): Result<JSONObject> =
        railwayRequest(
            "POST",
            "/v1/payouts/bank-account",
            JSONObject().put("bankCode", bankCode).put("bankName", bankName).put("accountNumber", accountNumber),
        )

    suspend fun submitWithdrawal(payoutAccountId: String, amountKobo: Long): Result<JSONObject> =
        railwayRequest(
            "POST",
            "/v1/payouts/withdraw",
            JSONObject().put("payoutAccountId", payoutAccountId).put("amountKobo", amountKobo),
        )

    suspend fun initializeWalletDeposit(amountKobo: Long): Result<JSONObject> =
        railwayRequest(
            "POST",
            "/v1/wallet/deposit/initialize",
            JSONObject().put("amountKobo", amountKobo).put("source", "android").put("callbackUrl", "kruz://payment/callback"),
        )

    suspend fun chargeWalletDeposit(amountKobo: Long, channel: String, ussdType: String? = null): Result<JSONObject> {
        val body = JSONObject()
            .put("amountKobo", amountKobo)
            .put("channel", channel)
            .put("source", "android")
        if (!ussdType.isNullOrBlank()) body.put("ussdType", ussdType)
        return railwayRequest("POST", "/v1/wallet/deposit/charge", body)
    }

    suspend fun startDirectCharge(
        kind: String,
        channel: String,
        billingCycle: String = "monthly",
        amountKobo: Long? = null,
        recipientId: String? = null,
        verificationRequestId: String? = null,
        ussdType: String? = null,
    ): Result<JSONObject> {
        val body = JSONObject()
            .put("kind", kind)
            .put("channel", channel)
            .put("billingCycle", billingCycle)
            .put("source", "android")
        if (amountKobo != null && amountKobo > 0L) body.put("amountKobo", amountKobo)
        if (!recipientId.isNullOrBlank()) body.put("recipientId", recipientId)
        if (!verificationRequestId.isNullOrBlank()) body.put("verificationRequestId", verificationRequestId)
        if (!ussdType.isNullOrBlank()) body.put("ussdType", ussdType)
        return railwayRequest("POST", "/v1/payments/direct-charge", body)
    }

    suspend fun requestVirtualAccount(firstName: String, lastName: String, phone: String): Result<JSONObject> =
        railwayRequest(
            "POST",
            "/v1/wallet/virtual-account/request",
            JSONObject().put("firstName", firstName).put("lastName", lastName).put("phone", phone),
        )

    suspend fun setWalletPin(pin: String, currentPin: String? = null): Result<JSONObject> =
        rpc("set_wallet_pin", JSONObject().put("p_pin", pin).put("p_current_pin", currentPin ?: JSONObject.NULL)).mapCatching { JSONObject(it) }

    suspend fun sendWalletP2P(recipientHandle: String, amountKobo: Long, note: String, pin: String, conversationId: String? = null): Result<JSONObject> =
        rpc(
            "send_wallet_p2p",
            JSONObject()
                .put("p_recipient_handle", recipientHandle)
                .put("p_amount_kobo", amountKobo)
                .put("p_note", note)
                .put("p_pin", pin)
                .put("p_conversation_id", conversationId ?: JSONObject.NULL),
        ).mapCatching { JSONObject(it) }

    suspend fun tipCreatorFromWallet(creatorId: String, amountKobo: Long, note: String, postId: String? = null, pin: String): Result<JSONObject> =
        rpc(
            "tip_creator_from_wallet",
            JSONObject()
                .put("p_creator_id", creatorId)
                .put("p_amount_kobo", amountKobo)
                .put("p_note", note)
                .put("p_post_id", postId ?: JSONObject.NULL)
                .put("p_pin", pin),
        ).mapCatching { JSONObject(it) }

    suspend fun getCreatorMonetizationPublic(handle: String): Result<JSONObject> =
        rpc("get_creator_monetization_public", JSONObject().put("p_handle", handle))
            .mapCatching { JSONObject(it) }
            .onSuccess { obj -> KruzFastCache.putMonetization(handle, obj) }

    suspend fun upsertMyCreatorSubPlan(enabled: Boolean, title: String, description: String, monthlyPriceKobo: Long, perks: List<String>): Result<JSONObject> =
        rpc(
            "upsert_my_creator_subscription_plan",
            JSONObject()
                .put("p_enabled", enabled)
                .put("p_title", title)
                .put("p_description", description)
                .put("p_monthly_price_kobo", monthlyPriceKobo)
                .put("p_perks", org.json.JSONArray(perks)),
        ).mapCatching { JSONObject(it) }

    suspend fun subscribeToCreatorFromWallet(creatorId: String, pin: String): Result<JSONObject> =
        rpc("subscribe_to_creator_from_wallet", JSONObject().put("p_creator_id", creatorId).put("p_pin", pin)).mapCatching { JSONObject(it) }

    suspend fun listMyCreatorSubscribers(): Result<org.json.JSONArray> =
        rpc("list_my_creator_subscribers", JSONObject()).mapCatching { org.json.JSONArray(it) }

    suspend fun payKruzPremiumFromWallet(planId: String, billingCycle: String, pin: String): Result<JSONObject> =
        rpc(
            "pay_kruz_premium_from_wallet",
            JSONObject().put("p_plan_id", planId).put("p_billing_cycle", billingCycle).put("p_pin", pin),
        ).mapCatching { JSONObject(it) }

    private fun isNetworkError(e: Throwable): Boolean =
        e is java.net.UnknownHostException ||
            e is java.net.SocketTimeoutException ||
            e is java.net.ConnectException ||
            e is javax.net.ssl.SSLException ||
            e is java.io.IOException ||
            (e.message?.contains("Unable to resolve host", ignoreCase = true) == true)

    fun toFriendlyErrorMessage(e: Throwable, fallback: String = "Something went wrong. Please try again."): String =
        com.kruz.app.util.KruzErrorFormatter.friendly(e, fallback)

    private fun parseErrorMessage(raw: String, fallback: String): String =
        runCatching {
            val obj = JSONObject(raw)
            val extracted = obj.optString("msg")
                .ifBlank { obj.optString("error_description") }
                .ifBlank { obj.optString("error") }
                .ifBlank { obj.optString("message") }
            com.kruz.app.util.KruzErrorFormatter.friendly(extracted, fallback)
        }.getOrDefault(fallback)

    private fun requestRailwayRaw(
        method: String,
        path: String,
        jsonBody: String?,
        bearerToken: String?,
    ): Pair<Int, String> {
        val reqBody = when {
            jsonBody != null -> jsonBody.toRequestBody(JSON_MEDIA_TYPE)
            method.equals("POST", true) || method.equals("PUT", true) || method.equals("PATCH", true) ->
                "".toRequestBody(JSON_MEDIA_TYPE)
            else -> null
        }
        val builder = Request.Builder()
            .url("$RAILWAY_API_URL$path")
            .method(method, reqBody)
            .header("Content-Type", "application/json")
        if (!bearerToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        httpClient.newCall(builder.build()).execute().use { resp ->
            return resp.code to resp.body?.string().orEmpty()
        }
    }

    private fun tryRefreshSessionBlocking(): Boolean = synchronized(refreshLock) {
        val ctx = appContextRef ?: return@synchronized false
        val rt = refreshToken ?: return@synchronized false
        val payload = JSONObject().put("refresh_token", rt).toString()
        val req = Request.Builder()
            .url("$SUPABASE_URL/auth/v1/token?grant_type=refresh_token")
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("apikey", PUBLISHABLE_KEY)
            .header("Content-Type", "application/json")
            .build()
        return@synchronized try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val text = resp.body?.string().orEmpty()
                    val json = JSONObject(text)
                    saveSession(ctx, json)
                    upsertSavedAccount(ctx)
                    isSignedIn
                } else false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun request(
        method: String,
        urlString: String,
        jsonBody: String?,
        bearerToken: String?,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Pair<Int, String> {
        var lastError: Exception? = null
        var activeBearer = bearerToken
        val maxAttempts = 2
        for (attempt in 1..maxAttempts) {
            val reqBody = when {
                jsonBody != null -> jsonBody.toRequestBody(JSON_MEDIA_TYPE)
                method.equals("POST", true) || method.equals("PUT", true) || method.equals("PATCH", true) ->
                    "".toRequestBody(JSON_MEDIA_TYPE)
                else -> null
            }
            val builder = Request.Builder()
                .url(urlString)
                .method(method, reqBody)
                .header("apikey", PUBLISHABLE_KEY)
                .header("Authorization", "Bearer ${activeBearer ?: PUBLISHABLE_KEY}")
                .header("Content-Type", "application/json")
            extraHeaders.forEach { (k, v) -> builder.header(k, v) }
            try {
                var retryAfterRefresh = false
                val resultPair = httpClient.newCall(builder.build()).execute().use { resp ->
                    val code = resp.code
                    val text = resp.body?.string().orEmpty()
                    if (
                        code == 401 &&
                        attempt == 1 &&
                        !activeBearer.isNullOrBlank() &&
                        activeBearer != PUBLISHABLE_KEY &&
                        !urlString.contains("/auth/v1/")
                    ) {
                        if (tryRefreshSessionBlocking()) {
                            activeBearer = accessToken
                            retryAfterRefresh = true
                            return@use null
                        }
                    }
                    code to text
                }
                if (retryAfterRefresh) continue
                if (resultPair != null) return resultPair
            } catch (e: Exception) {
                lastError = e
                if (attempt < maxAttempts && isNetworkError(e)) {
                    runCatching { Thread.sleep(350L) }
                    continue
                }
                throw e
            }
        }
        throw lastError ?: java.io.IOException("Network request failed")
    }

    // ─── v101: Live in a Space presence on Profile ──────────────────────────
    suspend fun getUserActiveSpace(userId: String): JSONObject? = withContext(Dispatchers.IO) {
        if (userId.isBlank()) return@withContext null
        runCatching {
            val res = rpc("get_user_active_space", JSONObject().put("p_user_id", userId))
            val txt = res.getOrNull()?.trim().orEmpty()
            if (txt.isBlank() || txt == "null") null else JSONObject(txt)
        }.getOrNull()
    }

    // ─── v102: Campus Spark (low-key opt-in 18+ dating) & Secret Crush ──────
    suspend fun upsertDatingProfile(
        enabled: Boolean,
        intent: String,
        gender: String,
        interestedIn: String,
        campusOnly: Boolean,
        hideFollowing: Boolean,
        bioSpark: String,
    ): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_enabled", enabled)
                .put("p_intent", intent)
                .put("p_gender", gender)
                .put("p_interested_in", interestedIn)
                .put("p_campus_only", campusOnly)
                .put("p_hide_following", hideFollowing)
                .put("p_bio_spark", bioSpark)
            JSONObject(rpc("upsert_dating_profile", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun getSparkDeck(limit: Int = 20): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val res = rpc("get_spark_deck", JSONObject().put("p_limit", limit))
            JSONObject(res.getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun submitSparkAction(targetId: String, action: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("p_target_id", targetId).put("p_action", action)
            JSONObject(rpc("submit_spark_action", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun getSecretCrushStatus(targetId: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(rpc("get_secret_crush_status", JSONObject().put("p_target_id", targetId)).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun listSparkMatches(): JSONArray = withContext(Dispatchers.IO) {
        runCatching {
            JSONArray(rpc("list_spark_matches", JSONObject()).getOrNull().orEmpty().ifBlank { "[]" })
        }.getOrDefault(JSONArray())
    }

    // ─── v103: Real-time Multiplayer Games ──────────────────────────────────
    suspend fun createGameSession(
        gameType: String,
        guestId: String? = null,
        conversationId: String? = null,
        timeControlSec: Int = 300,
        initialBoard: JSONObject = JSONObject(),
    ): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_game_type", gameType)
                .put("p_time_control_sec", timeControlSec)
                .put("p_initial_board", initialBoard)
            if (!guestId.isNullOrBlank()) body.put("p_guest_id", guestId)
            if (!conversationId.isNullOrBlank()) body.put("p_conversation_id", conversationId)
            JSONObject(rpc("create_game_session", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun acceptGameSession(sessionId: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(rpc("accept_game_session", JSONObject().put("p_session_id", sessionId)).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun submitGameMove(
        sessionId: String,
        moveJson: JSONObject,
        nextBoard: JSONObject,
        nextTurnUserId: String?,
        winnerId: String?,
        resultReason: String?,
        isDraw: Boolean,
    ): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_session_id", sessionId)
                .put("p_move_json", moveJson)
                .put("p_next_board", nextBoard)
                .put("p_is_draw", isDraw)
            if (!nextTurnUserId.isNullOrBlank()) body.put("p_next_turn_user_id", nextTurnUserId)
            if (!winnerId.isNullOrBlank()) body.put("p_winner_id", winnerId)
            if (!resultReason.isNullOrBlank()) body.put("p_result_reason", resultReason)
            JSONObject(rpc("submit_game_move", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun resignGameSession(sessionId: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(rpc("resign_game_session", JSONObject().put("p_session_id", sessionId)).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun listMyGames(limit: Int = 30): JSONArray = withContext(Dispatchers.IO) {
        runCatching { JSONArray(rpc("list_my_games", JSONObject().put("p_limit", limit)).getOrNull().orEmpty().ifBlank { "[]" }) }
            .getOrDefault(JSONArray())
    }

    suspend fun listOpenCampusGames(gameType: String? = null, campus: String? = null): JSONArray = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
            if (!gameType.isNullOrBlank()) body.put("p_game_type", gameType)
            if (!campus.isNullOrBlank() && campus != "ALL") body.put("p_campus", campus)
            JSONArray(rpc("list_open_campus_games", body).getOrNull().orEmpty().ifBlank { "[]" })
        }.getOrDefault(JSONArray())
    }

    suspend fun listLiveCampusGames(gameType: String? = null, campus: String? = null): JSONArray = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
            if (!gameType.isNullOrBlank()) body.put("p_game_type", gameType)
            if (!campus.isNullOrBlank() && campus != "ALL") body.put("p_campus", campus)
            JSONArray(rpc("list_live_campus_games", body).getOrNull().orEmpty().ifBlank { "[]" })
        }.getOrDefault(JSONArray())
    }

    suspend fun listGameLeaderboard(
        gameType: String = "all",
        campus: String? = null,
        limit: Int = 50,
    ): JSONArray = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_game_type", gameType.ifBlank { "all" })
                .put("p_limit", limit)
            if (!campus.isNullOrBlank() && campus != "ALL") body.put("p_campus", campus)
            JSONArray(rpc("list_game_leaderboard", body).getOrNull().orEmpty().ifBlank { "[]" })
        }.getOrDefault(JSONArray())
    }

    suspend fun getMyGameStats(): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val raw = rpc("get_my_game_stats", JSONObject()).getOrNull().orEmpty()
            if (raw.isBlank()) null else JSONObject(raw)
        }.getOrNull()
    }

    suspend fun fetchGameSessionDetail(sessionId: String): JSONObject? = withContext(Dispatchers.IO) {
        if (sessionId.isBlank()) return@withContext null
        runCatching {
            val raw = rpc("get_game_session_detail", JSONObject().put("p_session_id", sessionId)).getOrNull().orEmpty()
            if (raw.isNotBlank() && raw != "null") JSONObject(raw) else null
        }.getOrNull() ?: fetchGameSession(sessionId)
    }

    // ─── v104: Stories+ Interactive Stickers, Highlights & Close Friends ────
    suspend fun submitStoryStickerResponse(storyId: String, stickerId: String, responseJson: JSONObject): JSONObject? =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("p_story_id", storyId)
                    .put("p_sticker_id", stickerId)
                    .put("p_response_json", responseJson)
                JSONObject(rpc("submit_story_sticker_response", body).getOrNull().orEmpty().ifBlank { "{}" })
            }.getOrNull()
        }

    suspend fun listProfileHighlights(userId: String): JSONArray = withContext(Dispatchers.IO) {
        runCatching { JSONArray(rpc("list_profile_highlights", JSONObject().put("p_user_id", userId)).getOrNull().orEmpty().ifBlank { "[]" }) }
            .getOrDefault(JSONArray())
    }

    suspend fun fetchGameSession(sessionId: String): JSONObject? = withContext(Dispatchers.IO) {
        if (sessionId.isBlank()) return@withContext null
        runCatching {
            val (code, text) = request(
                "GET",
                "$SUPABASE_URL/rest/v1/game_sessions?id=eq.$sessionId&select=*",
                null,
                accessToken,
            )
            if (code in 200..299 && text.isNotBlank()) {
                val arr = JSONArray(text)
                if (arr.length() > 0) arr.optJSONObject(0) else null
            } else null
        }.getOrNull()
    }

    suspend fun offerOrRespondDraw(sessionId: String, action: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("p_session_id", sessionId).put("p_action", action)
            JSONObject(rpc("offer_or_respond_draw", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun restartGameSession(sessionId: String, initialBoard: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_session_id", sessionId)
                .put("p_initial_board", initialBoard)
            JSONObject(rpc("restart_game_session", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun getStoryStickerSummary(storyId: String, stickerId: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("p_story_id", storyId).put("p_sticker_id", stickerId)
            JSONObject(rpc("get_story_sticker_summary", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun createOrAddStoryHighlight(
        title: String,
        storyId: String? = null,
        slideType: String = "photo",
        mediaUrl: String? = null,
        caption: String? = null,
        textOverlay: String? = null,
        bgHexStart: String? = null,
        bgHexEnd: String? = null,
        stickersJson: String = "[]",
        filterId: String? = null,
    ): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("p_title", title)
                .put("p_slide_type", slideType)
                .put("p_stickers_json", runCatching { JSONArray(stickersJson.ifBlank { "[]" }) }.getOrDefault(JSONArray()))
            if (!storyId.isNullOrBlank()) body.put("p_story_id", storyId)
            if (!mediaUrl.isNullOrBlank()) body.put("p_media_url", mediaUrl)
            if (!caption.isNullOrBlank()) body.put("p_caption", caption)
            if (!textOverlay.isNullOrBlank()) body.put("p_text_overlay", textOverlay)
            if (!bgHexStart.isNullOrBlank()) body.put("p_bg_hex_start", bgHexStart)
            if (!bgHexEnd.isNullOrBlank()) body.put("p_bg_hex_end", bgHexEnd)
            if (!filterId.isNullOrBlank()) body.put("p_filter_id", filterId)
            JSONObject(rpc("create_or_add_story_highlight", body).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun toggleCloseFriend(friendId: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(rpc("toggle_close_friend", JSONObject().put("p_friend_id", friendId)).getOrNull().orEmpty().ifBlank { "{}" })
        }.getOrNull()
    }

    suspend fun fetchConversationMessages(conversationId: String, limit: Int = 80): List<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!Regex("^[0-9a-fA-F-]{36}$").matches(conversationId)) return@runCatching emptyList()
                val arr = fetchTable(
                    "messages",
                    "select=id,conversation_id,sender_id,body,media_url,media_type,is_voice_note,voice_duration,attachment,story_reply,reply_to_id,link_preview_json,edited_at,unsent_at,status,created_at&conversation_id=eq.$conversationId&order=created_at.desc&limit=${limit.coerceIn(1, 200)}",
                )
                val out = ArrayList<JSONObject>(arr.length())
                for (i in (arr.length() - 1) downTo 0) {
                    arr.optJSONObject(i)?.let { out.add(it) }
                }
                out
            }.getOrDefault(emptyList())
        }

    suspend fun triggerDmTypingPush(conversationId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val token = accessToken?.takeIf { it.isNotBlank() } ?: return@runCatching false
            if (!Regex("^[0-9a-fA-F-]{36}$").matches(conversationId)) return@runCatching false
            val payload = JSONObject().put("conversationId", conversationId).toString()
            val req = okhttp3.Request.Builder()
                .url("$RAILWAY_API_URL/v1/chat/typing-push")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp -> resp.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun fetchPostMarketsHub(limit: Int = 40): List<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().put("p_limit", limit.coerceIn(1, 100))
            val raw = rpc("list_post_markets_hub", body).getOrNull().orEmpty().trim()
            if (raw.isBlank()) return@runCatching emptyList()
            val arr = if (raw.startsWith("[")) {
                JSONArray(raw)
            } else {
                JSONObject(raw).optJSONArray("items") ?: JSONObject(raw).optJSONArray("markets") ?: JSONArray()
            }
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(it) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseStickerJson(o: JSONObject): com.kruz.app.model.KruzStickerItem? {
        val id = optClean(o, "id") ?: optClean(o, "sticker_id") ?: return null
        val url = optClean(o, "image_url") ?: return null
        return com.kruz.app.model.KruzStickerItem(
            id = id,
            title = optClean(o, "title").orEmpty(),
            packName = optClean(o, "pack_name") ?: "My Stickers",
            imageUrl = url,
            isAnimated = o.optBoolean("is_animated", url.lowercase().contains(".gif")),
            creatorId = optClean(o, "creator_id"),
            creatorHandle = optClean(o, "creator_handle"),
            creatorName = optClean(o, "creator_name"),
            usageCount = o.optInt("usage_count", 0),
            isSaved = o.optBoolean("is_saved", false),
            isMine = o.optBoolean("is_mine", false),
        )
    }

    suspend fun listMyStickers(limit: Int = 120): Pair<List<com.kruz.app.model.KruzStickerItem>, List<com.kruz.app.model.KruzStickerItem>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val raw = rpc("list_my_stickers", JSONObject().put("p_limit", limit)).getOrNull().orEmpty().trim()
                if (raw.isBlank()) return@runCatching emptyList<com.kruz.app.model.KruzStickerItem>() to emptyList()
                val obj = JSONObject(raw)
                val myArr = obj.optJSONArray("my_stickers") ?: JSONArray()
                val discArr = obj.optJSONArray("discover_stickers") ?: JSONArray()
                val mine = buildList {
                    for (i in 0 until myArr.length()) {
                        myArr.optJSONObject(i)?.let { parseStickerJson(it)?.let(::add) }
                    }
                }
                val discover = buildList {
                    for (i in 0 until discArr.length()) {
                        discArr.optJSONObject(i)?.let { parseStickerJson(it)?.let(::add) }
                    }
                }
                mine to discover
            }.getOrDefault(emptyList<com.kruz.app.model.KruzStickerItem>() to emptyList())
        }

    suspend fun createSticker(
        imageUrl: String,
        title: String = "",
        packName: String = "My Stickers",
        isAnimated: Boolean = false,
    ): Result<com.kruz.app.model.KruzStickerItem> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("p_image_url", imageUrl)
            .put("p_title", title.trim().take(40))
            .put("p_pack_name", packName.trim().ifBlank { "My Stickers" }.take(40))
            .put("p_is_animated", isAnimated)
        rpc("create_sticker", body).mapCatching { raw ->
            parseStickerJson(JSONObject(raw)) ?: error("Invalid sticker response")
        }
    }

    suspend fun saveStickerToCollection(
        stickerId: String? = null,
        imageUrl: String? = null,
        title: String = "",
        packName: String = "Saved Stickers",
    ): Result<com.kruz.app.model.KruzStickerItem> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("p_sticker_id", stickerId?.takeIf { Regex("^[0-9a-fA-F-]{36}$").matches(it) } ?: JSONObject.NULL)
            .put("p_image_url", imageUrl?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            .put("p_title", title.trim().take(40))
            .put("p_pack_name", packName.trim().ifBlank { "Saved Stickers" }.take(40))
        rpc("save_sticker_to_collection", body).mapCatching { raw ->
            parseStickerJson(JSONObject(raw)) ?: error("Could not save sticker")
        }
    }

    suspend fun removeStickerFromCollection(
        stickerId: String,
        deleteIfOwner: Boolean = false,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("p_sticker_id", stickerId)
            .put("p_delete_if_owner", deleteIfOwner)
        rpc("remove_sticker_from_collection", body).map { Unit }
    }

    private fun parseCustomEmojiJson(r: JSONObject, fallbackSaved: Boolean = false): com.kruz.app.model.CustomEmojiItem? {
        val id = optClean(r, "id") ?: return null
        val sc = optClean(r, "shortcode") ?: return null
        val url = optClean(r, "image_url") ?: return null
        val vis = optClean(r, "visibility")
        val isPub = if (vis != null) vis.equals("public", ignoreCase = true) else r.optBoolean("is_public", true)
        val isSav = when {
            r.has("is_saved") && !r.isNull("is_saved") -> r.optBoolean("is_saved", fallbackSaved)
            r.has("saved") && !r.isNull("saved") -> r.optBoolean("saved", fallbackSaved)
            else -> fallbackSaved
        }
        return com.kruz.app.model.CustomEmojiItem(
            id = id,
            shortcode = sc,
            imageUrl = url,
            isAnimated = r.optBoolean("is_animated", false),
            isPublic = isPub,
            creatorId = optClean(r, "creator_id"),
            creatorHandle = optClean(r, "creator_handle"),
            usageCount = r.optInt("usage_count", 0),
            saved = isSav,
        )
    }

    data class CustomEmojiListResult(
        val isPremium: Boolean = false,
        val mine: List<com.kruz.app.model.CustomEmojiItem> = emptyList(),
        val saved: List<com.kruz.app.model.CustomEmojiItem> = emptyList(),
        val dmPeer: List<com.kruz.app.model.CustomEmojiItem> = emptyList(),
    )

    suspend fun listCustomEmojis(
        query: String = "",
        dmPeerUserId: String? = null,
    ): CustomEmojiListResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("p_query", if (query.trim().isEmpty()) JSONObject.NULL else query.trim())
                    .put("p_limit", 120)
                val cleanPeer = dmPeerUserId?.trim().orEmpty()
                if (cleanPeer.length == 36) {
                    payload.put("p_dm_peer_id", cleanPeer)
                } else {
                    payload.put("p_dm_peer_id", JSONObject.NULL)
                }
                val raw = rpc("list_custom_emojis", payload).getOrNull().orEmpty()
                val obj = JSONObject(raw.ifBlank { "{}" })
                fun parseArr(arr: JSONArray?): List<com.kruz.app.model.CustomEmojiItem> {
                    if (arr == null) return emptyList()
                    return buildList {
                        for (i in 0 until arr.length()) {
                            val r = arr.optJSONObject(i) ?: continue
                            parseCustomEmojiJson(r)?.let { add(it) }
                        }
                    }
                }
                CustomEmojiListResult(
                    isPremium = obj.optBoolean("is_premium", false),
                    mine = parseArr(obj.optJSONArray("mine")),
                    saved = parseArr(obj.optJSONArray("saved")),
                    dmPeer = parseArr(obj.optJSONArray("dm_peer")),
                )
            }.getOrDefault(CustomEmojiListResult())
        }

    suspend fun renameCustomEmoji(
        emojiId: String,
        newShortcode: String,
    ): Result<com.kruz.app.model.CustomEmojiItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanCode = newShortcode.trim().lowercase().replace(Regex("[^a-z0-9_]"), "").take(32)
            val payload = JSONObject()
                .put("p_emoji_id", emojiId)
                .put("p_shortcode", cleanCode)
            val raw = rpc("rename_custom_emoji", payload).getOrThrow()
            val obj = JSONObject(raw)
            val r = obj.optJSONObject("emoji") ?: obj
            parseCustomEmojiJson(r) ?: throw IllegalStateException("Could not rename emoji")
        }
    }

    suspend fun createCustomEmoji(
        shortcode: String,
        imageUrl: String,
        isAnimated: Boolean,
        isPublic: Boolean,
        format: String = if (isAnimated) "gif" else "png",
        emojiId: String = java.util.UUID.randomUUID().toString(),
    ): Result<com.kruz.app.model.CustomEmojiItem> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanCode = shortcode.trim().lowercase().replace(Regex("[^a-z0-9_]"), "").take(32)
            val cleanFmt = format.trim().lowercase().let { if (it in setOf("png", "webp", "gif")) it else if (isAnimated) "gif" else "png" }
            val payload = JSONObject()
                .put("p_id", emojiId)
                .put("p_shortcode", cleanCode)
                .put("p_image_url", imageUrl.trim())
                .put("p_format", cleanFmt)
                .put("p_is_animated", isAnimated)
                .put("p_visibility", "private")
                .put("p_community_slug", JSONObject.NULL)
            val raw = rpc("create_custom_emoji", payload).getOrThrow()
            val obj = JSONObject(raw)
            val r = obj.optJSONObject("emoji") ?: obj
            parseCustomEmojiJson(r, fallbackSaved = false)
                ?: throw IllegalStateException("Missing emoji id")
        }
    }

    suspend fun uploadAndCreateCustomEmoji(
        bytes: ByteArray,
        mimeType: String,
        shortcode: String,
        isAnimated: Boolean,
        isPublic: Boolean,
    ): Result<com.kruz.app.model.CustomEmojiItem> = withContext(Dispatchers.IO) {
        val cleanCode = shortcode.trim().lowercase().replace(Regex("[^a-z0-9_]"), "").take(32)
        if (cleanCode.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Name must be at least 2 characters."))
        }
        val emojiId = java.util.UUID.randomUUID().toString()
        val format = when {
            isAnimated || mimeType.contains("gif", ignoreCase = true) -> "gif"
            mimeType.contains("webp", ignoreCase = true) -> "webp"
            else -> "png"
        }
        val normalizedMime = when (format) {
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> "image/png"
        }
        val directUrl = runCatching {
            uploadMedia(
                folder = "custom-emojis",
                fileName = "$emojiId.$format",
                bytes = bytes,
                contentType = normalizedMime,
            )
        }.getOrNull()
        if (!directUrl.isNullOrBlank()) {
            return@withContext createCustomEmoji(
                shortcode = cleanCode,
                imageUrl = directUrl,
                isAnimated = isAnimated || format == "gif",
                isPublic = false,
                format = format,
                emojiId = emojiId,
            )
        }
        // Fallback: Railway backend handles storage upload + create_custom_emoji atomically
        runCatching {
            val token = accessToken?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Please sign in first.")
            val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
            val body = JSONObject()
                .put("dataUrl", "data:$normalizedMime;base64,$b64")
                .put("emojiId", emojiId)
                .put("shortcode", cleanCode)
                .put("contentType", normalizedMime)
                .put("isAnimated", isAnimated || format == "gif")
                .put("visibility", "private")
                .toString()
            val req = okhttp3.Request.Builder()
                .url("$RAILWAY_API_URL/v1/emojis/upload")
                .header("Authorization", "Bearer $token")
                .header("Content-Type", "application/json")
                .post(body.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val rawResp = resp.body?.string().orEmpty()
                val j = runCatching { JSONObject(rawResp) }.getOrDefault(JSONObject())
                if (!resp.isSuccessful || !j.optBoolean("ok", resp.isSuccessful)) {
                    throw IllegalStateException(j.optString("error").ifBlank { "Could not save emoji right now." })
                }
                val emojiObj = j.optJSONObject("emoji") ?: j
                parseCustomEmojiJson(emojiObj, fallbackSaved = false)
                    ?: throw IllegalStateException("Could not save emoji right now.")
            }
        }
    }

    suspend fun deleteCustomEmoji(emojiId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            rpc("delete_custom_emoji", JSONObject().put("p_emoji_id", emojiId)).isSuccess
        }.getOrDefault(false)
    }

    suspend fun toggleSaveCustomEmoji(emojiId: String): Boolean? = withContext(Dispatchers.IO) {
        runCatching {
            val raw = rpc("toggle_save_custom_emoji", JSONObject().put("p_emoji_id", emojiId)).getOrNull().orEmpty()
            JSONObject(raw.ifBlank { "{}" }).optBoolean("saved")
        }.getOrNull()
    }

    suspend fun incrementCustomEmojiUsage(emojiId: String) = withContext(Dispatchers.IO) {
        runCatching {
            rpc(
                "increment_custom_emoji_usage",
                JSONObject().put("p_emoji_ids", JSONArray().put(emojiId)),
            )
        }
    }

    suspend fun getCustomEmojisByIds(ids: List<String>): List<com.kruz.app.model.CustomEmojiItem> =
        withContext(Dispatchers.IO) {
            if (ids.isEmpty()) return@withContext emptyList()
            runCatching {
                val arrIn = JSONArray()
                ids.distinct().take(60).forEach { arrIn.put(it) }
                val raw = rpc("get_custom_emojis_by_ids", JSONObject().put("p_ids", arrIn)).getOrNull().orEmpty().trim()
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val r = arr.optJSONObject(i) ?: continue
                        parseCustomEmojiJson(r)?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun uploadCustomEmojiBytes(bytes: ByteArray, mimeType: String, filename: String): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                uploadMedia(
                    folder = "custom-emojis",
                    fileName = filename,
                    bytes = bytes,
                    contentType = mimeType,
                )
            }.getOrNull()
        }

    suspend fun fetchGifCategories(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = okhttp3.Request.Builder().url("$RAILWAY_API_URL/v1/gifs/categories").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val j = JSONObject(resp.body?.string().orEmpty())
                val arr = j.optJSONArray("categories") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val c = arr.optJSONObject(i) ?: continue
                        val id = c.optString("id")
                        val label = c.optString("label").ifBlank { id }
                        if (id.isNotBlank()) add(id to label)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun fetchGifAutocomplete(query: String): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.length < 2) return@withContext emptyList()
        runCatching {
            val url = "$RAILWAY_API_URL/v1/gifs/autocomplete?q=${java.net.URLEncoder.encode(q, "UTF-8")}"
            val req = okhttp3.Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val j = JSONObject(resp.body?.string().orEmpty())
                val arr = j.optJSONArray("terms") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseGifPage(rawBody: String): com.kruz.app.model.KruzGifPage {
        val j = runCatching { JSONObject(rawBody) }.getOrNull() ?: return com.kruz.app.model.KruzGifPage()
        val arr = j.optJSONArray("items") ?: j.optJSONArray("results") ?: j.optJSONArray("gifs")
            ?: return com.kruz.app.model.KruzGifPage(
                provider = j.optString("provider").ifBlank { "kruz" },
                needsGiphyKey = j.optBoolean("needsGiphyKey", false),
            )
        val provider = j.optString("provider").ifBlank { "kruz" }
        val items = buildList {
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val gUrl = g.optString("url").takeIf { it.isNotBlank() } ?: continue
                add(
                    com.kruz.app.model.KruzGifItem(
                        id = g.optString("id").ifBlank { gUrl },
                        title = g.optString("title").ifBlank { "GIF" },
                        url = gUrl,
                        previewUrl = g.optString("previewUrl").ifBlank { g.optString("preview_url").ifBlank { gUrl } },
                        width = g.optInt("width", 320),
                        height = g.optInt("height", 240),
                        provider = g.optString("provider").ifBlank { provider },
                    ),
                )
            }
        }
        return com.kruz.app.model.KruzGifPage(
            items = items,
            nextPos = j.optString("nextPos").orEmpty(),
            provider = provider,
            needsGiphyKey = j.optBoolean("needsGiphyKey", false),
        )
    }

    suspend fun fetchGifsPage(
        query: String = "",
        category: String = "trending",
        limit: Int = 28,
        pos: String = "",
    ): com.kruz.app.model.KruzGifPage = withContext(Dispatchers.IO) {
        runCatching {
            val q = query.trim()
            val encPos = if (pos.isNotBlank()) "&pos=${java.net.URLEncoder.encode(pos, "UTF-8")}" else ""
            val url = if (q.isNotBlank()) {
                "$RAILWAY_API_URL/v1/gifs/search?q=${java.net.URLEncoder.encode(q, "UTF-8")}&limit=$limit$encPos"
            } else {
                "$RAILWAY_API_URL/v1/gifs/trending?category=${java.net.URLEncoder.encode(category, "UTF-8")}&limit=$limit$encPos"
            }
            val req = okhttp3.Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching com.kruz.app.model.KruzGifPage()
                parseGifPage(resp.body?.string().orEmpty())
            }
        }.getOrDefault(com.kruz.app.model.KruzGifPage())
    }

    suspend fun fetchGiphyEmojis(
        query: String = "",
        limit: Int = 28,
        pos: String = "",
    ): com.kruz.app.model.KruzGifPage = withContext(Dispatchers.IO) {
        runCatching {
            val encQ = java.net.URLEncoder.encode(query.trim(), "UTF-8")
            val encPos = if (pos.isNotBlank()) "&pos=${java.net.URLEncoder.encode(pos, "UTF-8")}" else ""
            val url = "$RAILWAY_API_URL/v1/gifs/emoji?q=$encQ&limit=$limit$encPos"
            val req = okhttp3.Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching com.kruz.app.model.KruzGifPage()
                parseGifPage(resp.body?.string().orEmpty())
            }
        }.getOrDefault(com.kruz.app.model.KruzGifPage())
    }

    suspend fun fetchGifs(query: String = "", category: String = "trending", limit: Int = 30): List<com.kruz.app.model.KruzGifItem> =
        fetchGifsPage(query = query, category = category, limit = limit, pos = "").items

    // ─── v110 Per-User Search History ─────────────────────────────────────────
    suspend fun fetchSearchHistory(scope: String = "global", limit: Int = 20): List<com.kruz.app.model.UserSearchHistoryItem> =
        withContext(Dispatchers.IO) {
            if (!isSignedIn) return@withContext emptyList()
            runCatching {
                val raw = rpc(
                    "get_user_search_history",
                    JSONObject().put("p_scope", scope).put("p_limit", limit),
                ).getOrNull().orEmpty().trim()
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONArray()
                buildList {
                    for (i in 0 until arr.length()) {
                        val r = arr.optJSONObject(i) ?: continue
                        val id = optClean(r, "id") ?: continue
                        val q = optClean(r, "query") ?: continue
                        add(
                            com.kruz.app.model.UserSearchHistoryItem(
                                id = id,
                                scope = optClean(r, "scope") ?: scope,
                                query = q,
                                resultType = optClean(r, "result_type") ?: "query",
                                targetHandle = optClean(r, "target_handle"),
                                targetLabel = optClean(r, "target_label"),
                                targetAvatarUrl = optClean(r, "target_avatar_url"),
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

    suspend fun recordSearchHistory(
        query: String,
        scope: String = "global",
        resultType: String = "query",
        targetHandle: String? = null,
        targetLabel: String? = null,
        targetAvatarUrl: String? = null,
    ): com.kruz.app.model.UserSearchHistoryItem? = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (!isSignedIn || clean.isEmpty()) return@withContext null
        runCatching {
            val payload = JSONObject()
                .put("p_query", clean)
                .put("p_scope", scope)
                .put("p_result_type", resultType)
                .put("p_target_handle", targetHandle?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                .put("p_target_label", targetLabel?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
                .put("p_target_avatar_url", targetAvatarUrl?.takeIf { it.isNotBlank() } ?: JSONObject.NULL)
            val raw = rpc("record_user_search", payload).getOrNull().orEmpty().trim()
            if (!raw.startsWith("{")) return@runCatching null
            val r = JSONObject(raw)
            val id = optClean(r, "id") ?: return@runCatching null
            com.kruz.app.model.UserSearchHistoryItem(
                id = id,
                scope = optClean(r, "scope") ?: scope,
                query = optClean(r, "query") ?: clean,
                resultType = optClean(r, "result_type") ?: resultType,
                targetHandle = optClean(r, "target_handle"),
                targetLabel = optClean(r, "target_label"),
                targetAvatarUrl = optClean(r, "target_avatar_url"),
            )
        }.getOrNull()
    }

    suspend fun deleteSearchHistoryItem(id: String): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn || id.isBlank()) return@withContext false
        runCatching {
            rpc("delete_user_search_item", JSONObject().put("p_id", id)).isSuccess
        }.getOrDefault(false)
    }

    suspend fun clearSearchHistory(scope: String = "global"): Boolean = withContext(Dispatchers.IO) {
        if (!isSignedIn) return@withContext false
        runCatching {
            rpc("clear_user_search_history", JSONObject().put("p_scope", scope)).isSuccess
        }.getOrDefault(false)
    }
}
