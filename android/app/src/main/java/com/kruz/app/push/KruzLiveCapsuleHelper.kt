package com.kruz.app.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.graphics.drawable.IconCompat
import com.kruz.app.MainActivity
import com.kruz.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

sealed interface KruzCallCapsuleEvent {
    val callId: String

    data class ToggleMute(override val callId: String) : KruzCallCapsuleEvent
    data class EndCall(override val callId: String) : KruzCallCapsuleEvent
}

/**
 * Bidirectional process-wide event bus bridging Live Capsule notification actions
 * (Mute / End) with KruzActiveCallOverlay and KruzRtcBridge.
 */
object KruzCallCapsuleBus {
    private val _events = MutableSharedFlow<KruzCallCapsuleEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<KruzCallCapsuleEvent> = _events.asSharedFlow()

    fun emitToggleMute(callId: String) {
        _events.tryEmit(KruzCallCapsuleEvent.ToggleMute(callId))
    }

    fun emitEndCall(callId: String) {
        _events.tryEmit(KruzCallCapsuleEvent.EndCall(callId))
    }
}

sealed interface KruzSpaceCapsuleEvent {
    val spaceId: String

    data class ToggleMute(override val spaceId: String) : KruzSpaceCapsuleEvent
    data class TogglePlayPause(override val spaceId: String) : KruzSpaceCapsuleEvent
    data class LeaveSpace(override val spaceId: String) : KruzSpaceCapsuleEvent
}

/**
 * Bidirectional process-wide event bus bridging Android 16 Live Updates / OEM Dynamic Island
 * Space actions (Mute, Play/Pause, Leave) with MainActivity and KruzSpaceReplayEngine.
 */
object KruzSpaceCapsuleBus {
    private val _events = MutableSharedFlow<KruzSpaceCapsuleEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<KruzSpaceCapsuleEvent> = _events.asSharedFlow()

    fun emitToggleMute(spaceId: String) {
        _events.tryEmit(KruzSpaceCapsuleEvent.ToggleMute(spaceId))
    }

    fun emitTogglePlayPause(spaceId: String) {
        _events.tryEmit(KruzSpaceCapsuleEvent.TogglePlayPause(spaceId))
    }

    fun emitLeaveSpace(spaceId: String) {
        _events.tryEmit(KruzSpaceCapsuleEvent.LeaveSpace(spaceId))
    }
}

/**
 * Android Live-Capsule Helper (API 24..36):
 * - Android 16 Promoted Ongoing / Live Updates (`android.requestPromotedOngoing` + safe `setShortCriticalText` + reflective API 36.1 `setRequestPromotedOngoing`)
 * - Samsung Now Bar, OnePlus/Oppo Fluid Cloud, Xiaomi HyperOS Dynamic Island, Tecno Dynamic Port via CallStyle / MediaStyle / ProgressStyle
 * - Dedicated silent ongoing channel `kruz_ongoing_live` so updates never re-alert
 */
object KruzLiveCapsuleHelper {
    const val CHANNEL_ONGOING_LIVE = "kruz_ongoing_live"
    const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    const val EXTRA_SHORT_CRITICAL_TEXT = "kruz_short_critical_text"
    const val EXTRA_SPACE_ID = "kruz_space_id"

    const val ACTION_CALL_MUTE_TOGGLE = "com.kruz.app.action.CALL_MUTE_TOGGLE"
    const val ACTION_CALL_HANGUP = "com.kruz.app.action.CALL_HANGUP"
    const val ACTION_SPACE_MUTE_TOGGLE = "com.kruz.app.action.SPACE_MUTE_TOGGLE"
    const val ACTION_SPACE_PLAY_PAUSE = "com.kruz.app.action.SPACE_PLAY_PAUSE"
    const val ACTION_SPACE_LEAVE = "com.kruz.app.action.SPACE_LEAVE"

    private const val UPLOAD_NOTIF_OFFSET = 71000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    fun ongoingCallNotifId(callId: String): Int {
        val h = ("ongoing_call_$callId").hashCode()
        return if (h == 0) 41001 else h
    }

    fun liveSpaceNotifId(spaceId: String): Int {
        val h = ("live_space_$spaceId").hashCode()
        return if (h == 0) 42001 else h
    }

    fun uploadNotifId(uploadId: String): Int {
        val h = ("upload_$uploadId").hashCode()
        return if (h == 0) UPLOAD_NOTIF_OFFSET else h
    }

    fun canPostPromotedNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            val m = nm.javaClass.getMethod("canPostPromotedNotifications")
            (m.invoke(nm) as? Boolean) == true
        }.getOrDefault(false)
    }

    fun openLiveUpdatesSettings(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 36) {
            for (action in listOf(
                "android.settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS",
                "android.settings.APP_NOTIFICATION_PROMOTION_SETTINGS",
            )) {
                val ok = runCatching {
                    val i = Intent(action).apply {
                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(i)
                    true
                }.getOrDefault(false)
                if (ok) return true
            }
        }
        return runCatching {
            val fallback = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
            true
        }.getOrDefault(false)
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ONGOING_LIVE,
            "Live Activities & Ongoing Calls",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Active calls, live audio spaces, and background media uploads"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannel(channel)
    }

    fun applyPromotedOngoingExtras(builder: NotificationCompat.Builder, shortCriticalText: String? = null) {
        val extras = Bundle().apply {
            putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            if (!shortCriticalText.isNullOrBlank()) {
                putString(EXTRA_SHORT_CRITICAL_TEXT, shortCriticalText.take(12))
            }
        }
        builder.addExtras(extras)
        trySetRequestPromotedOngoing(builder, true)
        if (!shortCriticalText.isNullOrBlank()) {
            trySetShortCriticalText(builder, shortCriticalText.take(7))
        }
    }

    fun applyLiveCapsuleMetadata(
        builder: Notification.Builder,
        shortCriticalText: String?,
        progressPct: Int? = null,
    ) {
        val extras = Bundle().apply {
            putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true)
            if (!shortCriticalText.isNullOrBlank()) {
                putString(EXTRA_SHORT_CRITICAL_TEXT, shortCriticalText.take(12))
            }
        }
        builder.addExtras(extras)
        trySetRequestPromotedOngoing(builder, true)
        if (!shortCriticalText.isNullOrBlank()) {
            trySetShortCriticalText(builder, shortCriticalText.take(7))
        }
        if (progressPct != null) {
            val pct = progressPct.coerceIn(0, 100)
            builder.setProgress(100, pct, false)
        }
    }

    internal fun trySetRequestPromotedOngoing(target: Any, requested: Boolean) {
        if (Build.VERSION.SDK_INT < 36) return
        runCatching {
            val method = target.javaClass.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
            method.invoke(target, requested)
        }
    }

    /**
     * Safely invokes API 36 `setShortCriticalText(CharSequence)` when available at runtime,
     * never throwing NoSuchMethodError or SecurityException on API 24-35 or Robolectric.
     */
    internal fun trySetShortCriticalText(target: Any, text: String) {
        if (Build.VERSION.SDK_INT < 36) return
        runCatching {
            val method = target.javaClass.getMethod("setShortCriticalText", CharSequence::class.java)
            method.invoke(target, text)
        }
    }

    fun buildOngoingCallNotification(
        context: Context,
        callId: String,
        displayName: String,
        isVideo: Boolean,
        isMuted: Boolean,
        startedAtMs: Long,
        avatarBitmap: Bitmap? = null,
    ): Notification {
        ensureChannel(context)
        val cleanCallId = callId.ifBlank { "active_call" }
        val cleanTitle = displayName.ifBlank { "Kruz Call" }
        val notifId = ongoingCallNotifId(cleanCallId)

        val badgedIcon = KruzNotificationHelper.composeBadgedAvatarBitmap(
            context = context,
            avatarBitmap = avatarBitmap,
            fallbackLabel = cleanTitle,
            isSquare = false,
        )

        val openCallIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse("kruz://shortcut/call/${Uri.encode(cleanCallId)}?accept=1")
            putExtra(KruzNotificationHelper.EXTRA_NOTIF_KIND, "call")
            putExtra(KruzNotificationHelper.EXTRA_CALL_ID, cleanCallId)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            ("ongoing_open_$cleanCallId").hashCode(),
            openCallIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val hangupIntent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
            action = ACTION_CALL_HANGUP
            data = Uri.parse("kruz://notif-action/call_hangup/${Uri.encode(cleanCallId)}")
            putExtra(KruzNotificationHelper.EXTRA_CALL_ID, cleanCallId)
            putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
        }
        val hangupPi = PendingIntent.getBroadcast(
            context,
            ("ongoing_hangup_$cleanCallId").hashCode(),
            hangupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val muteIntent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
            action = ACTION_CALL_MUTE_TOGGLE
            data = Uri.parse("kruz://notif-action/call_mute/${Uri.encode(cleanCallId)}")
            putExtra(KruzNotificationHelper.EXTRA_CALL_ID, cleanCallId)
            putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
        }
        val mutePi = PendingIntent.getBroadcast(
            context,
            ("ongoing_mute_$cleanCallId").hashCode(),
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val person = Person.Builder()
            .setName(cleanTitle)
            .setKey(cleanCallId)
            .setIcon(IconCompat.createWithBitmap(badgedIcon))
            .setImportant(true)
            .build()

        val callStyle = NotificationCompat.CallStyle
            .forOngoingCall(person, hangupPi)
            .setIsVideo(isVideo)

        val statusLine = buildString {
            append(if (isVideo) "Video call" else "Voice call")
            append(" · ")
            append(if (isMuted) "Muted" else "Live")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_LIVE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(0xFFFF5A36.toInt())
            .setContentTitle(cleanTitle)
            .setContentText(statusLine)
            .setLargeIcon(badgedIcon)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setUsesChronometer(true)
            .setWhen(startedAtMs)
            .setShowWhen(true)
            .setContentIntent(contentPi)
            .setStyle(callStyle)
            .addAction(
                NotificationCompat.Action.Builder(
                    if (isMuted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode,
                    if (isMuted) "Unmute" else "Mute",
                    mutePi,
                ).build(),
            )
            .addAction(
                NotificationCompat.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "End",
                    hangupPi,
                ).build(),
            )

        applyPromotedOngoingExtras(builder, shortCriticalText = if (isMuted) "MUTED" else "LIVE")
        return builder.build()
    }

    fun startOrUpdateOngoingCall(
        context: Context,
        callId: String,
        displayName: String,
        isVideo: Boolean,
        isMuted: Boolean,
        startedAtMs: Long,
        avatarBitmap: Bitmap? = null,
    ) {
        val appCtx = context.applicationContext
        if (!KruzNotificationHelper.hasNotificationPermission(appCtx)) return
        val cleanCallId = callId.ifBlank { "active_call" }
        ensureChannel(appCtx)
        val notif = buildOngoingCallNotification(
            context = appCtx,
            callId = cleanCallId,
            displayName = displayName,
            isVideo = isVideo,
            isMuted = isMuted,
            startedAtMs = startedAtMs,
            avatarBitmap = avatarBitmap,
        )
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(ongoingCallNotifId(cleanCallId), notif)
        }
    }

    fun stopOngoingCall(context: Context, callId: String) {
        val appCtx = context.applicationContext
        val cleanCallId = callId.ifBlank { "active_call" }
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(ongoingCallNotifId(cleanCallId))
        }
    }

    fun buildUploadProgressNotification(
        context: Context,
        uploadId: String,
        title: String,
        progressPct: Int,
        isComplete: Boolean = false,
    ): Notification {
        ensureChannel(context)
        val pct = progressPct.coerceIn(0, 100)
        val cleanTitle = title.ifBlank { if (isComplete) "Upload complete" else "Uploading media..." }
        val statusText = if (isComplete) "Posted to Kruz" else "$pct% uploaded"
        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_LIVE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(0xFFFF5A36.toInt())
            .setContentTitle(cleanTitle)
            .setContentText(statusText)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(!isComplete)
            .setOnlyAlertOnce(true)
            .setAutoCancel(isComplete)
            .setProgress(100, pct, false)

        applyPromotedOngoingExtras(builder, shortCriticalText = if (isComplete) "Done" else "$pct%")
        return builder.build()
    }

    fun updateUploadProgress(
        context: Context,
        uploadId: String,
        title: String,
        progressPct: Int,
    ) {
        val appCtx = context.applicationContext
        if (!KruzNotificationHelper.hasNotificationPermission(appCtx)) return
        ensureChannel(appCtx)
        val notif = buildUploadProgressNotification(
            context = appCtx,
            uploadId = uploadId,
            title = title,
            progressPct = progressPct,
            isComplete = false,
        )
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(uploadNotifId(uploadId), notif)
        }
    }

    fun finishUpload(
        context: Context,
        uploadId: String,
        title: String = "Upload complete",
        success: Boolean = true,
        autoDismissDelayMs: Long = if (success) 2200L else 0L,
    ) {
        val appCtx = context.applicationContext
        val id = uploadNotifId(uploadId)
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!success) {
            runCatching { nm.cancel(id) }
            return
        }
        if (KruzNotificationHelper.hasNotificationPermission(appCtx)) {
            ensureChannel(appCtx)
            val notif = buildUploadProgressNotification(
                context = appCtx,
                uploadId = uploadId,
                title = title,
                progressPct = 100,
                isComplete = true,
            )
            runCatching { nm.notify(id, notif) }
        }
        if (isRobolectric || autoDismissDelayMs <= 0L) {
            runCatching { nm.cancel(id) }
        } else {
            scope.launch {
                delay(autoDismissDelayMs)
                runCatching { nm.cancel(id) }
            }
        }
    }

    /**
     * Builds an Android 16 Promoted Ongoing ("Live Updates") & OEM Dynamic Island notification
     * for Live Spaces and Space Replays. Strictly adheres to `hasPromotableCharacteristics()`:
     * - Standard / BigTextStyle / reflective API 36.1 ProgressStyle (no RemoteViews, no group summary)
     * - `setColorized(false)` and `setOngoing(true)`
     * - `setShortCriticalText` <= 7 chars ("LIVE", "MUTED", "42%", "REPLAY")
     * - Channel `CHANNEL_ONGOING_LIVE` has IMPORTANCE_DEFAULT and silent alerts (`setOnlyAlertOnce(true)`)
     */
    fun buildLiveSpaceNotification(
        context: Context,
        spaceId: String,
        title: String,
        hostName: String,
        listenersCount: Int,
        isPlaying: Boolean = true,
        isReplay: Boolean = false,
        isMuted: Boolean = false,
        canSpeak: Boolean = false,
        progressPct: Int = 0,
        startedAtMs: Long = System.currentTimeMillis(),
        speakerLabel: String = if (isReplay) "Replay" else "Listening",
    ): Notification {
        ensureChannel(context)
        val cleanId = spaceId.ifBlank { "active_space" }
        val cleanTitle = title.ifBlank { if (isReplay) "Kruz Space Replay" else "Live Space" }
        val cleanHost = hostName.ifBlank { "Host" }
        val safeListeners = listenersCount.coerceAtLeast(1)
        val pct = progressPct.coerceIn(0, 100)
        val notifId = liveSpaceNotifId(cleanId)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            data = Uri.parse(
                "kruz://shortcut/space/${Uri.encode(cleanId)}${if (isReplay) "?replay=1" else ""}",
            )
            putExtra(EXTRA_SPACE_ID, cleanId)
        }
        val contentPi = PendingIntent.getActivity(
            context,
            ("space_open_$cleanId").hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val leaveIntent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
            action = ACTION_SPACE_LEAVE
            data = Uri.parse("kruz://notif-action/space_leave/${Uri.encode(cleanId)}")
            putExtra(EXTRA_SPACE_ID, cleanId)
            putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
        }
        val leavePi = PendingIntent.getBroadcast(
            context,
            ("space_leave_$cleanId").hashCode(),
            leaveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val criticalText = when {
            isReplay -> if (isPlaying) "${pct}%" else "PAUSED"
            canSpeak && isMuted -> "MUTED"
            else -> "LIVE"
        }.take(7)

        val statusLine = if (isReplay) {
            "$cleanHost · Replay · $pct%${if (!isPlaying) " · Paused" else ""}"
        } else {
            val roleLabel = speakerLabel.ifBlank { if (canSpeak) "On stage" else "Listening" }
            "$cleanHost · $safeListeners listening · $roleLabel${if (canSpeak && isMuted) " · Muted" else ""}"
        }

        // Android 16 QPR1+ (API 36.1): build directly with platform Notification.Builder so
        // reflective setRequestPromotedOngoing / setShortCriticalText / ProgressStyle actually execute
        // (androidx.core 1.15.0 NotificationCompat.Builder does not expose them).
        if (Build.VERSION.SDK_INT >= 36) {
            val nativeBuilder = Notification.Builder(context, CHANNEL_ONGOING_LIVE)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setColor(0xFFFF4F04.toInt())
                .setColorized(false)
                .setContentTitle(cleanTitle)
                .setContentText(statusLine)
                .setCategory(if (isReplay) Notification.CATEGORY_TRANSPORT else Notification.CATEGORY_EVENT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setAutoCancel(false)
                .setShowWhen(!isReplay)
                .setContentIntent(contentPi)

            if (isReplay) {
                val style = runCatching {
                    val progressStyleClass = Class.forName("android.app.Notification\$ProgressStyle")
                    val segClass = Class.forName("android.app.Notification\$ProgressStyle\$Segment")
                    val instance = progressStyleClass.getDeclaredConstructor().newInstance()
                    val seg = segClass.getConstructor(Int::class.javaPrimitiveType).newInstance(100)
                    runCatching {
                        progressStyleClass.getMethod("setProgressSegments", List::class.java)
                            .invoke(instance, listOf(seg))
                    }
                    progressStyleClass.getMethod("setProgress", Int::class.javaPrimitiveType)
                        .invoke(instance, pct)
                    progressStyleClass.getMethod("setStyledByProgress", Boolean::class.javaPrimitiveType)
                        .invoke(instance, true)
                    instance as? Notification.Style
                }.getOrNull()
                if (style != null) {
                    nativeBuilder.setStyle(style)
                } else {
                    nativeBuilder.setProgress(100, pct, false)
                }

                val playPauseIntent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
                    action = ACTION_SPACE_PLAY_PAUSE
                    data = Uri.parse("kruz://notif-action/space_toggle/${Uri.encode(cleanId)}")
                    putExtra(EXTRA_SPACE_ID, cleanId)
                    putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
                }
                val playPausePi = PendingIntent.getBroadcast(
                    context,
                    ("space_toggle_$cleanId").hashCode(),
                    playPauseIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                nativeBuilder.addAction(
                    Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(
                            context,
                            if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                        ),
                        if (isPlaying) "Pause" else "Play",
                        playPausePi,
                    ).build(),
                )
                nativeBuilder.addAction(
                    Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(
                            context,
                            android.R.drawable.ic_menu_close_clear_cancel,
                        ),
                        "Close",
                        leavePi,
                    ).build(),
                )
            } else {
                nativeBuilder.setWhen(startedAtMs)
                nativeBuilder.setUsesChronometer(true)
                nativeBuilder.setStyle(
                    Notification.BigTextStyle()
                        .setBigContentTitle(cleanTitle)
                        .bigText(statusLine),
                )
                if (canSpeak) {
                    val muteIntent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
                        action = ACTION_SPACE_MUTE_TOGGLE
                        data = Uri.parse("kruz://notif-action/space_mute/${Uri.encode(cleanId)}")
                        putExtra(EXTRA_SPACE_ID, cleanId)
                        putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
                    }
                    val mutePi = PendingIntent.getBroadcast(
                        context,
                        ("space_mute_$cleanId").hashCode(),
                        muteIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    nativeBuilder.addAction(
                        Notification.Action.Builder(
                            android.graphics.drawable.Icon.createWithResource(
                                context,
                                if (isMuted) android.R.drawable.ic_lock_silent_mode_off else android.R.drawable.ic_lock_silent_mode,
                            ),
                            if (isMuted) "Unmute" else "Mute",
                            mutePi,
                        ).build(),
                    )
                }
                nativeBuilder.addAction(
                    Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(
                            context,
                            android.R.drawable.ic_menu_close_clear_cancel,
                        ),
                        "Leave",
                        leavePi,
                    ).build(),
                )
            }

            applyLiveCapsuleMetadata(nativeBuilder, shortCriticalText = criticalText, progressPct = null)
            return nativeBuilder.build()
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ONGOING_LIVE)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(0xFFFF4F04.toInt())
            .setColorized(false)
            .setContentTitle(cleanTitle)
            .setContentText(statusLine)
            .setCategory(if (isReplay) NotificationCompat.CATEGORY_TRANSPORT else NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(false)
            .setShowWhen(true)
            .setWhen(startedAtMs)
            .setContentIntent(contentPi)

        if (isReplay) {
            builder.setProgress(100, pct, false)
            builder.setUsesChronometer(false)
        } else {
            builder.setUsesChronometer(true)
            builder.setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle(cleanTitle)
                    .bigText(statusLine),
            )
        }
        builder.addAction(
            NotificationCompat.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel,
                if (isReplay) "Close" else "Leave",
                leavePi,
            ).build(),
        )
        return builder.build()
    }

    fun startOrUpdateLiveSpace(
        context: Context,
        spaceId: String,
        title: String,
        hostName: String,
        listenersCount: Int,
        isPlaying: Boolean = true,
        isReplay: Boolean = false,
        isMuted: Boolean = false,
        canSpeak: Boolean = false,
        progressPct: Int = 0,
        startedAtMs: Long = System.currentTimeMillis(),
        speakerLabel: String = if (isReplay) "Replay" else "Listening",
    ) {
        val appCtx = context.applicationContext
        // On Android 11–15 (API < 36) or when Live Updates promotion is off, rely solely on
        // KruzMediaPlaybackService's standard MediaSession + MediaStyle capsule (no duplicate notification).
        if (Build.VERSION.SDK_INT < 36 || !canPostPromotedNotifications(appCtx)) return
        if (!KruzNotificationHelper.hasNotificationPermission(appCtx)) return
        val cleanId = spaceId.ifBlank { "active_space" }
        ensureChannel(appCtx)
        val notif = buildLiveSpaceNotification(
            context = appCtx,
            spaceId = cleanId,
            title = title,
            hostName = hostName,
            listenersCount = listenersCount,
            isPlaying = isPlaying,
            isReplay = isReplay,
            isMuted = isMuted,
            canSpeak = canSpeak,
            progressPct = progressPct,
            startedAtMs = startedAtMs,
            speakerLabel = speakerLabel,
        )
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(liveSpaceNotifId(cleanId), notif)
        }
    }

    fun stopLiveSpace(context: Context, spaceId: String) {
        val appCtx = context.applicationContext
        val cleanId = spaceId.ifBlank { "active_space" }
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(liveSpaceNotifId(cleanId))
        }
    }
}
