package com.kruz.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.kruz.app.data.KruzFastCache
import com.kruz.app.model.ChatThreadItem
import com.kruz.app.model.DraftThreadItemPayload
import com.kruz.app.model.PostDraftItem
import com.kruz.app.model.ScheduledPostItem
import com.kruz.app.model.formatSlowModeLabel
import com.kruz.app.model.isSlowModeExempt
import com.kruz.app.ui.components.KruzAppMediaLifecycle
import com.kruz.app.ui.components.KruzLinkPreview
import com.kruz.app.ui.components.KruzScheduledPostCard
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.util.KruzErrorFormatter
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KruzThreadsAndSquareTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun scheduledPostThreadItemsRoundTripJson() {
        val item = ScheduledPostItem(
            id = "root-1",
            kind = "pulse",
            body = "Part one of the thread",
            scheduledFor = "2027-01-01T12:00:00Z",
            threadItems = listOf(
                DraftThreadItemPayload(id = "root-1", body = "Part one of the thread", mediaUrls = emptyList()),
                DraftThreadItemPayload(id = "child-2", body = "Part two follow-up", mediaUrls = listOf("https://example.com/a.jpg")),
                DraftThreadItemPayload(id = "child-3", body = "Part three conclusion", mediaUrls = emptyList()),
            ),
        )
        val roundTripped = ScheduledPostItem.fromJson(item.toJson())
        assertEquals(3, roundTripped.threadItems.size)
        assertEquals("child-2", roundTripped.threadItems[1].id)
        assertEquals("Part two follow-up", roundTripped.threadItems[1].body)
        assertEquals(listOf("https://example.com/a.jpg"), roundTripped.threadItems[1].mediaUrls)
    }

    @Test
    fun postDraftLinkPreviewRoundTripJson() {
        val lp = KruzLinkPreview(
            url = "https://kruzsocial.xyz/news",
            siteName = "Kruz",
            title = "Launch Update",
            description = "Threaded drafts and The Square are live.",
            image = "https://kruzsocial.xyz/og.png",
        )
        val draft = PostDraftItem(
            id = "draft-1",
            kind = "pulse",
            body = "Check out https://kruzsocial.xyz/news",
            linkPreview = lp,
        )
        val parsed = PostDraftItem.fromJson(draft.toJson())
        assertEquals("https://kruzsocial.xyz/news", parsed.linkPreview?.url)
        assertEquals("Launch Update", parsed.linkPreview?.title)
    }

    @Test
    fun theSquareAlwaysSortsAbovePinnedPersonalChats() {
        val pinnedDm = ChatThreadItem(
            id = "dm-1", type = "dm", name = "Ada", subtitle = "Hey", initials = "AD",
            accentHex = 0xFF2E323B, encrypted = true, unread = 0, lastTime = "now", pinned = true,
            isGlobalSquare = false,
        )
        val normalGroup = ChatThreadItem(
            id = "grp-1", type = "group", name = "FUTA Tech", subtitle = "Hi", initials = "FT",
            accentHex = 0xFFFF4F04, encrypted = false, unread = 0, lastTime = "now", pinned = false,
            isGlobalSquare = false,
        )
        val theSquare = ChatThreadItem(
            id = "sq-1", type = "group", name = "The Square", subtitle = "Global chat", initials = "TS",
            accentHex = 0xFFFF4F04, encrypted = false, unread = 0, lastTime = "now", pinned = false,
            isGlobalSquare = true, slowModeSeconds = 15, isReadOnly = false, myRole = "member",
        )

        val sorted = listOf(normalGroup, pinnedDm, theSquare).sortedWith(
            compareByDescending<ChatThreadItem> { it.isGlobalSquare }
                .thenByDescending { it.pinned },
        )
        assertEquals("sq-1", sorted[0].id)
        assertEquals("dm-1", sorted[1].id)
        assertEquals("grp-1", sorted[2].id)
        assertTrue(sorted[0].isGlobalSquare)
        assertEquals(15, sorted[0].slowModeSeconds)
        assertFalse(sorted[0].isReadOnly)
    }

    @Test
    fun scheduledCardRendersMultiPartThreadRailAndExpands() {
        val threadPost = ScheduledPostItem(
            id = "sched-thread",
            kind = "pulse",
            body = "Opening thought",
            scheduledFor = "2027-02-01T10:00:00Z",
            threadItems = listOf(
                DraftThreadItemPayload(id = "p1", body = "Opening thought"),
                DraftThreadItemPayload(id = "p2", body = "Second beat"),
                DraftThreadItemPayload(id = "p3", body = "Third beat"),
                DraftThreadItemPayload(id = "p4", body = "Fourth finale"),
            ),
        )
        composeRule.setContent {
            CompositionLocalProvider(
                LocalKruzPalette provides DesignTokens.paletteFor(KruzThemeMode.OLED),
            ) {
                KruzScheduledPostCard(
                    item = threadPost,
                    authorName = "Fortune",
                    authorHandle = "fortune",
                    authorAvatarUrl = null,
                    onEdit = {},
                    onReschedule = {},
                    onPublishNow = {},
                    onDelete = {},
                )
            }
        }
        composeRule.onNodeWithText("Opening thought").assertIsDisplayed()
        composeRule.onNodeWithText("Second beat").assertIsDisplayed()
        composeRule.onNodeWithText("Show 2 more posts").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Fourth finale").assertIsDisplayed()
    }

    @Test
    fun slowModeFormattingAndAdminExemptionRulesHold() {
        assertEquals("Off", formatSlowModeLabel(0))
        assertEquals("10s", formatSlowModeLabel(10))
        assertEquals("30s", formatSlowModeLabel(30))
        assertEquals("1m", formatSlowModeLabel(60))
        assertEquals("2m", formatSlowModeLabel(120))
        assertEquals("5m", formatSlowModeLabel(300))

        assertTrue(isSlowModeExempt(isGroupAdmin = true, isGlobalSquare = false, myRole = "member"))
        assertTrue(isSlowModeExempt(isGroupAdmin = false, isGlobalSquare = false, myRole = "admin"))
        assertTrue(isSlowModeExempt(isGroupAdmin = false, isGlobalSquare = false, myRole = "owner"))
        assertFalse(isSlowModeExempt(isGroupAdmin = false, isGlobalSquare = false, myRole = "member"))
        assertFalse(isSlowModeExempt(isGroupAdmin = false, isGlobalSquare = false, myRole = "mod"))
        assertTrue(isSlowModeExempt(isGroupAdmin = false, isGlobalSquare = true, myRole = "mod"))
    }

    @Test
    fun fastCacheIsolatesFeedAndModerationSnapshots() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val uid = "test-user-snap-iso"
        KruzFastCache.saveFeedSnapshot(ctx, uid, JSONObject().put("reel_urls", JSONArray().put("https://cdn.example.com/r1.mp4")))
        KruzFastCache.saveModerationSnapshot(ctx, uid, JSONObject().put("account_status", "active"))

        val feed = KruzFastCache.loadFeedSnapshot(ctx, uid)
        val mod = KruzFastCache.loadModerationSnapshot(ctx, uid)
        assertEquals("https://cdn.example.com/r1.mp4", feed?.optJSONArray("reel_urls")?.optString(0))
        assertEquals("active", mod?.optString("account_status"))
        assertFalse(feed?.has("account_status") == true)
        assertFalse(mod?.has("reel_urls") == true)
        KruzFastCache.clearAll(ctx, uid)
    }

    @Test
    fun mediaLifecycleFlagsAndBlankToastFormatterWork() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        KruzAppMediaLifecycle.onForeground()
        assertFalse(KruzAppMediaLifecycle.isAppBackgrounded)
        KruzAppMediaLifecycle.onBackground(ctx)
        assertTrue(KruzAppMediaLifecycle.isAppBackgrounded)
        KruzAppMediaLifecycle.onForeground()
        assertFalse(KruzAppMediaLifecycle.isAppBackgrounded)

        assertEquals("Fallback", KruzErrorFormatter.friendly("   ", "Fallback"))
    }
}
