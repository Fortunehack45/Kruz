package com.kruz.app.push

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.kruz.app.MainActivity
import com.kruz.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Native Android Notification Channel, Avatar Badging & Rich Notification Helper for Kruz.
 * Supports MessagingStyle DMs/group chats with inline Reply/Read/Mute, social inline actions,
 * silent high-importance call channel (ringtone owned by KruzIncomingCallService), and deduping.
 */
object KruzNotificationHelper {
    const val LEGACY_CHANNEL_CALLS = "kruz_calls"
    const val LEGACY_CHANNEL_CALLS_V2 = "kruz_calls_v2"
    const val LEGACY_CHANNEL_CALLS_V3 = "kruz_calls_v3"
    const val CHANNEL_CALLS = "kruz_calls_v4"
    const val CHANNEL_CALLS_FGS = "kruz_calls_v4_fgs"
    const val CHANNEL_MESSAGES = "kruz_messages"
    const val CHANNEL_SOCIAL = "kruz_social_v2"
    const val CHANNEL_ACCOUNT = "kruz_account"

    const val EXTRA_NOTIF_KIND = "kruz_notif_kind"
    const val EXTRA_TARGET_TAB = "kruz_target_tab"
    const val EXTRA_TARGET_POST_ID = "kruz_target_post_id"
    const val EXTRA_TARGET_CONV_ID = "kruz_target_conv_id"
    const val EXTRA_TARGET_COMMUNITY_SLUG = "kruz_target_comm_slug"
    const val EXTRA_ACTOR_HANDLE = "kruz_actor_handle"

    const val EXTRA_NOTIFICATION_ID = "kruz_notification_id"
    const val EXTRA_CALL_ID = "kruz_call_id"
    const val EXTRA_CALL_TYPE = "kruz_call_type"
    const val EXTRA_CALL_MODE = "kruz_call_mode"
    const val EXTRA_CALL_INVITE_CODE = "kruz_call_invite_code"
    const val EXTRA_CALLER_NAME = "kruz_caller_name"
    const val EXTRA_CALLER_AVATAR_URL = "kruz_caller_avatar_url"
    const val EXTRA_GROUP_NAME = "kruz_group_name"
    const val EXTRA_GROUP_AVATAR_URL = "kruz_group_avatar_url"
    const val EXTRA_PARTICIPANT_AVATARS = "kruz_participant_avatars"
    const val EXTRA_TARGET_COMMENT_ID = "kruz_target_comment_id"
    const val EXTRA_POST_KIND = "kruz_post_kind"
    const val EXTRA_TX_TYPE = "kruz_tx_type"
    const val EXTRA_RECIPIENT_USER_ID = "kruz_recipient_user_id"
    const val EXTRA_RECIPIENT_HANDLE = "kruz_recipient_handle"
    const val EXTRA_NOTIF_INT_ID = "kruz_notif_int_id"
    const val EXTRA_DRAFT_ID = "kruz_draft_id"
    const val EXTRA_DRAFT_KIND = "kruz_draft_kind"
    const val EXTRA_GAME_SESSION_ID = "kruz_game_session_id"
    const val EXTRA_GAME_TYPE = "kruz_game_type"

    const val ACTION_CALL_ACCEPT = "com.kruz.app.action.CALL_ACCEPT"
    const val ACTION_CALL_DECLINE = "com.kruz.app.action.CALL_DECLINE"
    const val ACTION_CHAT_REPLY = "com.kruz.app.action.CHAT_REPLY"
    const val ACTION_CHAT_MARK_READ = "com.kruz.app.action.CHAT_MARK_READ"
    const val ACTION_CHAT_MUTE = "com.kruz.app.action.CHAT_MUTE"
    const val ACTION_POST_LIKE = "com.kruz.app.action.POST_LIKE"
    const val ACTION_POST_COMMENT = "com.kruz.app.action.POST_COMMENT"
    const val ACTION_COMMENT_LIKE = "com.kruz.app.action.COMMENT_LIKE"
    const val ACTION_COMMENT_REPLY = "com.kruz.app.action.COMMENT_REPLY"

    const val KEY_REPLY_TEXT = "key_reply_text"
    const val KEY_COMMENT_TEXT = "key_comment_text"

    private const val DEDUP_CAPACITY = 250
    private val recentNotificationIds = LinkedHashSet<String>(DEDUP_CAPACITY)
    private val dedupLock = Any()

    internal val avatarCache = object : LruCache<String, Bitmap>(com.kruz.app.util.KruzMemoryBudget.current.notifAvatarCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            com.kruz.app.util.KruzMemoryBudget.bitmapSizeKb(value)
    }

    internal fun resizeAvatarCache(maxKb: Int) { avatarCache.resize(maxKb.coerceAtLeast(256)) }
    internal fun trimAvatarCache(fraction: Float) {
        if (fraction <= 0f) avatarCache.evictAll()
        else avatarCache.trimToSize((avatarCache.maxSize() * fraction.coerceIn(0f, 1f)).toInt())
    }
    internal fun currentAvatarCacheKb(): Int = avatarCache.size()
    private val avatarHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(3500, TimeUnit.MILLISECONDS)
            .readTimeout(4500, TimeUnit.MILLISECONDS)
            .callTimeout(5500, TimeUnit.MILLISECONDS)
            .build()
    }

    @Volatile var isAppInForeground: Boolean = false
    @Volatile var activeForegroundConversationId: String? = null

    fun cancelTypingNotification(context: Context, conversationId: String) {
        val clean = conversationId.trim()
        if (clean.isEmpty()) return
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val id = ("typing:$clean").hashCode().let { if (it == 0) 2 else it }
            nm.cancel(id)
        }
    }

    fun channelForKind(kind: String): String = when (kind.lowercase()) {
        "call" -> CHANNEL_CALLS
        "message", "message_reaction", "pinned_message", "group_join", "dm_typing" -> CHANNEL_MESSAGES
        "verification", "affiliate", "account", "login_alert", "tip", "transfer", "subscribe", "withdrawal", "kz_reward", "market_trade" -> CHANNEL_ACCOUNT
        else -> CHANNEL_SOCIAL
    }

    private val GAME_MARKER_REGEX = Regex("^\\[KRUZ_GAME:([0-9a-fA-F-]+):([a-z0-9_]+)\\s*\\]$", RegexOption.IGNORE_CASE)
    private val TICKER_DOLLAR_REGEX = Regex("\\$([A-Z0-9]{2,10})")
    private val CUSTOM_EMOJI_PLAIN_REGEX = Regex("<a?:([a-zA-Z0-9_]{2,32}):([0-9a-fA-F-]{36})>")

    fun isCustomEmojiOnly(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || !trimmed.contains('<')) return false
        if (!CUSTOM_EMOJI_PLAIN_REGEX.containsMatchIn(trimmed)) return false
        return trimmed.replace(CUSTOM_EMOJI_PLAIN_REGEX, "").isBlank()
    }

    fun extractFirstCustomEmojiId(raw: String): String? {
        if (!raw.contains('<')) return null
        return CUSTOM_EMOJI_PLAIN_REGEX.find(raw)?.groupValues?.getOrNull(2)?.lowercase()
    }

    private fun resolveCustomEmojiUrl(rawBody: String, explicitUrl: String): String {
        val cleanExplicit = explicitUrl.trim()
        if (cleanExplicit.startsWith("http://") || cleanExplicit.startsWith("https://")) return cleanExplicit
        val id = extractFirstCustomEmojiId(rawBody) ?: return ""
        return runCatching {
            com.kruz.app.ui.components.KruzCustomEmojiRegistry.byId.value[id]?.imageUrl.orEmpty()
        }.getOrDefault("")
    }

    /** Formats `[KRUZ_GAME:...]` and strips `$TICKER`, while keeping `<a?:name:uuid>` tokens intact for KruzRichText. */
    fun sanitizeForInAppDisplay(raw: String): String {
        val trimmed = raw.trim()
        val m = GAME_MARKER_REGEX.matchEntire(trimmed)
        if (m == null) {
            return raw.replace(TICKER_DOLLAR_REGEX, "$1")
        }
        return when (m.groupValues[2].lowercase()) {
            "chess" -> "Challenged you to a 3D Chess match"
            "checkers" -> "Challenged you to Checkers"
            "connect4" -> "Challenged you to Connect 4"
            "tictactoe" -> "Challenged you to Tic-Tac-Toe"
            else -> "Sent a Campus Game challenge"
        }
    }

    /** Plain-text fallback sanitizer for OS notifications — never leaks `[KRUZ_GAME:...]` or raw `<a:name:uuid>`. */
    fun sanitizeGameBody(raw: String): String {
        val trimmed = raw.trim()
        val m = GAME_MARKER_REGEX.matchEntire(trimmed)
        if (m == null) {
            val tickerClean = raw.replace(TICKER_DOLLAR_REGEX, "$1")
            if (!tickerClean.contains('<') || !CUSTOM_EMOJI_PLAIN_REGEX.containsMatchIn(tickerClean)) {
                return tickerClean
            }
            if (isCustomEmojiOnly(tickerClean)) {
                return "Emoji"
            }
            return tickerClean
                .replace(CUSTOM_EMOJI_PLAIN_REGEX, "")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
                .ifBlank { "Emoji" }
        }
        return when (m.groupValues[2].lowercase()) {
            "chess" -> "Challenged you to a 3D Chess match"
            "checkers" -> "Challenged you to Checkers"
            "connect4" -> "Challenged you to Connect 4"
            "tictactoe" -> "Challenged you to Tic-Tac-Toe"
            else -> "Sent a Campus Game challenge"
        }
    }

    fun shouldShowNotification(notificationId: String): Boolean {
        val clean = notificationId.trim()
        if (clean.isEmpty()) return true
        synchronized(dedupLock) {
            if (recentNotificationIds.contains(clean)) return false
            while (recentNotificationIds.size >= DEDUP_CAPACITY) {
                val eldest = recentNotificationIds.iterator().next()
                recentNotificationIds.remove(eldest)
            }
            recentNotificationIds.add(clean)
            return true
        }
    }

    internal fun clearDedupCacheForTest() {
        synchronized(dedupLock) {
            recentNotificationIds.clear()
        }
    }

    fun notifIdFor(kind: String, data: Map<String, String>): Int {
        val lower = kind.lowercase()
        val recipientUid = firstNonBlank(data["recipient_user_id"], data["user_id"])
        if (lower == "dm_typing") {
            val convId = firstNonBlank(data["target_conversation_id"], data["conversation_id"])
            val h = ("typing:$convId").hashCode()
            return if (h == 0) 2 else h
        }
        val baseKey = when {
            lower in setOf("message", "message_reaction", "pinned_message", "group_join") ->
                firstNonBlank(data["target_conversation_id"], data["conversation_id"])
            lower == "call" ->
                firstNonBlank(data["call_id"], data["notification_id"])
            lower == "draft_reminder" ->
                firstNonBlank(data["draft_id"], data["target_draft_id"], data["notification_id"], "draft_reminder")
            lower == "scheduled_published" ->
                firstNonBlank(data["target_post_id"], data["post_id"], data["notification_id"], "scheduled_published")
            else ->
                firstNonBlank(
                    data["notification_id"],
                    "${lower}:${data["title"].orEmpty()}:${data["body"].orEmpty()}:${data["post_id"].orEmpty()}",
                )
        }
        val raw = if (recipientUid.isNotBlank()) "$recipientUid:$baseKey" else baseKey
        val h = raw.hashCode()
        return if (h == 0) 1 else h
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_CALLS) }
        runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_CALLS_V2) }
        runCatching { nm.deleteNotificationChannel(LEGACY_CHANNEL_CALLS_V3) }

        val ringtoneUri = android.provider.Settings.System.DEFAULT_RINGTONE_URI
            ?: runCatching {
                RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }.getOrNull()
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        val ringtoneAudioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val calls = NotificationChannel(
            CHANNEL_CALLS,
            "Voice & Video Calls",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Incoming voice, video, group, and multi-user calls"
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 650L, 900L)
            setSound(ringtoneUri, ringtoneAudioAttrs)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val callsFgs = NotificationChannel(
            CHANNEL_CALLS_FGS,
            "Active Incoming Call Alert",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Incoming call banner when Kruz plays your device ringtone directly"
            enableVibration(true)
            setSound(null, null)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val messages = NotificationChannel(
            CHANNEL_MESSAGES,
            "Direct & Group Messages",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "New chat messages, reactions, pinned messages, and group updates"
            enableVibration(true)
        }
        val social = NotificationChannel(
            CHANNEL_SOCIAL,
            "Activity & Profile Visits",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Likes, replies, comments, mentions, follows, profile visits, stories, and live spaces"
            enableVibration(true)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), null)
        }
        val account = NotificationChannel(
            CHANNEL_ACCOUNT,
            "Wallet, Tips & Verification",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Transfers, tips, creator subscriptions, verification, and security alerts"
            enableVibration(true)
        }

        nm.createNotificationChannel(calls)
        nm.createNotificationChannel(callsFgs)
        nm.createNotificationChannel(messages)
        nm.createNotificationChannel(social)
        nm.createNotificationChannel(account)
    }

    suspend fun fetchAvatarBitmap(url: String?): Bitmap? {
        val clean = url?.trim().orEmpty()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return null
        avatarCache.get(clean)?.let { if (!it.isRecycled) return it }
        return withContext(Dispatchers.IO) {
            repeat(2) { attempt ->
                val bmp = runCatching {
                    val req = Request.Builder().url(clean).get().build()
                    avatarHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching null
                        val cType = resp.header("Content-Type").orEmpty().lowercase()
                        if (cType.startsWith("text/") || cType.startsWith("application/json")) return@runCatching null
                        val bytes = resp.body?.bytes() ?: return@runCatching null
                        if (bytes.isEmpty()) return@runCatching null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                        var sample = 1
                        while (bounds.outWidth / sample > 256 || bounds.outHeight / sample > 256) {
                            sample *= 2
                        }
                        val decoded = BitmapFactory.decodeByteArray(
                            bytes,
                            0,
                            bytes.size,
                            BitmapFactory.Options().apply { inSampleSize = sample },
                        )
                        if (decoded != null) avatarCache.put(clean, decoded)
                        decoded
                    }
                }.getOrNull()
                if (bmp != null) return@withContext bmp
                if (attempt == 0) kotlinx.coroutines.delay(450)
            }
            null
        }
    }

    suspend fun fetchMediaBitmap(url: String?, maxDim: Int = 512): Bitmap? {
        val clean = url?.trim().orEmpty()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return null
        val safeMax = maxDim.coerceIn(64, 1024)
        val cacheKey = "media:$safeMax:$clean"
        avatarCache.get(cacheKey)?.let { if (!it.isRecycled) return it }
        return withContext(Dispatchers.IO) {
            repeat(2) { attempt ->
                val bmp = runCatching {
                    val req = Request.Builder().url(clean).get().build()
                    avatarHttpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching null
                        val cType = resp.header("Content-Type").orEmpty().lowercase()
                        if (cType.startsWith("text/") || cType.startsWith("application/json")) return@runCatching null
                        val bytes = resp.body?.bytes() ?: return@runCatching null
                        if (bytes.isEmpty() || bytes.size > 12 * 1024 * 1024) return@runCatching null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                        var sample = 1
                        while (bounds.outWidth / sample > safeMax || bounds.outHeight / sample > safeMax) {
                            sample *= 2
                        }
                        val decoded = BitmapFactory.decodeByteArray(
                            bytes,
                            0,
                            bytes.size,
                            BitmapFactory.Options().apply { inSampleSize = sample },
                        )
                        if (decoded != null) avatarCache.put(cacheKey, decoded)
                        decoded
                    }
                }.getOrNull()
                if (bmp != null) return@withContext bmp
                if (attempt == 0) kotlinx.coroutines.delay(350)
            }
            null
        }
    }

    /**
     * Composes a crisp rounded-square post media thumbnail (TikTok/X/Reddit notification style)
     * with an optional centered play glyph for videos and a `+N` badge for multi-media posts.
     */
    fun composePostMediaThumbnailBitmap(
        mediaBitmap: Bitmap,
        mediaCount: Int = 1,
        isVideo: Boolean = false,
        sizePx: Int = 160,
    ): Bitmap {
        val safeSize = sizePx.coerceAtLeast(48)
        val s = safeSize.toFloat()
        val out = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val rect = RectF(0f, 0f, s, s)
        val cornerRadius = s * 0.16f
        val clipPath = Path().apply {
            addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        val save = canvas.save()
        canvas.clipPath(clipPath)
        if (!mediaBitmap.isRecycled && mediaBitmap.width > 0 && mediaBitmap.height > 0) {
            val shader = BitmapShader(mediaBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix()
            val scale = maxOf(s / mediaBitmap.width.toFloat(), s / mediaBitmap.height.toFloat())
            val dx = (s - mediaBitmap.width * scale) / 2f
            val dy = (s - mediaBitmap.height * scale) / 2f
            matrix.setScale(scale, scale)
            matrix.postTranslate(dx, dy)
            shader.setLocalMatrix(matrix)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            canvas.drawRect(rect, paint)
        } else {
            canvas.drawColor(Color.parseColor("#1E2028"))
        }

        if (isVideo) {
            val r = s * 0.18f
            val cx = s / 2f
            val cy = s / 2f
            canvas.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#99000000") })
            val tri = Path().apply {
                val tx = r * 0.42f
                val ty = r * 0.48f
                moveTo(cx - tx * 0.55f, cy - ty)
                lineTo(cx + tx * 0.95f, cy)
                lineTo(cx - tx * 0.55f, cy + ty)
                close()
            }
            canvas.drawPath(tri, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        }

        if (mediaCount > 1) {
            val badgeText = "+${mediaCount - 1}"
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = s * 0.18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val padX = s * 0.08f
            val textW = textPaint.measureText(badgeText)
            val pillW = (textW + padX * 2f).coerceAtLeast(s * 0.30f)
            val pillH = s * 0.24f
            val right = s - s * 0.06f
            val bottom = s - s * 0.06f
            val pillRect = RectF(right - pillW, bottom - pillH, right, bottom)
            canvas.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#B8000000")
            })
            val fm = textPaint.fontMetrics
            val baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(badgeText, pillRect.centerX(), baseline, textPaint)
        }
        canvas.restoreToCount(save)

        val borderInset = 1f
        val borderRect = RectF(borderInset, borderInset, s - borderInset, s - borderInset)
        canvas.drawRoundRect(
            borderRect,
            cornerRadius,
            cornerRadius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#33FFFFFF")
                style = Paint.Style.STROKE
                strokeWidth = 1.5f
            },
        )
        return out
    }

    /** Fits a bitmap inside a transparent square canvas so stickers & custom emojis never crop. */
    fun renderCenteredTransparentBitmap(source: Bitmap, targetSizePx: Int): Bitmap {
        val safeSize = targetSizePx.coerceIn(48, 512)
        val out = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        if (source.isRecycled || source.width <= 0 || source.height <= 0) return out
        val canvas = Canvas(out)
        val s = safeSize.toFloat()
        val scale = minOf(s / source.width.toFloat(), s / source.height.toFloat())
        val drawW = source.width * scale
        val drawH = source.height * scale
        val dst = RectF((s - drawW) / 2f, (s - drawH) / 2f, (s + drawW) / 2f, (s + drawH) / 2f)
        canvas.drawBitmap(source, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    private suspend fun cacheMediaAsContentUri(
        context: Context,
        url: String?,
        targetSizePx: Int,
        cacheTag: String,
    ): Pair<Uri, Bitmap>? {
        val clean = url?.trim().orEmpty()
        if (!clean.startsWith("http://") && !clean.startsWith("https://")) return null
        val downloaded = fetchMediaBitmap(clean, maxDim = maxOf(targetSizePx, 256)) ?: return null
        return withContext(Dispatchers.IO) {
            val rendered = renderCenteredTransparentBitmap(downloaded, targetSizePx)
            val uri = runCatching {
                val dir = File(context.cacheDir, "notif_media").apply { mkdirs() }
                val hash = MessageDigest.getInstance("SHA-256")
                    .digest("$cacheTag:$targetSizePx:$clean".toByteArray())
                    .joinToString("") { "%02x".format(it) }
                    .take(16)
                val outFile = File(dir, "${cacheTag}_${hash}.png")
                if (!outFile.exists() || outFile.length() == 0L) {
                    FileOutputStream(outFile).use { fos ->
                        rendered.compress(Bitmap.CompressFormat.PNG, 100, fos)
                    }
                }
                val files = dir.listFiles()
                if (files != null && files.size > 24) {
                    files.sortedBy { it.lastModified() }.take(files.size - 24).forEach { runCatching { it.delete() } }
                }
                val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                runCatching {
                    context.grantUriPermission("com.android.systemui", contentUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                contentUri
            }.getOrNull() ?: return@withContext null
            uri to rendered
        }
    }

    /**
     * Composes a circular (or rounded-square) avatar bitmap with the Kruz app icon badge
     * anchored cleanly at the bottom-right corner. Safe to call off or on UI thread (pure Bitmap work).
     */
    fun composeBadgedAvatarBitmap(
        context: Context,
        avatarBitmap: Bitmap?,
        fallbackLabel: String,
        isSquare: Boolean = false,
        sizePx: Int = 128,
        accentColor: Int = deterministicAccentColor(fallbackLabel),
    ): Bitmap {
        val safeSize = sizePx.coerceAtLeast(48)
        val out = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        drawStyledAvatarIntoRect(
            canvas = canvas,
            rect = RectF(0f, 0f, safeSize.toFloat(), safeSize.toFloat()),
            avatarBitmap = avatarBitmap,
            fallbackLabel = fallbackLabel,
            isSquare = isSquare,
            accentColor = accentColor,
        )

        drawKruzCornerBadge(context, canvas, safeSize)
        return out
    }

    /**
     * Composes the first two callers' circular avatars with the Kruz app icon badge at bottom-right.
     */
    fun composeMultiCallerAvatarBitmap(
        context: Context,
        firstAvatar: Bitmap?,
        secondAvatar: Bitmap?,
        firstLabel: String,
        secondLabel: String,
        sizePx: Int = 128,
    ): Bitmap {
        val safeSize = sizePx.coerceAtLeast(48)
        val out = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val s = safeSize.toFloat()

        val firstDiameter = s * 0.66f
        val firstRect = RectF(0f, 0f, firstDiameter, firstDiameter)
        drawStyledAvatarIntoRect(
            canvas = canvas,
            rect = firstRect,
            avatarBitmap = firstAvatar,
            fallbackLabel = firstLabel,
            isSquare = false,
            accentColor = deterministicAccentColor(firstLabel),
        )

        val secondDiameter = s * 0.66f
        val secondLeft = s * 0.28f
        val secondTop = s * 0.22f
        val secondRect = RectF(secondLeft, secondTop, secondLeft + secondDiameter, secondTop + secondDiameter)

        val sepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0C0C0E")
            style = Paint.Style.FILL
        }
        val sepPad = (s * 0.03f).coerceAtLeast(2f)
        canvas.drawOval(
            RectF(
                secondRect.left - sepPad,
                secondRect.top - sepPad,
                secondRect.right + sepPad,
                secondRect.bottom + sepPad,
            ),
            sepPaint,
        )

        drawStyledAvatarIntoRect(
            canvas = canvas,
            rect = secondRect,
            avatarBitmap = secondAvatar,
            fallbackLabel = secondLabel,
            isSquare = false,
            accentColor = deterministicAccentColor(secondLabel),
        )

        drawKruzCornerBadge(context, canvas, safeSize)
        return out
    }

    private fun drawStyledAvatarIntoRect(
        canvas: Canvas,
        rect: RectF,
        avatarBitmap: Bitmap?,
        fallbackLabel: String,
        isSquare: Boolean,
        accentColor: Int,
    ) {
        val cornerRadius = if (isSquare) rect.width() * 0.18f else rect.width() / 2f
        val clipPath = Path().apply {
            addRoundRect(rect, cornerRadius, cornerRadius, Path.Direction.CW)
        }
        val save = canvas.save()
        canvas.clipPath(clipPath)
        if (avatarBitmap != null && !avatarBitmap.isRecycled && avatarBitmap.width > 0 && avatarBitmap.height > 0) {
            val shader = BitmapShader(avatarBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val matrix = Matrix()
            val scale = maxOf(
                rect.width() / avatarBitmap.width.toFloat(),
                rect.height() / avatarBitmap.height.toFloat(),
            )
            val dx = rect.left + (rect.width() - avatarBitmap.width * scale) / 2f
            val dy = rect.top + (rect.height() - avatarBitmap.height * scale) / 2f
            matrix.setScale(scale, scale)
            matrix.postTranslate(dx, dy)
            shader.setLocalMatrix(matrix)
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                this.shader = shader
            }
            canvas.drawRect(rect, bmpPaint)
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.FILL
            }
            canvas.drawRect(rect, bgPaint)
            val initials = extractInitials(fallbackLabel)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = rect.height() * 0.40f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val fm = textPaint.fontMetrics
            val baseline = rect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(initials, rect.centerX(), baseline, textPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun drawKruzCornerBadge(context: Context, canvas: Canvas, sizePx: Int) {
        val s = sizePx.toFloat()
        val badgeRadius = (s * 0.19f).coerceAtLeast(10f)
        val cx = s - badgeRadius - (s * 0.02f)
        val cy = s - badgeRadius - (s * 0.02f)
        val ringWidth = (s * 0.025f).coerceAtLeast(2f)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0C0C0E")
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, badgeRadius + ringWidth, ringPaint)

        val badgeRect = RectF(cx - badgeRadius, cy - badgeRadius, cx + badgeRadius, cy + badgeRadius)
        val clip = Path().apply { addCircle(cx, cy, badgeRadius, Path.Direction.CW) }
        val save = canvas.save()
        canvas.clipPath(clip)

        val bgDrawable = runCatching { ContextCompat.getDrawable(context, R.drawable.ic_launcher_background) }.getOrNull()
        val fgDrawable = runCatching { ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground) }.getOrNull()
        if (bgDrawable != null && fgDrawable != null) {
            bgDrawable.setBounds(
                badgeRect.left.toInt(),
                badgeRect.top.toInt(),
                badgeRect.right.toInt(),
                badgeRect.bottom.toInt(),
            )
            bgDrawable.draw(canvas)
            // Adaptive foreground icons use 108dp canvas with ~66% safe zone; expand bounds slightly so mascot fills badge
            val pad = badgeRadius * 0.28f
            fgDrawable.setBounds(
                (badgeRect.left - pad).toInt(),
                (badgeRect.top - pad).toInt(),
                (badgeRect.right + pad).toInt(),
                (badgeRect.bottom + pad).toInt(),
            )
            fgDrawable.draw(canvas)
        } else {
            val blackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
            canvas.drawRect(badgeRect, blackPaint)
            val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF4F04.toInt() }
            val tri = Path().apply {
                moveTo(cx, cy - badgeRadius * 0.56f)
                lineTo(cx + badgeRadius * 0.54f, cy + badgeRadius * 0.44f)
                lineTo(cx - badgeRadius * 0.54f, cy + badgeRadius * 0.44f)
                close()
            }
            canvas.drawPath(tri, brandPaint)
        }
        canvas.restoreToCount(save)
    }

    private fun extractInitials(label: String): String {
        val cleaned = label.trim().removePrefix("@")
        if (cleaned.isEmpty()) return "K"
        val parts = cleaned.split(Regex("[\\s._-]+")).filter { it.isNotBlank() }
        return if (parts.size >= 2) {
            "${parts[0][0]}${parts[1][0]}".uppercase(Locale.US)
        } else {
            cleaned.take(2).uppercase(Locale.US)
        }
    }

    private fun deterministicAccentColor(seed: String): Int {
        val palette = intArrayOf(
            0xFF3730A3.toInt(),
            0xFF0369A1.toInt(),
            0xFF86198F.toInt(),
            0xFF047857.toInt(),
            0xFFB45309.toInt(),
            0xFF9F1239.toInt(),
        )
        val idx = abs(seed.hashCode()) % palette.size
        return palette[idx]
    }

    /**
     * Backward-compatible synchronous entry point used by existing MainActivity callers.
     */
    fun showNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String = CHANNEL_SOCIAL,
        notifId: Int = (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
        kind: String = "",
        targetTab: String = "",
        targetPostId: String = "",
        targetConversationId: String = "",
        targetCommunitySlug: String = "",
        actorHandle: String = "",
    ) {
        runCatching {
            if (!hasNotificationPermission(context)) return
            ensureChannels(context)
            val data = buildMap {
                put("title", title)
                put("body", body)
                if (channelId.isNotBlank()) put("channel", channelId)
                if (kind.isNotBlank()) put("kind", kind)
                if (targetTab.isNotBlank()) put("target_tab", targetTab)
                if (targetPostId.isNotBlank()) put("target_post_id", targetPostId)
                if (targetConversationId.isNotBlank()) put("target_conversation_id", targetConversationId)
                if (targetCommunitySlug.isNotBlank()) put("target_community_slug", targetCommunitySlug)
                if (actorHandle.isNotBlank()) put("actor_handle", actorHandle)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val notif = buildRichNotification(
                context = context,
                data = data,
                notifId = notifId,
                primaryAvatar = null,
            )
            nm.notify(notifId, notif)
        }
    }

    suspend fun showRichNotification(context: Context, data: Map<String, String>) {
        runCatching {
            if (!hasNotificationPermission(context)) return
            ensureChannels(context)
            val kind = data["kind"].orEmpty().lowercase()
            val notifId = notifIdFor(kind, data)
            val isChatKind = kind in setOf("message", "message_reaction", "pinned_message", "group_join")
            val isGroupChat = isChatKind &&
                (data["conversation_kind"].equals("group", ignoreCase = true) || !data["group_title"].isNullOrBlank())

            val avatarUrl = when {
                isGroupChat -> firstNonBlank(data["group_avatar_url"], data["actor_avatar_url"], data["sender_avatar_url"])
                kind == "community_post" -> firstNonBlank(data["community_icon_url"], data["actor_avatar_url"])
                else -> firstNonBlank(data["actor_avatar_url"], data["sender_avatar_url"], data["group_avatar_url"])
            }
            val avatarBitmap = fetchAvatarBitmap(avatarUrl)
            val postMediaUrl = firstNonBlank(data["post_media_url"])
            val postMediaBitmap = if (postMediaUrl.isNotBlank()) fetchMediaBitmap(postMediaUrl, maxDim = 512) else null

            val inlineMediaUris = HashMap<String, Uri>()
            var customEmojiBitmap: Bitmap? = null

            if (isChatKind) {
                val recent = parseRecentMessages(data["recent_messages"]).takeLast(3)
                if (recent.isNotEmpty()) {
                    recent.forEachIndexed { idx, msg ->
                        when {
                            msg.mediaType == "sticker" && msg.mediaUrl.isNotBlank() -> {
                                cacheMediaAsContentUri(context, msg.mediaUrl, 240, "sticker")?.let {
                                    inlineMediaUris["msg_$idx"] = it.first
                                }
                            }
                            msg.mediaType in setOf("image", "gif") && msg.mediaUrl.isNotBlank() -> {
                                cacheMediaAsContentUri(context, msg.mediaUrl, 360, msg.mediaType)?.let {
                                    inlineMediaUris["msg_$idx"] = it.first
                                }
                            }
                            else -> {
                                val emojiUrl = resolveCustomEmojiUrl(msg.rawBody, msg.customEmojiUrl)
                                if (emojiUrl.isNotBlank()) {
                                    cacheMediaAsContentUri(context, emojiUrl, 128, "emoji")?.let {
                                        inlineMediaUris["emoji_$idx"] = it.first
                                    }
                                }
                            }
                        }
                    }
                }
                val topMediaType = data["media_type"].orEmpty().lowercase()
                val topStickerUrl = firstNonBlank(data["sticker_url"], if (topMediaType == "sticker") data["media_url"] else null)
                if (topStickerUrl.isNotBlank()) {
                    cacheMediaAsContentUri(context, topStickerUrl, 240, "sticker")?.let {
                        inlineMediaUris["top_sticker"] = it.first
                    }
                } else if (topMediaType in setOf("image", "gif")) {
                    val topMediaUrl = firstNonBlank(data["media_url"])
                    if (topMediaUrl.isNotBlank()) {
                        cacheMediaAsContentUri(context, topMediaUrl, 360, topMediaType)?.let {
                            inlineMediaUris["top_media"] = it.first
                        }
                    }
                }
                val topEmojiUrl = resolveCustomEmojiUrl(data["body"].orEmpty(), data["custom_emoji_url"].orEmpty())
                if (topEmojiUrl.isNotBlank()) {
                    cacheMediaAsContentUri(context, topEmojiUrl, 128, "emoji")?.let {
                        inlineMediaUris["top_emoji"] = it.first
                    }
                }
            } else if (postMediaBitmap == null) {
                val emojiUrl = resolveCustomEmojiUrl(data["body"].orEmpty(), data["custom_emoji_url"].orEmpty())
                if (emojiUrl.isNotBlank()) {
                    fetchMediaBitmap(emojiUrl, maxDim = 256)?.let {
                        customEmojiBitmap = renderCenteredTransparentBitmap(it, 128)
                    }
                }
            }

            val notif = buildRichNotification(
                context = context,
                data = data,
                notifId = notifId,
                primaryAvatar = avatarBitmap,
                postMediaBitmap = postMediaBitmap,
                inlineMediaUris = inlineMediaUris,
                customEmojiBitmap = customEmojiBitmap,
            )
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(notifId, notif)
        }
    }

    fun buildRichNotification(
        context: Context,
        data: Map<String, String>,
        notifId: Int = notifIdFor(data["kind"].orEmpty(), data),
        primaryAvatar: Bitmap? = null,
        postMediaBitmap: Bitmap? = null,
        inlineMediaUris: Map<String, Uri> = emptyMap(),
        customEmojiBitmap: Bitmap? = null,
    ): Notification {
        ensureChannels(context)
        val kind = data["kind"].orEmpty().lowercase()
        val topMediaType = data["media_type"].orEmpty().lowercase()
        val isTopSticker = topMediaType == "sticker" || !data["sticker_url"].isNullOrBlank()
        val rawTitle = sanitizeGameBody(firstNonBlank(data["title"], "Kruz"))
        val rawBodyOriginal = data["body"].orEmpty()
        val rawBody = when {
            isTopSticker && (rawBodyOriginal.isBlank() || rawBodyOriginal.equals("Sent a message", ignoreCase = true)) -> "Sticker"
            else -> sanitizeGameBody(rawBodyOriginal)
        }
        val postMediaCount = data["post_media_count"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val postMediaIsVideo = data["post_media_is_video"].equals("true", ignoreCase = true)
        val rawChannel = data["channel"].orEmpty()
        val resolvedChannel = when {
            rawChannel.isBlank() || rawChannel == "kruz_social" -> channelForKind(kind)
            rawChannel == LEGACY_CHANNEL_CALLS || rawChannel == LEGACY_CHANNEL_CALLS_V2 || rawChannel == LEGACY_CHANNEL_CALLS_V3 -> CHANNEL_CALLS
            else -> rawChannel
        }

        val targetTab = data["target_tab"].orEmpty()
        val postId = firstNonBlank(data["target_post_id"], data["post_id"])
        val commentId = firstNonBlank(data["comment_id"], data["target_comment_id"])
        val convId = firstNonBlank(data["target_conversation_id"], data["conversation_id"])
        val commSlug = firstNonBlank(data["target_community_slug"], data["community_slug"])
        val actorHandle = firstNonBlank(data["actor_handle"], data["visitor_handle"], data["follower_handle"])
        val actorName = firstNonBlank(
            data["actor_name"],
            data["sender_name"],
            actorHandle.takeIf { it.isNotBlank() }?.let { "@$it" },
            rawTitle,
        )
        val isSquare = data["actor_is_square"].equals("true", ignoreCase = true)
        val postKind = firstNonBlank(data["post_kind"], data["draft_kind"])
        val draftId = firstNonBlank(data["draft_id"], data["target_draft_id"])
        val draftKind = firstNonBlank(data["draft_kind"], data["post_kind"])
        val gameSessionId = firstNonBlank(data["game_session_id"], data["session_id"])
        val gameType = data["game_type"].orEmpty()
        val txType = data["tx_type"].orEmpty()
        val recipientUid = firstNonBlank(data["recipient_user_id"], data["user_id"])
        val recipientHandle = firstNonBlank(data["recipient_handle"]).removePrefix("@")
        val savedAccountCount = data["saved_account_count"]?.toIntOrNull()
            ?: runCatching { com.kruz.app.data.KruzSupabaseClient.listSavedAccounts(context).size }.getOrDefault(1)
        val acctSuffix = if (recipientUid.isNotBlank()) "_$recipientUid" else ""

        val isGroupChat = data["conversation_kind"].equals("group", ignoreCase = true) ||
            !data["group_title"].isNullOrBlank()
        val labelForBadge = when {
            isGroupChat -> firstNonBlank(data["group_title"], rawTitle)
            kind == "community_post" -> firstNonBlank(data["community_name"], actorName, rawTitle)
            else -> actorName
        }

        val badgedIcon = composeBadgedAvatarBitmap(
            context = context,
            avatarBitmap = primaryAvatar,
            fallbackLabel = labelForBadge,
            isSquare = isSquare && !isGroupChat,
        )

        val contentIntent = buildMainActivityPendingIntent(
            context = context,
            requestCode = notifId,
            kind = kind,
            targetTab = targetTab,
            postId = postId,
            commentId = commentId,
            convId = convId,
            commSlug = commSlug,
            actorHandle = actorHandle,
            postKind = postKind,
            txType = txType,
            recipientUserId = recipientUid,
            recipientHandle = recipientHandle,
            draftId = draftId,
            draftKind = draftKind,
            gameSessionId = gameSessionId,
            gameType = gameType,
        )

        val collapsedLargeIcon = if (postMediaBitmap != null && kind !in setOf("message", "message_reaction", "pinned_message", "group_join", "dm_typing")) {
            composePostMediaThumbnailBitmap(postMediaBitmap, postMediaCount, postMediaIsVideo)
        } else {
            badgedIcon
        }

        val builder = NotificationCompat.Builder(context, resolvedChannel)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(0xFFFF4F04.toInt())
            .setContentTitle(rawTitle)
            .setContentText(rawBody)
            .setLargeIcon(collapsedLargeIcon)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentIntent)
        if (recipientHandle.isNotBlank() && savedAccountCount > 1) {
            builder.setSubText("@$recipientHandle")
        }

        when (kind) {
            "dm_typing" -> {
                builder.setCategory(NotificationCompat.CATEGORY_MESSAGE)
                builder.setTimeoutAfter(15_000L)
                builder.setOnlyAlertOnce(false)
                builder.setAutoCancel(true)
                builder.setContentTitle(rawTitle.ifBlank { "Kruz" })
                builder.setContentText("is typing...")
            }
            "message", "message_reaction", "pinned_message", "group_join" -> {
                val chatTitle = if (isGroupChat) firstNonBlank(data["group_title"], rawTitle) else firstNonBlank(data["sender_name"], rawTitle)
                val mePerson = Person.Builder().setName("You").setKey("me").build()
                val style = NotificationCompat.MessagingStyle(mePerson)
                if (isGroupChat) {
                    style.setGroupConversation(true)
                    style.setConversationTitle(chatTitle)
                }

                val recent = parseRecentMessages(data["recent_messages"]).takeLast(3)
                if (recent.isNotEmpty()) {
                    val baseTs = System.currentTimeMillis() - (recent.size * 1000L)
                    recent.forEachIndexed { idx, msg ->
                        val p = Person.Builder()
                            .setName(msg.senderName.ifBlank { chatTitle })
                            .setKey(msg.senderId.ifBlank { msg.senderName.ifBlank { "p_$idx" } })
                            .apply {
                                if (!isGroupChat) setIcon(IconCompat.createWithBitmap(badgedIcon))
                            }
                            .build()
                        val ts = if (msg.timestampMs > 0L) msg.timestampMs else baseTs + (idx * 1000L)
                        val mediaUri = inlineMediaUris["msg_$idx"]
                        val emojiUri = inlineMediaUris["emoji_$idx"]
                        val isMsgSticker = msg.mediaType == "sticker"
                        val isMsgEmojiOnly = isCustomEmojiOnly(msg.rawBody)
                        when {
                            isMsgSticker && mediaUri != null -> {
                                style.addMessage(
                                    NotificationCompat.MessagingStyle.Message("Sticker", ts, p)
                                        .setData("image/png", mediaUri),
                                )
                            }
                            isMsgSticker -> {
                                style.addMessage("Sticker", ts, p)
                            }
                            isMsgEmojiOnly && emojiUri != null -> {
                                style.addMessage(
                                    NotificationCompat.MessagingStyle.Message("Emoji", ts, p)
                                        .setData("image/png", emojiUri),
                                )
                            }
                            msg.mediaType in setOf("image", "gif") && mediaUri != null -> {
                                style.addMessage(
                                    NotificationCompat.MessagingStyle.Message(
                                        msg.body.ifBlank { if (msg.mediaType == "gif") "GIF" else "Photo" },
                                        ts,
                                        p,
                                    ).setData("image/png", mediaUri),
                                )
                            }
                            else -> {
                                style.addMessage(msg.body.ifBlank { "Sent a message" }, ts, p)
                                if (idx == recent.lastIndex && emojiUri != null) {
                                    style.addMessage(
                                        NotificationCompat.MessagingStyle.Message("Emoji", ts + 1L, p)
                                            .setData("image/png", emojiUri),
                                    )
                                }
                            }
                        }
                    }
                    val latest = recent.last()
                    val latestCollapsed = when {
                        latest.mediaType == "sticker" -> "Sticker"
                        isCustomEmojiOnly(latest.rawBody) -> "Emoji"
                        else -> latest.body.ifBlank { rawBody }
                    }
                    if (latestCollapsed.isNotBlank()) builder.setContentText(latestCollapsed)
                } else {
                    val senderPerson = Person.Builder()
                        .setName(firstNonBlank(data["sender_name"], actorName, chatTitle))
                        .setKey(firstNonBlank(data["actor_id"], actorHandle, chatTitle))
                        .setIcon(IconCompat.createWithBitmap(badgedIcon))
                        .build()
                    val nowTs = System.currentTimeMillis()
                    val topStickerUri = inlineMediaUris["top_sticker"]
                    val topMediaUri = inlineMediaUris["top_media"]
                    val topEmojiUri = inlineMediaUris["top_emoji"]
                    val isEmojiOnly = isCustomEmojiOnly(rawBodyOriginal)
                    when {
                        isTopSticker && topStickerUri != null -> {
                            style.addMessage(
                                NotificationCompat.MessagingStyle.Message("Sticker", nowTs, senderPerson)
                                    .setData("image/png", topStickerUri),
                            )
                        }
                        isTopSticker -> {
                            style.addMessage("Sticker", nowTs, senderPerson)
                        }
                        isEmojiOnly && topEmojiUri != null -> {
                            style.addMessage(
                                NotificationCompat.MessagingStyle.Message("Emoji", nowTs, senderPerson)
                                    .setData("image/png", topEmojiUri),
                            )
                        }
                        topMediaType in setOf("image", "gif") && topMediaUri != null -> {
                            style.addMessage(
                                NotificationCompat.MessagingStyle.Message(
                                    rawBody.ifBlank { if (topMediaType == "gif") "GIF" else "Photo" },
                                    nowTs,
                                    senderPerson,
                                ).setData("image/png", topMediaUri),
                            )
                        }
                        else -> {
                            style.addMessage(rawBody.ifBlank { rawTitle }, nowTs, senderPerson)
                            if (topEmojiUri != null) {
                                style.addMessage(
                                    NotificationCompat.MessagingStyle.Message("Emoji", nowTs + 1L, senderPerson)
                                        .setData("image/png", topEmojiUri),
                                )
                            }
                        }
                    }
                }

                builder.setStyle(style)
                builder.setCategory(NotificationCompat.CATEGORY_MESSAGE)

                val shortcutKey = convId.ifBlank { notifId.toString() }
                val shortcutId = "kruz_chat_${shortcutKey}$acctSuffix"
                runCatching {
                    val launchIntent = Intent(context, MainActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        val acctQuery = buildString {
                            if (recipientUid.isNotBlank()) {
                                append("?acct=${Uri.encode(recipientUid)}")
                                if (recipientHandle.isNotBlank()) append("&acct_handle=${Uri.encode(recipientHandle)}")
                            }
                        }
                        setData(Uri.parse("kruz://shortcut/chat/${Uri.encode(shortcutKey)}$acctQuery"))
                        putExtra(EXTRA_TARGET_CONV_ID, convId)
                        putExtra(EXTRA_NOTIF_KIND, "message")
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    val shortcut = ShortcutInfoCompat.Builder(context, shortcutId)
                        .setShortLabel(chatTitle.take(24).ifBlank { "Chat" })
                        .setLongLabel(chatTitle.take(48).ifBlank { "Chat" })
                        .setIcon(IconCompat.createWithBitmap(badgedIcon))
                        .setLongLived(true)
                        .setIntent(launchIntent)
                        .build()
                    ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
                    builder.setShortcutId(shortcutId)
                }

                if (convId.isNotBlank()) {
                    val replyRemoteInput = RemoteInput.Builder(KEY_REPLY_TEXT)
                        .setLabel("Reply")
                        .build()
                    val replyPi = buildReceiverPendingIntent(
                        context = context,
                        action = ACTION_CHAT_REPLY,
                        uniqueId = "chat_reply_${convId}$acctSuffix",
                        notifId = notifId,
                        mutable = true,
                    ) {
                        putExtra(EXTRA_TARGET_CONV_ID, convId)
                        putExtra(EXTRA_NOTIF_KIND, kind)
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.ic_menu_send,
                            "Reply",
                            replyPi,
                        )
                            .addRemoteInput(replyRemoteInput)
                            .setAllowGeneratedReplies(true)
                            .build(),
                    )

                    val markReadPi = buildReceiverPendingIntent(
                        context = context,
                        action = ACTION_CHAT_MARK_READ,
                        uniqueId = "chat_read_${convId}$acctSuffix",
                        notifId = notifId,
                        mutable = false,
                    ) {
                        putExtra(EXTRA_TARGET_CONV_ID, convId)
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.ic_menu_view,
                            "Mark as read",
                            markReadPi,
                        ).build(),
                    )

                    val mutePi = buildReceiverPendingIntent(
                        context = context,
                        action = ACTION_CHAT_MUTE,
                        uniqueId = "chat_mute_${convId}$acctSuffix",
                        notifId = notifId,
                        mutable = false,
                    ) {
                        putExtra(EXTRA_TARGET_CONV_ID, convId)
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.ic_lock_silent_mode,
                            "Mute",
                            mutePi,
                        ).build(),
                    )
                }
            }

            "profile_visit", "contact_joined" -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
                builder.setCategory(NotificationCompat.CATEGORY_SOCIAL)
                if (actorHandle.isNotBlank()) {
                    val viewAccountPi = buildMainActivityPendingIntent(
                        context = context,
                        requestCode = ("view_account_${kind}_${actorHandle}$acctSuffix").hashCode(),
                        kind = kind,
                        targetTab = "profile",
                        postId = "",
                        commentId = "",
                        convId = "",
                        commSlug = "",
                        actorHandle = actorHandle,
                        postKind = "",
                        txType = "",
                        recipientUserId = recipientUid,
                        recipientHandle = recipientHandle,
                    )
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.ic_menu_myplaces,
                            if (kind == "contact_joined") "View profile" else "View account",
                            viewAccountPi,
                        ).build(),
                    )
                }
            }

            "post", "suggested_post", "suggested", "community_post" -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
                builder.setCategory(NotificationCompat.CATEGORY_SOCIAL)
                if (postId.isNotBlank()) {
                    val likePi = buildReceiverPendingIntent(
                        context = context,
                        action = ACTION_POST_LIKE,
                        uniqueId = "post_like_${postId}$acctSuffix",
                        notifId = notifId,
                        mutable = false,
                    ) {
                        putExtra(EXTRA_TARGET_POST_ID, postId)
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.btn_star_big_on,
                            "Like",
                            likePi,
                        ).build(),
                    )

                    val commentRemoteInput = RemoteInput.Builder(KEY_COMMENT_TEXT)
                        .setLabel("Comment")
                        .build()
                    val commentPi = buildReceiverPendingIntent(
                        context = context,
                        action = ACTION_POST_COMMENT,
                        uniqueId = "post_comment_${postId}$acctSuffix",
                        notifId = notifId,
                        mutable = true,
                    ) {
                        putExtra(EXTRA_TARGET_POST_ID, postId)
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.ic_menu_edit,
                            "Comment",
                            commentPi,
                        )
                            .addRemoteInput(commentRemoteInput)
                            .build(),
                    )
                }
            }

            "comment", "reply", "comment_reply" -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
                builder.setCategory(NotificationCompat.CATEGORY_SOCIAL)
                val targetKey = commentId.ifBlank { postId }
                if (targetKey.isNotBlank()) {
                    val likePi = buildReceiverPendingIntent(
                        context = context,
                        action = ACTION_COMMENT_LIKE,
                        uniqueId = "comment_like_${targetKey}$acctSuffix",
                        notifId = notifId,
                        mutable = false,
                    ) {
                        putExtra(EXTRA_TARGET_COMMENT_ID, commentId)
                        putExtra(EXTRA_TARGET_POST_ID, postId)
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.btn_star_big_on,
                            "Like",
                            likePi,
                        ).build(),
                    )

                    val replyRemoteInput = RemoteInput.Builder(KEY_REPLY_TEXT)
                        .setLabel("Reply")
                        .build()
                    val replyPi = buildReceiverPendingIntent(
                        context = context,
                        action = ACTION_COMMENT_REPLY,
                        uniqueId = "comment_reply_${targetKey}$acctSuffix",
                        notifId = notifId,
                        mutable = true,
                    ) {
                        putExtra(EXTRA_TARGET_COMMENT_ID, commentId)
                        putExtra(EXTRA_TARGET_POST_ID, postId)
                        if (recipientUid.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUid)
                        if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
                    }
                    builder.addAction(
                        NotificationCompat.Action.Builder(
                            android.R.drawable.ic_menu_send,
                            "Reply",
                            replyPi,
                        )
                            .addRemoteInput(replyRemoteInput)
                            .build(),
                    )
                }
            }

            "like", "story_like", "comment_like" -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
                builder.setCategory(NotificationCompat.CATEGORY_SOCIAL)
                val viewPi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("view_${kind}_${postId.ifBlank { notifId.toString() }}$acctSuffix").hashCode(),
                    kind = kind,
                    targetTab = targetTab,
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_menu_view,
                        "View",
                        viewPi,
                    ).build(),
                )
            }

            "tip", "transfer", "subscribe", "withdrawal", "kz_reward" -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
                builder.setCategory(NotificationCompat.CATEGORY_STATUS)
                val walletPi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("view_wallet_${kind}_${notifId}$acctSuffix").hashCode(),
                    kind = kind,
                    targetTab = if (kind == "subscribe" && txType.equals("org_verification", ignoreCase = true)) "premium" else "wallet",
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_menu_view,
                        if (kind == "subscribe" && txType.equals("org_verification", ignoreCase = true)) "View Verification" else "View Wallet",
                        walletPi,
                    ).build(),
                )
            }

            "market_trade" -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
                builder.setCategory(NotificationCompat.CATEGORY_STATUS)
                val hasPost = postId.isNotBlank()
                val targetPi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("view_market_${postId.ifBlank { notifId.toString() }}$acctSuffix").hashCode(),
                    kind = kind,
                    targetTab = if (hasPost) "pulse" else "wallet",
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_menu_view,
                        if (hasPost) "View Post" else "View Wallet",
                        targetPi,
                    ).build(),
                )
            }

            "draft_reminder" -> {
                val reminderBody = rawBody.ifBlank { "Your saved draft is ready to finish and post." }
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(reminderBody))
                builder.setCategory(NotificationCompat.CATEGORY_REMINDER)
                val resumePi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("resume_draft_${draftId.ifBlank { notifId.toString() }}$acctSuffix").hashCode(),
                    kind = "draft_reminder",
                    targetTab = "compose",
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                    draftId = draftId,
                    draftKind = draftKind,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_menu_edit,
                        "Resume Draft",
                        resumePi,
                    ).build(),
                )
            }

            "scheduled_published" -> {
                val pubBody = rawBody.ifBlank { "Your scheduled post is now live." }
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(pubBody))
                builder.setCategory(NotificationCompat.CATEGORY_SOCIAL)
                val viewPi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("view_sched_${postId.ifBlank { notifId.toString() }}$acctSuffix").hashCode(),
                    kind = "scheduled_published",
                    targetTab = targetTab.ifBlank {
                        when (postKind.lowercase()) {
                            "squad" -> "squads"
                            "reel" -> "reels"
                            else -> "pulse"
                        }
                    },
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_menu_view,
                        "View Post",
                        viewPi,
                    ).build(),
                )
            }

            "game" -> {
                builder.setPriority(NotificationCompat.PRIORITY_HIGH)
                builder.setCategory(NotificationCompat.CATEGORY_SOCIAL)
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
                val playPi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("play_game_${notifId}$acctSuffix").hashCode(),
                    kind = "game",
                    targetTab = "games",
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                    gameSessionId = gameSessionId,
                    gameType = gameType,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_media_play,
                        "Play Now",
                        playPi,
                    ).build(),
                )
            }

            "missed_call" -> {
                builder.setPriority(NotificationCompat.PRIORITY_HIGH)
                builder.setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
                builder.setDefaults(NotificationCompat.DEFAULT_ALL)
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody.ifBlank { "You missed a call on Kruz." }))
                val callsPi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("open_missed_call_${notifId}$acctSuffix").hashCode(),
                    kind = "missed_call",
                    targetTab = "calls",
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.sym_call_missed,
                        "Open Calls",
                        callsPi,
                    ).build(),
                )
            }

            "login_alert" -> {
                builder.setPriority(NotificationCompat.PRIORITY_MAX)
                builder.setCategory(NotificationCompat.CATEGORY_STATUS)
                builder.setDefaults(NotificationCompat.DEFAULT_ALL)
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody.ifBlank { "A new sign-in was detected on your Kruz account." }))
                val reviewPi = buildMainActivityPendingIntent(
                    context = context,
                    requestCode = ("review_login_${notifId}$acctSuffix").hashCode(),
                    kind = "login_alert",
                    targetTab = "settings",
                    postId = postId,
                    commentId = commentId,
                    convId = convId,
                    commSlug = commSlug,
                    actorHandle = actorHandle,
                    postKind = postKind,
                    txType = txType,
                    recipientUserId = recipientUid,
                    recipientHandle = recipientHandle,
                )
                builder.addAction(
                    NotificationCompat.Action.Builder(
                        android.R.drawable.ic_lock_lock,
                        "Review Devices",
                        reviewPi,
                    ).build(),
                )
            }

            else -> {
                builder.setStyle(NotificationCompat.BigTextStyle().bigText(rawBody))
            }
        }

        if (kind in setOf(
                "post", "suggested_post", "suggested", "community_post",
                "quote", "like", "repost", "mention",
                "reply", "comment", "comment_reply", "story_like", "comment_like",
                "scheduled_published",
            )
        ) {
            when {
                postMediaBitmap != null -> {
                    builder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(postMediaBitmap)
                            .bigLargeIcon(badgedIcon)
                            .setBigContentTitle(rawTitle)
                            .setSummaryText(rawBody),
                    )
                }
                customEmojiBitmap != null -> {
                    builder.setStyle(
                        NotificationCompat.BigPictureStyle()
                            .bigPicture(customEmojiBitmap)
                            .bigLargeIcon(badgedIcon)
                            .setBigContentTitle(rawTitle)
                            .setSummaryText(rawBody.ifBlank { "Emoji" }),
                    )
                }
            }
        }

        return builder.build()
    }

    private fun buildMainActivityPendingIntent(
        context: Context,
        requestCode: Int,
        kind: String,
        targetTab: String,
        postId: String,
        commentId: String,
        convId: String,
        commSlug: String,
        actorHandle: String,
        postKind: String,
        txType: String,
        recipientUserId: String,
        recipientHandle: String,
        draftId: String = "",
        draftKind: String = "",
        gameSessionId: String = "",
        gameType: String = "",
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (kind.isNotBlank()) putExtra(EXTRA_NOTIF_KIND, kind)
            if (targetTab.isNotBlank()) putExtra(EXTRA_TARGET_TAB, targetTab)
            if (postId.isNotBlank()) putExtra(EXTRA_TARGET_POST_ID, postId)
            if (commentId.isNotBlank()) putExtra(EXTRA_TARGET_COMMENT_ID, commentId)
            if (convId.isNotBlank()) putExtra(EXTRA_TARGET_CONV_ID, convId)
            if (commSlug.isNotBlank()) putExtra(EXTRA_TARGET_COMMUNITY_SLUG, commSlug)
            if (actorHandle.isNotBlank()) putExtra(EXTRA_ACTOR_HANDLE, actorHandle)
            if (postKind.isNotBlank()) putExtra(EXTRA_POST_KIND, postKind)
            if (txType.isNotBlank()) putExtra(EXTRA_TX_TYPE, txType)
            if (recipientUserId.isNotBlank()) putExtra(EXTRA_RECIPIENT_USER_ID, recipientUserId)
            if (recipientHandle.isNotBlank()) putExtra(EXTRA_RECIPIENT_HANDLE, recipientHandle)
            if (draftId.isNotBlank()) putExtra(EXTRA_DRAFT_ID, draftId)
            if (draftKind.isNotBlank()) putExtra(EXTRA_DRAFT_KIND, draftKind)
            if (gameSessionId.isNotBlank()) putExtra(EXTRA_GAME_SESSION_ID, gameSessionId)
            if (gameType.isNotBlank()) putExtra(EXTRA_GAME_TYPE, gameType)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun buildReceiverPendingIntent(
        context: Context,
        action: String,
        uniqueId: String,
        notifId: Int,
        mutable: Boolean,
        fillExtras: Intent.() -> Unit,
    ): PendingIntent {
        val intent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
            this.action = action
            data = Uri.parse("kruz://notif-action/${Uri.encode(uniqueId)}")
            putExtra(EXTRA_NOTIF_INT_ID, notifId)
            fillExtras()
        }
        val mutabilityFlag = if (mutable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else if (mutable) {
            0
        } else {
            PendingIntent.FLAG_IMMUTABLE
        }
        return PendingIntent.getBroadcast(
            context,
            uniqueId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or mutabilityFlag,
        )
    }

    private data class ParsedRecentMessage(
        val senderId: String,
        val senderName: String,
        val body: String,
        val rawBody: String,
        val mediaType: String,
        val mediaUrl: String,
        val customEmojiUrl: String,
        val timestampMs: Long,
    )

    private fun cleanJsonString(o: org.json.JSONObject, key: String): String {
        if (!o.has(key) || o.isNull(key)) return ""
        val v = o.optString(key, "").trim()
        return if (v.isEmpty() || v.equals("null", ignoreCase = true)) "" else v
    }

    private fun parseRecentMessages(rawJson: String?): List<ParsedRecentMessage> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val list = ArrayList<ParsedRecentMessage>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val rawBody = cleanJsonString(o, "body")
            val mediaType = cleanJsonString(o, "media_type").lowercase()
            val mediaUrl = firstNonBlank(cleanJsonString(o, "media_url"), cleanJsonString(o, "sticker_url"))
            val customEmojiUrl = cleanJsonString(o, "custom_emoji_url")
            val sanitized = when {
                mediaType == "sticker" -> "Sticker"
                mediaType == "gif" -> "GIF"
                else -> sanitizeGameBody(rawBody)
            }
            if (sanitized.isEmpty() && mediaUrl.isEmpty() && customEmojiUrl.isEmpty()) continue
            val senderName = firstNonBlank(
                cleanJsonString(o, "sender_name"),
                cleanJsonString(o, "sender_handle"),
                "Member",
            )
            val senderId = cleanJsonString(o, "sender_id")
            val ts = parseIsoTimestampMs(cleanJsonString(o, "created_at"))
            list.add(
                ParsedRecentMessage(
                    senderId = senderId,
                    senderName = senderName,
                    body = sanitized,
                    rawBody = rawBody,
                    mediaType = mediaType,
                    mediaUrl = mediaUrl,
                    customEmojiUrl = customEmojiUrl,
                    timestampMs = ts,
                ),
            )
        }
        return list
    }

    private fun parseIsoTimestampMs(iso: String): Long {
        if (iso.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
        )
        for (pat in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pat, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return 0L
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun firstNonBlank(vararg values: String?): String {
        for (v in values) {
            val trimmed = v?.trim()
            if (!trimmed.isNullOrEmpty() && !trimmed.equals("null", ignoreCase = true)) {
                return trimmed
            }
        }
        return ""
    }
}
