package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.ScheduledPostItem
import com.kruz.app.model.VibePeerItem
import com.kruz.app.ui.components.KruzScheduledPostCard
import com.kruz.app.ui.screens.VibeMatchScreen
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class KruzScheduledAndVibeMatchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val kruzComm = CommunityItem(
        slug = "k/kruz",
        name = "Kruz",
        description = "Official Kruz Community",
        campus = "ALL",
        accentHex = 0xFFFF4F04,
        membersCount = 42,
        joined = true,
    )

    @Test
    fun scheduledPostCardsRenderNativeLayoutsAndCallbacks() {
        var edited = 0
        var rescheduled = 0
        var published = 0
        var deleted = 0

        val pulseItem = ScheduledPostItem(
            id = "sch-pulse-1",
            kind = "pulse",
            body = "Launching something fresh tonight",
            scheduledFor = "2027-01-01T18:00:00Z",
        )
        val squadItem = ScheduledPostItem(
            id = "sch-squad-1",
            kind = "squad",
            title = "Weekly AMA Thread",
            body = "Drop your campus questions below",
            communitySlug = "k/kruz",
            flair = "Discussion",
            scheduledFor = "2027-01-02T12:00:00Z",
        )
        val reelItem = ScheduledPostItem(
            id = "sch-reel-1",
            kind = "reel",
            body = "Campus sunset timelapse",
            soundTitle = "Afro Instrumental",
            scheduledFor = "2027-01-03T16:30:00Z",
        )

        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.OLED),
            ) {
                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    KruzScheduledPostCard(
                        item = pulseItem,
                        authorName = "Fortune",
                        authorHandle = "fortune",
                        authorAvatarUrl = null,
                        authorVerified = true,
                        authorAffiliatedOrg = "Kruz",
                        communities = listOf(kruzComm),
                        onEdit = { edited += 1 },
                        onReschedule = { rescheduled += 1 },
                        onPublishNow = { published += 1 },
                        onDelete = { deleted += 1 },
                    )
                    KruzScheduledPostCard(
                        item = squadItem,
                        authorName = "Fortune",
                        authorHandle = "fortune",
                        authorAvatarUrl = null,
                        authorVerified = true,
                        authorAffiliatedOrg = "Kruz",
                        communities = listOf(kruzComm),
                        onEdit = { edited += 1 },
                        onReschedule = { rescheduled += 1 },
                        onPublishNow = { published += 1 },
                        onDelete = { deleted += 1 },
                    )
                    KruzScheduledPostCard(
                        item = reelItem,
                        authorName = "Fortune",
                        authorHandle = "fortune",
                        authorAvatarUrl = null,
                        authorVerified = true,
                        authorAffiliatedOrg = "Kruz",
                        communities = listOf(kruzComm),
                        onEdit = { edited += 1 },
                        onReschedule = { rescheduled += 1 },
                        onPublishNow = { published += 1 },
                        onDelete = { deleted += 1 },
                    )
                }
            }
        }

        composeRule.onNodeWithText("Launching something fresh tonight").assertIsDisplayed()
        composeRule.onNodeWithText("k/kruz").assertIsDisplayed()
        composeRule.onNodeWithText("Weekly AMA Thread").assertIsDisplayed()
        composeRule.onNodeWithText("Discussion").assertIsDisplayed()
        composeRule.onNodeWithText("Reel preview").assertIsDisplayed()

        composeRule.onAllNodesWithText("Edit")[0].performClick()
        composeRule.onAllNodesWithText("Reschedule")[0].performClick()
        composeRule.onAllNodesWithText("Publish")[0].performClick()
        composeRule.onAllNodesWithContentDescription("Delete")[0].performClick()
        assertTrue("Expected Edit callback", edited == 1)
        assertTrue("Expected Reschedule callback", rescheduled == 1)
        assertTrue("Expected Publish callback", published == 1)
        assertTrue("Expected Delete callback", deleted == 1)
    }

    @Test
    fun vibeMatchConnectedVoiceSplitRendersBothSidesWithBadges() {
        val peer = VibePeerItem(
            id = "peer-v1",
            name = "Ada",
            handle = "ada",
            campus = "UNILAG",
            course = "CS",
            level = "",
            initials = "AD",
            accentHex = 0xFFFF4F04,
            interest = "Music",
            icebreaker = "Favorite album?",
            verified = true,
            affiliatedOrg = "Kruz HQ",
        )

        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.OLED),
            ) {
                VibeMatchScreen(
                    campus = "FUTA",
                    peers = listOf(peer),
                    currentUserName = "Fortune",
                    currentUserHandle = "fortune",
                    currentUserVerified = true,
                    currentUserAffiliatedOrg = "Kruz HQ",
                    initialPhase = "connected",
                    initialMode = "voice",
                )
            }
        }

        composeRule.onAllNodesWithText("Ada")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Fortune").assertIsDisplayed()
        composeRule.onNodeWithText("You").assertIsDisplayed()
        composeRule.onAllNodesWithText("Voice live")[0].assertIsDisplayed()
        composeRule.onNodeWithText("+ Add").assertIsDisplayed()
        composeRule.onNodeWithText("Next").assertIsDisplayed()
    }

    @Test
    fun vibeMatchConnectedSplitRendersBothSidesWithBadges() {
        val peer = VibePeerItem(
            id = "peer-1",
            name = "Kruz",
            handle = "kruz",
            campus = "ALL",
            course = "Campus",
            level = "",
            initials = "KR",
            accentHex = 0xFFFF4F04,
            interest = "Any",
            icebreaker = "What's keeping you up tonight?",
            verified = true,
            isOrg = true,
            affiliatedOrg = "Kruz HQ",
        )

        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.OLED),
            ) {
                VibeMatchScreen(
                    campus = "FUTA",
                    peers = listOf(peer),
                    currentUserName = "Fortune",
                    currentUserHandle = "fortune",
                    currentUserVerified = true,
                    currentUserAffiliatedOrg = "Kruz HQ",
                    initialPhase = "connected",
                    initialMode = "video",
                )
            }
        }

        composeRule.onAllNodesWithText("Kruz")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Fortune").assertIsDisplayed()
        composeRule.onNodeWithText("You").assertIsDisplayed()
        composeRule.onNodeWithText("+ Add").assertIsDisplayed()
        composeRule.onNodeWithText("Next").assertIsDisplayed()
    }
}
