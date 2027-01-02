package com.kruz.app.util

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Streaming media downloader for saving Post photos/videos (Pulse & Squad),
 * chat media, and Reels directly into the device Gallery (`Pictures/Kruz` or `Movies/Kruz`).
 * Uses Scoped Storage (`MediaStore` + `IS_PENDING`) on API 29+ and `DownloadManager` on API 24-28.
 */
object KruzMediaDownloader {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** Resolves `(mimeType, extension)` from URL path and optional HTTP Content-Type header. */
    fun resolveMediaFormat(
        url: String,
        contentType: String?,
        isVideoHint: Boolean,
    ): Pair<String, String> {
        val cleanPath = url.substringBefore('?').substringBefore('#').lowercase()
        val ct = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()

        return when {
            ct == "video/mp4" || cleanPath.endsWith(".mp4") -> "video/mp4" to "mp4"
            ct == "video/quicktime" || cleanPath.endsWith(".mov") -> "video/quicktime" to "mov"
            ct == "video/webm" || cleanPath.endsWith(".webm") -> "video/webm" to "webm"
            ct == "video/x-matroska" || cleanPath.endsWith(".mkv") -> "video/x-matroska" to "mkv"
            ct == "image/png" || cleanPath.endsWith(".png") -> "image/png" to "png"
            ct == "image/webp" || cleanPath.endsWith(".webp") -> "image/webp" to "webp"
            ct == "image/gif" || cleanPath.endsWith(".gif") -> "image/gif" to "gif"
            ct == "image/jpeg" || ct == "image/jpg" || cleanPath.endsWith(".jpeg") || cleanPath.endsWith(".jpg") -> "image/jpeg" to "jpg"
            ct.startsWith("video/") -> ct to ct.removePrefix("video/").replace(Regex("[^a-z0-9]"), "").ifBlank { "mp4" }
            ct.startsWith("image/") -> ct to when (ct) {
                "image/svg+xml" -> "png"
                else -> ct.removePrefix("image/").replace(Regex("[^a-z0-9]"), "").ifBlank { "jpg" }
            }
            isVideoHint -> "video/mp4" to "mp4"
            else -> "image/jpeg" to "jpg"
        }
    }

    /** Builds a clean, collision-resistant filename like `Kruz_handle_1735800000000.mp4`. */
    fun buildFileName(
        creatorHandle: String,
        extension: String,
        index: Int? = null,
        timestampMs: Long = System.currentTimeMillis(),
    ): String {
        val safeHandle = creatorHandle
            .trim()
            .removePrefix("@")
            .replace(Regex("[^a-zA-Z0-9_-]"), "")
            .take(28)
            .ifBlank { "kruz" }
        val safeExt = extension.trim().removePrefix(".").lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "jpg" }
        val suffix = if (index != null && index > 0) "_$index" else ""
        return "Kruz_${safeHandle}_${timestampMs}${suffix}.$safeExt"
    }

    suspend fun saveMediaToDevice(
        context: Context,
        url: String,
        isVideo: Boolean,
        creatorHandle: String = "kruz",
        index: Int? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", ignoreCase = true) && !cleanUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext Result.failure(IllegalArgumentException("Unsupported media URL"))
        }

        val initialFmt = resolveMediaFormat(cleanUrl, null, isVideo)
        val initialIsVideo = initialFmt.first.startsWith("video/")

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return@withContext runCatching {
                val fileName = buildFileName(creatorHandle, initialFmt.second, index)
                val dirType = if (initialIsVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
                val req = DownloadManager.Request(Uri.parse(cleanUrl)).apply {
                    setTitle(fileName)
                    setDescription("Saving media from Kruz")
                    setMimeType(initialFmt.first)
                    setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    setDestinationInExternalFilesDir(context, dirType, fileName)
                }
                val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
                    ?: error("Download service unavailable")
                dm.enqueue(req)
                if (initialIsVideo) "Downloading video..." else "Downloading photo..."
            }
        }

        val resolver = context.contentResolver
        var insertedUri: Uri? = null
        try {
            val request = Request.Builder().url(cleanUrl).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Download failed (${response.code})"))
                }
                val body = response.body ?: return@withContext Result.failure(IllegalStateException("Empty media response"))
                val (mimeType, ext) = resolveMediaFormat(
                    url = cleanUrl,
                    contentType = response.header("Content-Type"),
                    isVideoHint = isVideo,
                )
                val finalIsVideo = mimeType.startsWith("video/")
                val fileName = buildFileName(creatorHandle, ext, index)

                val collection = if (finalIsVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }
                val relPath = if (finalIsVideo) {
                    "${Environment.DIRECTORY_MOVIES}/Kruz"
                } else {
                    "${Environment.DIRECTORY_PICTURES}/Kruz"
                }
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = resolver.insert(collection, values)
                    ?: return@withContext Result.failure(IllegalStateException("Could not create gallery entry"))
                insertedUri = uri

                resolver.openOutputStream(uri)?.use { out ->
                    body.byteStream().use { input ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                } ?: throw IllegalStateException("Could not open gallery output stream")

                val publish = ContentValues().apply {
                    put(MediaStore.MediaColumns.IS_PENDING, 0)
                }
                resolver.update(uri, publish, null, null)
                Result.success(if (finalIsVideo) "Saved video to Movies/Kruz" else "Saved photo to Pictures/Kruz")
            }
        } catch (t: Throwable) {
            insertedUri?.let { runCatching { resolver.delete(it, null, null) } }
            Result.failure(t)
        }
    }

    suspend fun saveMediaBatch(
        context: Context,
        items: List<Pair<String, Boolean>>,
        creatorHandle: String = "kruz",
    ): Result<String> = withContext(Dispatchers.IO) {
        val valid = items.filter { (u, _) ->
            val clean = u.trim()
            clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)
        }
        if (valid.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No downloadable media found"))
        }
        if (valid.size == 1) {
            return@withContext saveMediaToDevice(context, valid[0].first, valid[0].second, creatorHandle)
        }
        var saved = 0
        var lastError: Throwable? = null
        valid.forEachIndexed { idx, (url, isVideo) ->
            saveMediaToDevice(context, url, isVideo, creatorHandle, index = idx + 1)
                .onSuccess { saved += 1 }
                .onFailure { lastError = it }
        }
        if (saved == 0) {
            Result.failure(lastError ?: IllegalStateException("Could not save media"))
        } else {
            Result.success("Saved $saved of ${valid.size} items to Gallery")
        }
    }
}
