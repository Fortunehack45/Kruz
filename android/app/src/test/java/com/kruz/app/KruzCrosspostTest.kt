package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzCrosspostTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun crosspost_and_uncrosspost_via_share_sheet_and_undo() {
        composeRule.setContent {
            KruzAppRoot(initialPreviewRoute = "share_squad", previewData = TestFixtures.samplePreviewData())
        }
        composeRule.waitForIdle()

        // 1. Share sheet opens with Crosspost action for sq1 (k/tech-ng).
        assert(composeRule.onAllNodesWithText("Crosspost").fetchSemanticsNodes().isNotEmpty()) {
            "Expected Crosspost action on Squad share sheet"
        }
        composeRule.onAllNodesWithText("Crosspost").onFirst().performClick()
        composeRule.waitForIdle()

        // 2. Picker sheet opens — select k/unilag uniquely by its member count subtitle.
        assert(composeRule.onAllNodesWithText("Crosspost to Squad").fetchSemanticsNodes().isNotEmpty()) {
            "Expected Crosspost to Squad picker sheet"
        }
        composeRule.onAllNodesWithText("24600 members").onFirst().performClick()
        composeRule.waitForIdle()

        // 3. Crossposted copy and inline status + Undo appear on the feed.
        assert(composeRule.onAllNodesWithText("Crossposted to k/unilag").fetchSemanticsNodes().isNotEmpty()) {
            "Expected 'Crossposted to k/unilag' indicator after crossposting"
        }
        assert(composeRule.onAllNodesWithText("Crossposted from k/tech-ng", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected origin attribution on crossposted card"
        }
        assert(composeRule.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty()) {
            "Expected inline Undo button on crossposted source card"
        }

        // 4. Re-open Share sheet on the crossposted card and verify Uncrosspost removes it cleanly.
        composeRule.onAllNodesWithContentDescription("Share").onFirst().performClick()
        composeRule.waitForIdle()
        assert(composeRule.onAllNodesWithText("Uncrosspost").fetchSemanticsNodes().isNotEmpty()) {
            "Expected Uncrosspost label on Squad share sheet for crossposted thread"
        }
        composeRule.onAllNodesWithText("Uncrosspost").onFirst().performClick()
        composeRule.waitForIdle()

        assert(composeRule.onAllNodesWithText("Crossposted to k/unilag").fetchSemanticsNodes().isEmpty()) {
            "Expected crosspost status to clear after Uncrosspost"
        }
        assert(composeRule.onAllNodesWithText("Crossposted from k/tech-ng", substring = true).fetchSemanticsNodes().isEmpty()) {
            "Expected crosspost copy to be removed after Uncrosspost"
        }

        // 5. Crosspost top Hot card sq2 (k/confessions) to k/tech-ng and verify inline Undo removes it cleanly.
        composeRule.onAllNodesWithContentDescription("Share").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Crosspost").onFirst().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("12400 members").onFirst().performClick()
        composeRule.waitForIdle()

        assert(composeRule.onAllNodesWithText("Crossposted to k/tech-ng").fetchSemanticsNodes().isNotEmpty()) {
            "Expected 'Crossposted to k/tech-ng' indicator after second crosspost"
        }
        assert(composeRule.onAllNodesWithText("Crossposted from k/confessions", substring = true).fetchSemanticsNodes().isNotEmpty()) {
            "Expected origin attribution on second crossposted card"
        }
        composeRule.onAllNodesWithText("Undo").onFirst().performClick()
        composeRule.waitForIdle()

        assert(composeRule.onAllNodesWithText("Crossposted to k/tech-ng").fetchSemanticsNodes().isEmpty()) {
            "Expected crosspost status to clear after Undo"
        }
        assert(composeRule.onAllNodesWithText("Crossposted from k/confessions", substring = true).fetchSemanticsNodes().isEmpty()) {
            "Expected crosspost copy to be removed after Undo"
        }
    }
}
