package com.kruz.app

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.kruz.app.data.KruzDeviceGallery
import com.kruz.app.data.KruzFastCache
import com.kruz.app.media.KruzMediaPlaybackService
import com.kruz.app.push.KruzNotificationHelper
import com.kruz.app.ui.components.KruzRemoteImageCache
import com.kruz.app.util.KruzMemoryBudget
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KruzMemoryAndCrashTest {

    @Test
    fun twoGbLowRamBudgetEnforcesStrictCeilingsAndTrimDropsMemory() {
        val lowBudget = KruzMemoryBudget.computeBudget(KruzMemoryBudget.TWO_GB_BYTES, isLowRamDevice = true)
        assertEquals("low_2gb", lowBudget.tierName)
        assertEquals(10 * 1024, lowBudget.imageCacheKb)
        assertEquals(3 * 1024, lowBudget.galleryThumbCacheKb)
        assertEquals(1536, lowBudget.artworkCacheKb)
        assertEquals(1024, lowBudget.notifAvatarCacheKb)
        assertEquals(64, lowBudget.fastCacheMaxEntries)
        assertTrue(lowBudget.preferRgb565)

        KruzMemoryBudget.applyBudgetForTest(lowBudget)

        // Stress-populate every Kruz memory cache well past 2 GB limits (zero OOM / zero crash)
        for (i in 0 until 60) {
            val bmp = Bitmap.createBitmap(720, 720, Bitmap.Config.RGB_565).asImageBitmap()
            KruzRemoteImageCache.bitmaps.put("https://cdn.kruz.test/img_$i.jpg#@720", bmp)
        }
        for (i in 0 until 30) {
            val thumb = Bitmap.createBitmap(240, 240, Bitmap.Config.RGB_565).asImageBitmap()
            KruzDeviceGallery.thumbCache.put("content://media/$i@240", thumb)
        }
        for (i in 0 until 20) {
            val art = Bitmap.createBitmap(256, 256, Bitmap.Config.RGB_565)
            KruzMediaPlaybackService.artCache.put("https://cdn.kruz.test/art_$i.jpg", art)
        }
        for (i in 0 until 20) {
            val av = Bitmap.createBitmap(192, 192, Bitmap.Config.RGB_565)
            KruzNotificationHelper.avatarCache.put("https://cdn.kruz.test/av_$i.jpg", av)
        }
        for (i in 0 until 150) {
            KruzFastCache.putProfile(JSONObject().put("handle", "user_$i").put("display_name", "User $i"))
        }

        val peakReport = KruzMemoryBudget.snapshotReport(KruzMemoryBudget.TWO_GB_BYTES)
        println("2GB_RAM_PEAK: ${peakReport.formatSummary()}")

        assertTrue("Image cache exceeded 10MB cap: ${peakReport.imageCacheKb}KB", peakReport.imageCacheKb <= 10 * 1024)
        assertTrue("Gallery cache exceeded 3MB cap: ${peakReport.galleryThumbCacheKb}KB", peakReport.galleryThumbCacheKb <= 3 * 1024)
        assertTrue("Artwork cache exceeded 1.5MB cap: ${peakReport.artworkCacheKb}KB", peakReport.artworkCacheKb <= 1536)
        assertTrue("Notif avatar cache exceeded 1MB cap: ${peakReport.notifAvatarCacheKb}KB", peakReport.notifAvatarCacheKb <= 1024)
        assertTrue("FastCache exceeded 64-entry cap: ${peakReport.fastCacheEntries}", peakReport.fastCacheEntries <= 64)
        assertTrue("Total Kruz caches exceeded 16MB on 2GB profile: ${peakReport.totalKruzCacheKb}KB", peakReport.totalKruzCacheKb <= 16 * 1024)
        assertTrue(
            "Estimated 2GB total PSS exceeded 5% (102.4MB): ${peakReport.estimatedPercentOfDeviceRam}%",
            peakReport.estimatedPercentOfDeviceRam <= 5.0,
        )

        // Fire OS low-memory trim and verify caches collapse cleanly
        @Suppress("DEPRECATION")
        KruzMemoryBudget.trimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
        val trimmedReport = KruzMemoryBudget.snapshotReport(KruzMemoryBudget.TWO_GB_BYTES)
        println("2GB_RAM_AFTER_TRIM: ${trimmedReport.formatSummary()}")

        assertTrue("Caches did not clear under RUNNING_LOW: ${trimmedReport.totalKruzCacheKb}KB", trimmedReport.totalKruzCacheKb <= 1024)
        assertEquals(0, trimmedReport.fastCacheEntries)
    }

    @Test
    fun midAndHighRamTiersScaleSmoothly() {
        val mid = KruzMemoryBudget.computeBudget(4L * 1024 * 1024 * 1024, isLowRamDevice = false)
        assertEquals("mid_4gb", mid.tierName)
        assertEquals(18 * 1024, mid.imageCacheKb)

        val high = KruzMemoryBudget.computeBudget(8L * 1024 * 1024 * 1024, isLowRamDevice = false)
        assertEquals("high_6gb_plus", high.tierName)
        assertEquals(32 * 1024, high.imageCacheKb)
    }
}
