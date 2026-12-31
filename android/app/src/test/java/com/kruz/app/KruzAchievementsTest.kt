package com.kruz.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kruz.app.ui.components.computeCanonicalSnapAngle
import com.kruz.app.ui.components.computeReverseCoinBounds
import com.kruz.app.ui.components.normalizeNavTargetAngle
import kotlin.math.abs
import com.kruz.app.model.AchievementBadgeSummaryItem
import com.kruz.app.model.AchievementItem
import com.kruz.app.model.AchievementTierItem
import com.kruz.app.model.ProfileAchievementsSummary
import com.kruz.app.model.formatProfileDayMonthYear
import com.kruz.app.model.parseAchievementsSummary
import com.kruz.app.model.parseProfileAchievements
import com.kruz.app.ui.components.KruzSuspendedProfileBody
import com.kruz.app.ui.components.ProfileAchievementsMinimalRow
import com.kruz.app.ui.screens.AchievementsScreen
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import org.json.JSONArray
import org.json.JSONObject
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
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzAchievementsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun formatProfileDayMonthYearMatchesFortuneFormat() {
        assertEquals("26 Dec 2026", formatProfileDayMonthYear("2026-12-26T14:32:00Z"))
        assertEquals("27 Dec 2026", formatProfileDayMonthYear("2026-12-27"))
        assertEquals("", formatProfileDayMonthYear(""))
        assertEquals("", formatProfileDayMonthYear(null))
        assertEquals("27 Dec 2026", formatProfileDayMonthYear("27 Dec 2026"))
    }

    @Test
    fun parsesAchievementsSummaryAndProfileList() {
        val summaryJson = JSONObject()
            .put("total_catalog", 29)
            .put("unlocked_count", 10)
            .put(
                "pinned",
                JSONArray().put(
                    JSONObject()
                        .put("slug", "first_post")
                        .put("name", "First Spark")
                        .put("difficulty", "starter")
                        .put("difficulty_rank", 1)
                        .put("emblem_key", "spark")
                        .put("enamel_top", "#F97316")
                        .put("enamel_bottom", "#B45309")
                        .put("rim", "steel")
                        .put("tier_level", 1)
                        .put("is_pinned", true),
                ),
            )

        val summary = parseAchievementsSummary(summaryJson)
        assertEquals(29, summary.totalCatalog)
        assertEquals(10, summary.unlockedCount)
        assertEquals(1, summary.pinned.size)
        assertEquals("first_post", summary.pinned[0].slug)
        assertTrue(summary.pinned[0].isPinned)

        val profileJson = JSONObject().put(
            "items",
            JSONArray().put(
                JSONObject()
                    .put("slug", "streak_flame")
                    .put("name", "Streak Keeper")
                    .put("category", "activity")
                    .put("difficulty", "medium")
                    .put("difficulty_rank", 3)
                    .put("description", "Claim daily check-in streaks.")
                    .put("emblem_key", "flame")
                    .put("enamel_top", "#EA580C")
                    .put("enamel_bottom", "#7C2D12")
                    .put("base_rim", "bronze")
                    .put("is_stacked", true)
                    .put("unlocked", true)
                    .put("tier_level", 2)
                    .put("rim", "silver")
                    .put("progress", 14)
                    .put("target", 30)
                    .put("unlocked_at", "2026-12-27T08:00:00Z")
                    .put("is_pinned", false)
                    .put(
                        "tier_thresholds",
                        JSONArray()
                            .put(JSONObject().put("tier", 1).put("label", "x1").put("threshold", 3).put("rim", "bronze").put("title", "3 Days"))
                            .put(JSONObject().put("tier", 2).put("label", "x2").put("threshold", 14).put("rim", "silver").put("title", "14 Days")),
                    ),
            ),
        )

        val items = parseProfileAchievements(profileJson)
        assertEquals(1, items.size)
        assertEquals("x2", items[0].tierLabel)
        assertEquals(2, items[0].tiers.size)
        assertFalse(items[0].isPinned)
    }

    @Test
    fun profileAchievementsMinimalRowOpensInspector() {
        var clicked = false
        val summary = ProfileAchievementsSummary(
            totalCatalog = 29,
            unlockedCount = 4,
            pinned = listOf(
                AchievementBadgeSummaryItem("first_post", "First Spark", "starter", 1, "spark", 0xFFF97316L, 0xFFB45309L, "steel", 1, true),
                AchievementBadgeSummaryItem("bio_complete", "Storyteller", "starter", 1, "pen", 0xFF0EA5E9L, 0xFF0369A1L, "steel", 1, true),
            ),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.LIGHT)) {
                ProfileAchievementsMinimalRow(
                    summary = summary,
                    onClick = { clicked = true },
                )
            }
        }
        composeRule.onNodeWithText("4 achievements").assertIsDisplayed().performClick()
        assertTrue(clicked)
    }

    @Test
    fun suspendedProfileBodyShowsDisplayNameAndSquareOrgFrame() {
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.LIGHT)) {
                KruzSuspendedProfileBody(
                    handle = "kruz",
                    displayName = "Kruz",
                    bannerUrl = null,
                    isSquareAvatar = true,
                    onLearnMore = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithText("Kruz").assertIsDisplayed()
        composeRule.onNodeWithText("@kruz").assertIsDisplayed()
        composeRule.onNodeWithText("Account suspended").assertIsDisplayed()
        composeRule.onNodeWithText("Learn more").assertIsDisplayed()
    }

    @Test
    fun achievementsScreenFiltersNavigatesFlipsAndPins() {
        var pinnedSlug: String? = null
        var sharedSlug: String? = null
        val sampleItems = listOf(
            AchievementItem(
                slug = "first_post",
                name = "First Spark",
                category = "started",
                difficulty = "starter",
                difficultyRank = 1,
                description = "Publish your first post.",
                emblemKey = "spark",
                enamelTopHex = 0xFFF97316L,
                enamelBottomHex = 0xFFB45309L,
                baseRim = "steel",
                isStacked = false,
                tiers = emptyList(),
                rewardKz = 0.0,
                sortOrder = 1,
                unlocked = true,
                tierLevel = 1,
                rim = "steel",
                progress = 1,
                target = 1,
                unlockedAt = "2026-12-26T10:00:00Z",
                isPinned = false,
            ),
            AchievementItem(
                slug = "og_founder",
                name = "Early Founder",
                category = "rare",
                difficulty = "legendary",
                difficultyRank = 5,
                description = "Joined Kruz during the founding window.",
                emblemKey = "crown",
                enamelTopHex = 0xFFD97706L,
                enamelBottomHex = 0xFF78350FL,
                baseRim = "obsidian",
                isStacked = true,
                tiers = listOf(
                    AchievementTierItem(1, "x1", 1, "obsidian", "Founder"),
                ),
                rewardKz = 0.0,
                sortOrder = 29,
                unlocked = true,
                tierLevel = 1,
                rim = "obsidian",
                progress = 1,
                target = 1,
                unlockedAt = "2026-12-26T00:00:00Z",
                isPinned = true,
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.LIGHT)) {
                AchievementsScreen(
                    handle = "fortune",
                    items = sampleItems,
                    isOwner = true,
                    initialSlug = "first_post",
                    onTogglePin = { pinnedSlug = it },
                    onShareBadge = { sharedSlug = it.slug },
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Achievements").assertIsDisplayed()
        composeRule.onNodeWithText("Starter").assertIsDisplayed()
        composeRule.onNodeWithText("Legendary").assertIsDisplayed()
        composeRule.onNodeWithText("Pin").performClick()
        assertEquals("first_post", pinnedSlug)
        composeRule.onNodeWithText("Share").performClick()
        assertEquals("first_post", sharedSlug)
        composeRule.onNodeWithText("Flip").performClick()
        composeRule.onNodeWithText("Legendary").performClick()
        assertTrue(composeRule.onAllNodesWithText("Early Founder").fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithContentDescription("Back").assertIsDisplayed()
    }

    @Test
    fun canonicalCoinRotationAnglesNeverFreezeMidTurn() {
        // Navigating from arbitrary mid-turn angles always settles squarely at an exact 360° front face
        val midAngles = listOf(0f, 37f, 90f, 127.5f, 180f, 243f, 359f, -45f, -210f)
        for (angle in midAngles) {
            for (dir in listOf(-1, 1)) {
                val target = normalizeNavTargetAngle(angle, dir)
                val mod360 = ((target % 360f) + 360f) % 360f
                assertTrue("Expected exact 0° front face for ($angle, $dir), got $target", mod360 < 0.01f || abs(mod360 - 360f) < 0.01f)
            }
        }
        // Drag release / cancellation always snaps to exact 0° or 180° face
        for (angle in midAngles) {
            for (vx in listOf(-900f, 0f, 900f)) {
                val snapped = computeCanonicalSnapAngle(angle, vx)
                val mod180 = ((snapped % 180f) + 180f) % 180f
                assertTrue("Expected exact 180° multiple for ($angle, $vx), got $snapped", mod180 < 0.01f || abs(mod180 - 180f) < 0.01f)
            }
        }
    }

    @Test
    fun achievementsHeroStageCausesZeroLayoutShiftAcrossSwitches() {
        val sampleItems = listOf(
            AchievementItem(
                slug = "streak_flame",
                name = "Streak Flame",
                category = "streaks",
                difficulty = "easy",
                difficultyRank = 2,
                description = "Keep an active daily streak across posts, replies, or KZ check-ins.",
                emblemKey = "streak",
                enamelTopHex = 0xFFFF6A45L,
                enamelBottomHex = 0xFFB52E10L,
                baseRim = "bronze",
                isStacked = true,
                tiers = listOf(
                    AchievementTierItem(1, "x1", 5, "steel", "Spark"),
                    AchievementTierItem(2, "x2", 20, "bronze", "Regular"),
                ),
                rewardKz = 0.0,
                sortOrder = 10,
                unlocked = false,
                tierLevel = 0,
                rim = "locked",
                progress = 2,
                target = 5,
                unlockedAt = null,
                isPinned = false,
            ),
            AchievementItem(
                slug = "conversation_starter",
                name = "Conversation Starter",
                category = "squads",
                difficulty = "medium",
                difficultyRank = 3,
                description = "Have a single post receive 25 replies from unique users.",
                emblemKey = "chat",
                enamelTopHex = 0xFF0D9488L,
                enamelBottomHex = 0xFF115E59L,
                baseRim = "silver",
                isStacked = true,
                tiers = listOf(
                    AchievementTierItem(1, "x1", 25, "silver", "Starter"),
                    AchievementTierItem(2, "x2", 100, "gold", "Host"),
                ),
                rewardKz = 0.0,
                sortOrder = 20,
                unlocked = true,
                tierLevel = 1,
                rim = "silver",
                progress = 25,
                target = 100,
                unlockedAt = "2026-12-26T10:00:00Z",
                isPinned = false,
            ),
            AchievementItem(
                slug = "community_explorer",
                name = "Community Explorer",
                category = "squads",
                difficulty = "easy",
                difficultyRank = 2,
                description = "Join 5 squads.",
                emblemKey = "compass",
                enamelTopHex = 0xFF7C3AEDL,
                enamelBottomHex = 0xFF4C1D95L,
                baseRim = "bronze",
                isStacked = false,
                tiers = emptyList(),
                rewardKz = 0.0,
                sortOrder = 30,
                unlocked = false,
                tierLevel = 0,
                rim = "locked",
                progress = 1,
                target = 5,
                unlockedAt = null,
                isPinned = false,
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.LIGHT)) {
                AchievementsScreen(
                    handle = "fortune",
                    items = sampleItems,
                    isOwner = true,
                    initialSlug = "streak_flame",
                    onTogglePin = {},
                    onShareBadge = {},
                    onBack = {},
                )
            }
        }

        val yLocked2Line = composeRule.onNodeWithTag("achievements_diff_filters").fetchSemanticsNode().positionInRoot.y
        composeRule.onNodeWithContentDescription("Next").performClick()
        composeRule.waitForIdle()
        val yUnlockedStacked = composeRule.onNodeWithTag("achievements_diff_filters").fetchSemanticsNode().positionInRoot.y
        composeRule.onNodeWithContentDescription("Next").performClick()
        composeRule.waitForIdle()
        val yLocked1Line = composeRule.onNodeWithTag("achievements_diff_filters").fetchSemanticsNode().positionInRoot.y

        assertEquals("Filter bar shifted on unlocked stacked switch", yLocked2Line, yUnlockedStacked, 0.5f)
        assertEquals("Filter bar shifted on 1-line locked switch", yLocked2Line, yLocked1Line, 0.5f)
        // Flip to reverse face and confirm full title is present (no ellipsis truncation in string value)
        composeRule.onNodeWithText("Flip").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("COMMUNITY EXPLORER", ignoreCase = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun reverseCoinTypographyBoundsStayStrictlyInsideInnerRing() {
        val bounds = computeReverseCoinBounds(164f)
        assertTrue(
            "Expected reverse text box corners (${bounds.maxCornerRadiusPx}) well inside inner ring (${bounds.innerRingRadiusPx * 0.88f})",
            bounds.maxCornerRadiusPx < bounds.innerRingRadiusPx * 0.88f,
        )
    }

    @Test
    fun lockedHigherTierPreviewNeverShowsEarnedStatus() {
        val streakItem = AchievementItem(
            slug = "streak_flame",
            name = "Streak Flame",
            category = "streaks",
            difficulty = "easy",
            difficultyRank = 2,
            description = "Keep an active daily streak across posts, replies, or KZ check-ins.",
            emblemKey = "streak",
            enamelTopHex = 0xFFFF6A45L,
            enamelBottomHex = 0xFFB52E10L,
            baseRim = "bronze",
            isStacked = true,
            tiers = listOf(
                AchievementTierItem(1, "x1", 5, "steel", "5-Day Spark"),
                AchievementTierItem(2, "x2", 20, "bronze", "Campus Regular"),
                AchievementTierItem(3, "x3", 30, "silver", "Monthly Fixture"),
                AchievementTierItem(4, "x4", 365, "gold", "Campus Legend"),
            ),
            rewardKz = 0.0,
            sortOrder = 130,
            unlocked = true,
            tierLevel = 1,
            rim = "steel",
            progress = 5,
            target = 20,
            unlockedAt = "2026-12-31T08:31:47Z",
            isPinned = false,
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.DARK)) {
                AchievementsScreen(
                    handle = "fortune",
                    items = listOf(streakItem),
                    isOwner = true,
                    initialSlug = "streak_flame",
                    onTogglePin = {},
                    onShareBadge = {},
                    onBack = {},
                )
            }
        }

        // Default earned tier (x1) shows COMMON · x1, Earned date, Pin, and Share
        composeRule.onNodeWithText("COMMON · x1").assertIsDisplayed()
        composeRule.onNodeWithText("Earned 31 Dec 2026").assertIsDisplayed()
        composeRule.onNodeWithText("Pin").assertIsDisplayed()
        composeRule.onNodeWithText("Share").assertIsDisplayed()

        // Selecting locked tier x4 must NOT show Earned date, GOLD · x4, or Share
        composeRule.onNodeWithText("x4 · 365").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("Earned 31 Dec 2026").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("GOLD · x4").fetchSemanticsNodes().isEmpty())
        assertTrue(composeRule.onAllNodesWithText("Share").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("LOCKED · x4").assertIsDisplayed()
        composeRule.onNodeWithText("5 / 365").assertIsDisplayed()

        // Selecting locked tier x2 must show LOCKED · x2 and 5 / 20, never BRONZE · x2
        composeRule.onNodeWithText("x2 · 20").performClick()
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText("BRONZE · x2").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithText("LOCKED · x2").assertIsDisplayed()
        composeRule.onNodeWithText("5 / 20").assertIsDisplayed()

        // Returning to earned tier x1 restores Earned date and Share
        composeRule.onNodeWithText("x1 · 5").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Earned 31 Dec 2026").assertIsDisplayed()
        composeRule.onNodeWithText("Share").assertIsDisplayed()
    }
}
