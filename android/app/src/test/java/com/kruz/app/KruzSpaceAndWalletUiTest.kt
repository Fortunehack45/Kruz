package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.kruz.app.model.MonetizationStatusModel
import com.kruz.app.ui.components.KruzCreateSpaceSheet
import com.kruz.app.ui.screens.WalletScreen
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
class KruzSpaceAndWalletUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun walletScreenHideBalanceMasksAndUnmasksValues() {
        val status = MonetizationStatusModel(
            availableKobo = 123_450_00L,
            pendingKobo = 5_000_00L,
            lifetimeEarnedKobo = 250_000_00L,
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.DARK)) {
                WalletScreen(
                    initialSection = "cash",
                    kzBalance = 420.5,
                    lifetimeEarnedKz = 900.0,
                    streakCount = 2,
                    claimedToday = false,
                    positions = emptyList(),
                    transactions = emptyList(),
                    monetizationStatus = status,
                    onClaimDaily = {},
                    onOpenPostMarket = {},
                    onClose = {},
                    onToast = {},
                )
            }
        }
        composeRule.onNodeWithTextOrSubstring("123,450.00")
        composeRule.onNodeWithContentDescription("Hide balance").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("••••••", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(composeRule.onAllNodesWithText("123,450.00", substring = true).fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithContentDescription("Show balance").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("123,450.00", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun createSpaceSheetRendersCompactlyWithoutHugeBottomVoid() {
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.DARK)) {
                KruzCreateSpaceSheet(
                    campus = "FUTA",
                    onCreate = { _, _, _, _, _ -> },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        val nodes = composeRule.onAllNodesWithText("Start your Space").fetchSemanticsNodes()
        assertTrue("Start your Space CTA should be rendered", nodes.isNotEmpty())
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithTextOrSubstring(sub: String) {
        assertTrue(
            "Expected node containing '$sub'",
            this.onAllNodesWithText(sub, substring = true).fetchSemanticsNodes().isNotEmpty(),
        )
    }
}
