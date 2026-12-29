package com.kruz.app

import com.kruz.app.ui.components.MAX_STORY_VIDEO_DURATION_MS
import com.kruz.app.ui.components.MAX_STORY_VIDEO_SECONDS
import com.kruz.app.ui.components.STORY_VIDEO_MAX_BITRATE_BPS
import com.kruz.app.ui.components.clampTrimFractions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KruzStoryDurationTest {

    @Test
    fun maxStoryVideoConstantsAreTwoMinutesAndFitStorageCap() {
        assertEquals(120, MAX_STORY_VIDEO_SECONDS)
        assertEquals(120_000L, MAX_STORY_VIDEO_DURATION_MS)
        // Video + 128 kbps audio for 120 seconds must stay comfortably under the 100 MB Supabase Storage limit
        val maxEstimatedBytes = ((STORY_VIDEO_MAX_BITRATE_BPS + 128_000L) / 8L) * MAX_STORY_VIDEO_SECONDS
        assertTrue(
            "2-minute story recording ($maxEstimatedBytes bytes) must stay under 100 MB limit",
            maxEstimatedBytes < 100L * 1024L * 1024L,
        )
    }

    @Test
    fun clampTrimFractionsCapsFiveMinuteVideoToTwoMinuteWindow() {
        val fiveMinMs = 300_000L
        val (s, e) = clampTrimFractions(
            totalDurationMs = fiveMinMs,
            newStartFrac = 0f,
            newEndFrac = 1f,
            maxSelectionMs = MAX_STORY_VIDEO_DURATION_MS,
            movingStart = true,
        )
        assertEquals(0f, s, 0.001f)
        assertEquals(0.4f, e, 0.001f)
        val clipMs = ((e - s) * fiveMinMs).toLong()
        assertTrue("Selected clip ($clipMs ms) must not exceed 120,000 ms", clipMs <= MAX_STORY_VIDEO_DURATION_MS)
    }

    @Test
    fun clampTrimFractionsSlidesOppositeHandleWhenMovingEndPastTwoMinutes() {
        val fiveMinMs = 300_000L
        // Start at 0:00, drag end to 4:00 (0.8) -> start should slide forward to 2:00 (0.4)
        val (s, e) = clampTrimFractions(
            totalDurationMs = fiveMinMs,
            newStartFrac = 0f,
            newEndFrac = 0.8f,
            maxSelectionMs = MAX_STORY_VIDEO_DURATION_MS,
            movingStart = false,
        )
        assertEquals(0.4f, s, 0.001f)
        assertEquals(0.8f, e, 0.001f)
    }

    @Test
    fun clampTrimFractionsPreservesFullShortVideoUnderTwoMinutes() {
        val ninetySecMs = 90_000L
        val (s, e) = clampTrimFractions(
            totalDurationMs = ninetySecMs,
            newStartFrac = 0f,
            newEndFrac = 1f,
            maxSelectionMs = MAX_STORY_VIDEO_DURATION_MS,
            movingStart = true,
        )
        assertEquals(0f, s, 0.001f)
        assertEquals(1f, e, 0.001f)
    }

    @Test
    fun clampTrimFractionsEnforcesMinimumClipLength() {
        val sixtySecMs = 60_000L
        val (s, e) = clampTrimFractions(
            totalDurationMs = sixtySecMs,
            newStartFrac = 0.5f,
            newEndFrac = 0.5f,
            maxSelectionMs = MAX_STORY_VIDEO_DURATION_MS,
            movingStart = true,
            minClipMs = 1_000L,
        )
        assertTrue("Clip duration must stay >= 1s", (e - s) * sixtySecMs >= 999f)
    }
}
