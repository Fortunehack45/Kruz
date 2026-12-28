package com.kruz.app.util

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import com.kruz.app.data.KruzDeviceGallery
import com.kruz.app.data.KruzFastCache
import com.kruz.app.media.KruzMediaPlaybackService
import com.kruz.app.push.KruzNotificationHelper
import com.kruz.app.ui.components.KruzRemoteImageCache

data class MemoryTierConfig(
    val tierName: String,
    val totalRamBytes: Long,
    val imageCacheKb: Int,
    val galleryThumbCacheKb: Int,
    val artworkCacheKb: Int,
    val notifAvatarCacheKb: Int,
    val fastCacheMaxEntries: Int,
    val maxFeedImageDim: Int,
    val maxLightboxImageDim: Int,
    val maxVideoDiskCacheBytes: Long,
    val maxImageDiskCacheBytes: Long,
    val preferRgb565: Boolean,
)

data class MemorySnapshotReport(
    val tierName: String,
    val targetDeviceRamBytes: Long,
    val imageCacheKb: Int,
    val galleryThumbCacheKb: Int,
    val artworkCacheKb: Int,
    val notifAvatarCacheKb: Int,
    val fastCacheEntries: Int,
    val totalKruzCacheKb: Int,
    val jvmUsedBytes: Long,
    val estimatedBaselinePssBytes: Long,
    val estimatedTotalPssBytes: Long,
    val estimatedPercentOfDeviceRam: Double,
) {
    fun formatSummary(): String {
        val cacheMb = totalKruzCacheKb / 1024.0
        val jvmMb = jvmUsedBytes / (1024.0 * 1024.0)
        val totalMb = estimatedTotalPssBytes / (1024.0 * 1024.0)
        val devMb = targetDeviceRamBytes / (1024.0 * 1024.0)
        return String.format(
            java.util.Locale.US,
            "tier=%s caches=%.2fMB (img=%dKB, gal=%dKB, art=%dKB, notif=%dKB, fast=%d entries) jvm=%.2fMB estTotalPss=%.2fMB / %.0fMB (%.2f%%)",
            tierName,
            cacheMb,
            imageCacheKb,
            galleryThumbCacheKb,
            artworkCacheKb,
            notifAvatarCacheKb,
            fastCacheEntries,
            jvmMb,
            totalMb,
            devMb,
            estimatedPercentOfDeviceRam,
        )
    }
}

/**
 * Adaptive device RAM budget keeping Kruz inside 3%–5% (~61–102 MB total PSS)
 * on 2 GB Android devices while scaling smoothly for mid/high-RAM phones.
 */
object KruzMemoryBudget {
    const val TWO_GB_BYTES: Long = 2L * 1024L * 1024L * 1024L
    private const val LOW_RAM_CEILING_BYTES: Long = 2_684_354_560L // 2.5 GB
    private const val MID_RAM_CEILING_BYTES: Long = 4_831_838_208L // 4.5 GB

    @Volatile
    var current: MemoryTierConfig = computeBudget(TWO_GB_BYTES, isLowRamDevice = true)
        private set

    fun computeBudget(totalRamBytes: Long, isLowRamDevice: Boolean): MemoryTierConfig {
        return when {
            isLowRamDevice || totalRamBytes <= LOW_RAM_CEILING_BYTES -> MemoryTierConfig(
                tierName = "low_2gb",
                totalRamBytes = totalRamBytes.coerceAtLeast(1L),
                imageCacheKb = 10 * 1024,          // 10 MB
                galleryThumbCacheKb = 3 * 1024,    // 3 MB
                artworkCacheKb = 1536,             // 1.5 MB
                notifAvatarCacheKb = 1024,         // 1 MB
                fastCacheMaxEntries = 64,
                maxFeedImageDim = 720,
                maxLightboxImageDim = 1280,
                maxVideoDiskCacheBytes = 80L * 1024L * 1024L,
                maxImageDiskCacheBytes = 40L * 1024L * 1024L,
                preferRgb565 = true,
            )
            totalRamBytes <= MID_RAM_CEILING_BYTES -> MemoryTierConfig(
                tierName = "mid_4gb",
                totalRamBytes = totalRamBytes,
                imageCacheKb = 18 * 1024,          // 18 MB
                galleryThumbCacheKb = 5 * 1024,    // 5 MB
                artworkCacheKb = 2048,             // 2 MB
                notifAvatarCacheKb = 1536,         // 1.5 MB
                fastCacheMaxEntries = 96,
                maxFeedImageDim = 960,
                maxLightboxImageDim = 1600,
                maxVideoDiskCacheBytes = 120L * 1024L * 1024L,
                maxImageDiskCacheBytes = 60L * 1024L * 1024L,
                preferRgb565 = true,
            )
            else -> MemoryTierConfig(
                tierName = "high_6gb_plus",
                totalRamBytes = totalRamBytes,
                imageCacheKb = 32 * 1024,          // 32 MB
                galleryThumbCacheKb = 8 * 1024,    // 8 MB
                artworkCacheKb = 3072,             // 3 MB
                notifAvatarCacheKb = 2048,         // 2 MB
                fastCacheMaxEntries = 140,
                maxFeedImageDim = 1080,
                maxLightboxImageDim = 2048,
                maxVideoDiskCacheBytes = 180L * 1024L * 1024L,
                maxImageDiskCacheBytes = 90L * 1024L * 1024L,
                preferRgb565 = false,
            )
        }
    }

    fun init(context: Context) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        val total = if (am != null) {
            am.getMemoryInfo(info)
            info.totalMem
        } else {
            TWO_GB_BYTES
        }
        val lowRam = am?.isLowRamDevice ?: (total <= LOW_RAM_CEILING_BYTES)
        applyBudget(computeBudget(total, lowRam))
    }

    internal fun applyBudgetForTest(config: MemoryTierConfig) {
        applyBudget(config)
    }

    private fun applyBudget(config: MemoryTierConfig) {
        current = config
        KruzRemoteImageCache.resize(config.imageCacheKb)
        KruzDeviceGallery.resizeCache(config.galleryThumbCacheKb)
        KruzMediaPlaybackService.resizeArtCache(config.artworkCacheKb)
        KruzNotificationHelper.resizeAvatarCache(config.notifAvatarCacheKb)
    }

    fun bitmapSizeKb(bitmap: Bitmap): Int {
        val bytes = runCatching { bitmap.allocationByteCount }.getOrDefault(0)
            .takeIf { it > 0 }
            ?: run {
                val bpp = when (bitmap.config) {
                    Bitmap.Config.RGB_565 -> 2L
                    Bitmap.Config.ALPHA_8 -> 1L
                    else -> 4L
                }
                (bitmap.width.toLong() * bitmap.height.toLong() * bpp).toInt()
            }
        return (bytes / 1024).coerceAtLeast(1)
    }

    @Suppress("DEPRECATION")
    fun trimMemory(level: Int) {
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level == ComponentCallbacks2.TRIM_MEMORY_MODERATE ||
                level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                KruzRemoteImageCache.evictAll()
                KruzDeviceGallery.trimCache(0f)
                KruzMediaPlaybackService.trimArtCache(0f)
                KruzNotificationHelper.trimAvatarCache(0f)
                KruzFastCache.trimMemory(aggressive = true)
            }
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> {
                KruzRemoteImageCache.trimToFraction(0.5f)
                KruzDeviceGallery.trimCache(0f)
                KruzMediaPlaybackService.trimArtCache(0.5f)
                KruzNotificationHelper.trimAvatarCache(0.5f)
                KruzFastCache.trimMemory(aggressive = false)
            }
        }
    }

    fun snapshotReport(
        targetDeviceRamBytes: Long = TWO_GB_BYTES,
        estimatedBaselinePssBytes: Long = 58L * 1024L * 1024L, // Typical ART + Compose + Skia baseline on 2 GB device
    ): MemorySnapshotReport {
        val imgKb = KruzRemoteImageCache.currentSizeKb()
        val galKb = KruzDeviceGallery.currentCacheKb()
        val artKb = KruzMediaPlaybackService.currentArtCacheKb()
        val notifKb = KruzNotificationHelper.currentAvatarCacheKb()
        val fastEntries = KruzFastCache.approxEntryCount()
        val totalCacheKb = imgKb + galKb + artKb + notifKb
        val rt = Runtime.getRuntime()
        val jvmUsed = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L)
        val estTotalPss = estimatedBaselinePssBytes + (totalCacheKb.toLong() * 1024L) + (fastEntries.toLong() * 2048L)
        val pct = (estTotalPss.toDouble() / targetDeviceRamBytes.coerceAtLeast(1L).toDouble()) * 100.0
        return MemorySnapshotReport(
            tierName = current.tierName,
            targetDeviceRamBytes = targetDeviceRamBytes,
            imageCacheKb = imgKb,
            galleryThumbCacheKb = galKb,
            artworkCacheKb = artKb,
            notifAvatarCacheKb = notifKb,
            fastCacheEntries = fastEntries,
            totalKruzCacheKb = totalCacheKb,
            jvmUsedBytes = jvmUsed,
            estimatedBaselinePssBytes = estimatedBaselinePssBytes,
            estimatedTotalPssBytes = estTotalPss,
            estimatedPercentOfDeviceRam = pct,
        )
    }
}
