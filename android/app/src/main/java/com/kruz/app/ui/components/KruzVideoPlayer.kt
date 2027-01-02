package com.kruz.app.ui.components

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Build
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.core.PrefetchItemInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Coordinates foreground/background media playback across ExoPlayer video pools, voice notes,
 * and Space replays while preserving floating Picture-in-Picture and multi-window playback.
 */
object KruzAppMediaLifecycle {
    var isAppBackgrounded by mutableStateOf(false)
        private set

    fun onForeground() {
        isAppBackgrounded = false
    }

    fun onBackground(context: Context) {
        isAppBackgrounded = true
        KruzVideoPlayerPool.pauseAll()
        KruzVoicePlayer.stopAll()
        // Keep KruzSpaceReplayEngine playing in background via KruzMediaPlaybackService
        // so it transitions smoothly into the OS Dynamic Island / Dynamic Port / Media Carousel.
        val active = com.kruz.app.media.KruzMediaSessionBridge.activeState.value
        if (active != null && (active.kind == "reel" || active.kind == "video")) {
            com.kruz.app.media.KruzMediaSessionBridge.clear(context, mediaId = active.mediaId)
        }
    }
}

/**
 * Shared Media3 SimpleCache + head-prefetch manager for instant Reels and inline video starts.
 * Uses HTTP range prefetching (first 1.5 MB) scored by `KruzRustEngine.scorePrefetchPriorityBatch`.
 */
@OptIn(UnstableApi::class)
object KruzVideoDiskCache {
    const val DEFAULT_HEAD_PREFETCH_BYTES = 1_536_000L
    private const val MAX_CACHE_BYTES = 200L * 1024L * 1024L

    private val isRobolectric: Boolean
        get() = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)

    private val inFlight = ConcurrentHashMap<String, Boolean>()
    private val cachedHeads = ConcurrentHashMap<String, Long>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var simpleCacheInstance: SimpleCache? = null
    private val cacheLock = Any()

    private val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun getSimpleCache(ctx: Context): SimpleCache? {
        if (isRobolectric) return null
        simpleCacheInstance?.let { return it }
        return synchronized(cacheLock) {
            simpleCacheInstance ?: runCatching {
                val appCtx = ctx.applicationContext
                val dir = File(appCtx.cacheDir, "kruz_exo_cache").apply { if (!exists()) mkdirs() }
                val budget = com.kruz.app.util.KruzMemoryBudget.current.maxVideoDiskCacheBytes
                    .coerceIn(40L * 1024L * 1024L, MAX_CACHE_BYTES)
                val evictor = LeastRecentlyUsedCacheEvictor(budget)
                val dbProvider = StandaloneDatabaseProvider(appCtx)
                SimpleCache(dir, evictor, dbProvider).also { simpleCacheInstance = it }
            }.getOrNull()
        }
    }

    fun buildDataSourceFactory(ctx: Context): androidx.media3.datasource.DataSource.Factory {
        val upstreamHttp = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("KruzApp/1.8 (https://app.kruzsocial.xyz)")
        val defaultFactory = DefaultDataSource.Factory(ctx.applicationContext, upstreamHttp)
        val cache = getSimpleCache(ctx) ?: return defaultFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(defaultFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    fun getCachedRatio(ctx: Context, url: String?): Double {
        if (url.isNullOrBlank() || (!url.startsWith("http://") && !url.startsWith("https://"))) return 0.0
        cachedHeads[url]?.let { bytes ->
            return (bytes.toDouble() / DEFAULT_HEAD_PREFETCH_BYTES.toDouble()).coerceIn(0.0, 1.0)
        }
        val cache = getSimpleCache(ctx) ?: return 0.0
        val cached = runCatching { cache.getCachedBytes(url, 0L, DEFAULT_HEAD_PREFETCH_BYTES) }.getOrDefault(0L)
        if (cached > 0L) cachedHeads[url] = cached
        return (cached.toDouble() / DEFAULT_HEAD_PREFETCH_BYTES.toDouble()).coerceIn(0.0, 1.0)
    }

    fun getCachedFile(ctx: Context, url: String): File? = null

    fun prefetch(ctx: Context, url: String?) {
        prefetchHead(ctx, url, DEFAULT_HEAD_PREFETCH_BYTES)
    }

    fun prefetchHead(ctx: Context, url: String?, maxBytes: Long = DEFAULT_HEAD_PREFETCH_BYTES) {
        if (isRobolectric || url.isNullOrBlank()) return
        if (!url.startsWith("http://") && !url.startsWith("https://")) return
        val appCtx = ctx.applicationContext
        val cache = getSimpleCache(appCtx) ?: return
        val already = runCatching { cache.getCachedBytes(url, 0L, maxBytes) }.getOrDefault(0L)
        if (already >= maxBytes - 4096L) {
            cachedHeads[url] = already
            return
        }
        if (inFlight.putIfAbsent(url, true) != null) return
        scope.launch {
            try {
                val upstream = OkHttpDataSource.Factory(okHttpClient)
                    .setUserAgent("KruzApp/1.8 (https://app.kruzsocial.xyz)")
                val dataSource = CacheDataSource.Factory()
                    .setCache(cache)
                    .setUpstreamDataSourceFactory(upstream)
                    .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                    .createDataSource()
                val dataSpec = DataSpec.Builder()
                    .setUri(Uri.parse(url))
                    .setPosition(0L)
                    .setLength(maxBytes)
                    .build()
                val writer = CacheWriter(dataSource, dataSpec, ByteArray(64 * 1024), null)
                writer.cache()
                val after = runCatching { cache.getCachedBytes(url, 0L, maxBytes) }.getOrDefault(maxBytes)
                cachedHeads[url] = after
            } catch (_: Throwable) {
                // Best-effort head prefetch
            } finally {
                inFlight.remove(url)
            }
        }
    }

    fun prefetchPrioritized(
        ctx: Context,
        urls: List<String>,
        currentIndex: Int,
        dataSaver: Boolean = false,
        maxQueued: Int = 3,
    ) {
        if (isRobolectric || urls.isEmpty()) return
        val appCtx = ctx.applicationContext
        val urlsSnapshot = urls.toList()
        scope.launch {
            val valid = urlsSnapshot.mapIndexedNotNull { idx, u ->
                if (u.startsWith("http://") || u.startsWith("https://")) idx to u else null
            }
            if (valid.isEmpty()) return@launch
            val inputs = valid.map { (idx, u) ->
                PrefetchItemInput(
                    distanceFromCurrent = kotlin.math.abs(idx - currentIndex).toDouble(),
                    isVideo = true,
                    cachedRatio = getCachedRatio(appCtx, u),
                    watchAffinity = 1.0,
                    dataSaver = dataSaver,
                )
            }
            val scores = KruzRustEngine.scorePrefetchPriorityBatch(inputs)
            valid.indices
                .filter { scores.getOrElse(it) { 0.0 } > 0.0 }
                .sortedByDescending { scores[it] }
                .take(if (dataSaver) 1 else maxQueued)
                .forEach { i -> prefetchHead(appCtx, valid[i].second, DEFAULT_HEAD_PREFETCH_BYTES) }
        }
    }
}

/**
 * Bounded pool of active ExoPlayer instances so feeds keep up to 4 hardware decoders alive
 * (covering VerticalPager beyondViewportPageCount = 1 + buffer) without evicting a playing Reel.
 */
@OptIn(UnstableApi::class)
private object KruzVideoPlayerPool {
    private const val MAX_ACTIVE_PLAYERS = 4
    private val lock = Any()
    private data class Entry(val onEvict: () -> Unit, val isActivePlaying: () -> Boolean)
    private val active = LinkedHashMap<ExoPlayer, Entry>(6, 0.75f, true)

    fun register(player: ExoPlayer, isActivePlaying: () -> Boolean, onEvict: () -> Unit) {
        val evicted = mutableListOf<Pair<ExoPlayer, () -> Unit>>()
        synchronized(lock) {
            active[player] = Entry(onEvict, isActivePlaying)
            while (active.size > MAX_ACTIVE_PLAYERS) {
                val victim = active.entries.firstOrNull { (p, entry) -> p !== player && !entry.isActivePlaying() }
                    ?: break
                active.remove(victim.key)
                evicted.add(victim.key to victim.value.onEvict)
            }
        }
        evicted.forEach { (old, cleanup) ->
            runCatching {
                cleanup()
                old.playWhenReady = false
                old.stop()
                old.clearVideoSurface()
                old.release()
            }
        }
    }

    fun pauseAll() {
        val players = synchronized(lock) { active.keys.toList() }
        players.forEach { p ->
            runCatching {
                p.playWhenReady = false
                p.pause()
            }
        }
    }

    fun release(player: ExoPlayer?) {
        if (player == null) return
        synchronized(lock) { active.remove(player) }
        runCatching {
            player.playWhenReady = false
            player.stop()
            player.clearVideoSurface()
            player.release()
        }
    }
}

private fun isImageOnlyUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val path = url.substringBefore('?').substringBefore('#').lowercase()
    return path.endsWith(".jpg") ||
        path.endsWith(".jpeg") ||
        path.endsWith(".png") ||
        path.endsWith(".webp") ||
        path.endsWith(".gif") ||
        path.endsWith(".heic")
}

/**
 * Media3 ExoPlayer video renderer with SimpleCache head prefetch, instant poster cross-fade,
 * lossless aspect ratio matrix scaling, audio focus coordination, eviction recovery, and retry.
 */
@OptIn(UnstableApi::class)
@Composable
fun KruzVideoPlayer(
    videoUrl: String?,
    @DrawableRes fallbackResId: Int? = null,
    posterUrl: String? = null,
    isPlaying: Boolean = true,
    isMuted: Boolean = false,
    looping: Boolean = true,
    manageAudioFocus: Boolean = true,
    playbackSpeed: Float = 1f,
    scaleMode: String = "fit",
    seekToMs: Long? = null,
    seekNonce: Int = 0,
    onProgress: ((Float) -> Unit)? = null,
    onTimeUpdate: ((positionMs: Long, durationMs: Long) -> Unit)? = null,
    onBufferingChange: ((Boolean) -> Unit)? = null,
    onVideoSizeChanged: ((width: Int, height: Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    val effectivePlaying = isPlaying && !KruzAppMediaLifecycle.isAppBackgrounded

    if (isRobolectric || videoUrl.isNullOrBlank() || isImageOnlyUrl(videoUrl)) {
        Box(modifier = modifier.background(Color.Black)) {
            KruzMediaImage(
                resId = fallbackResId,
                url = posterUrl ?: videoUrl,
                contentDescription = "Video",
                contentScale = if (scaleMode == "fill") ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    var playerGen by remember(videoUrl) { mutableIntStateOf(0) }
    var bypassCache by remember(videoUrl) { mutableStateOf(false) }
    var playbackError by remember(videoUrl) { mutableStateOf(false) }
    var hasRetriedDirect by remember(videoUrl) { mutableStateOf(false) }

    val playerRef = remember(videoUrl, playerGen) { mutableStateOf<ExoPlayer?>(null) }
    val textureRef = remember(videoUrl, playerGen) { mutableStateOf<TextureView?>(null) }
    val attachedTextureRef = remember(videoUrl, playerGen) { mutableStateOf<TextureView?>(null) }
    val firstFrameRendered = remember(videoUrl, playerGen) { mutableStateOf(false) }
    val latestPlaying by rememberUpdatedState(effectivePlaying)
    val latestMuted by rememberUpdatedState(isMuted)
    val latestLooping by rememberUpdatedState(looping)
    val latestSpeed by rememberUpdatedState(playbackSpeed)
    val latestBuffering by rememberUpdatedState(onBufferingChange)
    val latestScaleMode by rememberUpdatedState(scaleMode)
    val latestSizeChanged by rememberUpdatedState(onVideoSizeChanged)

    val posterAlpha by animateFloatAsState(
        targetValue = if (firstFrameRendered.value) 0f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "videoPosterFade",
    )

    // Auto-recover if the pool evicted this player while paused and it becomes active again.
    LaunchedEffect(effectivePlaying, playerRef.value, playbackError) {
        if (effectivePlaying && playerRef.value == null && !playbackError) {
            playerGen += 1
        }
    }

    LaunchedEffect(effectivePlaying, isMuted, playerRef.value) {
        val player = playerRef.value ?: return@LaunchedEffect
        runCatching {
            player.playWhenReady = effectivePlaying
            if (effectivePlaying) {
                if (!isMuted) {
                    runCatching { KruzVoicePlayer.stopAll() }
                    runCatching { com.kruz.app.media.KruzSpaceReplayEngine.pauseIfPlaying(ctx) }
                }
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                player.play()
            } else {
                player.pause()
            }
        }
    }

    LaunchedEffect(isMuted, playerRef.value) {
        val player = playerRef.value ?: return@LaunchedEffect
        runCatching { player.volume = if (isMuted) 0f else 1f }
    }

    LaunchedEffect(looping, playerRef.value) {
        val player = playerRef.value ?: return@LaunchedEffect
        runCatching { player.repeatMode = if (looping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }
    }

    LaunchedEffect(playbackSpeed, playerRef.value) {
        val player = playerRef.value ?: return@LaunchedEffect
        runCatching { player.playbackParameters = PlaybackParameters(playbackSpeed.coerceIn(0.25f, 3f)) }
    }

    LaunchedEffect(seekNonce, playerRef.value) {
        val target = seekToMs ?: return@LaunchedEffect
        val player = playerRef.value ?: return@LaunchedEffect
        if (seekNonce <= 0) return@LaunchedEffect
        runCatching {
            val dur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
            player.seekTo(target.coerceIn(0L, dur))
        }
    }

    LaunchedEffect(videoUrl, playerGen, effectivePlaying, playerRef.value) {
        val player = playerRef.value ?: return@LaunchedEffect
        if (!effectivePlaying || (onProgress == null && onTimeUpdate == null)) return@LaunchedEffect
        while (effectivePlaying && playerRef.value === player) {
            runCatching {
                val dur = player.duration.takeIf { it > 0L } ?: 0L
                val pos = player.currentPosition.coerceAtLeast(0L)
                if (dur > 0L) onProgress?.invoke((pos.toFloat() / dur.toFloat()).coerceIn(0f, 1f))
                onTimeUpdate?.invoke(pos, dur)
            }
            delay(150L)
        }
    }

    DisposableEffect(videoUrl, playerGen, bypassCache, manageAudioFocus) {
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 4_000,
                /* maxBufferMs = */ 15_000,
                /* bufferForPlaybackMs = */ 500,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000,
            )
            .build()
        val dataSourceFactory = if (bypassCache) {
            val directHttp = OkHttpDataSource.Factory(
                OkHttpClient.Builder()
                    .connectTimeout(10, TimeUnit.SECONDS)
                    .readTimeout(25, TimeUnit.SECONDS)
                    .retryOnConnectionFailure(true)
                    .build(),
            ).setUserAgent("KruzApp/1.8 (https://app.kruzsocial.xyz)")
            DefaultDataSource.Factory(ctx.applicationContext, directHttp)
        } else {
            KruzVideoDiskCache.buildDataSourceFactory(ctx)
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val exo = ExoPlayer.Builder(ctx)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ manageAudioFocus)
            .setHandleAudioBecomingNoisy(manageAudioFocus)
            .build()

        var videoW = 0
        var videoH = 0
        fun applyScaleToTexture() {
            val tv = textureRef.value ?: return
            applyVideoScaleMatrix(tv, videoW, videoH, latestScaleMode)
        }

        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> latestBuffering?.invoke(true)
                    Player.STATE_READY -> {
                        playbackError = false
                        latestBuffering?.invoke(false)
                        val dur = exo.duration.takeIf { it > 0L } ?: 0L
                        onTimeUpdate?.invoke(exo.currentPosition.coerceAtLeast(0L), dur)
                    }
                    Player.STATE_ENDED, Player.STATE_IDLE -> latestBuffering?.invoke(false)
                }
            }

            override fun onRenderedFirstFrame() {
                firstFrameRendered.value = true
                playbackError = false
                latestBuffering?.invoke(false)
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoW = videoSize.width
                    videoH = videoSize.height
                    latestSizeChanged?.invoke(videoSize.width, videoSize.height)
                    textureRef.value?.post { applyScaleToTexture() }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                latestBuffering?.invoke(false)
                if (!hasRetriedDirect) {
                    hasRetriedDirect = true
                    bypassCache = true
                    playerGen += 1
                } else {
                    playbackError = true
                }
            }
        }

        exo.addListener(listener)
        exo.volume = if (latestMuted) 0f else 1f
        exo.repeatMode = if (latestLooping) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        exo.playbackParameters = PlaybackParameters(latestSpeed.coerceIn(0.25f, 3f))
        if (latestPlaying && !latestMuted) {
            runCatching { KruzVoicePlayer.stopAll() }
            runCatching { com.kruz.app.media.KruzSpaceReplayEngine.pauseIfPlaying(ctx) }
        }
        exo.setMediaItem(MediaItem.fromUri(Uri.parse(videoUrl)))
        exo.playWhenReady = latestPlaying
        exo.prepare()
        textureRef.value?.let { tv ->
            exo.setVideoTextureView(tv)
            attachedTextureRef.value = tv
        }
        playerRef.value = exo
        KruzVideoPlayerPool.register(
            player = exo,
            isActivePlaying = { latestPlaying },
            onEvict = {
                if (playerRef.value === exo) playerRef.value = null
                attachedTextureRef.value = null
            },
        )

        onDispose {
            exo.removeListener(listener)
            KruzVideoPlayerPool.release(exo)
            if (playerRef.value === exo) playerRef.value = null
            attachedTextureRef.value = null
            firstFrameRendered.value = false
        }
    }

    Box(modifier = modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewCtx ->
                TextureView(viewCtx).apply {
                    isOpaque = false
                    textureRef.value = this
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                            playerRef.value?.let { exo ->
                                exo.setVideoTextureView(this@apply)
                                attachedTextureRef.value = this@apply
                                val vs = exo.videoSize
                                if (vs.width > 0 && vs.height > 0) {
                                    applyVideoScaleMatrix(this@apply, vs.width, vs.height, latestScaleMode)
                                }
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                            val vs = playerRef.value?.videoSize ?: return
                            if (vs.width > 0 && vs.height > 0) {
                                applyVideoScaleMatrix(this@apply, vs.width, vs.height, latestScaleMode)
                            }
                        }

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = true

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                    }
                    playerRef.value?.let { exo ->
                        exo.setVideoTextureView(this)
                        attachedTextureRef.value = this
                    }
                    addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        val tv = v as? TextureView ?: return@addOnLayoutChangeListener
                        val vs = playerRef.value?.videoSize ?: return@addOnLayoutChangeListener
                        applyVideoScaleMatrix(tv, vs.width, vs.height, latestScaleMode)
                    }
                }
            },
            update = { tv ->
                textureRef.value = tv
                val player = playerRef.value
                if (player != null && attachedTextureRef.value !== tv) {
                    player.setVideoTextureView(tv)
                    attachedTextureRef.value = tv
                }
                val vs = player?.videoSize
                if (vs != null && vs.width > 0 && vs.height > 0) {
                    applyVideoScaleMatrix(tv, vs.width, vs.height, scaleMode)
                }
            },
        )
        if ((posterUrl != null || fallbackResId != null) && posterAlpha > 0.01f) {
            KruzMediaImage(
                resId = fallbackResId,
                url = posterUrl,
                contentDescription = null,
                contentScale = if (scaleMode == "fill") ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize().alpha(posterAlpha),
            )
        }
        if (playbackError) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable {
                        playbackError = false
                        hasRetriedDirect = false
                        bypassCache = true
                        playerGen += 1
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCC141418))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "Couldn't play video",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Tap to retry",
                        color = Color(0xFFFF4F04),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private fun applyVideoScaleMatrix(tv: TextureView, videoW: Int, videoH: Int, mode: String) {
    val viewW = tv.width
    val viewH = tv.height
    if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) return
    val viewRatio = viewW.toFloat() / viewH.toFloat()
    val videoRatio = videoW.toFloat() / videoH.toFloat()
    val sx: Float
    val sy: Float
    if (mode == "fill") {
        if (videoRatio > viewRatio) {
            sx = videoRatio / viewRatio; sy = 1f
        } else {
            sx = 1f; sy = viewRatio / videoRatio
        }
    } else {
        if (videoRatio > viewRatio) {
            sx = 1f; sy = viewRatio / videoRatio
        } else {
            sx = videoRatio / viewRatio; sy = 1f
        }
    }
    tv.setTransform(Matrix().apply { setScale(sx, sy, viewW / 2f, viewH / 2f) })
}
