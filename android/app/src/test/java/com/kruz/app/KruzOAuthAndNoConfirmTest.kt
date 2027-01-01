package com.kruz.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.ui.screens.OAuthOnboardingSeed
import com.kruz.app.ui.screens.OnboardingAuthScreen
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w412dp-h915dp-xhdpi")
class KruzOAuthAndNoConfirmTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun appleOAuthFlagStaysDisabledComingSoon() {
        assertFalse(KruzSupabaseClient.APPLE_OAUTH_ENABLED)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.OLED),
            ) {
                OnboardingAuthScreen(
                    initialStage = "login",
                    onComplete = { _, _, _, _, _, _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("Google").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Apple").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Sign in with Apple is coming soon.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun oauthOnboardingSkipsOnlyPasswordStep() {
        val seed = OAuthOnboardingSeed(
            provider = "google",
            email = "ada@gmail.com",
            fullName = "Ada Obi",
            avatarUrl = null,
            handle = "ada_obi",
        )
        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.OLED),
            ) {
                OnboardingAuthScreen(
                    initialStage = "signup_1",
                    oauthSeed = seed,
                    onComplete = { _, _, _, _, _, _, _ -> },
                )
            }
        }
        composeRule.onNodeWithText("Verified via Google").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodes(hasSetTextAction())[1].performScrollTo().performTextInput("8031234567")
        composeRule.onNodeWithText("Female").performScrollTo().performClick()
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitForIdle()

        // Password step must be skipped completely in Google OAuth mode
        assertFalse(composeRule.onAllNodesWithText("You'll need a password").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithText("What should we call you?").assertIsDisplayed()
    }

    @Test
    fun standardSignupStillShowsPasswordStep() {
        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.OLED),
            ) {
                OnboardingAuthScreen(
                    initialStage = "signup_1",
                    onComplete = { _, _, _, _, _, _, _ -> },
                )
            }
        }
        val inputs = composeRule.onAllNodes(hasSetTextAction())
        inputs[0].performScrollTo().performTextInput("Ada Obi")
        inputs[1].performScrollTo().performTextInput("8031234567")
        inputs[2].performScrollTo().performTextInput("ada@example.com")
        composeRule.onNodeWithText("Female").performScrollTo().performClick()
        composeRule.onNodeWithText("Next").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("You'll need a password").assertIsDisplayed()
    }
}
