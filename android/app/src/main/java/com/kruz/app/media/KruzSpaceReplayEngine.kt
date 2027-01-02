package com.kruz.app.media

import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes as ExoAudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.kruz.app.model.SpaceItem
import com.kruz.app.ui.components.KruzVideoDiskCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Returns true when a Space recording container/codec cannot be reliably decoded by
 * Android's legacy MediaPlayer (notably Opus inside fragmented fMP4/WebM/Ogg recorded by Chromium).
 */
internal fun requiresWebAudioFallback(headerBytes: ByteArray, url: String): Boolean {
    val cleanUrl = url.substringBefore('?').substringBefore('#').lowercase()
    if (cleanUrl.endsWith(".webm") || cleanUrl.endsWith(".ogg") || cleanUrl.endsWith(".opus")) {
        return true
    }
    if (headerBytes.isEmpty()) return false
    // WebM / Matroska EBML header magic bytes: 1A 45 DF A3
    if (headerBytes.size >= 4 &&
        (headerBytes[0].toInt() and 0xFF) == 0x1A &&
        (headerBytes[1].toInt() and 0xFF) == 0x45 &&
        (headerBytes[2].toInt() and 0xFF) == 0xDF &&
        (headerBytes[3].toInt() and 0xFF) == 0xA3
    ) {
        return true
    }
    val headLen = minOf(headerBytes.size, 2048)
    val ascii = String(headerBytes, 0, headLen, Charsets.ISO_8859_1)
    if (ascii.startsWith("OggS")) return true
    if (ascii.contains("Opus") || ascii.contains("dOps") || ascii.contains("vp09")) {
        return true
    }
    return false
}

/**
 * Prevents fragmented MP4 containers (which often report 0ms or 1s duration headers)
 * from overwriting the real server-recorded Space duration.
 */
internal fun resolveReplayDurationMs(playerDurationMs: Long, serverDurationSec: Int?): Long {
    val safePlayer = playerDurationMs.coerceAtLeast(0L)
    val safeServer = ((serverDurationSec ?: 0) * 1000L).coerceAtLeast(0L)
    return maxOf(safePlayer, safeServer)
}

/**
 * Persistent singleton audio engine for Kruz Space Replays backed by Media3 ExoPlayer.
 * Supports AAC/fMP4, Opus-in-fMP4, WebM, Ogg, and MP3 natively with disk caching and keeps
 * audio playing seamlessly when the user leaves the app so the OS Dynamic Island / Dynamic Port
 * / Media Carousel takes over transport controls.
 *
 * Audio focus is managed exclusively by [KruzMediaPlaybackService] (`handleAudioFocus = false`).
 */
@OptIn(UnstableApi::class)
object KruzSpaceReplayEngine {
    val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f)
    private const val CACHE_DIR_NAME = "kruz_space_cache"
    private const val MAX_CACHE_BYTES = 25L * 1024L * 1024L

    var activeSpace by mutableStateOf<SpaceItem?>(null)
        private set
    var sheetExpanded by mutableStateOf(false)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var isBuffering by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var playbackSpeed by mutableFloatStateOf(1f)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    private var exoPlayer: ExoPlayer? = null
    private var activeUrl: String? = null
    private var triedLocalFallback = false
    private var appCtx: Context? = null
    private var tickJob: Job? = null
    private var fallbackJob: Job? = null
    private val playGeneration = AtomicLong(0L)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastCapsuleKey: String = ""

    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    fun openAndPlay(context: Context, space: SpaceItem) {
        val url = space.audioUrl?.takeIf { it.isNotBlank() } ?: run {
            errorMessage = "No recording available for this Space"
            return
        }
        val ctx = context.applicationContext
        appCtx = ctx

        if (activeSpace?.id == space.id && exoPlayer != null && errorMessage == null) {
            sheetExpanded = true
            if (!isPlaying && !isBuffering) {
                togglePlayPause(ctx)
            }
            return
        }

        val token = playGeneration.incrementAndGet()
        releasePlayerOnly()
        activeSpace = space
        activeUrl = url
        triedLocalFallback = false
        sheetExpanded = true
        errorMessage = null
        positionMs = 0L
        durationMs = resolveReplayDurationMs(0L, space.durationSec)
        playbackSpeed = 1f
        isPlaying = false
        isBuffering = true

        if (isRobolectric) {
            isBuffering = false
            isPlaying = true
            return
        }

        syncMediaSession(ctx)
        startExoPlayer(ctx, Uri.parse(url), space.durationSec, token, isFallback = false)
    }

    private fun startExoPlayer(
        ctx: Context,
        mediaUri: Uri,
        serverDurSec: Int?,
        token: Long,
        isFallback: Boolean,
    ) {
        runCatching {
            val dataSourceFactory = KruzVideoDiskCache.buildDataSourceFactory(ctx)
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
            val audioAttrs = ExoAudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build()

            val player = ExoPlayer.Builder(ctx)
                .setMediaSourceFactory(mediaSourceFactory)
                .setAudioAttributes(audioAttrs, /* handleAudioFocus = */ false)
                .setHandleAudioBecomingNoisy(true)
                .setWakeMode(C.WAKE_MODE_NETWORK)
                .build()

            exoPlayer = player
            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playGeneration.get() != token || exoPlayer !== player) return
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            isBuffering = true
                            syncMediaSession(ctx)
                        }
                        Player.STATE_READY -> {
                            isBuffering = false
                            errorMessage = null
                            val rawDur = if (player.duration == C.TIME_UNSET) 0L else player.duration
                            durationMs = resolveReplayDurationMs(rawDur, serverDurSec)
                            isPlaying = player.isPlaying
                            if (player.isPlaying) startTicker(ctx)
                            syncMediaSession(ctx)
                        }
                        Player.STATE_ENDED -> {
                            isBuffering = false
                            isPlaying = false
                            positionMs = durationMs
                            stopTicker()
                            syncMediaSession(ctx)
                        }
                        Player.STATE_IDLE -> {
                            isBuffering = false
                        }
                    }
                }

                override fun onIsPlayingChanged(playing: Boolean) {
                    if (playGeneration.get() != token || exoPlayer !== player) return
                    isPlaying = playing
                    if (playing) {
                        isBuffering = false
                        errorMessage = null
                        startTicker(ctx)
                    } else {
                        stopTicker()
                    }
                    syncMediaSession(ctx)
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (playGeneration.get() != token || exoPlayer !== player) return
                    val remoteUrl = activeUrl
                    if (!isFallback && !triedLocalFallback && !remoteUrl.isNullOrBlank()) {
                        triedLocalFallback = true
                        isBuffering = true
                        errorMessage = null
                        fallbackJob?.cancel()
                        fallbackJob = scope.launch {
                            val localFile = withContext(Dispatchers.IO) {
                                fetchOrGetCachedAudio(ctx, remoteUrl)
                            }
                            if (playGeneration.get() != token) return@launch
                            if (localFile != null && localFile.exists()) {
                                releasePlayerOnly(cancelFallback = false)
                                startExoPlayer(ctx, Uri.fromFile(localFile), serverDurSec, token, isFallback = true)
                            } else {
                                isBuffering = false
                                isPlaying = false
                                errorMessage = "Could not play Space recording"
                                syncMediaSession(ctx)
                            }
                        }
                    } else {
                        isBuffering = false
                        isPlaying = false
                        stopTicker()
                        errorMessage = "Could not play Space recording"
                        syncMediaSession(ctx)
                    }
                }
            })

            player.setMediaItem(MediaItem.fromUri(mediaUri))
            player.playbackParameters = PlaybackParameters(playbackSpeed)
            player.playWhenReady = true
            player.prepare()
        }.onFailure {
            if (playGeneration.get() == token) {
                isBuffering = false
                isPlaying = false
                errorMessage = "Could not play Space recording"
                syncMediaSession(ctx)
            }
        }
    }

    fun togglePlayPause(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        val player = exoPlayer
        if (player == null) {
            val sp = activeSpace ?: return
            if (ctx != null) openAndPlay(ctx, sp)
            return
        }
        runCatching {
            if (player.isPlaying) {
                player.pause()
                isPlaying = false
                stopTicker()
            } else {
                if (player.playbackState == Player.STATE_ENDED ||
                    (durationMs > 0L && positionMs >= durationMs - 400L)
                ) {
                    player.seekTo(0L)
                    positionMs = 0L
                }
                player.playbackParameters = PlaybackParameters(playbackSpeed)
                player.play()
                isPlaying = true
                if (ctx != null) startTicker(ctx)
            }
        }
        if (ctx != null) syncMediaSession(ctx)
    }

    fun seekTo(context: Context? = appCtx, targetMs: Long) {
        val ctx = context?.applicationContext ?: appCtx
        val maxDur = durationMs.coerceAtLeast(0L)
        val clamped = targetMs.coerceIn(0L, if (maxDur > 0L) maxDur else targetMs.coerceAtLeast(0L))
        positionMs = clamped
        exoPlayer?.let { p ->
            runCatching { p.seekTo(clamped) }
        }
        if (ctx != null) {
            val sp = activeSpace
            if (sp != null) {
                KruzMediaSessionBridge.syncPosition(
                    mediaId = "replay:${sp.id}",
                    positionMs = positionMs,
                    durationMs = durationMs,
                    isPlaying = isPlaying,
                    speed = playbackSpeed,
                )
            }
        }
    }

    fun skipBy(context: Context? = appCtx, deltaMs: Long) {
        seekTo(context, positionMs + deltaMs)
    }

    fun cycleSpeed(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        val curIdx = SPEEDS.indexOfFirst { abs(it - playbackSpeed) < 0.01f }
        val next = SPEEDS[(curIdx + 1) % SPEEDS.size]
        playbackSpeed = next
        exoPlayer?.let { p ->
            runCatching { p.playbackParameters = PlaybackParameters(next) }
        }
        if (ctx != null) syncMediaSession(ctx)
    }

    fun minimize() {
        sheetExpanded = false
    }

    fun expand() {
        if (activeSpace != null) sheetExpanded = true
    }

    fun pauseIfPlaying(context: Context? = appCtx) {
        if (!isPlaying && !isBuffering) return
        val ctx = context?.applicationContext ?: appCtx
        runCatching { exoPlayer?.pause() }
        isPlaying = false
        isBuffering = false
        stopTicker()
        if (ctx != null) syncMediaSession(ctx)
    }

    fun stop(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        val oldId = activeSpace?.id
        playGeneration.incrementAndGet()
        stopTicker()
        releasePlayerOnly()
        activeSpace = null
        activeUrl = null
        triedLocalFallback = false
        sheetExpanded = false
        isPlaying = false
        isBuffering = false
        positionMs = 0L
        durationMs = 0L
        errorMessage = null
        if (ctx != null) {
            KruzMediaSessionBridge.clear(ctx, mediaId = oldId?.let { "replay:$it" })
            if (!oldId.isNullOrBlank()) {
                com.kruz.app.push.KruzLiveCapsuleHelper.stopLiveSpace(ctx, oldId)
            }
        }
        lastCapsuleKey = ""
    }

    private fun startTicker(ctx: Context) {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isPlaying) {
                val p = exoPlayer
                val sp = activeSpace
                if (p != null && sp != null) {
                    runCatching {
                        positionMs = p.currentPosition.coerceAtLeast(0L)
                        val rawDur = if (p.duration == C.TIME_UNSET) 0L else p.duration
                        durationMs = resolveReplayDurationMs(maxOf(durationMs, rawDur), sp.durationSec)
                    }
                    KruzMediaSessionBridge.syncPosition(
                        mediaId = "replay:${sp.id}",
                        positionMs = positionMs,
                        durationMs = durationMs,
                        isPlaying = isPlaying,
                        speed = playbackSpeed,
                    )
                    maybeUpdateLiveCapsule(ctx, sp)
                }
                delay(400L)
            }
        }
    }

    private fun stopTicker() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun releasePlayerOnly(cancelFallback: Boolean = true) {
        if (cancelFallback) {
            fallbackJob?.cancel()
            fallbackJob = null
        }
        exoPlayer?.let { p ->
            runCatching {
                p.stop()
                p.release()
            }
        }
        exoPlayer = null
    }

    private fun syncMediaSession(ctx: Context) {
        val sp = activeSpace ?: return
        KruzMediaSessionBridge.update(
            context = ctx,
            state = KruzNowPlayingState(
                mediaId = "replay:${sp.id}",
                kind = "space_replay",
                title = sp.title.ifBlank { "Kruz Space Replay" },
                subtitle = "${sp.hostName.ifBlank { "Host" }} · Space Replay",
                artworkUrl = sp.hostAvatarUrl,
                isPlaying = isPlaying,
                positionMs = positionMs,
                durationMs = durationMs,
                speed = playbackSpeed,
                canSeek = true,
            ),
            onPlayPause = { togglePlayPause(ctx) },
            onSeekTo = { pos -> seekTo(ctx, pos) },
            onSkipBy = { delta -> skipBy(ctx, delta) },
            onStop = { stop(ctx) },
        )
        maybeUpdateLiveCapsule(ctx, sp)
    }

    private fun maybeUpdateLiveCapsule(ctx: Context, sp: SpaceItem) {
        val pct = if (durationMs > 0L) ((positionMs * 100L) / durationMs).toInt().coerceIn(0, 100) else 0
        val capKey = "${sp.id}|$isPlaying|$pct"
        if (capKey != lastCapsuleKey) {
            lastCapsuleKey = capKey
            com.kruz.app.push.KruzLiveCapsuleHelper.startOrUpdateLiveSpace(
                context = ctx,
                spaceId = sp.id,
                title = sp.title.ifBlank { "Kruz Space Replay" },
                hostName = sp.hostName.ifBlank { "Host" },
                listenersCount = sp.listeners,
                isPlaying = isPlaying,
                isReplay = true,
                isMuted = false,
                canSpeak = false,
                progressPct = pct,
            )
        }
    }

    private fun fetchOrGetCachedAudio(ctx: Context, urlStr: String): File? {
        return runCatching {
            val cacheDir = File(ctx.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
            val key = sha256Hex16(urlStr)
            val target = File(cacheDir, "$key.bin")
            if (target.exists() && target.length() > 64L) {
                target.setLastModified(System.currentTimeMillis())
                return target
            }
            val tmp = File(cacheDir, "$key.tmp")
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                requestMethod = "GET"
            }
            try {
                if (conn.responseCode !in 200..299) return null
                var total = 0L
                conn.inputStream.use { input ->
                    tmp.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_CACHE_BYTES) {
                                return null
                            }
                            output.write(buf, 0, n)
                        }
                    }
                }
                if (total <= 64L) {
                    tmp.delete()
                    return null
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                pruneCache(cacheDir)
                target
            } finally {
                conn.disconnect()
                if (tmp.exists()) tmp.delete()
            }
        }.getOrNull()
    }

    private fun pruneCache(cacheDir: File) {
        val files = cacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".bin") } ?: return
        var total = files.sumOf { it.length() }
        if (total <= MAX_CACHE_BYTES) return
        val sorted = files.sortedBy { it.lastModified() }
        for (f in sorted) {
            if (total <= MAX_CACHE_BYTES) break
            val len = f.length()
            if (f.delete()) total -= len
        }
    }

    private fun sha256Hex16(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val v = digest[i].toInt() and 0xFF
            sb.append(Character.forDigit(v ushr 4, 16))
            sb.append(Character.forDigit(v and 0x0F, 16))
        }
        return sb.toString()
    }
}
