package com.kruz.app.media

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import androidx.media3.extractor.DefaultExtractorsFactory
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
import java.nio.ByteBuffer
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

private fun readU32(buf: ByteArray, off: Int): Long {
    return ((buf[off].toLong() and 0xFFL) shl 24) or
        ((buf[off + 1].toLong() and 0xFFL) shl 16) or
        ((buf[off + 2].toLong() and 0xFFL) shl 8) or
        (buf[off + 3].toLong() and 0xFFL)
}

private fun readU64(buf: ByteArray, off: Int): Long {
    return (readU32(buf, off) shl 32) or readU32(buf, off + 4)
}

private fun boxType(buf: ByteArray, off: Int): String =
    String(buf, off + 4, 4, Charsets.ISO_8859_1)

private inline fun iterateBoxes(
    buf: ByteArray,
    start: Int,
    end: Int,
    action: (offset: Int, headerSize: Int, totalSize: Int, type: String) -> Unit,
) {
    var pos = start
    while (pos + 8 <= end) {
        val sz32 = readU32(buf, pos)
        val type = boxType(buf, pos)
        var hdr = 8
        val szLong: Long = when (sz32) {
            0L -> (end - pos).toLong()
            1L -> {
                if (pos + 16 > end) return
                hdr = 16
                readU64(buf, pos + 8)
            }
            else -> sz32
        }
        if (szLong < hdr || pos + szLong > end) return
        val total = szLong.toInt()
        action(pos, hdr, total, type)
        pos += total
    }
}

private data class Fmp4FragInfo(
    val moofOffset: Int,
    val baseDecodeTime: Long,
    val trunTotalDur: Long,
)

/**
 * Synthesizes an ISO BMFF version-1 `sidx` (Segment Index) box right before the first `moof`
 * for Chromium-recorded fragmented MP4 files that omit `sidx` so Media3 FragmentedMp4Extractor
 * exposes a seekable SeekMap instead of snapping seeks back to 0:00.
 */
internal fun injectFmp4SidxIfMissing(data: ByteArray): ByteArray {
    if (data.size < 32) return data
    var hasMoov = false
    var hasSidx = false
    var trackId = 1
    var timescale = 48_000L
    val frags = ArrayList<Fmp4FragInfo>()
    var validBaseIsMoof = true

    iterateBoxes(data, 0, data.size) { off, hdr, size, type ->
        when (type) {
            "sidx" -> hasSidx = true
            "moov" -> {
                hasMoov = true
                iterateBoxes(data, off + hdr, off + size) { tOff, tHdr, tSize, tType ->
                    if (tType == "trak") {
                        iterateBoxes(data, tOff + tHdr, tOff + tSize) { cOff, cHdr, cSize, cType ->
                            val cPay = cOff + cHdr
                            val cPayLen = cSize - cHdr
                            if (cType == "tkhd" && cPayLen >= 16) {
                                val ver = data[cPay].toInt() and 0xFF
                                val tidOff = cPay + if (ver == 1) 20 else 12
                                if (tidOff + 4 <= cOff + cSize) {
                                    trackId = readU32(data, tidOff).toInt().coerceAtLeast(1)
                                }
                            } else if (cType == "mdia") {
                                iterateBoxes(data, cPay, cOff + cSize) { mOff, mHdr, mSize, mType ->
                                    if (mType == "mdhd") {
                                        val mPay = mOff + mHdr
                                        val ver = data[mPay].toInt() and 0xFF
                                        val tsOff = mPay + if (ver == 1) 20 else 12
                                        if (tsOff + 4 <= mOff + mSize) {
                                            val ts = readU32(data, tsOff)
                                            if (ts > 0L) timescale = ts
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            "moof" -> {
                var tfhdOk = false
                var tfdtVal: Long? = null
                var trunDur = 0L
                iterateBoxes(data, off + hdr, off + size) { trOff, trHdr, trSize, trType ->
                    if (trType == "traf") {
                        iterateBoxes(data, trOff + trHdr, trOff + trSize) { bOff, bHdr, bSize, bType ->
                            val p = bOff + bHdr
                            val end = bOff + bSize
                            when (bType) {
                                "tfhd" -> if (p + 8 <= end) {
                                    val flags = readU32(data, p) and 0xFFFFFFL
                                    tfhdOk = (flags and 0x020000L) != 0L
                                }
                                "tfdt" -> if (p + 8 <= end) {
                                    val ver = data[p].toInt() and 0xFF
                                    tfdtVal = if (ver == 1) {
                                        if (p + 12 <= end) readU64(data, p + 4) else null
                                    } else {
                                        readU32(data, p + 4)
                                    }
                                }
                                "trun" -> if (p + 8 <= end) {
                                    val flags = readU32(data, p) and 0xFFFFFFL
                                    val sampleCount = readU32(data, p + 4).toInt().coerceAtLeast(0)
                                    val hasSampleDur = (flags and 0x000100L) != 0L
                                    if (hasSampleDur && sampleCount > 0) {
                                        var cur = p + 8
                                        if ((flags and 0x000001L) != 0L) cur += 4
                                        if ((flags and 0x000004L) != 0L) cur += 4
                                        var stride = 0
                                        if ((flags and 0x000100L) != 0L) stride += 4
                                        if ((flags and 0x000200L) != 0L) stride += 4
                                        if ((flags and 0x000400L) != 0L) stride += 4
                                        if ((flags and 0x000800L) != 0L) stride += 4
                                        var sum = 0L
                                        var i = 0
                                        while (i < sampleCount && cur + 4 <= end) {
                                            sum += readU32(data, cur)
                                            cur += stride
                                            i += 1
                                        }
                                        trunDur += sum
                                    }
                                }
                            }
                        }
                    }
                }
                if (!tfhdOk || tfdtVal == null) {
                    validBaseIsMoof = false
                } else {
                    frags.add(Fmp4FragInfo(off, tfdtVal!!, trunDur))
                }
            }
        }
    }

    if (hasSidx || !hasMoov || !validBaseIsMoof || frags.size < 2) {
        return data
    }

    val count = frags.size
    val sidxSize = 40 + 12 * count
    val sidx = ByteBuffer.allocate(sidxSize)
    sidx.putInt(sidxSize)
    sidx.put("sidx".toByteArray(Charsets.ISO_8859_1))
    sidx.putInt(1 shl 24) // version 1, flags 0
    sidx.putInt(trackId)
    sidx.putInt(timescale.toInt())
    sidx.putLong(frags[0].baseDecodeTime)
    sidx.putLong(0L) // first_offset = 0 since sidx sits immediately before first moof
    sidx.putShort(0) // reserved
    sidx.putShort(count.toShort())

    var durSum = 0L
    var durCount = 0
    for (i in 0 until count) {
        val cur = frags[i]
        val refSize = if (i + 1 < count) {
            frags[i + 1].moofOffset - cur.moofOffset
        } else {
            data.size - cur.moofOffset
        }
        val subDur = if (i + 1 < count) {
            (frags[i + 1].baseDecodeTime - cur.baseDecodeTime).coerceAtLeast(1L)
        } else {
            when {
                cur.trunTotalDur > 0L -> cur.trunTotalDur
                durCount > 0 -> (durSum / durCount).coerceAtLeast(1L)
                else -> timescale.coerceAtLeast(1L)
            }
        }
        if (i + 1 < count) {
            durSum += subDur
            durCount += 1
        }
        sidx.putInt(refSize and 0x7FFFFFFF)
        sidx.putInt(subDur.coerceIn(1L, 0x7FFFFFFFL).toInt())
        sidx.putInt(0x90000000.toInt()) // starts_with_SAP = 1, SAP_type = 1, SAP_delta_time = 0
    }

    val insertPos = frags[0].moofOffset
    val sidxBytes = sidx.array()
    val out = ByteArray(data.size + sidxBytes.size)
    System.arraycopy(data, 0, out, 0, insertPos)
    System.arraycopy(sidxBytes, 0, out, insertPos, sidxBytes.size)
    System.arraycopy(data, insertPos, out, insertPos + sidxBytes.size, data.size - insertPos)
    return out
}

/**
 * Persistent singleton audio engine for Kruz Space Replays backed by Media3 ExoPlayer.
 * Automatically injects a missing ISO BMFF `sidx` index into cached Chromium fragmented MP4
 * Space recordings so scrubbing and ±15s seeking work accurately without snapping back to 0:00.
 *
 * Audio focus is managed exclusively by [KruzMediaPlaybackService] (`handleAudioFocus = false`).
 */
@OptIn(UnstableApi::class)
object KruzSpaceReplayEngine {
    val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f)
    private const val CACHE_DIR_NAME = "kruz_space_cache"
    private const val MAX_CACHE_BYTES = 25L * 1024L * 1024L
    private const val SEEK_LOCK_WINDOW_MS = 1000L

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
    private var appCtx: Context? = null
    private var tickJob: Job? = null
    private var prepareJob: Job? = null
    private val playGeneration = AtomicLong(0L)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastCapsuleKey: String = ""
    @Volatile private var seekLockUntilMs: Long = 0L
    @Volatile private var pendingSeekTargetMs: Long = -1L

    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    fun openAndPlay(context: Context, space: SpaceItem) {
        val ctx = context.applicationContext
        runOnMain {
            val url = space.audioUrl?.takeIf { it.isNotBlank() } ?: run {
                errorMessage = "No recording available for this Space"
                return@runOnMain
            }
            appCtx = ctx

            if (activeSpace?.id == space.id && exoPlayer != null && errorMessage == null) {
                sheetExpanded = true
                if (!isPlaying && !isBuffering) {
                    togglePlayPause(ctx)
                }
                return@runOnMain
            }

            val token = playGeneration.incrementAndGet()
            releasePlayerOnly()
            activeSpace = space
            activeUrl = url
            sheetExpanded = true
            errorMessage = null
            positionMs = 0L
            seekLockUntilMs = 0L
            pendingSeekTargetMs = -1L
            durationMs = resolveReplayDurationMs(0L, space.durationSec)
            playbackSpeed = 1f
            isPlaying = false
            isBuffering = true

            if (isRobolectric) {
                isBuffering = false
                isPlaying = true
                return@runOnMain
            }

            syncMediaSession(ctx)
            prepareJob = scope.launch {
                val localSeekable = withContext(Dispatchers.IO) {
                    fetchOrGetCachedAudio(ctx, url)?.let { ensureSeekableFmp4File(it) }
                }
                if (playGeneration.get() != token) return@launch
                if (localSeekable != null && localSeekable.exists()) {
                    startExoPlayer(ctx, Uri.fromFile(localSeekable), space.durationSec, token, isLocal = true)
                } else {
                    startExoPlayer(ctx, Uri.parse(url), space.durationSec, token, isLocal = false)
                }
            }
        }
    }

    private fun startExoPlayer(
        ctx: Context,
        mediaUri: Uri,
        serverDurSec: Int?,
        token: Long,
        isLocal: Boolean,
    ) {
        runCatching {
            val extractorsFactory = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setConstantBitrateSeekingAlwaysEnabled(true)
            val dataSourceFactory = KruzVideoDiskCache.buildDataSourceFactory(ctx)
            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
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
                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (playGeneration.get() != token || exoPlayer !== player) return
                    if (reason == Player.DISCONTINUITY_REASON_SEEK || reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT) {
                        val target = pendingSeekTargetMs
                        if (target >= 0L && abs(newPosition.positionMs - target) <= 2_500L) {
                            positionMs = newPosition.positionMs.coerceAtLeast(0L)
                            pendingSeekTargetMs = -1L
                            seekLockUntilMs = 0L
                        }
                    }
                }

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
                            seekLockUntilMs = 0L
                            pendingSeekTargetMs = -1L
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
                    if (isLocal && !remoteUrl.isNullOrBlank()) {
                        releasePlayerOnly(cancelPrepare = false)
                        startExoPlayer(ctx, Uri.parse(remoteUrl), serverDurSec, token, isLocal = false)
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
        runOnMain {
            val player = exoPlayer
            if (player == null) {
                val sp = activeSpace ?: return@runOnMain
                if (ctx != null) openAndPlay(ctx, sp)
                return@runOnMain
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
                        seekLockUntilMs = 0L
                        pendingSeekTargetMs = -1L
                    }
                    player.playbackParameters = PlaybackParameters(playbackSpeed)
                    player.play()
                    isPlaying = true
                    if (ctx != null) startTicker(ctx)
                }
            }
            if (ctx != null) syncMediaSession(ctx)
        }
    }

    fun seekTo(context: Context? = appCtx, targetMs: Long) {
        val ctx = context?.applicationContext ?: appCtx
        runOnMain {
            val maxDur = durationMs.coerceAtLeast(0L)
            val clamped = targetMs.coerceIn(0L, if (maxDur > 0L) maxDur else targetMs.coerceAtLeast(0L))
            positionMs = clamped
            pendingSeekTargetMs = clamped
            seekLockUntilMs = System.currentTimeMillis() + SEEK_LOCK_WINDOW_MS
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
    }

    fun skipBy(context: Context? = appCtx, deltaMs: Long) {
        runOnMain {
            seekTo(context, positionMs + deltaMs)
        }
    }

    fun cycleSpeed(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        runOnMain {
            val curIdx = SPEEDS.indexOfFirst { abs(it - playbackSpeed) < 0.01f }
            val next = SPEEDS[(curIdx + 1) % SPEEDS.size]
            playbackSpeed = next
            exoPlayer?.let { p ->
                runCatching { p.playbackParameters = PlaybackParameters(next) }
            }
            if (ctx != null) syncMediaSession(ctx)
        }
    }

    fun minimize() {
        runOnMain {
            sheetExpanded = false
        }
    }

    fun expand() {
        runOnMain {
            if (activeSpace != null) sheetExpanded = true
        }
    }

    fun pauseIfPlaying(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        runOnMain {
            if (!isPlaying && !isBuffering) return@runOnMain
            runCatching { exoPlayer?.pause() }
            isPlaying = false
            isBuffering = false
            stopTicker()
            if (ctx != null) syncMediaSession(ctx)
        }
    }

    fun stop(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        runOnMain {
            val oldId = activeSpace?.id
            playGeneration.incrementAndGet()
            stopTicker()
            releasePlayerOnly()
            activeSpace = null
            activeUrl = null
            sheetExpanded = false
            isPlaying = false
            isBuffering = false
            positionMs = 0L
            durationMs = 0L
            seekLockUntilMs = 0L
            pendingSeekTargetMs = -1L
            errorMessage = null
            if (ctx != null) {
                KruzMediaSessionBridge.clear(ctx, mediaId = oldId?.let { "replay:$it" })
                if (!oldId.isNullOrBlank()) {
                    com.kruz.app.push.KruzLiveCapsuleHelper.stopLiveSpace(ctx, oldId)
                }
            }
            lastCapsuleKey = ""
        }
    }

    private fun startTicker(ctx: Context) {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (isPlaying) {
                val p = exoPlayer
                val sp = activeSpace
                if (p != null && sp != null) {
                    runCatching {
                        val now = System.currentTimeMillis()
                        val seekLocked = now < seekLockUntilMs
                        if (!seekLocked || p.playbackState != Player.STATE_BUFFERING) {
                            val reportedPos = p.currentPosition.coerceAtLeast(0L)
                            if (!seekLocked || pendingSeekTargetMs < 0L || abs(reportedPos - pendingSeekTargetMs) <= 2_500L) {
                                positionMs = reportedPos
                                if (seekLocked) {
                                    seekLockUntilMs = 0L
                                    pendingSeekTargetMs = -1L
                                }
                            }
                        }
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

    private fun releasePlayerOnly(cancelPrepare: Boolean = true) {
        if (cancelPrepare) {
            prepareJob?.cancel()
            prepareJob = null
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

    private fun ensureSeekableFmp4File(file: File): File {
        return runCatching {
            if (!file.exists() || file.length() > MAX_CACHE_BYTES) return file
            val indexed = File(file.parentFile, file.nameWithoutExtension + ".sidx.m4a")
            if (indexed.exists() && indexed.length() >= file.length()) {
                indexed.setLastModified(System.currentTimeMillis())
                return indexed
            }
            val raw = file.readBytes()
            val patched = injectFmp4SidxIfMissing(raw)
            if (patched === raw) return file
            val tmp = File(file.parentFile, indexed.name + ".tmp")
            tmp.writeBytes(patched)
            if (indexed.exists()) indexed.delete()
            if (!tmp.renameTo(indexed)) {
                tmp.copyTo(indexed, overwrite = true)
                tmp.delete()
            }
            indexed
        }.getOrDefault(file)
    }

    private fun fetchOrGetCachedAudio(ctx: Context, urlStr: String): File? {
        return runCatching {
            val cacheDir = File(ctx.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
            val key = sha256Hex16(urlStr)
            val target = File(cacheDir, "$key.m4a")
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
        val files = cacheDir.listFiles()?.filter { it.isFile && (it.name.endsWith(".m4a") || it.name.endsWith(".bin")) } ?: return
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
