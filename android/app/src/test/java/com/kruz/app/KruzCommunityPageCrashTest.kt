package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.ui.components.KruzFlairPill
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.screens.SquadsScreen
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
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzCommunityPageCrashTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val kruzCommunity = CommunityItem(
        slug = "k/kruz",
        name = "Kruz",
        description = "Official Kruz Community",
        rules = listOf("Be respectful", "Be kind"),
        campus = "ALL",
        accentHex = 0xFFFF4F04,
        avatarUrl = "https://zdtajtdueppkadhjqvgb.supabase.co/storage/v1/object/public/kruz-media/b388ea86-562a-4059-93e1-a396942860a1/communities/1798352014749_icon.jpg",
        bannerUrl = "https://zdtajtdueppkadhjqvgb.supabase.co/storage/v1/object/public/kruz-media/b388ea86-562a-4059-93e1-a396942860a1/communities/1798712795016_banner.jpg",
        creatorId = "u1",
        membersCount = 1,
        joined = true,
        isAdmin = true,
        requirePostFlair = true,
    )

    private val samplePost = SquadThreadItem(
        id = "a8a43ba1-dfc1-4e89-b12b-434860c0c0ff",
        community = "k/kruz",
        communityMono = "KR",
        communityBg = 0xFFFF4F04,
        author = "fortune",
        campus = "ALL",
        timeAgo = "4d",
        flair = "",
        anonymousMask = false,
        title = "Welcome to Kruz",
        body = "Lfg 🚀",
        score = 3,
        joined = true,
        commentCount = 0,
    )

    @Test
    fun openCommunityPage_withFloatingChromeToggle_rendersWithoutCrashOrDismissal() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                var openPostId by remember { mutableStateOf<String?>(null) }
                var openCommunityPageSlug by remember { mutableStateOf<String?>(null) }
                val useFloatingChrome = openPostId == null && openCommunityPageSlug.isNullOrBlank()

                val renderSquads: @Composable () -> Unit = {
                    SquadsScreen(
                        threads = listOf(samplePost),
                        communities = listOf(kruzCommunity),
                        currentUserId = "u1",
                        currentUserHandle = "fortune",
                        showSearch = false,
                        openPostId = openPostId,
                        openCommunitySlug = openCommunityPageSlug,
                        onOpenCommunitySlugChange = { openCommunityPageSlug = it },
                        onOpenPost = { openPostId = it },
                        onVote = { _, _ -> },
                        onToggleJoin = {},
                        onAddComment = { _, _, _, _, _, _ -> },
                    )
                }

                if (useFloatingChrome) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        renderSquads()
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            renderSquads()
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Tap k/kruz pill to filter (shows inline hero), then tap Kruz hero title to open full-screen community page
        composeRule.onAllNodesWithText("k/kruz")[0].performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Kruz").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("+ Post in k/kruz").assertIsDisplayed()
        composeRule.onNodeWithText("Community rules (2)").assertIsDisplayed()
        composeRule.onNodeWithText("Tags").assertIsDisplayed()
        composeRule.onAllNodesWithText("Edit")[0].assertIsDisplayed()
        composeRule.onNodeWithText("Posts (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Members (1)").assertIsDisplayed()
        composeRule.onNodeWithText("Welcome to Kruz").assertIsDisplayed()

        // Expand rules
        composeRule.onNodeWithText("Community rules (2)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("1. Be respectful").assertIsDisplayed()

        // Switch to Members tab and back
        composeRule.onNodeWithText("Members (1)").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Posts (1)").performClick()
        composeRule.waitForIdle()

        // Go back to Squads feed
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("+ Post in k/kruz").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun communityPageIconsAndFlairPills_parseAndRenderWithoutException() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                Column {
                    KruzFlairPill(name = "Discussion", bgColorHex = "#2563EB", textColorHex = "#FFFFFF")
                    KruzFlairPill(name = "Announcement", bgColorHex = "#FF4F04", textColorHex = "#FFFFFF", modOnly = true)
                    Row {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "ArrowLeft")
                        Icon(KruzIcons.ShareFat, contentDescription = "Share")
                        Icon(KruzIcons.Hash, contentDescription = "Hash")
                        Icon(KruzIcons.PencilSimpleLine, contentDescription = "Edit")
                        Icon(KruzIcons.CaretDownBold, contentDescription = "Down")
                        Icon(KruzIcons.CaretRightBold, contentDescription = "Right")
                        Icon(KruzIcons.CheckBold, contentDescription = "Check")
                        Icon(KruzIcons.PlusBold, contentDescription = "Plus")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Discussion").assertIsDisplayed()
        composeRule.onNodeWithText("Announcement").assertIsDisplayed()
    }
}
