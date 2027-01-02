package com.kruz.app.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.LocationManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.ChatAttachment
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/** Real AAC `.m4a` voice note recorder using Android `MediaRecorder`. */
class KruzVoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outFile: File? = null
    private var startedAtMs: Long = 0L

    fun start(): Boolean = runCatching {
        cancel()
        val f = File(context.cacheDir, "kruz_vn_${System.currentTimeMillis()}.m4a")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        mr.setAudioSource(MediaRecorder.AudioSource.MIC)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        mr.setAudioEncodingBitRate(64_000)
        mr.setAudioSamplingRate(44_100)
        mr.setOutputFile(f.absolutePath)
        mr.prepare()
        mr.start()
        recorder = mr
        outFile = f
        startedAtMs = System.currentTimeMillis()
        true
    }.getOrElse {
        cancel()
        false
    }

    fun elapsedSec(): Int =
        if (startedAtMs == 0L) 0 else ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(0)

    fun stopAndRead(): Pair<ByteArray, String>? {
        val mr = recorder ?: return null
        val f = outFile ?: return null
        val secs = ((System.currentTimeMillis() - startedAtMs) / 1000L).toInt().coerceAtLeast(1)
        val durLabel = "${secs / 60}:${(secs % 60).toString().padStart(2, '0')}"
        recorder = null
        outFile = null
        startedAtMs = 0L
        return runCatching {
            mr.stop()
            mr.release()
            val bytes = if (f.exists()) f.readBytes() else ByteArray(0)
            runCatching { f.delete() }
            if (bytes.isEmpty()) null else bytes to durLabel
        }.getOrElse {
            runCatching { mr.release() }
            runCatching { f.delete() }
            null
        }
    }

    fun cancel() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { outFile?.delete() }
        outFile = null
        startedAtMs = 0L
    }
}

data class KruzVoiceUiState(
    val activeId: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progress: Float = 0f,
    val speed: Float = 1.0f,
)

/**
 * Reliable remote/local voice note player backed by Media3 `ExoPlayer`
 * with SHA-256 disk caching, reactive `StateFlow` updates, and pending-seek support
 * (handles `.m4a` AAC and `.webm` Opus seamlessly across API 24+).
 */
class KruzVoicePlayer(private val appContext: Context? = null) {
    companion object {
        private val activePlayers = java.util.Collections.synchronizedSet(mutableSetOf<KruzVoicePlayer>())

        fun stopAll() {
            val snapshot = synchronized(activePlayers) { activePlayers.toList() }
            snapshot.forEach { it.stop() }
        }

        private fun stopAllExcept(keep: KruzVoicePlayer) {
            val snapshot = synchronized(activePlayers) { activePlayers.filter { it !== keep } }
            snapshot.forEach { it.stop() }
        }

        fun parseDurationLabelMs(label: String?): Long {
            val raw = label?.trim().orEmpty()
            if (raw.isEmpty()) return 0L
            val parts = raw.split(":")
            if (parts.size == 2) {
                val m = parts[0].toLongOrNull() ?: return 0L
                val s = parts[1].toLongOrNull() ?: return 0L
                return ((m * 60L) + s).coerceAtLeast(0L) * 1000L
            }
            if (parts.size == 3) {
                val h = parts[0].toLongOrNull() ?: return 0L
                val m = parts[1].toLongOrNull() ?: return 0L
                val s = parts[2].toLongOrNull() ?: return 0L
                return ((h * 3600L) + (m * 60L) + s).coerceAtLeast(0L) * 1000L
            }
            return 0L
        }

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            val sb = StringBuilder(digest.size * 2)
            for (b in digest) {
                val v = b.toInt() and 0xFF
                sb.append("0123456789abcdef"[v ushr 4])
                sb.append("0123456789abcdef"[v and 0x0F])
            }
            return sb.toString()
        }

        private fun extensionForUrl(url: String): String {
            val clean = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
            return when {
                clean.endsWith(".m4a") -> ".m4a"
                clean.endsWith(".mp4") -> ".mp4"
                clean.endsWith(".aac") -> ".aac"
                clean.endsWith(".mp3") -> ".mp3"
                clean.endsWith(".ogg") || clean.endsWith(".opus") -> ".ogg"
                clean.endsWith(".wav") -> ".wav"
                else -> ".webm"
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _uiState = MutableStateFlow(KruzVoiceUiState())
    val uiState: StateFlow<KruzVoiceUiState> = _uiState.asStateFlow()

    private var exo: androidx.media3.exoplayer.ExoPlayer? = null
    private var legacyMp: MediaPlayer? = null
    private var lastUrl: String? = null
    private var currentListener: androidx.media3.common.Player.Listener? = null
    private var tickerJob: Job? = null
    private var loadJob: Job? = null
    private var playToken: Long = 0L
    private var hintDurationMs: Long = 0L
    private var pendingSeekFraction: Float? = null

    var activeId: String? = null
        private set
    var isPlaying: Boolean = false
        private set
    var isBuffering: Boolean = false
        private set
    var playbackSpeed: Float = 1.0f
        private set

    private fun emitState(
        activeId: String? = this.activeId,
        isPlaying: Boolean = this.isPlaying,
        isBuffering: Boolean = this.isBuffering,
        positionMs: Long = currentPositionMs(),
        durationMs: Long = effectiveDurationMs(),
        progress: Float? = null,
        speed: Float = this.playbackSpeed,
    ) {
        val safeDur = durationMs.coerceAtLeast(0L)
        val safePos = positionMs.coerceAtLeast(0L).let { if (safeDur > 0L) it.coerceAtMost(safeDur) else it }
        val safeProg = (progress ?: if (safeDur > 0L) safePos.toFloat() / safeDur.toFloat() else _uiState.value.progress)
            .coerceIn(0f, 1f)
        _uiState.value = KruzVoiceUiState(
            activeId = activeId,
            isPlaying = isPlaying,
            isBuffering = isBuffering,
            positionMs = safePos,
            durationMs = safeDur,
            progress = if (activeId == null) 0f else safeProg,
            speed = speed,
        )
    }

    private fun effectiveDurationMs(): Long {
        val raw = runCatching {
            val d = exo?.duration ?: legacyMp?.duration?.toLong() ?: 0L
            if (d > 0L && d != androidx.media3.common.C.TIME_UNSET) d else 0L
        }.getOrDefault(0L)
        return if (raw > 0L) raw else hintDurationMs
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (activeId != null && (isPlaying || isBuffering)) {
                val pos = currentPositionMs()
                val dur = effectiveDurationMs()
                val prog = if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else _uiState.value.progress
                emitState(positionMs = pos, durationMs = dur, progress = prog)
                delay(60L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun releaseInternalPlayers() {
        runCatching {
            val e = exo
            currentListener?.let { e?.removeListener(it) }
            e?.stop()
            e?.release()
        }
        currentListener = null
        exo = null
        runCatching { legacyMp?.stop() }
        runCatching { legacyMp?.release() }
        legacyMp = null
    }

    private fun finishCleanly(msgId: String, callback: (() -> Unit)? = null) {
        if (activeId != msgId) return
        playToken++
        loadJob?.cancel()
        loadJob = null
        stopTicker()
        releaseInternalPlayers()
        activePlayers.remove(this)
        activeId = null
        lastUrl = null
        isPlaying = false
        isBuffering = false
        hintDurationMs = 0L
        pendingSeekFraction = null
        emitState(activeId = null, isPlaying = false, isBuffering = false, positionMs = 0L, durationMs = 0L, progress = 0f)
        callback?.invoke()
    }

    private suspend fun resolvePlayableUri(ctx: Context, url: String): Uri = withContext(Dispatchers.IO) {
        if (url.startsWith("file://") || url.startsWith("content://") || url.startsWith("/")) {
            return@withContext if (url.startsWith("/")) Uri.fromFile(File(url)) else Uri.parse(url)
        }
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            return@withContext Uri.parse(url)
        }
        val cacheDir = File(ctx.cacheDir, "kruz_vn_cache")
        if (!cacheDir.exists()) runCatching { cacheDir.mkdirs() }
        val target = File(cacheDir, "${sha256Hex(url)}${extensionForUrl(url)}")
        if (target.exists() && target.length() > 64L) {
            return@withContext Uri.fromFile(target)
        }
        val tmp = File(cacheDir, "${target.name}.part")
        runCatching {
            val conn = URL(url).openConnection().apply {
                connectTimeout = 8000
                readTimeout = 15000
            }
            conn.getInputStream().use { input ->
                tmp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (tmp.length() > 64L) {
                if (target.exists()) target.delete()
                if (tmp.renameTo(target)) {
                    return@withContext Uri.fromFile(target)
                }
            }
            runCatching { tmp.delete() }
        }.onFailure {
            runCatching { tmp.delete() }
        }
        Uri.parse(url)
    }

    fun play(
        msgId: String,
        url: String,
        durationHintLabel: String? = null,
        onFinished: () -> Unit = {},
        onError: ((String) -> Unit)? = null,
    ) {
        val ctx = appContext
        stopAllExcept(this)
        com.kruz.app.media.KruzSpaceReplayEngine.pauseIfPlaying(ctx)

        if (ctx != null) {
            // If same voice note is already loaded & paused, resume from exact position
            if (activeId == msgId && exo != null && lastUrl == url) {
                runCatching {
                    val player = exo!!
                    if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) {
                        player.seekTo(0L)
                    }
                    player.setPlaybackSpeed(playbackSpeed)
                    player.playWhenReady = true
                    player.play()
                    isPlaying = true
                    isBuffering = player.playbackState == androidx.media3.common.Player.STATE_BUFFERING
                    emitState(isPlaying = true, isBuffering = isBuffering)
                    startTicker()
                    return
                }
            }

            val token = ++playToken
            loadJob?.cancel()
            stopTicker()
            releaseInternalPlayers()
            activeId = msgId
            lastUrl = url
            hintDurationMs = parseDurationLabelMs(durationHintLabel)
            pendingSeekFraction = null
            isBuffering = true
            isPlaying = true
            activePlayers.add(this)
            emitState(
                activeId = msgId,
                isPlaying = true,
                isBuffering = true,
                positionMs = 0L,
                durationMs = hintDurationMs,
                progress = 0f,
            )

            loadJob = scope.launch {
                val playableUri = resolvePlayableUri(ctx, url)
                if (token != playToken || activeId != msgId) return@launch
                runCatching {
                    val audioAttrs = androidx.media3.common.AudioAttributes.Builder()
                        .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                        .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_SPEECH)
                        .build()
                    val player = androidx.media3.exoplayer.ExoPlayer.Builder(ctx)
                        .setAudioAttributes(audioAttrs, true)
                        .setHandleAudioBecomingNoisy(true)
                        .build()
                    val listener = object : androidx.media3.common.Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (token != playToken || activeId != msgId) return
                            when (playbackState) {
                                androidx.media3.common.Player.STATE_BUFFERING -> {
                                    isBuffering = true
                                    emitState(isBuffering = true)
                                }
                                androidx.media3.common.Player.STATE_READY -> {
                                    isBuffering = false
                                    val pending = pendingSeekFraction
                                    val dur = effectiveDurationMs()
                                    if (pending != null && dur > 0L) {
                                        pendingSeekFraction = null
                                        val seekMs = (dur * pending).toLong().coerceIn(0L, dur)
                                        player.seekTo(seekMs)
                                        emitState(
                                            isBuffering = false,
                                            positionMs = seekMs,
                                            durationMs = dur,
                                            progress = pending,
                                        )
                                    } else {
                                        emitState(isBuffering = false, durationMs = dur)
                                    }
                                    if (isPlaying) startTicker()
                                }
                                androidx.media3.common.Player.STATE_ENDED -> {
                                    finishCleanly(msgId, onFinished)
                                }
                                else -> Unit
                            }
                        }

                        override fun onIsPlayingChanged(playing: Boolean) {
                            if (token != playToken || activeId != msgId) return
                            isPlaying = playing
                            if (playing) {
                                isBuffering = false
                                emitState(isPlaying = true, isBuffering = false)
                                startTicker()
                            } else if (player.playbackState != androidx.media3.common.Player.STATE_BUFFERING &&
                                player.playbackState != androidx.media3.common.Player.STATE_ENDED
                            ) {
                                stopTicker()
                                emitState(isPlaying = false, isBuffering = false)
                            }
                        }

                        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                            if (token != playToken || activeId != msgId) return
                            finishCleanly(msgId, onFinished)
                            onError?.invoke("Could not play voice note")
                        }
                    }
                    currentListener = listener
                    exo = player
                    player.addListener(listener)
                    player.setPlaybackSpeed(playbackSpeed)
                    player.setMediaItem(androidx.media3.common.MediaItem.fromUri(playableUri))
                    player.prepare()
                    player.playWhenReady = true
                }.onFailure {
                    if (token == playToken && activeId == msgId) {
                        finishCleanly(msgId, onFinished)
                        onError?.invoke("Could not play voice note")
                    }
                }
            }
            return
        }

        // Legacy fallback when constructed without Context
        val token = ++playToken
        loadJob?.cancel()
        stopTicker()
        releaseInternalPlayers()
        activeId = msgId
        lastUrl = url
        hintDurationMs = parseDurationLabelMs(durationHintLabel)
        pendingSeekFraction = null
        activePlayers.add(this)
        isBuffering = true
        isPlaying = true
        emitState(activeId = msgId, isPlaying = true, isBuffering = true, positionMs = 0L, durationMs = hintDurationMs, progress = 0f)
        loadJob = scope.launch {
            val mpFallback = withContext(Dispatchers.IO) {
                runCatching {
                    MediaPlayer().apply {
                        setDataSource(url)
                    }
                }.getOrNull()
            }
            if (token != playToken || activeId != msgId) {
                runCatching { mpFallback?.release() }
                return@launch
            }
            if (mpFallback == null) {
                finishCleanly(msgId, onFinished)
                onError?.invoke("Could not play voice note")
                return@launch
            }
            runCatching {
                mpFallback.apply {
                    setOnPreparedListener { mp ->
                        if (token != playToken || activeId != msgId) return@setOnPreparedListener
                        val pending = pendingSeekFraction
                        if (pending != null && mp.duration > 0) {
                            pendingSeekFraction = null
                            mp.seekTo((mp.duration * pending).toInt())
                        }
                        mp.start()
                        this@KruzVoicePlayer.isBuffering = false
                        this@KruzVoicePlayer.isPlaying = true
                        emitState(isPlaying = true, isBuffering = false)
                        startTicker()
                    }
                    setOnCompletionListener {
                        if (token != playToken || activeId != msgId) return@setOnCompletionListener
                        finishCleanly(msgId, onFinished)
                    }
                    setOnErrorListener { _, _, _ ->
                        if (token != playToken || activeId != msgId) return@setOnErrorListener true
                        finishCleanly(msgId, onFinished)
                        onError?.invoke("Could not play voice note")
                        true
                    }
                    prepareAsync()
                }
                legacyMp = mpFallback
            }.onFailure {
                runCatching { mpFallback.release() }
                finishCleanly(msgId, onFinished)
                onError?.invoke("Could not play voice note")
            }
        }
    }

    fun pause() {
        stopTicker()
        val pos = currentPositionMs()
        val dur = effectiveDurationMs()
        val prog = if (dur > 0L) (pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else _uiState.value.progress
        runCatching {
            exo?.playWhenReady = false
            exo?.pause()
            legacyMp?.pause()
        }
        isPlaying = false
        isBuffering = false
        emitState(isPlaying = false, isBuffering = false, positionMs = pos, durationMs = dur, progress = prog)
    }

    fun toggle(
        msgId: String,
        url: String,
        durationHintLabel: String? = null,
        onFinished: () -> Unit = {},
        onError: ((String) -> Unit)? = null,
    ): Boolean {
        return if (activeId == msgId && (isPlaying || isBuffering)) {
            pause()
            false
        } else {
            play(msgId, url, durationHintLabel = durationHintLabel, onFinished = onFinished, onError = onError)
            true
        }
    }

    fun seekToFraction(fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        val dur = effectiveDurationMs()
        val optimisticPos = if (dur > 0L) (dur * f).toLong().coerceIn(0L, dur) else _uiState.value.positionMs
        runCatching {
            val e = exo
            if (e != null && e.playbackState == androidx.media3.common.Player.STATE_READY && dur > 0L) {
                pendingSeekFraction = null
                e.seekTo(optimisticPos)
                emitState(positionMs = optimisticPos, durationMs = dur, progress = f)
                return
            }
            val lm = legacyMp
            if (lm != null && lm.duration > 0) {
                pendingSeekFraction = null
                lm.seekTo((lm.duration * f).toInt())
                emitState(positionMs = optimisticPos, durationMs = lm.duration.toLong(), progress = f)
                return
            }
            pendingSeekFraction = f
            emitState(positionMs = optimisticPos, durationMs = dur, progress = f)
        }
    }

    fun cycleSpeed(): Float {
        playbackSpeed = when {
            playbackSpeed < 1.25f -> 1.5f
            playbackSpeed < 1.75f -> 2.0f
            else -> 1.0f
        }
        runCatching { exo?.setPlaybackSpeed(playbackSpeed) }
        emitState(speed = playbackSpeed)
        return playbackSpeed
    }

    fun currentPositionMs(): Long = runCatching {
        exo?.currentPosition?.coerceAtLeast(0L)
            ?: legacyMp?.currentPosition?.toLong()?.coerceAtLeast(0L)
            ?: _uiState.value.positionMs
    }.getOrDefault(0L)

    fun durationMs(): Long = effectiveDurationMs()

    fun progress(): Float {
        val d = effectiveDurationMs()
        if (d <= 0L) return _uiState.value.progress
        return (currentPositionMs().toFloat() / d.toFloat()).coerceIn(0f, 1f)
    }

    fun stop() {
        playToken++
        loadJob?.cancel()
        loadJob = null
        stopTicker()
        activePlayers.remove(this)
        releaseInternalPlayers()
        activeId = null
        lastUrl = null
        isPlaying = false
        isBuffering = false
        hintDurationMs = 0L
        pendingSeekFraction = null
        emitState(activeId = null, isPlaying = false, isBuffering = false, positionMs = 0L, durationMs = 0L, progress = 0f)
    }
}

@SuppressLint("MissingPermission")
suspend fun resolveLastKnownLocation(context: Context): Triple<String, String, Pair<Double, Double>>? =
    withContext(Dispatchers.IO) {
        runCatching {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null
            val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.PASSIVE_PROVIDER)
                ?: return@withContext null
            val lat = loc.latitude
            val lng = loc.longitude
            var label = "Current Location"
            var address = String.format(Locale.US, "%.4f, %.4f", lat, lng)
            runCatching {
                @Suppress("DEPRECATION")
                val list = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lng, 1)
                val a = list?.firstOrNull()
                if (a != null) {
                    label = a.featureName?.takeIf { it.isNotBlank() && !it.all { c -> c.isDigit() } }
                        ?: a.subLocality
                        ?: a.locality
                        ?: "Current Location"
                    address = listOfNotNull(a.thoroughfare, a.subLocality, a.locality, a.adminArea)
                        .distinct()
                        .joinToString(", ")
                        .ifBlank { address }
                }
            }
            Triple(label, address, lat to lng)
        }.getOrNull()
    }

/** Clean Kruz Location attachment sheet with real GPS lookup & custom campus pin input. */
@Composable
fun KruzChatLocationSheet(
    campus: String,
    hasLocationPerm: Boolean,
    onRequestPerm: () -> Unit,
    onSendLocation: (ChatAttachment) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    var label by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var coords by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var loadingGps by remember { mutableStateOf(false) }

    LaunchedEffect(hasLocationPerm) {
        if (hasLocationPerm && coords == null) {
            loadingGps = true
            resolveLastKnownLocation(ctx)?.let { (l, a, c) ->
                if (label.isBlank()) label = l
                if (address.isBlank()) address = a
                coords = c
            }
            loadingGps = false
        }
    }

    KruzDraggableSheet(onDismiss = onDismiss, defaultHeightFraction = null, allowExpand = false) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Share Location", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkMuted, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.brand.copy(alpha = 0.12f))
                    .border(1.dp, p.brand.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .clickable {
                        if (!hasLocationPerm) onRequestPerm()
                        else coords?.let { (lat, lng) ->
                            onSendLocation(
                                ChatAttachment(
                                    kind = "location",
                                    label = label.ifBlank { "Current Location" },
                                    address = address.ifBlank { String.format(Locale.US, "%.4f, %.4f", lat, lng) },
                                    lat = lat,
                                    lng = lng,
                                ),
                            )
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(p.brand),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.MapPin, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        when {
                            !hasLocationPerm -> "Use current GPS location"
                            loadingGps -> "Getting location..."
                            coords != null -> "Send current location (${label.ifBlank { "GPS" }})"
                            else -> "Enter a place below"
                        },
                        color = p.inkPrimary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        if (address.isNotBlank()) address else "Tap to allow location access",
                        color = p.inkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            BasicTextField(
                value = label,
                onValueChange = { label = it },
                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
                cursorBrush = SolidColor(p.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bgCard)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    if (label.isEmpty()) Text("Place name (e.g. Main Library, $campus)", color = p.inkMuted, fontSize = 14.sp)
                    inner()
                },
            )

            BasicTextField(
                value = address,
                onValueChange = { address = it },
                textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                cursorBrush = SolidColor(p.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bgCard)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                decorationBox = { inner ->
                    if (address.isEmpty()) Text("Address or landmark (optional)", color = p.inkMuted, fontSize = 13.5.sp)
                    inner()
                },
            )

            val canSend = label.isNotBlank() || coords != null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(if (canSend) p.btnSolidBg else p.bgCard)
                    .clickable(enabled = canSend) {
                        onSendLocation(
                            ChatAttachment(
                                kind = "location",
                                label = label.trim().ifBlank { "Shared Location" },
                                address = address.trim().ifBlank { campus },
                                lat = coords?.first,
                                lng = coords?.second,
                            ),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text("Send location", color = if (canSend) p.btnSolidInk else p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Real Post picker sheet letting users share strictly their OWN Pulse or Squad posts into a DM/group chat. */
@Composable
fun KruzChatPostPickerSheet(
    posts: List<PulsePostItem>,
    squads: List<SquadThreadItem>,
    currentUserHandle: String = "",
    currentUserName: String = "",
    onPick: (ChatAttachment) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val meHandle = currentUserHandle.trim().lowercase().removePrefix("@").removePrefix("u/")
    val meName = currentUserName.trim().lowercase()

    fun isMine(handle: String, authorName: String = ""): Boolean {
        val cleanH = handle.trim().lowercase().removePrefix("@").removePrefix("u/")
        val cleanN = authorName.trim().lowercase()
        return when {
            meHandle.isNotBlank() && cleanH.isNotBlank() -> cleanH == meHandle
            meName.isNotBlank() && cleanN.isNotBlank() -> cleanN == meName
            else -> true
        }
    }

    val entries = remember(posts, squads, q, meHandle, meName) {
        val pulseItems = posts.filter {
            isMine(it.handle, it.authorName) &&
                (q.isEmpty() || it.body.lowercase().contains(q) || it.authorName.lowercase().contains(q) || it.handle.lowercase().contains(q))
        }.take(25).map { post ->
            val firstMedia = post.effectiveMedia.firstOrNull()
            ChatAttachment(
                kind = "post",
                postId = post.id,
                postKind = "pulse",
                authorName = post.authorName,
                authorHandle = post.handle,
                authorAvatarUrl = post.avatarUrl,
                authorIsSquare = post.isSquareAvatar,
                authorVerified = post.verified,
                authorIsGov = post.isGov,
                authorAffiliatedOrg = post.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = post.affiliatedOrgAvatarUrl,
                body = post.body.ifBlank { post.space?.title ?: "Post" },
                mediaUrl = firstMedia?.thumbnailUrl ?: firstMedia?.url,
                isVideo = firstMedia?.isVideo == true,
            )
        }
        val squadItems = squads.filter {
            !it.anonymousMask && isMine(it.author) &&
                (q.isEmpty() || it.title.lowercase().contains(q) || it.body.lowercase().contains(q) || it.community.lowercase().contains(q))
        }.take(15).map { sq ->
            val firstMedia = sq.effectiveMedia.firstOrNull()
            ChatAttachment(
                kind = "post",
                postId = sq.id,
                postKind = "squad",
                authorName = sq.community,
                authorHandle = sq.author,
                authorAvatarUrl = sq.communityAvatarUrl ?: sq.authorAvatarUrl,
                authorIsSquare = sq.authorIsSquare,
                authorVerified = sq.authorVerified,
                authorIsGov = sq.authorIsGov,
                authorAffiliatedOrg = sq.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = sq.affiliatedOrgAvatarUrl,
                body = sq.title.ifBlank { sq.body },
                mediaUrl = firstMedia?.thumbnailUrl ?: firstMedia?.url,
                isVideo = firstMedia?.isVideo == true,
            )
        }
        pulseItems + squadItems
    }

    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.56f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Share a post", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkMuted, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
            }
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                cursorBrush = SolidColor(p.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bgCard)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) Text("Search your posts...", color = p.inkMuted, fontSize = 14.sp)
                    inner()
                },
            )
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
            if (entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp), contentAlignment = Alignment.Center) {
                    Text("You haven't posted anything yet", color = p.inkMuted, fontSize = 13.5.sp)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(entries, key = { "${it.postKind}-${it.postId}" }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(item) }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            KruzAvatar(
                                initials = (item.authorName ?: "K").take(2).uppercase(),
                                colorHex = 0xFF2E323B,
                                drawableRes = null,
                                avatarUrl = item.authorAvatarUrl,
                                size = 34.dp,
                                isSquare = item.authorIsSquare,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.authorName ?: "User", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (item.authorVerified) VerifiedBadge(size = 11.5.dp, isOrg = item.authorIsSquare, isGov = item.authorIsGov)
                                    if (!item.authorAffiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = item.authorAffiliatedOrg, avatarUrl = item.authorAffiliatedOrgAvatarUrl, size = 12.dp)
                                    }
                                    Text(
                                        if (item.postKind == "squad") "Squad" else "Post",
                                        color = p.brand,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(item.body.orEmpty(), color = p.inkSecondary, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (!item.mediaUrl.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF14161C)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KruzMediaImage(
                                        resId = null,
                                        url = item.mediaUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    if (item.isVideo) {
                                        Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                    }
                }
            }
        }
    }
}
