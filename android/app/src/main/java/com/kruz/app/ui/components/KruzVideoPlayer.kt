package com.kruz.app.ui.components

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
import kotlinx.coroutines.delay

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
    onProgress: ((Float) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    if (isRobolectric || videoUrl.isNullOrBlank()) {
        Box(modifier = modifier.background(Color.Black)) {
            KruzMediaImage(
                resId = fallbackResId,
                url = videoUrl,
                contentDescription = "Video",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    val mediaPlayerRef = remember(videoUrl) { mutableStateOf<MediaPlayer?>(null) }
    val preparedRef = remember(videoUrl) { mutableStateOf(false) }
    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestMuted by rememberUpdatedState(isMuted)
    val latestLooping by rememberUpdatedState(looping)

    LaunchedEffect(isPlaying, preparedRef.value) {
        val mp = mediaPlayerRef.value ?: return@LaunchedEffect
        if (!preparedRef.value) return@LaunchedEffect
        runCatching {
            if (isPlaying && !mp.isPlaying) mp.start()
            else if (!isPlaying && mp.isPlaying) mp.pause()
        }
    }

    LaunchedEffect(isMuted, preparedRef.value) {
        val mp = mediaPlayerRef.value ?: return@LaunchedEffect
        if (!preparedRef.value) return@LaunchedEffect
        val vol = if (isMuted) 0f else 1f
        runCatching { mp.setVolume(vol, vol) }
    }

    LaunchedEffect(videoUrl, isPlaying, preparedRef.value) {
        if (onProgress == null) return@LaunchedEffect
        while (true) {
            val mp = mediaPlayerRef.value
            if (mp != null && preparedRef.value) {
                runCatching {
                    val dur = mp.duration
                    if (dur > 0) {
                        onProgress((mp.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }
            delay(200)
        }
    }

    DisposableEffect(videoUrl) {
        onDispose {
            preparedRef.value = false
            mediaPlayerRef.value?.let { mp ->
                runCatching {
                    if (mp.isPlaying) mp.stop()
                    mp.reset()
                    mp.release()
                }
            }
            mediaPlayerRef.value = null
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

                    fun applyFitInsideMatrix(viewW: Int, viewH: Int) {
                        if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) return
                        val viewRatio = viewW.toFloat() / viewH.toFloat()
                        val videoRatio = videoW.toFloat() / videoH.toFloat()
                        val scaleX: Float
                        val scaleY: Float
                        if (videoRatio > viewRatio) {
                            scaleX = 1f
                            scaleY = viewRatio / videoRatio
                        } else {
                            scaleX = videoRatio / viewRatio
                            scaleY = 1f
                        }
                        val matrix = Matrix()
                        matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
                        setTransform(matrix)
                    }

                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                            val surface = Surface(st)
                            val mp = MediaPlayer()
                            mediaPlayerRef.value = mp
                            runCatching {
                                if (videoUrl.startsWith("content://") || videoUrl.startsWith("file://")) {
                                    mp.setDataSource(ctx, Uri.parse(videoUrl))
                                } else {
                                    mp.setDataSource(videoUrl)
                                }
                                mp.setSurface(surface)
                                mp.isLooping = latestLooping
                                mp.setOnVideoSizeChangedListener { _, w, h ->
                                    videoW = w
                                    videoH = h
                                    post { applyFitInsideMatrix(this@apply.width, this@apply.height) }
                                }
                                mp.setOnPreparedListener { player ->
                                    preparedRef.value = true
                                    videoW = player.videoWidth
                                    videoH = player.videoHeight
                                    post { applyFitInsideMatrix(this@apply.width, this@apply.height) }
                                    val vol = if (latestMuted) 0f else 1f
                                    player.setVolume(vol, vol)
                                    if (latestPlaying) player.start()
                                }
                                mp.setOnErrorListener { _, _, _ -> true }
                                mp.prepareAsync()
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
                            applyFitInsideMatrix(width, height)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            preparedRef.value = false
                            mediaPlayerRef.value?.let { mp ->
                                runCatching {
                                    if (mp.isPlaying) mp.stop()
                                    mp.reset()
                                    mp.release()
                                }
                            }
                            mediaPlayerRef.value = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
        )
    }
}
