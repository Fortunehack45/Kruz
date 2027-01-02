package com.kruz.app.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.kruz.app.MainActivity
import com.kruz.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class KruzNowPlayingState(
    val mediaId: String,
    val kind: String, // "space_replay" | "live_space" | "video" | "reel"
    val title: String,
    val subtitle: String,
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val canSeek: Boolean = true,
)

/**
 * Process-wide bridge syncing Kruz Space Replays, Live Spaces, Videos, and Reels with
 * Android's system MediaSession + Notification.MediaStyle dropdown player.
 */
object KruzMediaSessionBridge {
    internal const val ACTION_PLAY_PAUSE = "com.kruz.app.media.ACTION_PLAY_PAUSE"
    internal const val ACTION_REWIND = "com.kruz.app.media.ACTION_REWIND"
    internal const val ACTION_FORWARD = "com.kruz.app.media.ACTION_FORWARD"
    internal const val ACTION_STOP = "com.kruz.app.media.ACTION_STOP"
    internal const val ACTION_UPDATE = "com.kruz.app.media.ACTION_UPDATE"

    val activeState = mutableStateOf<KruzNowPlayingState?>(null)

    @Volatile internal var onPlayPause: (() -> Unit)? = null
    @Volatile internal var onSeekTo: ((Long) -> Unit)? = null
    @Volatile internal var onSkipBy: ((Long) -> Unit)? = null
    @Volatile internal var onStop: (() -> Unit)? = null

    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    fun update(
        context: Context,
        state: KruzNowPlayingState,
        onPlayPause: () -> Unit,
        onSeekTo: (Long) -> Unit = {},
        onSkipBy: (Long) -> Unit = {},
        onStop: () -> Unit = {},
    ) {
        this.onPlayPause = onPlayPause
        this.onSeekTo = onSeekTo
        this.onSkipBy = onSkipBy
        this.onStop = onStop
        activeState.value = state
        if (isRobolectric) return
        val existing = KruzMediaPlaybackService.activeInstance
        if (existing != null) {
            existing.renderCurrentState()
            return
        }
        val appCtx = context.applicationContext
        val intent = Intent(appCtx, KruzMediaPlaybackService::class.java).apply {
            action = ACTION_UPDATE
        }
        runCatching {
            val needsForeground = state.isPlaying || state.kind == "space_replay" || state.kind == "live_space"
            if (needsForeground && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(appCtx, intent)
            } else {
                appCtx.startService(intent)
            }
        }
    }

    fun syncPosition(
        mediaId: String,
        positionMs: Long,
        durationMs: Long,
        isPlaying: Boolean,
        speed: Float = 1f,
    ) {
        val current = activeState.value ?: return
        if (current.mediaId != mediaId) return
        val next = current.copy(
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            isPlaying = isPlaying,
            speed = speed,
            canSeek = true,
        )
        activeState.value = next
        if (isRobolectric) return
        KruzMediaPlaybackService.activeInstance?.updatePlaybackStateInPlace(next)
    }

    fun clear(context: Context, mediaId: String? = null) {
        val current = activeState.value
        if (mediaId != null && current != null && current.mediaId != mediaId) return
        activeState.value = null
        onPlayPause = null
        onSeekTo = null
        onSkipBy = null
        onStop = null
        if (isRobolectric) return
        runCatching {
            context.applicationContext.stopService(Intent(context.applicationContext, KruzMediaPlaybackService::class.java))
        }
    }
}

class KruzMediaPlaybackService : Service() {
    companion object {
        private const val CHANNEL_ID = "kruz_media_playback"
        private const val NOTIF_ID = 4401
        internal val artCache = object : android.util.LruCache<String, Bitmap>(com.kruz.app.util.KruzMemoryBudget.current.artworkCacheKb) {
            override fun sizeOf(key: String, value: Bitmap): Int =
                com.kruz.app.util.KruzMemoryBudget.bitmapSizeKb(value)
        }
        internal fun resizeArtCache(maxKb: Int) { artCache.resize(maxKb.coerceAtLeast(256)) }
        internal fun trimArtCache(fraction: Float) {
            if (fraction <= 0f) artCache.evictAll()
            else artCache.trimToSize((artCache.maxSize() * fraction.coerceIn(0f, 1f)).toInt())
        }
        internal fun currentArtCacheKb(): Int = artCache.size()
        @Volatile internal var activeInstance: KruzMediaPlaybackService? = null
    }

    private var mediaSession: MediaSession? = null
    private var notifMgr: NotificationManager? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var noisyRegistered = false
    private var loadingArtUrl: String? = null
    private var lastMetadataDurationMs: Long = -2L
    private var lastMetadataMediaId: String? = null

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                hasAudioFocus = false
                if (KruzMediaSessionBridge.activeState.value?.isPlaying == true) {
                    KruzMediaSessionBridge.onPlayPause?.invoke()
                }
            }
        }
    }

    private fun requestMediaFocus() {
        val am = audioManager ?: return
        if (hasAudioFocus) return
        val granted = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build(),
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(audioFocusListener)
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN,
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }.getOrDefault(false)
        hasAudioFocus = granted
    }

    private fun abandonMediaFocus() {
        val am = audioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusListener)
            }
        }
        hasAudioFocus = false
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                val st = KruzMediaSessionBridge.activeState.value
                if (st?.isPlaying == true) {
                    KruzMediaSessionBridge.onPlayPause?.invoke()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        activeInstance = this
        notifMgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        ensureChannel()

        val session = MediaSession(this, "KruzMediaSession").apply {
            @Suppress("DEPRECATION")
            setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS,
            )
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() {
                        if (KruzMediaSessionBridge.activeState.value?.isPlaying == false) {
                            KruzMediaSessionBridge.onPlayPause?.invoke()
                        }
                    }

                    override fun onPause() {
                        if (KruzMediaSessionBridge.activeState.value?.isPlaying == true) {
                            KruzMediaSessionBridge.onPlayPause?.invoke()
                        }
                    }

                    override fun onRewind() {
                        KruzMediaSessionBridge.onSkipBy?.invoke(-15_000L)
                    }

                    override fun onFastForward() {
                        KruzMediaSessionBridge.onSkipBy?.invoke(15_000L)
                    }

                    override fun onSeekTo(pos: Long) {
                        KruzMediaSessionBridge.onSeekTo?.invoke(pos.coerceAtLeast(0L))
                    }

                    override fun onStop() {
                        val cb = KruzMediaSessionBridge.onStop
                        abandonMediaFocus()
                        KruzMediaSessionBridge.clear(this@KruzMediaPlaybackService)
                        cb?.invoke()
                        stopForegroundCompat()
                        stopSelf()
                    }
                },
            )
            isActive = true
        }
        mediaSession = session

        runCatching {
            ContextCompat.registerReceiver(
                this,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            KruzMediaSessionBridge.ACTION_PLAY_PAUSE -> {
                KruzMediaSessionBridge.onPlayPause?.invoke()
            }
            KruzMediaSessionBridge.ACTION_REWIND -> {
                KruzMediaSessionBridge.onSkipBy?.invoke(-15_000L)
            }
            KruzMediaSessionBridge.ACTION_FORWARD -> {
                KruzMediaSessionBridge.onSkipBy?.invoke(15_000L)
            }
            KruzMediaSessionBridge.ACTION_STOP -> {
                val cb = KruzMediaSessionBridge.onStop
                abandonMediaFocus()
                KruzMediaSessionBridge.clear(this)
                cb?.invoke()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                renderCurrentState()
            }
        }
        return START_NOT_STICKY
    }

    internal fun renderCurrentState() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            mainHandler.post { renderCurrentState() }
            return
        }
        val state = KruzMediaSessionBridge.activeState.value ?: run {
            stopForegroundCompat()
            stopSelf()
            return
        }
        val session = mediaSession ?: return
        val artUrl = state.artworkUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
        val cachedArt = artUrl?.let { artCache.get(it) }

        if (artUrl != null && cachedArt == null && loadingArtUrl != artUrl) {
            loadingArtUrl = artUrl
            serviceScope.launch {
                val bmp = fetchArtworkBitmap(artUrl)
                if (bmp != null) {
                    artCache.put(artUrl, bmp)
                    if (KruzMediaSessionBridge.activeState.value?.artworkUrl == artUrl) {
                        renderNotificationAndSession(KruzMediaSessionBridge.activeState.value ?: return@launch, bmp)
                    }
                }
            }
        }

        renderNotificationAndSession(state, cachedArt)
    }

    internal fun updatePlaybackStateInPlace(state: KruzNowPlayingState) {
        val session = mediaSession ?: return
        val targetDur = if (state.canSeek && state.durationMs > 0L) state.durationMs else -1L
        if (lastMetadataMediaId != state.mediaId || lastMetadataDurationMs != targetDur) {
            val artUrl = state.artworkUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            val art = artUrl?.let { artCache.get(it) }
            val cleanTitle = state.title.ifBlank { "Kruz Media" }
            val cleanSub = state.subtitle.ifBlank { "Kruz" }
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, cleanTitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, cleanTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, cleanSub)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, cleanSub)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, "Kruz Spaces")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, targetDur)
                .apply {
                    if (art != null) {
                        putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                        putBitmap(MediaMetadata.METADATA_KEY_ART, art)
                        putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, art)
                    }
                }
                .build()
            session.setMetadata(metadata)
            lastMetadataMediaId = state.mediaId
            lastMetadataDurationMs = targetDur
        }
        if (state.isPlaying) requestMediaFocus() else abandonMediaFocus()
        val pbState = PlaybackState.Builder()
            .setActions(buildLongActions(state))
            .setState(
                if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                state.positionMs.coerceAtLeast(0L),
                if (state.isPlaying) state.speed else 0f,
            )
            .build()
        session.setPlaybackState(pbState)
    }

    private fun renderNotificationAndSession(state: KruzNowPlayingState, art: Bitmap?) {
        val session = mediaSession ?: return
        val targetDur = if (state.canSeek && state.durationMs > 0L) state.durationMs else -1L
        lastMetadataMediaId = state.mediaId
        lastMetadataDurationMs = targetDur
        val cleanTitle = state.title.ifBlank { "Kruz Media" }
        val cleanSub = state.subtitle.ifBlank { "Kruz" }
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, cleanTitle)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, cleanTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, cleanSub)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, cleanSub)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, "Kruz Spaces")
            .putLong(MediaMetadata.METADATA_KEY_DURATION, targetDur)
            .apply {
                if (art != null) {
                    putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                    putBitmap(MediaMetadata.METADATA_KEY_ART, art)
                    putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, art)
                }
            }
            .build()
        session.setMetadata(metadata)
        session.isActive = true

        if (state.isPlaying) requestMediaFocus() else abandonMediaFocus()

        val actionsMask = buildLongActions(state)
        val pbState = PlaybackState.Builder()
            .setActions(actionsMask)
            .setState(
                if (state.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                state.positionMs.coerceAtLeast(0L),
                if (state.isPlaying) state.speed else 0f,
            )
            .build()
        session.setPlaybackState(pbState)

        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            when {
                state.mediaId.startsWith("space:") -> {
                    val sid = state.mediaId.removePrefix("space:")
                    if (sid.isNotBlank()) data = android.net.Uri.parse("kruz://shortcut/space/${android.net.Uri.encode(sid)}")
                }
                state.mediaId.startsWith("replay:") -> {
                    val sid = state.mediaId.removePrefix("replay:")
                    if (sid.isNotBlank()) data = android.net.Uri.parse("kruz://shortcut/space/${android.net.Uri.encode(sid)}?replay=1")
                }
            }
        }
        val contentPi = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val largeIcon = art ?: runCatching {
            BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
        }.getOrNull()

        builder
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(0xFFFF4F04.toInt())
            .setContentTitle(state.title.ifBlank { "Kruz" })
            .setContentText(state.subtitle.ifBlank { kindLabel(state.kind) })
            .setContentIntent(contentPi)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(state.isPlaying)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .apply {
                if (largeIcon != null) setLargeIcon(largeIcon)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    setColorized(false)
                }
            }

        var actionCount = 0
        if (state.canSeek) {
            builder.addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_rew,
                    "-15s",
                    serviceActionIntent(KruzMediaSessionBridge.ACTION_REWIND, 101),
                ).build(),
            )
            actionCount += 1
        }

        val toggleIdx = actionCount
        builder.addAction(
            Notification.Action.Builder(
                if (state.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (state.isPlaying) "Pause" else "Play",
                serviceActionIntent(KruzMediaSessionBridge.ACTION_PLAY_PAUSE, 102),
            ).build(),
        )
        actionCount += 1

        if (state.canSeek) {
            builder.addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_ff,
                    "+15s",
                    serviceActionIntent(KruzMediaSessionBridge.ACTION_FORWARD, 103),
                ).build(),
            )
            actionCount += 1
        }

        val stopIdx = actionCount
        builder.addAction(
            Notification.Action.Builder(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Close",
                serviceActionIntent(KruzMediaSessionBridge.ACTION_STOP, 104),
            ).build(),
        )

        val style = Notification.MediaStyle().setMediaSession(session.sessionToken)
        if (state.canSeek) {
            style.setShowActionsInCompactView(0, toggleIdx, 2)
        } else {
            style.setShowActionsInCompactView(toggleIdx, stopIdx)
        }
        builder.setStyle(style)

        // Pure Notification.MediaStyle ensures OEM islands (Tecno Dynamic Port, Infinix Magic Ring,
        // Xiaomi HyperOS, OnePlus Fluid Cloud, Samsung Now Bar) and Android SystemUI Media Carousel
        // render native transport controls cleanly without conflicting with Android 16 Live Update promotion rules.
        val notif = builder.build()
        val keepForeground = state.isPlaying ||
            (state.kind == "space_replay" && KruzSpaceReplayEngine.isBuffering)
        if (keepForeground) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
                } else {
                    startForeground(NOTIF_ID, notif)
                }
            }.onFailure {
                runCatching { notifMgr?.notify(NOTIF_ID, notif) }
            }
        } else {
            stopForegroundCompat(removeNotification = false)
            runCatching { notifMgr?.notify(NOTIF_ID, notif) }
        }
    }

    private fun buildLongActions(state: KruzNowPlayingState): Long {
        var mask = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP
        if (state.canSeek) {
            mask = mask or
                PlaybackState.ACTION_SEEK_TO or
                PlaybackState.ACTION_REWIND or
                PlaybackState.ACTION_FAST_FORWARD
        }
        return mask
    }

    private fun kindLabel(kind: String): String = when (kind) {
        "live_space" -> "Live Space"
        "space_replay" -> "Space Replay"
        "reel" -> "Kruz Reel"
        else -> "Kruz Video"
    }

    private fun serviceActionIntent(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, KruzMediaPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Media playback",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Controls for Kruz Spaces, replays, reels, and videos"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            notifMgr?.createNotificationChannel(ch)
        }
    }

    private fun stopForegroundCompat(removeNotification: Boolean = true) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(removeNotification)
            }
        }
    }

    private fun fetchArtworkBitmap(urlStr: String): Bitmap? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5_000
            readTimeout = 6_000
            instanceFollowRedirects = true
        }
        try {
            val bytes = conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                val maxBytes = 4 * 1024 * 1024
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) return@runCatching null
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
            if (bytes.isEmpty()) return@runCatching null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            var sample = 1
            while (opts.outWidth / sample > 256 || opts.outHeight / sample > 256) sample *= 2
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                if (com.kruz.app.util.KruzMemoryBudget.current.preferRgb565) {
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        abandonMediaFocus()
        if (noisyRegistered) {
            runCatching { unregisterReceiver(noisyReceiver) }
            noisyRegistered = false
        }
        serviceScope.cancel()
        mediaSession?.let { s ->
            runCatching {
                s.isActive = false
                s.release()
            }
        }
        mediaSession = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
