package com.kruz.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asComposeColorFilter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.Locale

val KRUZ_MEDIA_FILTERS = listOf("Original", "Warm", "Vivid", "Cinema", "Fade", "Noir")
val KRUZ_PLAYBACK_SPEEDS = listOf(0.5f, 1f, 1.5f, 2f)

fun kruzFilterAndroidMatrix(filterName: String): ColorMatrix? = when (filterName) {
    "Warm" -> ColorMatrix(
        floatArrayOf(
            1.12f, 0f, 0f, 0f, 12f,
            0f, 1.03f, 0f, 0f, 4f,
            0f, 0f, 0.88f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    "Vivid" -> ColorMatrix().apply { setSaturation(1.38f) }
    "Cinema" -> ColorMatrix(
        floatArrayOf(
            1.08f, 0f, 0f, 0f, -6f,
            0f, 1.02f, 0f, 0f, -2f,
            0f, 0f, 1.14f, 0f, 10f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    "Fade" -> ColorMatrix(
        floatArrayOf(
            0.90f, 0f, 0f, 0f, 20f,
            0f, 0.90f, 0f, 0f, 20f,
            0f, 0f, 0.90f, 0f, 22f,
            0f, 0f, 0f, 1f, 0f,
        ),
    )
    "Noir" -> ColorMatrix().apply { setSaturation(0f) }
    else -> null
}

fun kruzFilterColorFilter(filterName: String): ColorFilter? =
    kruzFilterAndroidMatrix(filterName)?.let { ColorMatrixColorFilter(it).asComposeColorFilter() }

fun formatEditorMs(ms: Long): String {
    val s = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", s / 60L, s % 60L)
}

/** Optional tint scrim overlaid onto video previews matching the selected filter look. */
fun kruzFilterScrimColor(filterName: String): Color = when (filterName) {
    "Warm" -> Color(0x28FF8A33)
    "Vivid" -> Color(0x16FF4F04)
    "Cinema" -> Color(0x281D3B66)
    "Fade" -> Color(0x28E5E7EB)
    "Noir" -> Color(0x52000000)
    else -> Color.Transparent
}

/** Applies the selected ColorMatrix filter to a still photo and writes a clean JPEG to cacheDir. */
suspend fun applyPhotoFilterToFile(context: Context, sourceUri: Uri, filterName: String): Uri? =
    withContext(Dispatchers.IO) {
        val matrix = kruzFilterAndroidMatrix(filterName) ?: return@withContext sourceUri
        runCatching {
            val bytes = if (sourceUri.scheme.equals("file", ignoreCase = true)) {
                sourceUri.path?.let { File(it) }?.readBytes()
            } else {
                context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            } ?: return@withContext sourceUri
            val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext sourceUri
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
            canvas.drawBitmap(src, 0f, 0f, paint)
            val file = File(context.cacheDir, "kruz_edit_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            if (out != src) src.recycle()
            out.recycle()
            Uri.fromFile(file)
        }.getOrDefault(sourceUri)
    }

/** Maximum single Story video duration (2 minutes = 120,000 ms). */
const val MAX_STORY_VIDEO_SECONDS = 120
const val MAX_STORY_VIDEO_DURATION_MS = 120_000L
/** Story-safe HD bitrate (~5 Mbps = ~75 MB max for a full 2-minute 1080p video, comfortably under the 100 MB storage cap). */
const val STORY_VIDEO_MAX_BITRATE_BPS = 5_000_000

/**
 * Pure helper to clamp a video trim window [startFrac, endFrac] so the selected clip
 * stays within [minClipMs, maxSelectionMs] (when maxSelectionMs > 0).
 * Moving start shifts end forward only if needed; moving end pulls start only if needed.
 */
fun clampTrimFractions(
    totalDurationMs: Long,
    newStartFrac: Float,
    newEndFrac: Float,
    maxSelectionMs: Long = 0L,
    movingStart: Boolean = false,
    minClipMs: Long = 1_000L,
): Pair<Float, Float> {
    if (totalDurationMs <= 0L) return 0f to 1f
    val minFrac = (minClipMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0.01f, 0.5f)
    val maxFrac = if (maxSelectionMs in 1L until totalDurationMs) {
        (maxSelectionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(minFrac, 1f)
    } else 1f
    var s = newStartFrac.coerceIn(0f, (1f - minFrac).coerceAtLeast(0f))
    var e = newEndFrac.coerceIn(minFrac, 1f)
    if (e - s < minFrac) {
        if (movingStart) {
            e = (s + minFrac).coerceAtMost(1f)
            s = (e - minFrac).coerceAtLeast(0f)
        } else {
            s = (e - minFrac).coerceAtLeast(0f)
            e = (s + minFrac).coerceAtMost(1f)
        }
    }
    if (e - s > maxFrac) {
        if (movingStart) {
            e = (s + maxFrac).coerceAtMost(1f)
            s = (e - maxFrac).coerceAtLeast(0f)
        } else {
            s = (e - maxFrac).coerceAtLeast(0f)
            e = (s + maxFrac).coerceAtMost(1f)
        }
    }
    return s.coerceIn(0f, 1f) to e.coerceIn(0f, 1f)
}

/** Reads the exact media duration in milliseconds for any local content/file URI. */
suspend fun readVideoDurationMs(context: Context, sourceUri: Uri): Long = withContext(Dispatchers.IO) {
    val mmr = MediaMetadataRetriever()
    return@withContext runCatching {
        if (sourceUri.scheme.equals("file", ignoreCase = true) && !sourceUri.path.isNullOrBlank()) {
            mmr.setDataSource(sourceUri.path!!)
        } else {
            mmr.setDataSource(context, sourceUri)
        }
        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    }.getOrDefault(0L).also { runCatching { mmr.release() } }
}

/** Pure Android MediaExtractor + MediaMuxer trimmer preserving rotation and optionally stripping audio. */
suspend fun trimMp4Video(
    context: Context,
    sourceUri: Uri,
    startMs: Long,
    endMs: Long,
    muteAudio: Boolean,
): Uri? = withContext(Dispatchers.IO) {
    if (startMs <= 0L && endMs <= 0L && !muteAudio) return@withContext sourceUri
    val extractor = MediaExtractor()
    var muxer: MediaMuxer? = null
    val outFile = File(context.cacheDir, "kruz_trim_${System.currentTimeMillis()}.mp4")
    return@withContext runCatching {
        if (sourceUri.scheme.equals("file", ignoreCase = true) && !sourceUri.path.isNullOrBlank()) {
            extractor.setDataSource(sourceUri.path!!)
        } else {
            extractor.setDataSource(context, sourceUri, null)
        }
        val mmr = MediaMetadataRetriever()
        val rotation = runCatching {
            if (sourceUri.scheme.equals("file", ignoreCase = true) && !sourceUri.path.isNullOrBlank()) {
                mmr.setDataSource(sourceUri.path!!)
            } else {
                mmr.setDataSource(context, sourceUri)
            }
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
        }.getOrDefault(0).also { runCatching { mmr.release() } }

        muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxer!!.setOrientationHint(rotation)

        val trackMap = mutableMapOf<Int, Int>()
        var maxBufSize = 256 * 1024
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            val keep = mime.startsWith("video/") || (!muteAudio && mime.startsWith("audio/"))
            if (!keep) continue
            extractor.selectTrack(i)
            trackMap[i] = muxer!!.addTrack(fmt)
            if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                maxBufSize = maxOf(maxBufSize, fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
            }
        }
        if (trackMap.isEmpty()) {
            runCatching { outFile.delete() }
            return@withContext sourceUri
        }
        muxer!!.start()
        val buf = ByteBuffer.allocate(maxBufSize)
        val info = MediaCodec.BufferInfo()
        val startUs = (startMs * 1000L).coerceAtLeast(0L)
        val endUs = if (endMs > startMs) endMs * 1000L else Long.MAX_VALUE
        if (startUs > 0L) extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        var basePtsUs = -1L

        while (true) {
            val trackIdx = extractor.sampleTrackIndex
            if (trackIdx < 0) break
            val dstTrack = trackMap[trackIdx]
            if (dstTrack == null) {
                extractor.advance()
                continue
            }
            info.offset = 0
            info.size = extractor.readSampleData(buf, 0)
            if (info.size < 0) break
            val pts = extractor.sampleTime
            if (pts > endUs) break
            if (basePtsUs < 0L) basePtsUs = pts
            info.presentationTimeUs = (pts - basePtsUs).coerceAtLeast(0L)
            info.flags = extractor.sampleFlags
            muxer!!.writeSampleData(dstTrack, buf, info)
            extractor.advance()
        }
        muxer!!.stop()
        muxer!!.release()
        muxer = null
        extractor.release()
        if (outFile.exists() && outFile.length() > 1024L) Uri.fromFile(outFile) else sourceUri
    }.getOrElse {
        runCatching { muxer?.release() }
        runCatching { extractor.release() }
        runCatching { outFile.delete() }
        sourceUri
    }
}

/** Minimal, crisp Kruz pre-post editing toolbar shared by both Stories and Reels. */
@Composable
fun KruzMediaEditToolbar(
    isVideo: Boolean,
    selectedFilter: String,
    onSelectFilter: (String) -> Unit,
    muteVideo: Boolean = false,
    onToggleMute: () -> Unit = {},
    videoSpeed: Float = 1f,
    onSelectSpeed: (Float) -> Unit = {},
    videoDurationMs: Long = 0L,
    trimStartFrac: Float = 0f,
    trimEndFrac: Float = 1f,
    maxSelectionMs: Long = 0L,
    onTrimChange: (startFrac: Float, endFrac: Float) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    val brand = Color(0xFFFF4F04)
    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xD912141A))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Filter chips
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            KRUZ_MEDIA_FILTERS.forEach { name ->
                val active = name == selectedFilter
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (active) brand else Color(0x33FFFFFF))
                        .clickable { onSelectFilter(name) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(name, color = Color.White, fontSize = 11.5.sp, fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold)
                }
            }
        }

        if (isVideo) {
            // Audio mute + Speed row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (muteVideo) brand else Color(0x28FFFFFF))
                        .clickable(onClick = onToggleMute)
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        if (muteVideo) KruzIcons.SpeakerSimpleSlash else KruzIcons.SpeakerSimpleHigh,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(if (muteVideo) "Muted" else "Sound on", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    KRUZ_PLAYBACK_SPEEDS.forEach { sp ->
                        val active = videoSpeed == sp
                        val label = if (sp == 1f) "1x" else "${sp}x"
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) Color.White else Color(0x22FFFFFF))
                                .clickable { onSelectSpeed(sp) }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                        ) {
                            Text(label, color = if (active) Color.Black else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Trim Start / End controls
            if (videoDurationMs > 1_000L) {
                val startMs = (videoDurationMs * trimStartFrac).toLong()
                val endMs = (videoDurationMs * trimEndFrac).toLong()
                val selectedMs = (endMs - startMs).coerceAtLeast(0L)
                val isCapped = maxSelectionMs in 1L until videoDurationMs
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            if (isCapped) "Trim · ${formatEditorMs(maxSelectionMs)} max" else "Trim",
                            color = if (isCapped) brand else Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${formatEditorMs(startMs)} - ${formatEditorMs(endMs)} (${formatEditorMs(selectedMs)})",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Slider(
                            value = trimStartFrac,
                            onValueChange = { v ->
                                val (s, e) = clampTrimFractions(
                                    totalDurationMs = videoDurationMs,
                                    newStartFrac = v,
                                    newEndFrac = trimEndFrac,
                                    maxSelectionMs = maxSelectionMs,
                                    movingStart = true,
                                )
                                onTrimChange(s, e)
                            },
                            colors = SliderDefaults.colors(thumbColor = brand, activeTrackColor = brand, inactiveTrackColor = Color(0x33FFFFFF)),
                            modifier = Modifier.weight(1f).height(24.dp),
                        )
                        Slider(
                            value = trimEndFrac,
                            onValueChange = { v ->
                                val (s, e) = clampTrimFractions(
                                    totalDurationMs = videoDurationMs,
                                    newStartFrac = trimStartFrac,
                                    newEndFrac = v,
                                    maxSelectionMs = maxSelectionMs,
                                    movingStart = false,
                                )
                                onTrimChange(s, e)
                            },
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x33FFFFFF)),
                            modifier = Modifier.weight(1f).height(24.dp),
                        )
                    }
                }
            }
        }
    }
}
