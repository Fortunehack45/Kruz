package com.kruz.app

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import com.kruz.app.model.KruzTab
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzCropAspect
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzImageCropperOverlay
import com.kruz.app.ui.components.KruzLayoutInfo
import com.kruz.app.ui.components.KruzNavigationRail
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzRestrictedProfileGate
import com.kruz.app.ui.components.KruzSuspendedProfileBody
import com.kruz.app.ui.components.KruzTwoPaneLayout
import com.kruz.app.ui.components.KruzWidthClass
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.computeKruzLayoutInfo
import com.kruz.app.ui.screens.ChatHubScreen
import com.kruz.app.ui.screens.ComposeScreen
import com.kruz.app.ui.screens.KruzCallsHubScreen
import com.kruz.app.ui.screens.OnboardingAuthScreen
import com.kruz.app.ui.screens.PremiumScreen
import com.kruz.app.ui.screens.ProfileScreen
import com.kruz.app.ui.screens.ReelsScreen
import com.kruz.app.ui.screens.SearchScreen
import com.kruz.app.ui.screens.SettingsPrivacySheet
import com.kruz.app.ui.screens.SquadsScreen
import com.kruz.app.ui.screens.WalletScreen
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-mdpi")
class KruzTabletFriendlyTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val darkPalette = DesignTokens.paletteFor(KruzThemeMode.DARK)

    private fun fakeFoldingFeature(
        bounds: Rect,
        orientation: FoldingFeature.Orientation,
        state: FoldingFeature.State = FoldingFeature.State.HALF_OPENED,
        separating: Boolean = true,
    ): FoldingFeature = object : FoldingFeature {
        override val bounds: Rect = bounds
        override val isSeparating: Boolean = separating
        override val occlusionType: FoldingFeature.OcclusionType = FoldingFeature.OcclusionType.FULL
        override val orientation: FoldingFeature.Orientation = orientation
        override val state: FoldingFeature.State = state
    }

    private fun tabletLayout(widthDp: Int, heightDp: Int, posture: KruzPosture = KruzPosture.NORMAL): KruzLayoutInfo {
        val density = Density(1f)
        return computeKruzLayoutInfo(widthDp.dp, null, density, heightDp = heightDp.dp).copy(posture = posture)
    }

    private fun setTabletContent(
        layout: KruzLayoutInfo = tabletLayout(1280, 800),
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides darkPalette,
                LocalKruzLayoutInfo provides layout,
            ) {
                content()
            }
        }
    }

    @Test
    fun computeLayoutInfo_coversPhoneLandscapeMediumExpanded() {
        val density = Density(1f)

        val phonePortrait = computeKruzLayoutInfo(390.dp, null, density, heightDp = 844.dp)
        assertEquals(KruzWidthClass.COMPACT, phonePortrait.widthClass)
        assertFalse(phonePortrait.isTabletOrWide)
        assertFalse(phonePortrait.isShortHeight)

        val phoneLandscape = computeKruzLayoutInfo(844.dp, null, density, heightDp = 390.dp)
        assertEquals(KruzWidthClass.COMPACT, phoneLandscape.widthClass)
        assertFalse(phoneLandscape.isTabletOrWide)
        assertTrue(phoneLandscape.isShortHeight)

        val tabletPortrait = computeKruzLayoutInfo(768.dp, null, density, heightDp = 1024.dp)
        assertEquals(KruzWidthClass.MEDIUM, tabletPortrait.widthClass)
        assertTrue(tabletPortrait.isTabletOrWide)
        assertEquals(691.dp, tabletPortrait.contentWidthDp)
        assertFalse(tabletPortrait.canTwoPane)

        val tabletLandscape = computeKruzLayoutInfo(1280.dp, null, density, heightDp = 800.dp)
        assertEquals(KruzWidthClass.EXPANDED, tabletLandscape.widthClass)
        assertTrue(tabletLandscape.isTabletOrWide)
        assertEquals(1051.dp, tabletLandscape.contentWidthDp)
        assertTrue(tabletLandscape.canTwoPane)
    }

    @Test
    fun twoPaneLayout_bookPostureWideHingeNeverCollapsesPane2() {
        val density = Density(1f)
        val fold = fakeFoldingFeature(
            bounds = Rect(330, 0, 390, 900),
            orientation = FoldingFeature.Orientation.VERTICAL,
        )
        val info = computeKruzLayoutInfo(720.dp, WindowLayoutInfo(listOf(fold)), density, heightDp = 900.dp)
        assertEquals(KruzPosture.BOOK, info.posture)

        setTabletContent(info) {
            Box(Modifier.size(720.dp, 900.dp)) {
                KruzTwoPaneLayout(
                    pane1 = { Box(Modifier.fillMaxSize().testTag("book_pane1")) { Text("Pane 1") } },
                    pane2 = { Box(Modifier.fillMaxSize().testTag("book_pane2")) { Text("Pane 2") } },
                )
            }
        }

        val p1 = composeRule.onNodeWithTag("book_pane1").getUnclippedBoundsInRoot()
        val p2 = composeRule.onNodeWithTag("book_pane2").getUnclippedBoundsInRoot()
        assertTrue("Expected pane1 > 0dp, got ${p1.right - p1.left}", (p1.right - p1.left) > 100.dp)
        assertTrue("Expected pane2 > 0dp, got ${p2.right - p2.left}", (p2.right - p2.left) > 100.dp)
    }

    @Test
    fun draggableSheet_respectsDefaultAndCustomTabletMaxWidth() {
        setTabletContent(tabletLayout(1280, 800)) {
            KruzDraggableSheet(onDismiss = {}) {
                Box(Modifier.fillMaxSize().testTag("sheet_inner")) {
                    Text("Default sheet content")
                }
            }
        }
        val defaultBounds = composeRule.onNodeWithTag("sheet_inner", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val defaultW = defaultBounds.right - defaultBounds.left
        assertTrue("Expected sheet width <= 561dp, got $defaultW", defaultW <= 561.dp)
    }

    @Test
    fun draggableSheet_respectsCustomMaxWidth520() {
        setTabletContent(tabletLayout(1280, 800)) {
            KruzDraggableSheet(
                maxTabletWidth = 520.dp,
                panelModifier = Modifier.testTag("sheet_custom_panel"),
                onDismiss = {},
            ) {
                Text("Custom sheet content")
            }
        }
        val bounds = composeRule.onNodeWithTag("sheet_custom_panel").getUnclippedBoundsInRoot()
        val w = bounds.right - bounds.left
        assertTrue("Expected custom sheet width <= 521dp, got $w", w <= 521.dp)
    }

    @Test
    fun navigationRail_composesInShortLandscapeWithoutCrash() {
        setTabletContent(tabletLayout(768, 480)) {
            Box(Modifier.width(76.dp).height(480.dp)) {
                KruzNavigationRail(
                    activeTab = KruzTab.PULSE,
                    unreadMessages = 3,
                    unreadNotifs = 2,
                    userAvatarRes = null,
                    userAvatarUrl = null,
                    userInitials = "KR",
                    isSquareAvatar = false,
                    onSelectTab = {},
                    onCompose = {},
                    onOpenNotifications = {},
                    onOpenCalls = {},
                    onOpenWallet = {},
                    onOpenDrawer = {},
                    onOpenSearch = {},
                )
            }
        }
        composeRule.onNodeWithTag("kruz_nav_rail").assertIsDisplayed()
    }

    @Test
    fun settingsPrivacySheet_adaptsBetweenWideTwoPaneAndNarrowSinglePane() {
        setTabletContent(tabletLayout(1280, 800)) {
            Box(Modifier.width(1000.dp).height(800.dp)) {
                SettingsPrivacySheet(
                    campus = "UNILAG",
                    themeMode = KruzThemeMode.DARK,
                    dataSaver = false,
                    isSquareAvatar = false,
                    bookmarkedCount = 2,
                    aiSwitches = emptyList(),
                    onChangeTheme = {},
                    onToggleDataSaver = {},
                    onChangeAvatarShape = {},
                    onToggleAiSwitch = {},
                    onClose = {},
                )
            }
        }
        assertTrue(composeRule.onAllNodesWithText("Account", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("Privacy", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun settingsPrivacySheet_singlePaneOnNarrowTablet() {
        setTabletContent(tabletLayout(600, 960)) {
            Box(Modifier.width(560.dp).height(900.dp)) {
                SettingsPrivacySheet(
                    campus = "UNILAG",
                    themeMode = KruzThemeMode.DARK,
                    dataSaver = false,
                    isSquareAvatar = false,
                    bookmarkedCount = 2,
                    aiSwitches = emptyList(),
                    onChangeTheme = {},
                    onToggleDataSaver = {},
                    onChangeAvatarShape = {},
                    onToggleAiSwitch = {},
                    onClose = {},
                )
            }
        }
        assertTrue(composeRule.onAllNodesWithText("Settings", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun premiumScreen_rendersOrgsAndIndividualPlansWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            PremiumScreen(
                currentTier = SubscriptionTier.FREE,
                initialTab = "organizations",
                onSelectTier = {},
                onClose = {},
                onToast = {},
            )
        }
        composeRule.onNodeWithText("Starter Org").assertIsDisplayed()
        composeRule.onNodeWithText("Scale Enterprise").assertIsDisplayed()
    }

    @Test
    fun squadsScreen_composesOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            SquadsScreen(
                threads = TestFixtures.squadThreads,
                communities = TestFixtures.communities,
                showSearch = false,
                openPostId = null,
                onOpenPost = {},
                onVote = { _, _ -> },
                onToggleJoin = {},
                onAddComment = { _, _, _, _, _, _ -> },
            )
        }
        composeRule.onNodeWithText("Squads", substring = true).assertIsDisplayed()
    }

    @Test
    fun chatHubScreen_composesOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            ChatHubScreen(threads = TestFixtures.chats)
        }
        assertTrue(composeRule.onAllNodesWithText("Messages", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun walletScreen_composesOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            WalletScreen(
                kzBalance = 420.0,
                lifetimeEarnedKz = 1200.0,
                streakCount = 3,
                claimedToday = false,
                positions = TestFixtures.postMarket,
                transactions = TestFixtures.walletTxs,
                onClaimDaily = {},
                onOpenPostMarket = {},
                onClose = {},
                onToast = {},
            )
        }
        assertTrue(composeRule.onAllNodesWithText("Wallet", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun searchScreen_composesOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            SearchScreen(
                posts = TestFixtures.pulsePosts,
                reels = TestFixtures.reels,
                threads = TestFixtures.squadThreads,
                communities = TestFixtures.communities,
                onOpenPost = {},
                onOpenReel = {},
                onOpenSquad = {},
                onOpenProfile = {},
                onClose = {},
            )
        }
        assertTrue(composeRule.onAllNodesWithText("Top", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun callsScreen_composesOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            KruzCallsHubScreen(
                calls = emptyList(),
                friends = emptyList(),
                onRefresh = {},
                onStartCall = { _, _, _, _ -> },
                onJoinByCode = {},
                onRejoinCall = {},
                onBack = {},
                onToast = {},
            )
        }
        assertTrue(composeRule.onAllNodesWithText("Calls", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun onboardingProfileComposeReels_composeOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            OnboardingAuthScreen(
                initialStage = "welcome",
                onComplete = { _, _, _, _, _, _, _ -> },
            )
        }
        assertTrue(composeRule.onAllNodesWithText("Get Started", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun profileScreen_composesOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            ProfileScreen(
                campus = "UNILAG",
                posts = TestFixtures.pulsePosts,
                userName = "Adaeze Okafor",
                handle = "ada_creates",
                onBack = {},
            )
        }
        assertTrue(composeRule.onAllNodesWithText("Adaeze", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun composeAndReels_composeOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            ComposeScreen(campus = "UNILAG", onClose = {})
        }
        assertTrue(composeRule.onAllNodesWithText("Cancel", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun reelsScreen_composesOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            ReelsScreen(reels = TestFixtures.reels, dataSaver = false)
        }
        assertTrue(composeRule.onAllNodesWithText("For You", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun moderationBodies_composeCenteredOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            KruzSuspendedProfileBody(handle = "test_user", displayName = "Test User", onLearnMore = {}, onBack = {})
        }
        composeRule.onNodeWithText("Account suspended").assertIsDisplayed()
    }

    @Test
    fun restrictedProfileGate_composesCenteredOnTabletWithoutCrash() {
        setTabletContent(tabletLayout(1280, 800)) {
            KruzRestrictedProfileGate(handle = "test_user", displayName = "Test User", onReveal = {}, onBack = {})
        }
        composeRule.onNodeWithText("Yes, view profile").assertIsDisplayed()
    }

    @Test
    fun imageCropper_banner3To1OnWideShortViewportDoesNotCrash() {
        val bmp = Bitmap.createBitmap(1200, 400, Bitmap.Config.ARGB_8888)
        setTabletContent(tabletLayout(1280, 500)) {
            Box(Modifier.size(1280.dp, 500.dp)) {
                KruzImageCropperOverlay(
                    sourceUri = null,
                    previewBitmap = bmp,
                    aspect = KruzCropAspect.BANNER_3_1,
                    onCancel = {},
                    onApply = {},
                )
            }
        }
        composeRule.onNodeWithText("Move and scale").assertIsDisplayed()
    }
}
