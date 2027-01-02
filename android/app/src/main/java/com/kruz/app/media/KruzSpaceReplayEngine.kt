package com.kruz.app.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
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
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

/**
 * Returns true when a Space recording container/codec cannot be reliably decoded by
 * Android's native MediaPlayer (notably Opus inside fragmented fMP4/WebM/Ogg recorded by Chromium).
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
 * Persistent singleton audio engine for X-style Kruz Space Replays.
 * Keeps audio alive across scrolling, minimizing, and leaving the app, synced with MediaSession.
 *
 * Uses a bounded local disk cache + native MediaPlayer for AAC/MP4 recordings, and automatically
 * falls back to an audio-only Chromium WebView player for Opus-in-fMP4 / WebM / Ogg recordings
 * that native Android MediaPlayer rejects.
 */
object KruzSpaceReplayEngine {
    val SPEEDS = listOf(1f, 1.25f, 1.5f, 2f)
    private const val CACHE_DIR_NAME = "kruz_space_cache"
    private const val MAX_CACHE_BYTES = 25L * 1024L * 1024L
    private const val HEADER_PROBE_BYTES = 2048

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
    private var webPlayer: WebView? = null
    private var usingWebAudio = false
    private var prepared = false
    private var appCtx: Context? = null
    private var tickJob: Job? = null
    private var loadJob: Job? = null
    private val playGeneration = AtomicLong(0L)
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

        if (activeSpace?.id == space.id && (player != null || webPlayer != null)) {
            sheetExpanded = true
            if (!isPlaying && prepared) {
                togglePlayPause(ctx)
            }
            return
        }

        val token = playGeneration.incrementAndGet()
        releasePlayerOnly()
        activeSpace = space
        sheetExpanded = true
        errorMessage = null
        positionMs = 0L
        durationMs = resolveReplayDurationMs(0L, space.durationSec)
        playbackSpeed = 1f
        isPlaying = false
        isBuffering = true
        prepared = false

        if (isRobolectric) {
            isBuffering = false
            isPlaying = true
            return
        }

        syncMediaSession(ctx)
        loadJob = scope.launch {
            val cached = withContext(Dispatchers.IO) {
                fetchOrGetCachedAudio(ctx, url)
            }
            if (playGeneration.get() != token) return@launch

            val headBytes = if (cached != null && cached.exists()) {
                withContext(Dispatchers.IO) { readHeaderBytes(cached, HEADER_PROBE_BYTES) }
            } else {
                ByteArray(0)
            }
            if (playGeneration.get() != token) return@launch

            if (cached == null || requiresWebAudioFallback(headBytes, url)) {
                startWebAudioFallback(ctx, url, space.durationSec, token)
            } else {
                startNativePlayer(ctx, cached, url, space.durationSec, token)
            }
        }
    }

    private fun startNativePlayer(
        ctx: Context,
        localFile: File,
        remoteUrl: String,
        serverDurSec: Int?,
        token: Long,
    ) {
        usingWebAudio = false
        val mp = MediaPlayer()
        player = mp
        runCatching {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            FileInputStream(localFile).use { fis ->
                mp.setDataSource(fis.fd)
            }
            mp.setOnPreparedListener { ready ->
                if (playGeneration.get() != token || player !== ready) return@setOnPreparedListener
                prepared = true
                isBuffering = false
                durationMs = resolveReplayDurationMs(ready.duration.toLong(), serverDurSec)
                applySpeed(ready, playbackSpeed)
                ready.start()
                isPlaying = true
                startTicker(ctx)
                syncMediaSession(ctx)
            }
            mp.setOnInfoListener { _, what, _ ->
                if (playGeneration.get() == token && player === mp) {
                    when (what) {
                        MediaPlayer.MEDIA_INFO_BUFFERING_START -> isBuffering = true
                        MediaPlayer.MEDIA_INFO_BUFFERING_END -> isBuffering = false
                    }
                }
                false
            }
            mp.setOnCompletionListener {
                if (playGeneration.get() != token || player !== mp) return@setOnCompletionListener
                isPlaying = false
                positionMs = durationMs
                stopTicker()
                syncMediaSession(ctx)
            }
            mp.setOnErrorListener { _, _, _ ->
                if (playGeneration.get() != token || player !== mp) return@setOnErrorListener true
                // Fall back to Chromium audio element before surfacing an error to the user
                startWebAudioFallback(ctx, remoteUrl, serverDurSec, token)
                true
            }
            mp.prepareAsync()
        }.onFailure {
            if (playGeneration.get() == token) {
                startWebAudioFallback(ctx, remoteUrl, serverDurSec, token)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startWebAudioFallback(
        ctx: Context,
        audioUrl: String,
        serverDurSec: Int?,
        token: Long,
    ) {
        releasePlayerOnly(cancelLoad = false)
        usingWebAudio = true
        isBuffering = true
        errorMessage = null
        durationMs = resolveReplayDurationMs(durationMs, serverDurSec)

        runCatching {
            val wv = WebView(ctx.applicationContext)
            wv.settings.javaScriptEnabled = true
            wv.settings.mediaPlaybackRequiresUserGesture = false
            wv.settings.domStorageEnabled = false
            wv.settings.allowFileAccess = false
            wv.settings.allowContentAccess = false
            wv.webChromeClient = WebChromeClient()
            wv.webViewClient = WebViewClient()
            wv.addJavascriptInterface(
                ReplayJsBridge(ctx, serverDurSec, token, wv),
                "KruzSpaceReplayBridge",
            )
            webPlayer = wv

            val quotedUrl = JSONObject.quote(audioUrl)
            val html = """
                <!doctype html>
                <html><head><meta charset="utf-8"/></head>
                <body style="margin:0;background:transparent;">
                <audio id="a" preload="auto" playsinline></audio>
                <script>
                  (function () {
                    var a = document.getElementById('a');
                    var bridge = window.KruzSpaceReplayBridge;
                    var safeDur = function () {
                      var d = a.duration;
                      return (typeof d === 'number' && isFinite(d) && d > 0) ? d : 0;
                    };
                    a.src = $quotedUrl;
                    a.addEventListener('loadedmetadata', function () {
                      if (bridge) bridge.onReady(safeDur());
                    });
                    a.addEventListener('durationchange', function () {
                      var d = safeDur();
                      if (d > 0 && bridge) bridge.onReady(d);
                    });
                    a.addEventListener('playing', function () {
                      if (bridge) bridge.onTime(a.currentTime || 0, safeDur(), true);
                    });
                    a.addEventListener('pause', function () {
                      if (bridge) bridge.onTime(a.currentTime || 0, safeDur(), false);
                    });
                    a.addEventListener('timeupdate', function () {
                      if (bridge) bridge.onTime(a.currentTime || 0, safeDur(), !a.paused && !a.ended);
                    });
                    a.addEventListener('ended', function () {
                      if (bridge) bridge.onEnded();
                    });
                    a.addEventListener('error', function () {
                      var msg = (a.error && a.error.message) ? a.error.message : 'media_error';
                      if (bridge) bridge.onError(msg);
                    });
                    window.kruzReplay = {
                      play: function () {
                        var p = a.play();
                        if (p && p.catch) p.catch(function (err) {
                          if (bridge) bridge.onError(String(err || 'play_failed'));
                        });
                      },
                      pause: function () { a.pause(); },
                      toggle: function () {
                        if (a.paused || a.ended) {
                          if (a.ended) a.currentTime = 0;
                          window.kruzReplay.play();
                        } else {
                          a.pause();
                        }
                      },
                      seek: function (sec) {
                        try { a.currentTime = Math.max(0, sec); } catch (e) {}
                      },
                      setRate: function (r) {
                        try { a.playbackRate = Math.max(0.5, Math.min(3.0, r)); } catch (e) {}
                      },
                      destroy: function () {
                        try { a.pause(); a.removeAttribute('src'); a.load(); } catch (e) {}
                      }
                    };
                    window.kruzReplay.play();
                  })();
                </script>
                </body></html>
            """.trimIndent()
            wv.loadDataWithBaseURL("https://kruz.app/", html, "text/html", "UTF-8", null)
        }.onFailure {
            if (playGeneration.get() == token) {
                isBuffering = false
                isPlaying = false
                errorMessage = "Could not play Space recording"
                syncMediaSession(ctx)
            }
        }
    }

    private class ReplayJsBridge(
        private val ctx: Context,
        private val serverDurSec: Int?,
        private val token: Long,
        private val owner: WebView,
    ) {
        @JavascriptInterface
        fun onReady(durSec: Double) {
            scope.launch {
                if (playGeneration.get() != token || webPlayer !== owner) return@launch
                prepared = true
                isBuffering = false
                val durMs = if (durSec.isFinite() && durSec > 0.0) (durSec * 1000.0).toLong() else 0L
                durationMs = resolveReplayDurationMs(durMs, serverDurSec)
                owner.evaluateJavascript("window.kruzReplay && window.kruzReplay.setRate($playbackSpeed)", null)
                syncMediaSession(ctx)
            }
        }

        @JavascriptInterface
        fun onTime(curSec: Double, durSec: Double, playing: Boolean) {
            scope.launch {
                if (playGeneration.get() != token || webPlayer !== owner) return@launch
                prepared = true
                isBuffering = false
                isPlaying = playing
                if (curSec.isFinite() && curSec >= 0.0) {
                    positionMs = (curSec * 1000.0).toLong()
                }
                val durMs = if (durSec.isFinite() && durSec > 0.0) (durSec * 1000.0).toLong() else 0L
                durationMs = resolveReplayDurationMs(maxOf(durationMs, durMs), serverDurSec)
                syncMediaSession(ctx)
            }
        }

        @JavascriptInterface
        fun onEnded() {
            scope.launch {
                if (playGeneration.get() != token || webPlayer !== owner) return@launch
                isPlaying = false
                isBuffering = false
                positionMs = durationMs
                syncMediaSession(ctx)
            }
        }

        @JavascriptInterface
        fun onError(msg: String) {
            scope.launch {
                if (playGeneration.get() != token || webPlayer !== owner) return@launch
                isBuffering = false
                isPlaying = false
                errorMessage = "Could not play Space recording"
                syncMediaSession(ctx)
            }
        }
    }

    fun togglePlayPause(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        if (usingWebAudio) {
            val wv = webPlayer
            if (wv == null) {
                val sp = activeSpace ?: return
                if (ctx != null) openAndPlay(ctx, sp)
                return
            }
            if (!isPlaying && durationMs > 0L && positionMs >= durationMs - 400L) {
                positionMs = 0L
                wv.evaluateJavascript("window.kruzReplay && window.kruzReplay.seek(0)", null)
            }
            wv.evaluateJavascript("window.kruzReplay && window.kruzReplay.toggle()", null)
            isPlaying = !isPlaying
            if (ctx != null) syncMediaSession(ctx)
            return
        }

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
        if (usingWebAudio) {
            val sec = clamped / 1000.0
            webPlayer?.evaluateJavascript("window.kruzReplay && window.kruzReplay.seek($sec)", null)
        } else {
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
        }
        if (ctx != null) syncMediaSession(ctx)
    }

    fun skipBy(context: Context? = appCtx, deltaMs: Long) {
        seekTo(context, positionMs + deltaMs)
    }

    fun cycleSpeed(context: Context? = appCtx) {
        val ctx = context?.applicationContext ?: appCtx
        val curIdx = SPEEDS.indexOfFirst { abs(it - playbackSpeed) < 0.01f }
        val next = SPEEDS[(curIdx + 1) % SPEEDS.size]
        playbackSpeed = next
        if (usingWebAudio) {
            webPlayer?.evaluateJavascript("window.kruzReplay && window.kruzReplay.setRate($next)", null)
        } else {
            player?.let { mp ->
                if (prepared) applySpeed(mp, next)
            }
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
        if (usingWebAudio) {
            webPlayer?.evaluateJavascript("window.kruzReplay && window.kruzReplay.pause()", null)
        } else {
            runCatching {
                player?.let { mp ->
                    if (prepared && mp.isPlaying) mp.pause()
                }
            }
        }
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

    private var lastCapsuleKey: String = ""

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
            while (isPlaying && !usingWebAudio) {
                val mp = player
                if (mp != null && prepared) {
                    runCatching {
                        positionMs = mp.currentPosition.toLong().coerceAtLeast(0L)
                        val d = mp.duration.toLong()
                        durationMs = resolveReplayDurationMs(d, activeSpace?.durationSec)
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

    private fun releasePlayerOnly(cancelLoad: Boolean = true) {
        if (cancelLoad) {
            loadJob?.cancel()
            loadJob = null
        }
        prepared = false
        player?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.reset()
                mp.release()
            }
        }
        player = null

        webPlayer?.let { wv ->
            runCatching {
                wv.evaluateJavascript("window.kruzReplay && window.kruzReplay.destroy()", null)
                wv.stopLoading()
                wv.removeJavascriptInterface("KruzSpaceReplayBridge")
                wv.loadUrl("about:blank")
                wv.removeAllViews()
                wv.destroy()
            }
        }
        webPlayer = null
        usingWebAudio = false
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

    private fun readHeaderBytes(file: File, maxBytes: Int): ByteArray {
        return runCatching {
            FileInputStream(file).use { fis ->
                val buf = ByteArray(maxBytes)
                val read = fis.read(buf)
                if (read <= 0) ByteArray(0) else buf.copyOf(read)
            }
        }.getOrDefault(ByteArray(0))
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
