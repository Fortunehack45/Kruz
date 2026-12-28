package com.kruz.app.push

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import com.kruz.app.MainActivity
import com.kruz.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray

/**
 * Foreground service owning incoming call notification (CallStyle + FullScreenIntent)
 * and looping device ringtone playback (single audio owner; CHANNEL_CALLS is silent/vibrate-only).
 */
class KruzIncomingCallService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaPlayer: MediaPlayer? = null
    private var fallbackRingtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var timeoutJob: Job? = null
    private var avatarJob: Job? = null
    private var currentCallId: String = ""

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_RINGING) {
            stopAudioAndVibration()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val data = extractDataMap(intent)
        val callId = KruzNotificationHelper.firstNonBlank(data["call_id"], data["notification_id"], "call_${System.currentTimeMillis()}")
        val notifId = KruzNotificationHelper.notifIdFor("call", data + ("call_id" to callId))

        if (currentCallId == callId && mediaPlayer != null) {
            return START_NOT_STICKY
        }
        currentCallId = callId
        activeCallId = callId

        KruzNotificationHelper.ensureChannels(this)
        val initialNotif = buildIncomingCallNotification(
            context = this,
            data = data + ("call_id" to callId),
            primaryAvatar = null,
            secondaryAvatar = null,
        )

        val fgStarted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(notifId, initialNotif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(notifId, initialNotif)
            }
        }.isSuccess

        if (!fgStarted) {
            runCatching {
                if (KruzNotificationHelper.hasNotificationPermission(this)) {
                    NotificationManagerCompat.from(this).notify(notifId, initialNotif)
                }
            }
        }

        startAudioAndVibration()

        avatarJob?.cancel()
        avatarJob = serviceScope.launch(Dispatchers.IO) {
            val (primaryUrl, secondaryUrl) = resolveAvatarUrls(data)
            val primaryDef = async { KruzNotificationHelper.fetchAvatarBitmap(primaryUrl) }
            val secondaryDef = async { KruzNotificationHelper.fetchAvatarBitmap(secondaryUrl) }
            val primaryBmp = primaryDef.await()
            val secondaryBmp = secondaryDef.await()
            if (currentCallId == callId && (primaryBmp != null || secondaryBmp != null)) {
                val updated = buildIncomingCallNotification(
                    context = this@KruzIncomingCallService,
                    data = data + ("call_id" to callId),
                    primaryAvatar = primaryBmp,
                    secondaryAvatar = secondaryBmp,
                )
                runCatching {
                    val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.notify(notifId, updated)
                }
            }
        }

        timeoutJob?.cancel()
        timeoutJob = serviceScope.launch {
            delay(RING_TIMEOUT_MS)
            stopAudioAndVibration()
            runCatching {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(notifId)
            }
            stopForegroundCompat()
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun startAudioAndVibration() {
        stopAudioAndVibration()
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL

        if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            val ringtoneUri = runCatching {
                RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_RINGTONE)
                    ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            }.getOrNull()

            if (ringtoneUri != null) {
                val mpStarted = runCatching {
                    val mp = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build(),
                        )
                        setDataSource(this@KruzIncomingCallService, ringtoneUri)
                        isLooping = true
                        setOnPreparedListener { player ->
                            runCatching { player.start() }
                        }
                        prepareAsync()
                    }
                    mediaPlayer = mp
                }.isSuccess

                if (!mpStarted) {
                    runCatching {
                        val rt = RingtoneManager.getRingtone(this, ringtoneUri)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            rt?.isLooping = true
                        }
                        rt?.play()
                        fallbackRingtone = rt
                    }
                }
            }
        }

        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            runCatching {
                val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                vibrator = vib
                if (vib?.hasVibrator() == true) {
                    val pattern = longArrayOf(0L, 650L, 900L)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
                    } else {
                        @Suppress("DEPRECATION")
                        vib.vibrate(pattern, 0)
                    }
                }
            }
        }
    }

    private fun stopAudioAndVibration() {
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null

        runCatching { fallbackRingtone?.stop() }
        fallbackRingtone = null

        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun stopForegroundCompat() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
    }

    override fun onDestroy() {
        timeoutJob?.cancel()
        avatarJob?.cancel()
        stopAudioAndVibration()
        if (activeCallId == currentCallId) {
            activeCallId = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_START_RINGING = "com.kruz.app.call.START_RINGING"
        private const val ACTION_STOP_RINGING = "com.kruz.app.call.STOP_RINGING"
        private const val RING_TIMEOUT_MS = 45_000L

        @Volatile
        var activeCallId: String? = null
            private set

        @Volatile
        private var fallbackRingtoneRef: Ringtone? = null

        fun startIncomingCall(context: Context, data: Map<String, String>) {
            val appCtx = context.applicationContext
            val callId = KruzNotificationHelper.firstNonBlank(data["call_id"], data["notification_id"])
            if (callId.isNotBlank() && activeCallId == callId) return

            KruzNotificationHelper.ensureChannels(appCtx)
            val intent = Intent(appCtx, KruzIncomingCallService::class.java).apply {
                action = ACTION_START_RINGING
                data.forEach { (k, v) -> putExtra("kruz_data_$k", v) }
            }

            val started = runCatching {
                ContextCompat.startForegroundService(appCtx, intent)
            }.isSuccess

            if (!started) {
                // Android 14/15 background FGS fallback: post high-priority CallStyle notification + Ringtone
                runCatching {
                    val notifId = KruzNotificationHelper.notifIdFor("call", data)
                    val notif = buildIncomingCallNotification(appCtx, data, null, null)
                    if (KruzNotificationHelper.hasNotificationPermission(appCtx)) {
                        NotificationManagerCompat.from(appCtx).notify(notifId, notif)
                    }
                    val am = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (am?.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
                        val uri = RingtoneManager.getActualDefaultRingtoneUri(appCtx, RingtoneManager.TYPE_RINGTONE)
                            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                        val rt = uri?.let { RingtoneManager.getRingtone(appCtx, it) }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            rt?.isLooping = true
                        }
                        rt?.play()
                        fallbackRingtoneRef = rt
                    }
                    activeCallId = callId.ifBlank { null }
                }
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            val prevCallId = activeCallId
            activeCallId = null
            runCatching { fallbackRingtoneRef?.stop() }
            fallbackRingtoneRef = null
            if (!prevCallId.isNullOrBlank()) {
                runCatching {
                    val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    nm?.cancel(prevCallId.hashCode().let { if (it == 0) 1 else it })
                }
            }
            runCatching {
                appCtx.stopService(Intent(appCtx, KruzIncomingCallService::class.java))
            }
        }

        internal fun resolveAvatarUrls(data: Map<String, String>): Pair<String?, String?> {
            val callMode = data["call_mode"].orEmpty().lowercase()
            val participants = parseParticipantAvatars(data["participant_avatars"])
            return when (callMode) {
                "group" -> {
                    val groupUrl = KruzNotificationHelper.firstNonBlank(
                        data["group_avatar_url"],
                        data["caller_avatar_url"],
                        data["actor_avatar_url"],
                    ).ifBlank { null }
                    groupUrl to null
                }
                "multi" -> {
                    val firstUrl = KruzNotificationHelper.firstNonBlank(
                        participants.getOrNull(0)?.second,
                        data["caller_avatar_url"],
                        data["actor_avatar_url"],
                    ).ifBlank { null }
                    val secondUrl = participants.getOrNull(1)?.second?.takeIf { it.isNotBlank() }
                    firstUrl to secondUrl
                }
                else -> {
                    val singleUrl = KruzNotificationHelper.firstNonBlank(
                        data["caller_avatar_url"],
                        data["actor_avatar_url"],
                        participants.getOrNull(0)?.second,
                    ).ifBlank { null }
                    singleUrl to null
                }
            }
        }

        fun buildIncomingCallNotification(
            context: Context,
            data: Map<String, String>,
            primaryAvatar: Bitmap? = null,
            secondaryAvatar: Bitmap? = null,
        ): Notification {
            KruzNotificationHelper.ensureChannels(context)
            val callId = KruzNotificationHelper.firstNonBlank(data["call_id"], data["notification_id"], "call")
            val notifId = KruzNotificationHelper.notifIdFor("call", data + ("call_id" to callId))
            val callType = KruzNotificationHelper.firstNonBlank(data["call_type"], "voice").lowercase()
            val callMode = KruzNotificationHelper.firstNonBlank(data["call_mode"], "direct").lowercase()
            val isVideo = callType == "video"

            val callerName = KruzNotificationHelper.firstNonBlank(
                data["caller_name"],
                data["actor_name"],
                data["title"],
                "Kruz User",
            )
            val groupName = KruzNotificationHelper.firstNonBlank(data["group_name"], data["group_title"])
            val participants = parseParticipantAvatars(data["participant_avatars"])

            val displayTitle = when (callMode) {
                "group" -> groupName.ifBlank { KruzNotificationHelper.firstNonBlank(data["title"], "Group Call") }
                "multi" -> KruzNotificationHelper.firstNonBlank(data["title"], "$callerName & others")
                else -> callerName
            }

            val subtitle = when (callMode) {
                "group" -> {
                    val kindTxt = if (isVideo) "Incoming group video call" else "Incoming group voice call"
                    if (callerName.isNotBlank() && callerName != displayTitle) "$kindTxt · $callerName" else kindTxt
                }
                "multi" -> if (isVideo) "Incoming multi-user video call" else "Incoming multi-user voice call"
                else -> if (isVideo) "Incoming video call" else "Incoming voice call"
            }

            val badgedIcon = when (callMode) {
                "multi" -> {
                    val firstLabel = participants.getOrNull(0)?.first ?: callerName
                    val secondLabel = participants.getOrNull(1)?.first ?: "Guest"
                    KruzNotificationHelper.composeMultiCallerAvatarBitmap(
                        context = context,
                        firstAvatar = primaryAvatar,
                        secondAvatar = secondaryAvatar,
                        firstLabel = firstLabel,
                        secondLabel = secondLabel,
                    )
                }
                else -> {
                    KruzNotificationHelper.composeBadgedAvatarBitmap(
                        context = context,
                        avatarBitmap = primaryAvatar,
                        fallbackLabel = displayTitle,
                        isSquare = false,
                    )
                }
            }

            val callerPerson = Person.Builder()
                .setName(displayTitle)
                .setKey(callId)
                .setIcon(IconCompat.createWithBitmap(badgedIcon))
                .setImportant(true)
                .build()

            val answerIntent = Intent(context, MainActivity::class.java).apply {
                action = KruzNotificationHelper.ACTION_CALL_ACCEPT
                setData(Uri.parse("kruz://shortcut/call/${Uri.encode(callId)}?accept=1"))
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(KruzNotificationHelper.EXTRA_NOTIF_KIND, "call")
                putExtra(KruzNotificationHelper.EXTRA_CALL_ID, callId)
                putExtra(KruzNotificationHelper.EXTRA_CALL_TYPE, callType)
                putExtra(KruzNotificationHelper.EXTRA_CALL_MODE, callMode)
                putExtra(KruzNotificationHelper.EXTRA_CALL_INVITE_CODE, data["invite_code"].orEmpty())
                putExtra(KruzNotificationHelper.EXTRA_CALLER_NAME, callerName)
                putExtra(KruzNotificationHelper.EXTRA_CALLER_AVATAR_URL, data["caller_avatar_url"].orEmpty())
                putExtra(KruzNotificationHelper.EXTRA_GROUP_NAME, groupName)
                putExtra(KruzNotificationHelper.EXTRA_GROUP_AVATAR_URL, data["group_avatar_url"].orEmpty())
                putExtra(KruzNotificationHelper.EXTRA_PARTICIPANT_AVATARS, data["participant_avatars"].orEmpty())
            }
            val answerPi = PendingIntent.getActivity(
                context,
                "call_accept_$callId".hashCode(),
                answerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val declineIntent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
                action = KruzNotificationHelper.ACTION_CALL_DECLINE
                setData(Uri.parse("kruz://notif-action/call_decline/${Uri.encode(callId)}"))
                putExtra(KruzNotificationHelper.EXTRA_CALL_ID, callId)
                putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
            }
            val declinePi = PendingIntent.getBroadcast(
                context,
                "call_decline_$callId".hashCode(),
                declineIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val callStyle = NotificationCompat.CallStyle
                .forIncomingCall(callerPerson, declinePi, answerPi)
                .setIsVideo(isVideo)

            return NotificationCompat.Builder(context, KruzNotificationHelper.CHANNEL_CALLS)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setColor(0xFFFF4F04.toInt())
                .setContentTitle(displayTitle)
                .setContentText(subtitle)
                .setLargeIcon(badgedIcon)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(answerPi)
                .setFullScreenIntent(answerPi, true)
                .setStyle(callStyle)
                .build()
        }

        private fun parseParticipantAvatars(rawJson: String?): List<Pair<String, String>> {
            if (rawJson.isNullOrBlank()) return emptyList()
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rawName = if (o.has("name") && !o.isNull("name")) o.optString("name", "") else ""
                    val rawHandle = if (o.has("handle") && !o.isNull("handle")) o.optString("handle", "") else ""
                    val rawAvatar = if (o.has("avatar_url") && !o.isNull("avatar_url")) o.optString("avatar_url", "") else ""
                    val name = KruzNotificationHelper.firstNonBlank(rawName, rawHandle, "Caller")
                    val avatarUrl = KruzNotificationHelper.firstNonBlank(rawAvatar)
                    add(name to avatarUrl)
                }
            }
        }

        private fun extractDataMap(intent: Intent?): Map<String, String> {
            val extras = intent?.extras ?: return emptyMap()
            val map = LinkedHashMap<String, String>()
            for (k in extras.keySet()) {
                if (k.startsWith("kruz_data_")) {
                    val rawKey = k.removePrefix("kruz_data_")
                    extras.getString(k)?.let { map[rawKey] = it }
                }
            }
            return map
        }
    }
}
