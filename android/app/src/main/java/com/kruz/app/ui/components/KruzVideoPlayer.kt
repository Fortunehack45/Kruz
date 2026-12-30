package com.kruz.app.ui.components

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.view.Surface
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Bounded LRU disk cache for Kruz Reels and feed videos so replay loops, scrubbing,
 * and revisiting clips start immediately without re-downloading over mobile networks.
 */
object KruzVideoDiskCache {
    private const val MAX_SINGLE_FILE_BYTES = 65L * 1024L * 1024L
    private val inFlight = ConcurrentHashMap<String, Boolean>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun cacheDir(ctx: Context): File {
        val dir = File(ctx.cacheDir, "kruz_vid_cache")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun keyHash(url: String): String {
        val md = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
        return md.take(16).joinToString("") { "%02x".format(it) }
    }

    fun getCachedFile(ctx: Context, url: String): File? = runCatching {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return@runCatching null
        val f = File(cacheDir(ctx), "${keyHash(url)}.mp4")
        if (f.exists() && f.length() > 1024L) {
            runCatching { f.setLastModified(System.currentTimeMillis()) }
            f
        } else null
    }.getOrNull()

    fun prefetch(ctx: Context, url: String?) {
        if (url.isNullOrBlank()) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val appCtx = ctx.applicationContext
        if (getCachedFile(appCtx, url) != null) return
        if (inFlight.putIfAbsent(url, true) != null) return
        scope.launch {
            try {
                val dir = cacheDir(appCtx)
                val hash = keyHash(url)
                val target = File(dir, "$hash.mp4")
                if (target.exists() && target.length() > 1024L) return@launch
                val tmp = File(dir, "$hash.tmp")
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 45_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "KruzApp/1.0 (https://app.kruzsocial.xyz)")
                }
                try {
                    if (conn.responseCode !in 200..299) return@launch
                    val declaredLen = conn.contentLengthLong
                    if (declaredLen > MAX_SINGLE_FILE_BYTES) return@launch
                    var total = 0L
                    var aborted = false
                    conn.inputStream.use { input ->
                        FileOutputStream(tmp).use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                total += n
                                if (total > MAX_SINGLE_FILE_BYTES) {
                                    aborted = true
                                    break
                                }
                                out.write(buf, 0, n)
                            }
                            out.flush()
                        }
                    }
                    if (!aborted && total > 1024L) {
                        if (target.exists()) target.delete()
                        if (!tmp.renameTo(target)) tmp.delete()
                        evictIfNeeded(dir)
                    } else {
                        tmp.delete()
                    }
                } finally {
                    conn.disconnect()
                    if (tmp.exists()) runCatching { tmp.delete() }
                }
            } catch (_: Throwable) {
                // Best-effort prefetch
            } finally {
                inFlight.remove(url)
            }
        }
    }

    private fun evictIfNeeded(dir: File) {
        runCatching {
            val maxBytes = com.kruz.app.util.KruzMemoryBudget.current.maxVideoDiskCacheBytes
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".mp4") } ?: return
            var total = files.sumOf { it.length() }
            if (total <= maxBytes) return
            files.sortedBy { it.lastModified() }.forEach { f ->
                if (total <= maxBytes) return
                val len = f.length()
                if (f.delete()) total -= len
            }
        }
    }
}

/**
 * Bounded pool of active MediaPlayer instances so horizontal/vertical feeds never keep >2 native decoders alive.
 */
private object KruzVideoPlayerPool {
    private const val MAX_ACTIVE_PLAYERS = 2
    private val lock = Any()
    private val active = LinkedHashMap<MediaPlayer, () -> Unit>(4, 0.75f, true)

    fun register(mp: MediaPlayer, onEvict: () -> Unit) {
        val evicted = mutableListOf<Pair<MediaPlayer, () -> Unit>>()
        synchronized(lock) {
            active[mp] = onEvict
            while (active.size > MAX_ACTIVE_PLAYERS) {
                val eldest = active.entries.firstOrNull() ?: break
                if (eldest.key === mp) break
                active.remove(eldest.key)
                evicted.add(eldest.key to eldest.value)
            }
        }
        evicted.forEach { (oldMp, cleanup) ->
            runCatching {
                cleanup()
                oldMp.setSurface(null)
                if (oldMp.isPlaying) oldMp.stop()
                oldMp.reset()
                oldMp.release()
            }
        }
    }

    fun release(mp: MediaPlayer?) {
        if (mp == null) return
        synchronized(lock) { active.remove(mp) }
        runCatching {
            mp.setSurface(null)
            if (mp.isPlaying) mp.stop()
            mp.reset()
            mp.release()
        }
    }
}

/**
 * Native TextureView + MediaPlayer video renderer that preserves ANY aspect ratio
 * (9:16, 16:9, 1:1, 4:5, ultrawide) using fit-inside matrix scaling without cropping any part.
 * Falls back cleanly to KruzMediaImage under Robolectric JVM tests.
 */
@Composable
fun KruzVideoPlayer(
    videoUrl: String?,
    @DrawableRes fallbackResId: Int? = null,
    isPlaying: Boolean = true,
    isMuted: Boolean = false,
    looping: Boolean = true,
    playbackSpeed: Float = 1f,
    scaleMode: String = "fit", // "fit" (lossless any ratio) | "fill" (edge-to-edge crop)
    seekToMs: Long? = null,
    seekNonce: Int = 0,
    onProgress: ((Float) -> Unit)? = null,
    onTimeUpdate: ((positionMs: Long, durationMs: Long) -> Unit)? = null,
    onBufferingChange: ((Boolean) -> Unit)? = null,
    onVideoSizeChanged: ((width: Int, height: Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    if (isRobolectric || videoUrl.isNullOrBlank()) {
        Box(modifier = modifier.background(Color.Black)) {
            KruzMediaImage(
                resId = fallbackResId,
                url = videoUrl,
                contentDescription = "Video",
                contentScale = if (scaleMode == "fill") ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    val mediaPlayerRef = remember(videoUrl) { mutableStateOf<MediaPlayer?>(null) }
    val surfaceRef = remember(videoUrl) { mutableStateOf<Surface?>(null) }
    val preparedRef = remember(videoUrl) { mutableStateOf(false) }
    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestMuted by rememberUpdatedState(isMuted)
    val latestLooping by rememberUpdatedState(looping)
    val latestSpeed by rememberUpdatedState(playbackSpeed)
    val latestBuffering by rememberUpdatedState(onBufferingChange)
    val latestScaleMode by rememberUpdatedState(scaleMode)
    val latestSizeChanged by rememberUpdatedState(onVideoSizeChanged)

    LaunchedEffect(isPlaying, preparedRef.value) {
        val mp = mediaPlayerRef.value ?: return@LaunchedEffect
        if (!preparedRef.value) return@LaunchedEffect
        runCatching {
            if (isPlaying && !mp.isPlaying) {
                mp.start()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && latestSpeed != 1f) {
                    runCatching { mp.playbackParams = mp.playbackParams.setSpeed(latestSpeed) }
                }
            } else if (!isPlaying && mp.isPlaying) {
                mp.pause()
            }
        }
    }

    LaunchedEffect(isMuted, preparedRef.value) {
        val mp = mediaPlayerRef.value ?: return@LaunchedEffect
        if (!preparedRef.value) return@LaunchedEffect
        val vol = if (isMuted) 0f else 1f
        runCatching { mp.setVolume(vol, vol) }
    }

    LaunchedEffect(playbackSpeed, preparedRef.value) {
        val mp = mediaPlayerRef.value ?: return@LaunchedEffect
        if (!preparedRef.value) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = mp.isPlaying
                mp.playbackParams = mp.playbackParams.setSpeed(playbackSpeed)
                if (!wasPlaying && mp.isPlaying) mp.pause()
            }
        }
    }

    LaunchedEffect(seekNonce, preparedRef.value) {
        val target = seekToMs ?: return@LaunchedEffect
        val mp = mediaPlayerRef.value ?: return@LaunchedEffect
        if (!preparedRef.value || seekNonce <= 0) return@LaunchedEffect
        runCatching {
            val clamped = target.toInt().coerceIn(0, mp.duration.coerceAtLeast(0))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mp.seekTo(clamped.toLong(), MediaPlayer.SEEK_CLOSEST)
            } else {
                mp.seekTo(clamped)
            }
        }
    }

    LaunchedEffect(videoUrl, isPlaying, preparedRef.value) {
        if (!isPlaying || !preparedRef.value || (onProgress == null && onTimeUpdate == null)) return@LaunchedEffect
        while (isPlaying && preparedRef.value) {
            val mp = mediaPlayerRef.value
            if (mp != null && preparedRef.value) {
                runCatching {
                    val dur = mp.duration.coerceAtLeast(0)
                    val pos = mp.currentPosition.coerceAtLeast(0)
                    if (dur > 0) {
                        onProgress?.invoke((pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f))
                    }
                    onTimeUpdate?.invoke(pos.toLong(), dur.toLong())
                }
            }
            delay(150)
        }
    }

    DisposableEffect(videoUrl) {
        onDispose {
            preparedRef.value = false
            KruzVideoPlayerPool.release(mediaPlayerRef.value)
            mediaPlayerRef.value = null
            surfaceRef.value?.let { s ->
                runCatching { s.release() }
            }
            surfaceRef.value = null
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    var videoW = 0
                    var videoH = 0

                    fun applyScaleMatrix(viewW: Int, viewH: Int, mode: String) {
                        if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) return
                        val viewRatio = viewW.toFloat() / viewH.toFloat()
                        val videoRatio = videoW.toFloat() / videoH.toFloat()
                        val scaleX: Float
                        val scaleY: Float
                        if (mode == "fill") {
                            if (videoRatio > viewRatio) {
                                scaleX = videoRatio / viewRatio
                                scaleY = 1f
                            } else {
                                scaleX = 1f
                                scaleY = viewRatio / videoRatio
                            }
                        } else {
                            if (videoRatio > viewRatio) {
                                scaleX = 1f
                                scaleY = viewRatio / videoRatio
                            } else {
                                scaleX = videoRatio / viewRatio
                                scaleY = 1f
                            }
                        }
                        val matrix = Matrix()
                        matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
                        setTransform(matrix)
                    }
                    tag = { mode: String -> applyScaleMatrix(width, height, mode) }

                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            surfaceRef.value?.let { old -> runCatching { old.release() } }
                            val surface = Surface(st)
                            surfaceRef.value = surface
                            val mp = MediaPlayer()
                            mediaPlayerRef.value = mp
                            KruzVideoPlayerPool.register(mp) {
                                preparedRef.value = false
                                if (mediaPlayerRef.value === mp) {
                                    mediaPlayerRef.value = null
                                }
                            }
                            runCatching {
                                latestBuffering?.invoke(true)
                                val cachedLocal = if (videoUrl.startsWith("http://") || videoUrl.startsWith("https://")) {
                                    KruzVideoDiskCache.getCachedFile(ctx, videoUrl)
                                } else null
                                when {
                                    cachedLocal != null -> {
                                        FileInputStream(cachedLocal).use { fis ->
                                            mp.setDataSource(fis.fd)
                                        }
                                    }
                                    videoUrl.startsWith("content://") || videoUrl.startsWith("file://") -> {
                                        mp.setDataSource(ctx, Uri.parse(videoUrl))
                                    }
                                    else -> {
                                        mp.setDataSource(videoUrl)
                                        KruzVideoDiskCache.prefetch(ctx, videoUrl)
                                    }
                                }
                                mp.setSurface(surface)
                                mp.isLooping = latestLooping
                                mp.setOnInfoListener { _, what, _ ->
                                    when (what) {
                                        MediaPlayer.MEDIA_INFO_BUFFERING_START -> latestBuffering?.invoke(true)
                                        MediaPlayer.MEDIA_INFO_BUFFERING_END,
                                        MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> latestBuffering?.invoke(false)
                                    }
                                    false
                                }
                                mp.setOnVideoSizeChangedListener { _, w, h ->
                                    videoW = w
                                    videoH = h
                                    latestSizeChanged?.invoke(w, h)
                                    post { applyScaleMatrix(this@apply.width, this@apply.height, latestScaleMode) }
                                }
                                mp.setOnPreparedListener { player ->
                                    preparedRef.value = true
                                    latestBuffering?.invoke(false)
                                    videoW = player.videoWidth
                                    videoH = player.videoHeight
                                    if (videoW > 0 && videoH > 0) latestSizeChanged?.invoke(videoW, videoH)
                                    post { applyScaleMatrix(this@apply.width, this@apply.height, latestScaleMode) }
                                    val vol = if (latestMuted) 0f else 1f
                                    player.setVolume(vol, vol)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && latestSpeed != 1f) {
                                        runCatching { player.playbackParams = player.playbackParams.setSpeed(latestSpeed) }
                                    }
                                    onTimeUpdate?.invoke(player.currentPosition.toLong(), player.duration.toLong().coerceAtLeast(0L))
                                    if (latestPlaying) player.start()
                                }
                                mp.setOnErrorListener { _, _, _ ->
                                    latestBuffering?.invoke(false)
                                    true
                                }
                                mp.prepareAsync()
                            }.onFailure {
                                latestBuffering?.invoke(false)
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyScaleMatrix(width, height, latestScaleMode)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            preparedRef.value = false
                            KruzVideoPlayerPool.release(mediaPlayerRef.value)
                            mediaPlayerRef.value = null
                            surfaceRef.value?.let { s ->
                                runCatching { s.release() }
                            }
                            surfaceRef.value = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            update = { tv ->
                @Suppress("UNCHECKED_CAST")
                (tv.tag as? (String) -> Unit)?.invoke(scaleMode)
            },
        )
    }
}
