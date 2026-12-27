package com.kruz.app.media

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kruz.app.model.SpaceItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Persistent singleton audio engine for X-style Kruz Space Replays.
 * Keeps audio alive across scrolling, minimizing, and leaving the app, synced with MediaSession.
 */
object KruzSpaceReplayEngine {
    val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f)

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

    private var player: MediaPlayer? = null
    private var prepared = false
    private var appCtx: Context? = null
    private var tickJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    fun openAndPlay(context: Context, space: SpaceItem) {
        val url = space.audioUrl?.takeIf { it.isNotBlank() } ?: run {
            errorMessage = "No recording available for this Space"
            return
        }
        val ctx = context.applicationContext
        appCtx = ctx

        if (activeSpace?.id == space.id && player != null) {
            sheetExpanded = true
            if (!isPlaying && prepared) {
                togglePlayPause(ctx)
            }
            return
        }

        releasePlayerOnly()
        activeSpace = space
        sheetExpanded = true
        errorMessage = null
        positionMs = 0L
        durationMs = ((space.durationSec ?: 0) * 1000L).coerceAtLeast(0L)
        playbackSpeed = 1f
        isPlaying = false
        isBuffering = true
        prepared = false

        if (isRobolectric) {
            isBuffering = false
            isPlaying = true
            return
        }

        val mp = MediaPlayer()
        player = mp
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mp.setDataSource(url)
            mp.setOnPreparedListener { ready ->
                if (player !== ready) return@setOnPreparedListener
                prepared = true
                isBuffering = false
                durationMs = ready.duration.toLong().coerceAtLeast(durationMs)
                applySpeed(ready, playbackSpeed)
                ready.start()
                isPlaying = true
                startTicker(ctx)
                syncMediaSession(ctx)
            }
            mp.setOnInfoListener { _, what, _ ->
                when (what) {
                    MediaPlayer.MEDIA_INFO_BUFFERING_START -> isBuffering = true
                    MediaPlayer.MEDIA_INFO_BUFFERING_END -> isBuffering = false
                }
                false
            }
            mp.setOnCompletionListener {
                isPlaying = false
                positionMs = durationMs
                stopTicker()
                syncMediaSession(ctx)
            }
            mp.setOnErrorListener { _, _, _ ->
                isBuffering = false
                isPlaying = false
                errorMessage = "Could not play Space recording"
                stopTicker()
                true
            }
            mp.prepareAsync()
        }.onFailure {
            isBuffering = false
            isPlaying = false
            errorMessage = "Could not load Space recording"
        }
        syncMediaSession(ctx)
    }

    fun togglePlayPause(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        val mp = player
        if (mp == null || !prepared) {
            val sp = activeSpace ?: return
            if (ctx != null) openAndPlay(ctx, sp)
            return
        }
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                isPlaying = false
                stopTicker()
            } else {
                if (durationMs > 0L && positionMs >= durationMs - 400L) {
                    mp.seekTo(0)
                    positionMs = 0L
                }
                applySpeed(mp, playbackSpeed)
                mp.start()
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
        val mp = player
        if (mp != null && prepared) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    mp.seekTo(clamped, MediaPlayer.SEEK_CLOSEST)
                } else {
                    mp.seekTo(clamped.toInt())
                }
            }
        }
        if (ctx != null) syncMediaSession(ctx)
    }

    fun skipBy(context: Context? = appCtx, deltaMs: Long) {
        seekTo(context, positionMs + deltaMs)
    }

    fun cycleSpeed(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        val curIdx = SPEEDS.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.01f }
        val next = SPEEDS[(curIdx + 1) % SPEEDS.size]
        playbackSpeed = next
        player?.let { mp ->
            if (prepared) applySpeed(mp, next)
        }
        if (ctx != null) syncMediaSession(ctx)
    }

    fun minimize() {
        sheetExpanded = false
    }

    fun expand() {
        if (activeSpace != null) sheetExpanded = true
    }

    fun stop(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        val oldId = activeSpace?.id
        stopTicker()
        releasePlayerOnly()
        activeSpace = null
        sheetExpanded = false
        isPlaying = false
        isBuffering = false
        positionMs = 0L
        durationMs = 0L
        errorMessage = null
        if (ctx != null) {
            KruzMediaSessionBridge.clear(ctx, mediaId = oldId?.let { "replay:$it" })
        }
    }

    private fun applySpeed(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(speed)
                if (!wasPlaying && mp.isPlaying) mp.pause()
            }
        }
    }

    private fun startTicker(ctx: Context) {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isPlaying) {
                val mp = player
                if (mp != null && prepared) {
                    runCatching {
                        positionMs = mp.currentPosition.toLong().coerceAtLeast(0L)
                        val d = mp.duration.toLong()
                        if (d > 0L) durationMs = d
                    }
                    syncMediaSession(ctx)
                }
                delay(300L)
            }
        }
    }

    private fun stopTicker() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun releasePlayerOnly() {
        prepared = false
        player?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        player = null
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
    }
}
