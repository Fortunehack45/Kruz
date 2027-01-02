package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.kruz.app.media.KruzMediaSessionBridge
import com.kruz.app.media.KruzNowPlayingState
import com.kruz.app.model.ReelCardItem
import com.kruz.app.ui.screens.ReelsScreen
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzReelsAudioFocusTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun sampleReel(id: String = "reel-1"): ReelCardItem = ReelCardItem(
        id = id,
        creatorName = "Fortune",
        creatorHandle = "fortune",
        creatorInitials = "F",
        creatorColor = 0xFFFF4F04,
        campus = "UNILAG",
        badge = "TRENDING",
        caption = "Late night campus vibes",
        soundTitle = "Original Sound",
        backdropHex = 0xFF141418,
        isLivePk = false,
        likes = 42,
        shares = 3,
        posterUrl = "https://example.com/poster.jpg",
        videoUrl = "https://example.com/video.mp4",
    )

    @Test
    fun reelsScreen_startsPlayingAndTogglesCleanlyViaTapAndMediaSession() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.OLED)
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                ReelsScreen(
                    reels = listOf(sampleReel("reel-audio-1")),
                    dataSaver = false,
                )
            }
        }
        composeRule.waitForIdle()

        val initialState = KruzMediaSessionBridge.activeState.value
        assertNotNull("Expected active MediaSession state for reel", initialState)
        assertEquals("reel", initialState?.kind)
        assertEquals("reel:reel-audio-1", initialState?.mediaId)
        assertTrue("Reel should start playing without self-pausing", initialState?.isPlaying == true)

        // Tap stage to pause
        composeRule.onRoot().performClick()
        composeRule.waitForIdle()
        assertFalse("Reel should pause on user tap", KruzMediaSessionBridge.activeState.value?.isPlaying == true)
        composeRule.onNodeWithContentDescription("Paused").assertExists()

        // Resume via MediaSession bridge callback (simulating OS notification / headset play)
        composeRule.runOnUiThread {
            KruzMediaSessionBridge.onPlayPause?.invoke()
        }
        composeRule.waitForIdle()
        assertTrue("Reel should resume cleanly via MediaSession", KruzMediaSessionBridge.activeState.value?.isPlaying == true)
    }

    @Test
    fun shouldRunForeground_matchesReelPlayingState() {
        val playingReel = KruzNowPlayingState(
            mediaId = "reel:1",
            kind = "reel",
            title = "Test",
            subtitle = "Fortune · Reel",
            isPlaying = true,
        )
        val pausedReel = playingReel.copy(isPlaying = false)
        assertTrue(KruzMediaSessionBridge.shouldRunForeground(playingReel))
        assertFalse(KruzMediaSessionBridge.shouldRunForeground(pausedReel))
    }
}
