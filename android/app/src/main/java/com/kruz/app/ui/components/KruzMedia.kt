package com.kruz.app.ui.components

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.annotation.DrawableRes
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.model.PostMediaItem
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Holds the user's real picked profile picture bitmap (when selected via Photo Picker). */
val LocalUserAvatarBitmap = staticCompositionLocalOf<ImageBitmap?> { null }

/** Holds the user's synced remote profile picture URL so every self avatar renders everywhere. */
val LocalUserAvatarUrl = staticCompositionLocalOf<String?> { null }

/** Holds whether the current user has an organization square avatar frame. */
val LocalUserIsSquareAvatar = staticCompositionLocalOf { false }

/** Holds the user's real picked cover banner bitmap (when selected via Photo Picker). */
val LocalUserBannerBitmap = staticCompositionLocalOf<ImageBitmap?> { null }

/** Adaptive byte-bounded memory cache + in-flight deduplication for remote HTTPS and content:// media images. */
internal object KruzRemoteImageCache {
    @Volatile
    var bitmaps = newCache(com.kruz.app.util.KruzMemoryBudget.current.imageCacheKb)
        private set

    private fun newCache(maxKb: Int): LruCache<String, ImageBitmap> =
        object : LruCache<String, ImageBitmap>(maxKb.coerceAtLeast(1024)) {
            override fun sizeOf(key: String, value: ImageBitmap): Int {
                val bpp = if (value.config == androidx.compose.ui.graphics.ImageBitmapConfig.Rgb565) 2L else 4L
                return ((value.width.toLong() * value.height.toLong() * bpp) / 1024L).toInt().coerceAtLeast(1)
            }
        }

    fun resize(maxKb: Int) {
        bitmaps.resize(maxKb.coerceAtLeast(1024))
    }

    fun trimToFraction(fraction: Float) {
        bitmaps.trimToSize((bitmaps.maxSize() * fraction.coerceIn(0f, 1f)).toInt())
    }

    fun evictAll() {
        bitmaps.evictAll()
    }

    fun currentSizeKb(): Int = bitmaps.size()

    private val inflight = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<ImageBitmap?>>()
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    suspend fun getOrLoad(cacheKey: String, loader: suspend () -> ImageBitmap?): ImageBitmap? {
        bitmaps.get(cacheKey)?.let { return it }
        val existing = inflight[cacheKey]
        if (existing != null) return existing.await()
        val deferred = scope.async {
            try {
                loader()?.also { bitmaps.put(cacheKey, it) }
            } finally {
                inflight.remove(cacheKey)
            }
        }
        val winner = inflight.putIfAbsent(cacheKey, deferred) ?: deferred
        if (winner !== deferred) deferred.cancel()
        return winner.await()
    }
}

private fun kruzImgCacheDir(ctx: android.content.Context): java.io.File {
    val dir = java.io.File(ctx.cacheDir, "kruz_img_cache")
    if (!dir.exists()) dir.mkdirs()
    return dir
}

private fun kruzImgCacheFile(ctx: android.content.Context, url: String): java.io.File {
    val dir = kruzImgCacheDir(ctx)
    val md = java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
    val hex = md.take(16).joinToString("") { "%02x".format(it) }
    return java.io.File(dir, "$hex.img")
}

private val lastImgCachePruneMs = java.util.concurrent.atomic.AtomicLong(0L)
private val imgCachePruning = java.util.concurrent.atomic.AtomicBoolean(false)

private fun pruneImgDiskCacheIfNeeded(dir: java.io.File) {
    val now = android.os.SystemClock.elapsedRealtime()
    if (now - lastImgCachePruneMs.get() < 30_000L) return
    if (!imgCachePruning.compareAndSet(false, true)) return
    try {
        lastImgCachePruneMs.set(now)
        runCatching {
            val limit = com.kruz.app.util.KruzMemoryBudget.current.maxImageDiskCacheBytes
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".img") } ?: return
            var total = files.sumOf { it.length() }
            if (total <= limit) return
            files.sortedBy { it.lastModified() }.forEach { f ->
                if (total <= limit) return
                val len = f.length()
                if (f.delete()) total -= len
            }
        }
    } finally {
        imgCachePruning.set(false)
    }
}

private fun streamToFileBounded(
    stream: java.io.InputStream,
    target: java.io.File,
    maxBytes: Long = 12L * 1024L * 1024L,
): Boolean {
    val tmp = java.io.File(target.parentFile, "${target.name}.tmp")
    return try {
        var total = 0L
        var aborted = false
        java.io.FileOutputStream(tmp).use { out ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    aborted = true
                    break
                }
                out.write(buf, 0, n)
            }
            out.flush()
        }
        if (!aborted && total > 0L) {
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        } else {
            tmp.delete()
            false
        }
    } catch (_: Throwable) {
        runCatching { tmp.delete() }
        false
    }
}

private fun decodeSampledFile(file: java.io.File, maxDim: Int = 960): android.graphics.Bitmap? = runCatching {
    if (!file.exists() || file.length() <= 0L) return@runCatching null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
        sample *= 2
    }
    val mime = bounds.outMimeType.orEmpty().lowercase()
    val use565 = com.kruz.app.util.KruzMemoryBudget.current.preferRgb565 && (mime == "image/jpeg" || mime == "image/jpg")
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        if (use565) inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
    }
    BitmapFactory.decodeFile(file.absolutePath, opts)
}.getOrNull()

private fun decodeSampledStream(
    openStream: () -> java.io.InputStream?,
    maxDim: Int = 960,
): android.graphics.Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openStream()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
        sample *= 2
    }
    val mime = bounds.outMimeType.orEmpty().lowercase()
    val use565 = com.kruz.app.util.KruzMemoryBudget.current.preferRgb565 && (mime == "image/jpeg" || mime == "image/jpg")
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        if (use565) inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
    }
    openStream()?.use { BitmapFactory.decodeStream(it, null, opts) }
}.getOrNull()

private fun decodeScaledVideoFrame(mmr: android.media.MediaMetadataRetriever, capDim: Int): android.graphics.Bitmap? {
    val safeDim = capDim.coerceIn(128, 1080)
    if (android.os.Build.VERSION.SDK_INT >= 27) {
        return runCatching {
            mmr.getScaledFrameAtTime(
                1_000_000L,
                android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                safeDim,
                safeDim,
            ) ?: mmr.getScaledFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, safeDim, safeDim)
        }.getOrNull()
    }
    val raw = runCatching {
        mmr.getFrameAtTime(1_000_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: mmr.getFrameAtTime(0L)
    }.getOrNull() ?: return null
    val maxSide = maxOf(raw.width, raw.height)
    if (maxSide <= safeDim) return raw
    val scale = safeDim.toFloat() / maxSide.toFloat()
    val w = (raw.width * scale).toInt().coerceAtLeast(1)
    val h = (raw.height * scale).toInt().coerceAtLeast(1)
    val scaled = android.graphics.Bitmap.createScaledBitmap(raw, w, h, true)
    if (scaled !== raw) raw.recycle()
    return scaled
}

private val sharedKruzMediaOkHttp: OkHttpClient by lazy {
    val dispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 16
    }
    OkHttpClient.Builder()
        .connectionPool(ConnectionPool(12, 5, TimeUnit.MINUTES))
        .dispatcher(dispatcher)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()
}

private fun downloadUrlToFile(url: String, target: java.io.File): Boolean {
    return try {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "KruzApp/1.0 (https://app.kruzsocial.xyz)")
            .build()
        sharedKruzMediaOkHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return false
            val cType = resp.header("Content-Type").orEmpty().lowercase()
            if (
                cType.startsWith("video/") ||
                cType.startsWith("text/") ||
                cType.startsWith("application/json")
            ) {
                return false
            }
            val body = resp.body ?: return false
            body.byteStream().use { streamToFileBounded(it, target) }
        }
    } catch (_: Throwable) {
        false
    }
}

private fun isAnimatedGifUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val lower = url.lowercase()
    return lower.substringBefore('?').substringBefore('#').endsWith(".gif") ||
        lower.contains(".gif?") ||
        lower.contains("media.giphy.com/") ||
        lower.contains("giphy.gif") ||
        lower.contains("klipy.com/") && lower.contains("gif")
}

private val KRUZ_GIF_BYTES_CACHE = object : LruCache<String, ByteArray>(12 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ByteArray): Int = value.size.coerceAtLeast(1)
}

private fun isAnimatedImageBytes(bytes: ByteArray): Boolean {
    if (bytes.size >= 6) {
        val hdr = String(bytes, 0, 6, Charsets.US_ASCII)
        if (hdr == "GIF87a" || hdr == "GIF89a") return true
    }
    if (bytes.size >= 16) {
        val riff = String(bytes, 0, 4, Charsets.US_ASCII)
        val webp = String(bytes, 8, 4, Charsets.US_ASCII)
        if (riff == "RIFF" && webp == "WEBP") {
            val scanLen = minOf(bytes.size, 512)
            val head = String(bytes, 12, scanLen - 12, Charsets.ISO_8859_1)
            if (head.contains("ANIM")) return true
        }
    }
    return false
}

private val animatedDecodeSemaphore = java.util.concurrent.Semaphore(4, true)

private fun decodeAnimatedImageFromBytes(
    bytes: ByteArray,
    maxDim: Int = 384,
): android.graphics.drawable.Drawable? {
    if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return null
    if (bytes.isEmpty() || bytes.size > 8 * 1024 * 1024) return null
    animatedDecodeSemaphore.acquire()
    return try {
        // Always decode from a private direct ByteBuffer instead of diskFile so disk-cache
        // pruning/rewrites can NEVER unmap or corrupt a live native AnimatedImageDrawable.
        val direct = java.nio.ByteBuffer.allocateDirect(bytes.size)
        direct.put(bytes)
        direct.flip()
        val src = android.graphics.ImageDecoder.createSource(direct)
        android.graphics.ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
            decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val maxSide = maxOf(w, h)
            if (maxSide > maxDim && maxSide > 0) {
                val scale = maxDim.toFloat() / maxSide.toFloat()
                decoder.setTargetSize(
                    (w * scale).toInt().coerceAtLeast(1),
                    (h * scale).toInt().coerceAtLeast(1),
                )
            }
        }
    } catch (_: Throwable) {
        null
    } finally {
        animatedDecodeSemaphore.release()
    }
}

private sealed class KruzDecodedAnimated {
    data class AnimDrawable(val drawable: android.graphics.drawable.Drawable) : KruzDecodedAnimated()
    @Suppress("DEPRECATION")
    data class LegacyMovie(val movie: android.graphics.Movie) : KruzDecodedAnimated()
    data class StaticBmp(val bitmap: ImageBitmap) : KruzDecodedAnimated()
}

private fun startAnimatedSafely(iv: android.widget.ImageView, d: android.graphics.drawable.Drawable?) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P &&
        d is android.graphics.drawable.AnimatedImageDrawable
    ) {
        runCatching {
            d.repeatCount = android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
            if (iv.isAttachedToWindow && !d.isRunning) {
                d.start()
            }
        }
    }
}

private fun stopAnimatedSafely(d: android.graphics.drawable.Drawable?) {
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P &&
        d is android.graphics.drawable.AnimatedImageDrawable
    ) {
        runCatching { d.stop() }
    }
}

@Composable
fun KruzAnimatedImage(
    url: String,
    contentDescription: String?,
    contentScale: ContentScale = ContentScale.Crop,
    showPlaceholderBackground: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val p = LocalKruzPalette.current
    var decoded by remember(url) { mutableStateOf<KruzDecodedAnimated?>(null) }

    LaunchedEffect(url) {
        if (url.isBlank()) {
            decoded = null
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            try {
                val diskFile = runCatching { kruzImgCacheFile(ctx, url) }.getOrNull()
                if (diskFile != null && (!diskFile.exists() || diskFile.length() <= 0L)) {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "KruzApp/1.0 (https://app.kruzsocial.xyz)")
                        .build()
                    runCatching {
                        sharedKruzMediaOkHttp.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) return@use
                            val body = resp.body ?: return@use
                            streamToFileBounded(body.byteStream(), diskFile, maxBytes = 8L * 1024L * 1024L)
                        }
                    }
                    pruneImgDiskCacheIfNeeded(kruzImgCacheDir(ctx))
                }
                val bytes = KRUZ_GIF_BYTES_CACHE.get(url) ?: run {
                    if (diskFile != null && diskFile.exists() && diskFile.length() in 1L..(8L * 1024L * 1024L)) {
                        runCatching { diskFile.readBytes() }.getOrNull()?.also { b ->
                            if (b.isNotEmpty() && b.size <= 3 * 1024 * 1024) KRUZ_GIF_BYTES_CACHE.put(url, b)
                        }
                    } else null
                }
                if (bytes == null || bytes.isEmpty()) return@withContext null

                val animated = isAnimatedImageBytes(bytes)
                if (!animated) {
                    val staticBmp = (diskFile?.takeIf { it.exists() && it.length() > 0L }?.let { decodeSampledFile(it, 512) }
                        ?: runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull())?.asImageBitmap()
                    return@withContext staticBmp?.let { KruzDecodedAnimated.StaticBmp(it) }
                }

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    val d = decodeAnimatedImageFromBytes(bytes, maxDim = 384)
                    if (d != null) return@withContext KruzDecodedAnimated.AnimDrawable(d)
                }

                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) {
                    @Suppress("DEPRECATION")
                    val movie = runCatching { android.graphics.Movie.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
                    if (movie != null && movie.width() > 0 && movie.height() > 0) {
                        return@withContext KruzDecodedAnimated.LegacyMovie(movie)
                    }
                }

                val fallbackBmp = (diskFile?.takeIf { it.exists() && it.length() > 0L }?.let { decodeSampledFile(it, 512) }
                    ?: runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull())?.asImageBitmap()
                fallbackBmp?.let { KruzDecodedAnimated.StaticBmp(it) }
            } catch (_: Throwable) {
                null
            }
        }
        decoded = result
    }

    when (val state = decoded) {
        is KruzDecodedAnimated.StaticBmp -> {
            Image(
                bitmap = state.bitmap,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = modifier,
            )
        }
        is KruzDecodedAnimated.AnimDrawable -> {
            val drawable = state.drawable
            androidx.compose.ui.viewinterop.AndroidView(
                modifier = modifier.clipToBounds(),
                factory = { viewCtx ->
                    android.widget.ImageView(viewCtx).apply {
                        layoutParams = android.view.ViewGroup.LayoutParams(
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        adjustViewBounds = false
                        this.contentDescription = contentDescription
                        this.scaleType = when (contentScale) {
                            ContentScale.Fit -> android.widget.ImageView.ScaleType.FIT_CENTER
                            ContentScale.Inside -> android.widget.ImageView.ScaleType.CENTER_INSIDE
                            ContentScale.FillBounds -> android.widget.ImageView.ScaleType.FIT_XY
                            else -> android.widget.ImageView.ScaleType.CENTER_CROP
                        }
                        val attachListener = object : android.view.View.OnAttachStateChangeListener {
                            override fun onViewAttachedToWindow(v: android.view.View) {
                                val iv = v as? android.widget.ImageView ?: return
                                iv.post { startAnimatedSafely(iv, iv.drawable) }
                            }
                            override fun onViewDetachedFromWindow(v: android.view.View) {
                                val iv = v as? android.widget.ImageView ?: return
                                stopAnimatedSafely(iv.drawable)
                            }
                        }
                        addOnAttachStateChangeListener(attachListener)
                        tag = attachListener
                    }
                },
                update = { iv ->
                    val changed = iv.drawable !== drawable
                    if (changed) {
                        stopAnimatedSafely(iv.drawable)
                        iv.setImageDrawable(drawable)
                    }
                    val needsStart = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P &&
                        drawable is android.graphics.drawable.AnimatedImageDrawable &&
                        !drawable.isRunning
                    if (iv.isAttachedToWindow && (changed || needsStart)) {
                        iv.post { startAnimatedSafely(iv, drawable) }
                    }
                },
                onRelease = { iv ->
                    (iv.tag as? android.view.View.OnAttachStateChangeListener)?.let {
                        iv.removeOnAttachStateChangeListener(it)
                    }
                    iv.tag = null
                    stopAnimatedSafely(iv.drawable)
                    iv.setImageDrawable(null)
                },
            )
        }
        is KruzDecodedAnimated.LegacyMovie -> {
            val movie = state.movie
            var tick by remember(movie) { mutableStateOf(0L) }
            val startMs = remember(movie) { System.currentTimeMillis() }
            LaunchedEffect(movie) {
                while (true) {
                    tick = System.currentTimeMillis() - startMs
                    delay(33L)
                }
            }
            Canvas(modifier = modifier.clipToBounds()) {
                runCatching {
                    val dur = movie.duration().takeIf { it > 0 } ?: 1000
                    movie.setTime((tick % dur).toInt())
                    val mw = movie.width().toFloat()
                    val mh = movie.height().toFloat()
                    if (mw <= 0f || mh <= 0f) return@runCatching
                    val scale = if (contentScale == ContentScale.Fit || contentScale == ContentScale.Inside) {
                        minOf(size.width / mw, size.height / mh)
                    } else {
                        maxOf(size.width / mw, size.height / mh)
                    }
                    val dx = (size.width - mw * scale) / 2f
                    val dy = (size.height - mh * scale) / 2f
                    val nc = drawContext.canvas.nativeCanvas
                    nc.save()
                    nc.clipRect(0f, 0f, size.width, size.height)
                    nc.translate(dx, dy)
                    nc.scale(scale, scale)
                    movie.draw(nc, 0f, 0f)
                    nc.restore()
                }
            }
        }
        null -> {
            if (showPlaceholderBackground) Box(modifier = modifier.background(p.bgSubtle))
            else Box(modifier = modifier)
        }
    }
}

@Composable
fun KruzMediaImage(
    @DrawableRes resId: Int?,
    url: String?,
    contentDescription: String?,
    contentScale: ContentScale = ContentScale.Crop,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null,
    maxDecodeDim: Int = 1080,
    showPlaceholderBackground: Boolean = true,
    onImageLoaded: ((Int, Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (colorFilter == null && isAnimatedGifUrl(url) && !url.isNullOrBlank()) {
        KruzAnimatedImage(
            url = url,
            contentDescription = contentDescription,
            contentScale = contentScale,
            showPlaceholderBackground = showPlaceholderBackground,
            modifier = modifier,
        )
        return
    }
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val budget = com.kruz.app.util.KruzMemoryBudget.current
    val effectiveMaxDim = remember(maxDecodeDim, budget.maxLightboxImageDim) {
        maxDecodeDim.coerceAtMost(budget.maxLightboxImageDim)
    }
    val cacheKey = remember(url, effectiveMaxDim) { if (url.isNullOrBlank()) "" else "$url#@$effectiveMaxDim" }
    var remoteBmp by remember(cacheKey) {
        mutableStateOf(if (cacheKey.isNotEmpty()) KruzRemoteImageCache.bitmaps.get(cacheKey) else null)
    }

    LaunchedEffect(cacheKey) {
        if (url.isNullOrBlank() || cacheKey.isEmpty()) {
            remoteBmp = null
            return@LaunchedEffect
        }
        KruzRemoteImageCache.bitmaps.get(cacheKey)?.let {
            remoteBmp = it
            return@LaunchedEffect
        }
        suspend fun loadOnce(): ImageBitmap? = KruzRemoteImageCache.getOrLoad(cacheKey) {
            runCatching {
                when {
                    url.startsWith("http://") || url.startsWith("https://") -> {
                        val pathNoQuery = url.substringBefore('?').substringBefore('#').lowercase()
                        val isVideoUrl = pathNoQuery.endsWith(".mp4") ||
                            pathNoQuery.endsWith(".mov") ||
                            pathNoQuery.endsWith(".webm") ||
                            pathNoQuery.endsWith(".mkv") ||
                            pathNoQuery.endsWith(".m4v")
                        val diskFile = runCatching { kruzImgCacheFile(ctx, url) }.getOrNull()
                        if (diskFile != null && diskFile.exists() && diskFile.length() > 0L) {
                            runCatching { diskFile.setLastModified(System.currentTimeMillis()) }
                            val cached = decodeSampledFile(diskFile, effectiveMaxDim)?.asImageBitmap()
                            if (cached != null) return@runCatching cached
                            runCatching { diskFile.delete() }
                        }
                        if (isVideoUrl) {
                            val localVid = KruzVideoDiskCache.getCachedFile(ctx, url)
                            val mmr = android.media.MediaMetadataRetriever()
                            try {
                                if (localVid != null) {
                                    mmr.setDataSource(localVid.absolutePath)
                                } else {
                                    mmr.setDataSource(url, HashMap())
                                }
                                val frame = decodeScaledVideoFrame(mmr, effectiveMaxDim.coerceAtMost(budget.maxFeedImageDim))
                                if (frame != null && diskFile != null) {
                                    runCatching {
                                        java.io.FileOutputStream(diskFile).use { fos ->
                                            frame.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, fos)
                                        }
                                        pruneImgDiskCacheIfNeeded(kruzImgCacheDir(ctx))
                                    }
                                }
                                frame?.asImageBitmap()
                            } finally {
                                runCatching { mmr.release() }
                            }
                        } else if (diskFile != null) {
                            val ok = downloadUrlToFile(url, diskFile)
                            if (!ok) return@runCatching null
                            pruneImgDiskCacheIfNeeded(kruzImgCacheDir(ctx))
                            val decoded = decodeSampledFile(diskFile, effectiveMaxDim)?.asImageBitmap()
                            if (decoded == null) runCatching { diskFile.delete() }
                            decoded
                        } else {
                            null
                        }
                    }
                    url.startsWith("content://") -> {
                        val uri = Uri.parse(url)
                        val decoded = decodeSampledStream(
                            openStream = { ctx.contentResolver.openInputStream(uri) },
                            maxDim = effectiveMaxDim,
                        )?.asImageBitmap()
                        if (decoded != null) {
                            decoded
                        } else if (android.os.Build.VERSION.SDK_INT >= 29) {
                            runCatching {
                                val cap = effectiveMaxDim.coerceAtMost(720)
                                ctx.contentResolver.loadThumbnail(uri, android.util.Size(cap, cap), null).asImageBitmap()
                            }.getOrNull()
                        } else {
                            val mmr = android.media.MediaMetadataRetriever()
                            try {
                                mmr.setDataSource(ctx, uri)
                                decodeScaledVideoFrame(mmr, effectiveMaxDim.coerceAtMost(720))?.asImageBitmap()
                            } finally {
                                runCatching { mmr.release() }
                            }
                        }
                    }
                    url.startsWith("file:///android_asset/") -> {
                        val assetPath = url.removePrefix("file:///android_asset/").substringBefore('?').substringBefore('#')
                        decodeSampledStream(
                            openStream = { ctx.assets.open(assetPath) },
                            maxDim = effectiveMaxDim,
                        )?.asImageBitmap()
                    }
                    url.startsWith("file://") || url.startsWith("/") -> {
                        val path = if (url.startsWith("file://")) Uri.parse(url).path else url
                        if (!path.isNullOrBlank()) {
                            decodeSampledFile(java.io.File(path), effectiveMaxDim)?.asImageBitmap()
                        } else null
                    }
                    else -> null
                }
            }.getOrNull()
        }
        var loaded = loadOnce()
        if (loaded == null && (url.startsWith("http://") || url.startsWith("https://"))) {
            delay(900)
            loaded = loadOnce()
        }
        if (loaded != null) {
            remoteBmp = loaded
            onImageLoaded?.invoke(loaded.width, loaded.height)
        }
    }

    when {
        remoteBmp != null -> {
            val bmp = remoteBmp!!
            LaunchedEffect(bmp) { onImageLoaded?.invoke(bmp.width, bmp.height) }
            Image(
                bitmap = bmp,
                contentDescription = contentDescription,
                contentScale = contentScale,
                colorFilter = colorFilter,
                modifier = modifier,
            )
        }
        resId != null -> {
            val resPainter = painterResource(resId)
            LaunchedEffect(resId) {
                val sz = resPainter.intrinsicSize
                if (sz.width > 0f && sz.height > 0f) {
                    onImageLoaded?.invoke(sz.width.toInt(), sz.height.toInt())
                }
            }
            Image(
                painter = resPainter,
                contentDescription = contentDescription,
                contentScale = contentScale,
                colorFilter = colorFilter,
                modifier = modifier,
            )
        }
        showPlaceholderBackground -> Box(modifier = modifier.background(p.bgCard))
    }
}

/** Safely decodes a device photo URI on IO thread, downsampled around 512px max to stay crisp and fast. */
@Composable
fun rememberDecodedAvatarBitmap(uri: Uri?): ImageBitmap? {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        if (uri == null) {
            bitmap = null
            return@LaunchedEffect
        }
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / sample > 512) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    return bitmap
}

/** Applies the union of navigation bar and IME (keyboard) insets so composers sit flush above the keyboard. */
@Composable
fun Modifier.kruzImeNavPadding(): Modifier =
    this.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))

@Composable
fun KruzAvatar(
    initials: String,
    colorHex: Long,
    @DrawableRes drawableRes: Int? = null,
    avatarUrl: String? = null,
    size: Dp = 38.dp,
    isSquare: Boolean = false,
    isSelfAvatar: Boolean = false,
    customBitmap: ImageBitmap? = null,
    modifier: Modifier = Modifier,
) {
    val effectiveSquare = isSquare || (isSelfAvatar && LocalUserIsSquareAvatar.current)
    val shape = if (effectiveSquare) RoundedCornerShape(size * 0.24f) else CircleShape
    val resolvedBmp = customBitmap ?: if (isSelfAvatar) LocalUserAvatarBitmap.current else null
    val resolvedUrl = avatarUrl?.takeIf { it.isNotBlank() } ?: if (isSelfAvatar) LocalUserAvatarUrl.current else null
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(colorHex)),
        contentAlignment = Alignment.Center,
    ) {
        if (drawableRes != null) {
            Image(
                painter = painterResource(drawableRes),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = initials.take(2).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.34f).coerceAtLeast(9f).sp,
            )
        }
        if (resolvedBmp != null) {
            Image(
                bitmap = resolvedBmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!resolvedUrl.isNullOrBlank()) {
            KruzMediaImage(
                resId = drawableRes,
                url = resolvedUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                maxDecodeDim = if (size.value >= 72f) 320 else 192,
                showPlaceholderBackground = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Crisp custom Kruz toggle switch (coral #FF5A36 brand, zero Material 3 lavender/purple). */
@Composable
fun KruzSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val offTrack = if (p.isDark) Color(0xFF2E3340) else Color(0xFFD2D5DF)
    val offBorder = if (p.isDark) Color(0x33FFFFFF) else Color(0x1F000000)
    val trackColor by animateColorAsState(
        targetValue = if (checked) p.brand else offTrack,
        label = "kruzSwitchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) Color.Transparent else offBorder,
        label = "kruzSwitchBorder",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        label = "kruzSwitchThumb",
    )

    Box(
        modifier = modifier
            .width(42.dp)
            .height(24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .border(1.dp, borderColor, CircleShape)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
            ) { onCheckedChange(!checked) }
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
fun VerifiedBadge(size: Dp = 14.dp, isOrg: Boolean = false, isGov: Boolean = false) {
    KruzVerifiedSeal(size = size, isOrg = isOrg, isGov = isGov)
}

@Composable
fun MediaFrame(
    @DrawableRes drawableRes: Int,
    modifier: Modifier = Modifier,
    aspectRatio: Float = 16f / 9f,
    onClick: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val openMedia = LocalOpenMediaViewer.current
    Image(
        painter = painterResource(drawableRes),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio)
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .clickable {
                if (onClick != null) onClick()
                else openMedia(KruzMediaViewerPayload(listOf(PostMediaItem(resId = drawableRes)), 0))
            },
    )
}

/**
 * Adaptive X-style multi-media grid (1 photo, 1 playable video, 2 side-by-side,
 * 3 hero-left + 2 stacked right, 4 balanced 2x2 quad). Optional [onRemoveAt] for Compose previews.
 */
@Composable
fun KruzMediaGrid(
    media: List<PostMediaItem>,
    modifier: Modifier = Modifier,
    maxHeightDp: Dp = 420.dp,
    flush: Boolean = false,
    postId: String = "",
    authorName: String = "",
    authorHandle: String = "",
    authorAvatarUrl: String? = null,
    authorIsSquare: Boolean = false,
    authorVerified: Boolean = false,
    authorIsOrg: Boolean = false,
    authorIsGov: Boolean = false,
    authorAffiliatedOrg: String? = null,
    authorAffiliatedOrgAvatarUrl: String? = null,
    caption: String = "",
    likes: Int = 0,
    reposts: Int = 0,
    replies: Int = 0,
    liked: Boolean = false,
    reposted: Boolean = false,
    bookmarked: Boolean = false,
    onRemoveAt: ((Int) -> Unit)? = null,
    onItemClick: ((Int) -> Unit)? = null,
) {
    if (media.isEmpty()) return
    val p = LocalKruzPalette.current
    val isWide = LocalKruzLayoutInfo.current.isTabletOrWide
    val effectiveMaxHeight = if (isWide && !flush) (maxHeightDp * 1.25f).coerceAtMost(500.dp) else maxHeightDp
    val outerShape = if (flush) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(14.dp)
    val openMedia = LocalOpenMediaViewer.current
    val handleTileTap: (Int) -> Unit = { idx ->
        if (onItemClick != null) onItemClick(idx)
        else if (onRemoveAt == null) {
            openMedia(
                KruzMediaViewerPayload(
                    items = media,
                    initialIndex = idx,
                    postId = postId,
                    authorName = authorName,
                    authorHandle = authorHandle,
                    authorAvatarUrl = authorAvatarUrl,
                    authorIsSquare = authorIsSquare,
                    authorVerified = authorVerified,
                    authorIsOrg = authorIsOrg,
                    authorIsGov = authorIsGov,
                    authorAffiliatedOrg = authorAffiliatedOrg,
                    authorAffiliatedOrgAvatarUrl = authorAffiliatedOrgAvatarUrl,
                    caption = caption,
                    likes = likes,
                    reposts = reposts,
                    replies = replies,
                    liked = liked,
                    reposted = reposted,
                    bookmarked = bookmarked,
                ),
            )
        }
    }

    if (media.size == 1 && media[0].isVideo) {
        val clip = media[0]
        var playing by remember(clip.resId, clip.url) { mutableStateOf(false) }
        var muted by remember(clip.resId, clip.url) { mutableStateOf(true) }
        var progress by remember(clip.resId, clip.url) { mutableFloatStateOf(0f) }

        Column(modifier = Modifier.fillMaxWidth()) {
            if (flush) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
            }
            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .then(
                        if (flush) Modifier.height(effectiveMaxHeight)
                        else Modifier.heightIn(min = minOf(190.dp, effectiveMaxHeight), max = effectiveMaxHeight)
                    )
                    .clip(outerShape)
                    .clipToBounds()
                    .background(Color.Black)
                    .then(if (flush) Modifier else Modifier.border(1.dp, p.borderHairline, outerShape))
                    .clickable {
                        if (onRemoveAt == null) {
                            playing = false
                            handleTileTap(0)
                        } else {
                            playing = !playing
                        }
                    },
            ) {
            KruzVideoPlayer(
                videoUrl = clip.url,
                fallbackResId = clip.resId,
                posterUrl = clip.thumbnailUrl,
                isPlaying = playing,
                isMuted = muted,
                looping = true,
                onProgress = { progress = it },
                modifier = Modifier.fillMaxSize(),
            )
            if (!playing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xBB000000))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .clickable { playing = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = KruzIcons.PlayFill,
                        contentDescription = "Play inline",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC000000))
                        .clickable { playing = !playing },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (playing) KruzIcons.PauseFill else KruzIcons.PlayFill,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (clip.durationLabel.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xCC000000))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = clip.durationLabel,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (onRemoveAt == null) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC000000))
                            .clickable {
                                playing = false
                                handleTileTap(0)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowsOutSimple, contentDescription = "Expand video", tint = Color.White, modifier = Modifier.size(13.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC000000))
                        .clickable { muted = !muted },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (muted) KruzIcons.SpeakerSimpleHigh else KruzIcons.SpeakerHighFill,
                        contentDescription = if (muted) "Unmute" else "Mute",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            if (playing) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.28f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .background(p.brand),
                    )
                }
            }
            if (onRemoveAt != null) {
                RemoveMediaChip(
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                    onClick = { onRemoveAt(0) },
                )
            }
        }
        }
        return
    }

    @Composable
    fun MediaTile(item: PostMediaItem, index: Int, tileModifier: Modifier, extraCount: Int = 0) {
        Box(
            modifier = tileModifier
                .background(p.bgSubtle)
                .clickable(enabled = onRemoveAt == null || onItemClick != null) { handleTileTap(index) },
        ) {
            KruzMediaImage(
                resId = item.resId,
                url = item.url,
                contentDescription = item.altText.ifBlank { if (item.isVideo) "Video ${index + 1}" else "Photo ${index + 1}" },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (item.isVideo) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xCC000000))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(9.dp))
                    Text(item.durationLabel.ifBlank { "Video" }, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (extraCount > 0) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color(0x88000000)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("+$extraCount", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            if (onRemoveAt != null) {
                RemoveMediaChip(
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    onClick = { onRemoveAt(index) },
                )
            }
        }
    }

    val gutter = 4.dp
    val roundedOuter = if (flush) androidx.compose.ui.graphics.RectangleShape else RoundedCornerShape(16.dp)
    val frameMod = if (flush) {
        modifier.fillMaxWidth().clipToBounds()
    } else {
        modifier.fillMaxWidth().clip(roundedOuter).clipToBounds().border(1.dp, p.borderHairline, roundedOuter)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (flush) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
        }
        when (media.size) {
            1 -> {
                var natRatio by remember(media[0].url, media[0].resId) {
                    mutableFloatStateOf(if (flush) 16f / 9f else 16f / 10f)
                }
                val clampedRatio = natRatio.coerceIn(if (flush) 1.35f else 0.75f, 2.0f)
                val singleMaxH = if (flush) minOf(effectiveMaxHeight, 185.dp) else minOf(effectiveMaxHeight, 460.dp)
                val singleMinH = minOf(if (flush) 110.dp else 150.dp, singleMaxH)
                Box(
                    modifier = frameMod
                        .layout { measurable, constraints ->
                            val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 320.dp.roundToPx()
                            val minH = singleMinH.roundToPx()
                            val maxH = singleMaxH.roundToPx().coerceAtLeast(minH)
                            val desiredH = if (w > 0 && clampedRatio > 0f) {
                                (w / clampedRatio).roundToInt().coerceIn(minH, maxH)
                            } else {
                                maxH
                            }
                            val h = desiredH.coerceIn(
                                constraints.minHeight,
                                constraints.maxHeight.coerceAtLeast(constraints.minHeight),
                            )
                            val placeable = measurable.measure(Constraints.fixed(w, h))
                            layout(placeable.width, placeable.height) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                        .background(p.bgSubtle)
                        .clickable(enabled = onRemoveAt == null || onItemClick != null) { handleTileTap(0) },
                    contentAlignment = Alignment.Center,
                ) {
                    KruzMediaImage(
                        resId = media[0].resId,
                        url = media[0].url,
                        contentDescription = media[0].altText.ifBlank { "Photo" },
                        contentScale = ContentScale.Crop,
                        onImageLoaded = { w, h ->
                            if (w > 0 && h > 0) {
                                val r = w.toFloat() / h.toFloat()
                                if (kotlin.math.abs(r - natRatio) > 0.02f) natRatio = r
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (onRemoveAt != null) {
                        RemoveMediaChip(
                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                            onClick = { onRemoveAt(0) },
                        )
                    }
                }
            }
            2 -> {
                if (flush) {
                    Row(
                        modifier = frameMod.height(minOf(effectiveMaxHeight, 175.dp)),
                        horizontalArrangement = Arrangement.spacedBy(gutter),
                    ) {
                        MediaTile(media[0], 0, Modifier.weight(1f).fillMaxHeight())
                        MediaTile(media[1], 1, Modifier.weight(1f).fillMaxHeight())
                    }
                } else {
                    // X-style 2-up tall side-by-side portrait cards (~7:8 per tile, 4dp gap, 16dp outer corners)
                    val twoUpMaxH = minOf(effectiveMaxHeight, if (isWide) 360.dp else 300.dp)
                    val twoUpMinH = minOf(200.dp, twoUpMaxH)
                    Row(
                        modifier = frameMod
                            .layout { measurable, constraints ->
                                val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 320.dp.roundToPx()
                                val minH = twoUpMinH.roundToPx()
                                val maxH = twoUpMaxH.roundToPx().coerceAtLeast(minH)
                                val desiredH = if (w > 0) {
                                    (w / 1.45f).roundToInt().coerceIn(minH, maxH)
                                } else {
                                    minOf(effectiveMaxHeight, 260.dp).roundToPx().coerceIn(minH, maxH)
                                }
                                val h = desiredH.coerceIn(
                                    constraints.minHeight,
                                    constraints.maxHeight.coerceAtLeast(constraints.minHeight),
                                )
                                val placeable = measurable.measure(Constraints.fixed(w, h))
                                layout(placeable.width, placeable.height) {
                                    placeable.placeRelative(0, 0)
                                }
                            },
                        horizontalArrangement = Arrangement.spacedBy(gutter),
                    ) {
                        MediaTile(media[0], 0, Modifier.weight(1f).fillMaxHeight())
                        MediaTile(media[1], 1, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
            else -> {
                if (flush) {
                    if (media.size == 3) {
                        Row(
                            modifier = frameMod.height(minOf(effectiveMaxHeight, 180.dp)),
                            horizontalArrangement = Arrangement.spacedBy(gutter),
                        ) {
                            MediaTile(media[0], 0, Modifier.weight(1f).fillMaxHeight())
                            Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(gutter)) {
                                MediaTile(media[1], 1, Modifier.fillMaxWidth().weight(1f))
                                MediaTile(media[2], 2, Modifier.fillMaxWidth().weight(1f))
                            }
                        }
                    } else {
                        Column(
                            modifier = frameMod.height(minOf(effectiveMaxHeight, 180.dp)),
                            verticalArrangement = Arrangement.spacedBy(gutter),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                                MediaTile(media[0], 0, Modifier.weight(1f).fillMaxHeight())
                                MediaTile(media[1], 1, Modifier.weight(1f).fillMaxHeight())
                            }
                            Row(modifier = Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(gutter)) {
                                MediaTile(media[2], 2, Modifier.weight(1f).fillMaxHeight())
                                MediaTile(media[3], 3, Modifier.weight(1f).fillMaxHeight(), extraCount = (media.size - 4).coerceAtLeast(0))
                            }
                        }
                    }
                } else {
                    // Modern X-style horizontal scrollable multi-media carousel (3+ items) with peek of next card
                    val availW = (LocalConfiguration.current.screenWidthDp.dp - if (isWide) 120.dp else 72.dp).coerceAtLeast(220.dp)
                    val cardW = (availW * 0.72f).coerceIn(200.dp, if (isWide) 320.dp else 280.dp)
                    val cardH = minOf(effectiveMaxHeight, (cardW * 1.15f).coerceIn(230.dp, if (isWide) 360.dp else 320.dp))
                    val carouselState = androidx.compose.foundation.lazy.rememberLazyListState()
                    val flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(lazyListState = carouselState)
                    androidx.compose.foundation.lazy.LazyRow(
                        state = carouselState,
                        flingBehavior = flingBehavior,
                        horizontalArrangement = Arrangement.spacedBy(gutter),
                        modifier = modifier.fillMaxWidth(),
                    ) {
                        items(media.size, key = { idx -> "${media[idx].url.orEmpty()}-${media[idx].resId ?: 0}-$idx" }) { idx ->
                            val itemShape = RoundedCornerShape(14.dp)
                            Box(
                                modifier = Modifier
                                    .width(cardW)
                                    .height(cardH)
                                    .clip(itemShape)
                                    .border(1.dp, p.borderHairline, itemShape),
                            ) {
                                MediaTile(media[idx], idx, Modifier.fillMaxSize())
                                if (media.size > 1) {
                                    Text(
                                        "${idx + 1}/${media.size}",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(0x99000000))
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RemoveMediaChip(modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color(0xC2000000))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(KruzIcons.XBold, contentDescription = "Remove media", tint = Color.White, modifier = Modifier.size(12.dp))
    }
}

@Composable
fun MiniSparkline(
    points: List<Float>,
    positive: Boolean,
    modifier: Modifier = Modifier.width(76.dp).height(28.dp),
) {
    val p = LocalKruzPalette.current
    val strokeColor = if (positive) p.emerald else p.crimson
    if (points.size < 2) return
    Canvas(modifier = modifier) {
        val min = points.minOrNull() ?: 0f
        val max = points.maxOrNull() ?: 1f
        val range = (max - min).coerceAtLeast(1f)
        val path = Path()
        points.forEachIndexed { idx, value ->
            val x = (idx.toFloat() / (points.size - 1)) * size.width
            val y = size.height - ((value - min) / range) * (size.height - 4f) - 2f
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = strokeColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** Crisp rounded-square + diagonal pencil icon matching Phosphor NotePencil 1:1. */
@Composable
fun NotePencilIcon(
    tint: Color,
    modifier: Modifier = Modifier.size(20.dp),
) {
    Canvas(modifier = modifier) {
        val sw = size.minDimension * 0.085f
        val pad = sw * 1.1f
        val boxSize = size.minDimension - pad * 2f
        val left = pad
        val top = pad + boxSize * 0.14f
        val w = boxSize * 0.86f
        val h = boxSize * 0.86f
        val r = boxSize * 0.16f

        val boxPath = Path().apply {
            moveTo(left + w * 0.56f, top)
            lineTo(left + r, top)
            quadraticTo(left, top, left, top + r)
            lineTo(left, top + h - r)
            quadraticTo(left, top + h, left + r, top + h)
            lineTo(left + w - r, top + h)
            quadraticTo(left + w, top + h, left + w, top + h - r)
            lineTo(left + w, top + h * 0.44f)
        }
        drawPath(boxPath, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))

        drawLine(
            color = tint,
            start = Offset(left + w * 0.44f, top + h * 0.56f),
            end = Offset(size.width - pad, pad),
            strokeWidth = sw,
            cap = StrokeCap.Round,
        )
    }
}

/** Clean icon-only monochrome theme switcher button cycling Black (Dark) -> Dim (OLED) -> Light. */
@Composable
fun KruzThemeToggleButton(
    themeMode: KruzThemeMode,
    onCycle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    Box(
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(p.bgCard)
            .clickable(onClick = onCycle),
        contentAlignment = Alignment.Center,
    ) {
        Crossfade(
            targetState = themeMode,
            animationSpec = tween(140),
            label = "kruzThemeCrossfade",
        ) { mode ->
            val icon = if (mode == KruzThemeMode.LIGHT) KruzIcons.Sun else KruzIcons.Moon
            val tint = if (mode == KruzThemeMode.OLED) p.inkSecondary else p.inkPrimary
            Icon(
                imageVector = icon,
                contentDescription = "Switch theme (${mode.label})",
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
