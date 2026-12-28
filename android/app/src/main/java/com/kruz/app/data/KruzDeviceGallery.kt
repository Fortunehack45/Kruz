package com.kruz.app.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Immutable
data class DeviceMediaEntry(
    val id: Long,
    val uri: Uri,
    val isVideo: Boolean,
    val durationMs: Long = 0L,
    val displayName: String = "",
    val dateAddedSec: Long = 0L,
) {
    val durationLabel: String
        get() {
            if (!isVideo || durationMs <= 0L) return ""
            val totalSec = (durationMs / 1000L).coerceAtLeast(1L)
            val m = totalSec / 60L
            val s = totalSec % 60L
            return String.format(Locale.US, "%d:%02d", m, s)
        }
}

object KruzDeviceGallery {
    internal val thumbCache = object : LruCache<String, ImageBitmap>(com.kruz.app.util.KruzMemoryBudget.current.galleryThumbCacheKb) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            ((value.width.toLong() * value.height.toLong() * 2L) / 1024L).toInt().coerceAtLeast(1)
    }

    internal fun resizeCache(maxKb: Int) {
        thumbCache.resize(maxKb.coerceAtLeast(512))
    }

    internal fun trimCache(fraction: Float) {
        if (fraction <= 0f) thumbCache.evictAll()
        else thumbCache.trimToSize((thumbCache.maxSize() * fraction.coerceIn(0f, 1f)).toInt())
    }

    internal fun currentCacheKb(): Int = thumbCache.size()

    fun requiredMediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    fun hasMediaReadPermission(context: Context, wantVideo: Boolean): Boolean {
        val granted: (String) -> Boolean = { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
        return when {
            Build.VERSION.SDK_INT >= 34 -> {
                val primary = if (wantVideo) Manifest.permission.READ_MEDIA_VIDEO else Manifest.permission.READ_MEDIA_IMAGES
                granted(primary) || granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            }
            Build.VERSION.SDK_INT >= 33 -> {
                if (wantVideo) granted(Manifest.permission.READ_MEDIA_VIDEO)
                else granted(Manifest.permission.READ_MEDIA_IMAGES)
            }
            else -> granted(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    suspend fun queryRecentPhotos(context: Context, limit: Int = 24): List<DeviceMediaEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                val out = mutableListOf<DeviceMediaEntry>()
                val projection = arrayOf(
                    MediaStore.Images.Media._ID,
                    MediaStore.Images.Media.DISPLAY_NAME,
                    MediaStore.Images.Media.DATE_ADDED,
                )
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                    while (cursor.moveToNext() && out.size < limit) {
                        val id = cursor.getLong(idCol)
                        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                        out.add(
                            DeviceMediaEntry(
                                id = id,
                                uri = uri,
                                isVideo = false,
                                displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else "",
                                dateAddedSec = if (dateCol >= 0) cursor.getLong(dateCol) else 0L,
                            ),
                        )
                    }
                }
                out
            }.getOrDefault(emptyList())
        }

    suspend fun queryRecentVideos(context: Context, limit: Int = 24): List<DeviceMediaEntry> =
        withContext(Dispatchers.IO) {
            runCatching {
                val out = mutableListOf<DeviceMediaEntry>()
                val projection = arrayOf(
                    MediaStore.Video.Media._ID,
                    MediaStore.Video.Media.DISPLAY_NAME,
                    MediaStore.Video.Media.DATE_ADDED,
                    MediaStore.Video.Media.DURATION,
                )
                context.contentResolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                    val durCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                    while (cursor.moveToNext() && out.size < limit) {
                        val id = cursor.getLong(idCol)
                        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                        out.add(
                            DeviceMediaEntry(
                                id = id,
                                uri = uri,
                                isVideo = true,
                                durationMs = if (durCol >= 0) cursor.getLong(durCol) else 0L,
                                displayName = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else "",
                                dateAddedSec = if (dateCol >= 0) cursor.getLong(dateCol) else 0L,
                            ),
                        )
                    }
                }
                out
            }.getOrDefault(emptyList())
        }

    suspend fun queryRecentVisualMedia(context: Context, limit: Int = 24): List<DeviceMediaEntry> =
        withContext(Dispatchers.IO) {
            val photos = if (hasMediaReadPermission(context, wantVideo = false)) queryRecentPhotos(context, limit) else emptyList()
            val videos = if (hasMediaReadPermission(context, wantVideo = true)) queryRecentVideos(context, limit) else emptyList()
            (photos + videos).sortedByDescending { it.dateAddedSec }.take(limit)
        }

    suspend fun resolveVideoDurationLabel(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val fromStore = runCatching {
            context.contentResolver.query(uri, arrayOf(MediaStore.Video.Media.DURATION), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
        val ms = if (fromStore > 0L) fromStore else runCatching {
            val mmr = MediaMetadataRetriever()
            try {
                mmr.setDataSource(context, uri)
                mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                runCatching { mmr.release() }
            }
        }.getOrDefault(0L)
        if (ms <= 0L) return@withContext ""
        val totalSec = (ms / 1000L).coerceAtLeast(1L)
        String.format(Locale.US, "%d:%02d", totalSec / 60L, totalSec % 60L)
    }

    suspend fun loadDeviceThumbnail(context: Context, entry: DeviceMediaEntry, sizePx: Int = 240): ImageBitmap? =
        withContext(Dispatchers.IO) {
            val key = "${entry.uri}@$sizePx"
            thumbCache.get(key)?.let { return@withContext it }
            val loaded = runCatching {
                if (Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.loadThumbnail(entry.uri, Size(sizePx, sizePx), null).asImageBitmap()
                } else if (entry.isVideo) {
                    val mmr = MediaMetadataRetriever()
                    try {
                        mmr.setDataSource(context, entry.uri)
                        val frame = if (Build.VERSION.SDK_INT >= 27) {
                            mmr.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, sizePx, sizePx)
                        } else {
                            val raw = mmr.getFrameAtTime(0L)
                            if (raw != null && maxOf(raw.width, raw.height) > sizePx) {
                                val sc = sizePx.toFloat() / maxOf(raw.width, raw.height).toFloat()
                                val scaled = android.graphics.Bitmap.createScaledBitmap(raw, (raw.width * sc).toInt().coerceAtLeast(1), (raw.height * sc).toInt().coerceAtLeast(1), true)
                                if (scaled !== raw) raw.recycle()
                                scaled
                            } else raw
                        }
                        frame?.asImageBitmap()
                    } finally {
                        runCatching { mmr.release() }
                    }
                } else {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(entry.uri)?.use {
                        BitmapFactory.decodeStream(it, null, bounds)
                    }
                    var sample = 1
                    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                    while (maxDim / sample > sizePx * 2) sample *= 2
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = sample
                        if (com.kruz.app.util.KruzMemoryBudget.current.preferRgb565) {
                            inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                        }
                    }
                    context.contentResolver.openInputStream(entry.uri)?.use {
                        BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
                    }
                }
            }.getOrNull()
            if (loaded != null) {
                thumbCache.put(key, loaded)
            }
            loaded
        }
}

@Composable
fun DeviceMediaThumb(
    entry: DeviceMediaEntry,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val ctx = LocalContext.current
    var bmp by remember(entry.uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.uri) {
        bmp = KruzDeviceGallery.loadDeviceThumbnail(ctx, entry)
    }
    if (bmp != null) {
        Image(
            bitmap = bmp!!,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier.background(Color(0xFF1C1C21)))
    }
}
