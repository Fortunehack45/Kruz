package com.kruz.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.kruz.app.model.NotificationItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.ui.components.KruzPulsePostCard
import com.kruz.app.ui.components.KruzSquadPostCard
import com.kruz.app.ui.screens.KruzActiveCallOverlay
import com.kruz.app.ui.screens.KruzCallParticipant
import com.kruz.app.ui.screens.KruzCallRecord
import com.kruz.app.ui.screens.KruzCallVisualKind
import com.kruz.app.ui.screens.KruzIncomingCallOverlay
import com.kruz.app.ui.screens.NotificationsScreen
import com.kruz.app.ui.screens.ReelsScrubBarVisual
import com.kruz.app.ui.screens.parseCallRecords
import com.kruz.app.ui.screens.resolveCallVisualKind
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
class KruzUiOverhaulTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun renderWindowToBitmap(): Bitmap {
        var bmp: Bitmap? = null
        composeRule.runOnUiThread {
            val view = composeRule.activity.window.decorView
            val w = view.width.coerceAtLeast(780)
            val h = view.height.coerceAtLeast(1688)
            val widthSpec = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            view.measure(widthSpec, heightSpec)
            view.layout(0, 0, w, h)
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(AndroidColor.TRANSPARENT)
            view.draw(canvas)
            bmp = out
        }
        return bmp!!
    }

    @Test
    fun incomingCallOverlay_directCall_rendersSolidOpaqueBackgroundAndCaller() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val directCall = KruzCallRecord(
            id = "call-1",
            hostId = "u1",
            callType = "voice",
            mode = "direct",
            title = "Adaeze Okafor",
            status = "ringing",
            inviteCode = "KRZ-1122",
            scheduledFor = null,
            myStatus = "ringing",
            participants = listOf(
                KruzCallParticipant("u1", "Adaeze Okafor", "ada_creates", null, "host", "joined"),
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzIncomingCallOverlay(call = directCall, onAccept = {}, onDecline = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Incoming voice call").assertIsDisplayed()
        composeRule.onNodeWithText("Adaeze Okafor").assertIsDisplayed()
        composeRule.onNodeWithText("@ada_creates").assertIsDisplayed()
        composeRule.onNodeWithText("Decline").assertIsDisplayed()
        composeRule.onNodeWithText("Accept").assertIsDisplayed()

        val bmp = renderWindowToBitmap()
        assertEquals(255, AndroidColor.alpha(bmp.getPixel(10, 10)))
        assertEquals(255, AndroidColor.alpha(bmp.getPixel(bmp.width - 10, bmp.height - 10)))
        assertEquals(0xFF0C0C0E.toInt(), bmp.getPixel(10, 10))
        bmp.recycle()
    }

    @Test
    fun incomingCallOverlay_groupCall_rendersGroupNameAndMembers() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val groupCall = KruzCallRecord(
            id = "call-2",
            hostId = "u1",
            callType = "video",
            mode = "group",
            title = "CS 400L Study",
            status = "ringing",
            inviteCode = "KRZ-3344",
            scheduledFor = null,
            myStatus = "ringing",
            participants = listOf(
                KruzCallParticipant("u1", "Adaeze", "ada_creates", null, "host", "joined"),
                KruzCallParticipant("u2", "Tobi", "tobi_codes", null, "participant", "ringing"),
                KruzCallParticipant("u3", "Chidi", "chidi_yaba", null, "participant", "ringing"),
            ),
            groupName = "CS 400L Study",
            conversationId = "conv-123",
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzIncomingCallOverlay(call = groupCall, onAccept = {}, onDecline = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Incoming group video call").assertIsDisplayed()
        composeRule.onNodeWithText("CS 400L Study").assertIsDisplayed()
        composeRule.onNodeWithText("Adaeze · 3 members").assertIsDisplayed()
    }

    @Test
    fun incomingCallOverlay_multiUserCall_rendersFirstTwoCallers() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val multiCall = KruzCallRecord(
            id = "call-3",
            hostId = "u1",
            callType = "voice",
            mode = "multi",
            title = "Night Squad",
            status = "ringing",
            inviteCode = "KRZ-5566",
            scheduledFor = null,
            myStatus = "ringing",
            participants = listOf(
                KruzCallParticipant("u1", "Zainab", "zee_abj", null, "host", "joined"),
                KruzCallParticipant("u2", "Chidi", "chidi_yaba", null, "participant", "ringing"),
                KruzCallParticipant("u3", "Tobi", "tobi_codes", null, "participant", "ringing"),
            ),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzIncomingCallOverlay(call = multiCall, onAccept = {}, onDecline = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Incoming multi-user voice call").assertIsDisplayed()
        composeRule.onNodeWithText("Zainab & Chidi").assertIsDisplayed()
        composeRule.onNodeWithText("3 people on call").assertIsDisplayed()
    }

    @Test
    fun activeCallOverlay_rendersSolidOpaqueBackgroundAndGroupHeader() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val groupCall = KruzCallRecord(
            id = "call-2",
            hostId = "u1",
            callType = "video",
            mode = "group",
            title = "CS 400L Study",
            status = "active",
            inviteCode = "KRZ-3344",
            scheduledFor = null,
            myStatus = "joined",
            participants = listOf(
                KruzCallParticipant("u1", "Adaeze", "ada_creates", null, "host", "joined"),
                KruzCallParticipant("u2", "Tobi", "tobi_codes", null, "participant", "joined"),
            ),
            groupName = "CS 400L Study",
            conversationId = "conv-123",
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzActiveCallOverlay(
                    call = groupCall,
                    friends = emptyList(),
                    onInviteFriend = {},
                    onEndOrLeave = {},
                    onToast = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("CS 400L Study").assertIsDisplayed()
        composeRule.onNodeWithText("KRZ-3344").assertIsDisplayed()

        val activeBmp = renderWindowToBitmap()
        assertEquals(255, AndroidColor.alpha(activeBmp.getPixel(12, 12)))
        assertEquals(0xFF0C0C0E.toInt(), activeBmp.getPixel(12, 12))
        activeBmp.recycle()
    }

    @Test
    fun parseCallRecords_parsesGroupFieldsAndConversationId() {
        val arr = JSONArray().put(
            JSONObject()
                .put("id", "c-1")
                .put("host_id", "u-1")
                .put("call_type", "video")
                .put("mode", "group")
                .put("title", "Hackathon War Room")
                .put("status", "ringing")
                .put("invite_code", "ABC12345")
                .put("my_status", "ringing")
                .put("group_name", "Hackathon War Room")
                .put("group_avatar_url", "https://example.com/group.jpg")
                .put("conversation_id", "conv-99")
                .put("participants", JSONArray()),
        )
        val parsed = parseCallRecords(arr)
        assertEquals(1, parsed.size)
        assertEquals("Hackathon War Room", parsed[0].groupName)
        assertEquals("https://example.com/group.jpg", parsed[0].groupAvatarUrl)
        assertEquals("conv-99", parsed[0].conversationId)
    }

    @Test
    fun listMyCallsMultiUserRecord_withDbModeGroupAndNullGroupMetadata_resolvesAndRendersAsMultiUser() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val arr = JSONArray().put(
            JSONObject()
                .put("id", "c-multi")
                .put("host_id", "u1")
                .put("call_type", "voice")
                .put("mode", "group")
                .put("title", "Adaeze, Tobi & Chidi")
                .put("status", "ringing")
                .put("invite_code", "MLT-88")
                .put("my_status", "ringing")
                .put("group_name", JSONObject.NULL)
                .put("group_avatar_url", JSONObject.NULL)
                .put("conversation_id", JSONObject.NULL)
                .put(
                    "participants",
                    JSONArray()
                        .put(JSONObject().put("user_id", "u1").put("display_name", "Adaeze").put("handle", "ada").put("role", "host").put("status", "joined"))
                        .put(JSONObject().put("user_id", "u2").put("display_name", "Tobi").put("handle", "tobi").put("role", "participant").put("status", "ringing"))
                        .put(JSONObject().put("user_id", "u3").put("display_name", "Chidi").put("handle", "chidi").put("role", "participant").put("status", "ringing")),
                ),
        )
        val call = parseCallRecords(arr).single()
        assertEquals(KruzCallVisualKind.MULTI, resolveCallVisualKind(call))

        val direct = call.copy(mode = "direct", participants = call.participants.take(2))
        assertEquals(KruzCallVisualKind.DIRECT, resolveCallVisualKind(direct))

        val group = call.copy(conversationId = "conv-1")
        assertEquals(KruzCallVisualKind.GROUP, resolveCallVisualKind(group))

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzIncomingCallOverlay(call = call, onAccept = {}, onDecline = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Incoming multi-user voice call").assertIsDisplayed()
        composeRule.onNodeWithText("Adaeze & Tobi").assertIsDisplayed()
        composeRule.onNodeWithText("3 people on call").assertIsDisplayed()
        assertFalse(composeRule.onAllNodesWithText("Incoming group voice call").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun pulsePostCard_truncatesLongBodyWithReadMoreAndExpandsInline() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val longPulseBody = "This is a very long campus update discussing exams, library seats, power supply, hostel curfew, hackathon teams, and weekend study sessions across UNILAG, OAU, and UI. " +
            "We need enough characters to comfortably exceed the two hundred and sixty character threshold so the inline Read more truncation activates cleanly on the feed card without forcing navigation."
        assertTrue(longPulseBody.length > 260)

        val longPulse = PulsePostItem(
            id = "long-p1",
            authorName = "Tobi Adeyemi",
            handle = "tobi_codes",
            campus = "UNILAG",
            initials = "TA",
            accentHex = 0xFF2E323B,
            isSquareAvatar = false,
            verified = true,
            affiliatedOrg = null,
            timeAgo = "2m",
            timestampFull = "Just now",
            body = longPulseBody,
            views = 100,
            likes = 12,
            reposts = 2,
        )
        val shortPulse = longPulse.copy(id = "short-p2", body = "Short pulse update.")

        var openedPostId: String? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                Column {
                    KruzPulsePostCard(post = longPulse, onOpenPost = { openedPostId = it })
                    KruzPulsePostCard(post = shortPulse, onOpenPost = { openedPostId = it })
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(1, composeRule.onAllNodesWithText("Read more").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Read more").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Show less").assertIsDisplayed()
        assertEquals("Clicking Read more must expand inline without opening detail screen", null, openedPostId)
    }

    @Test
    fun squadPostCard_truncatesLongBodyWithReadMoreAndExpandsInline() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val longSquadBody = "Detailed breakdown of how students survived 3G campus Wi-Fi using lightweight caching, offline queues, compressed assets, and true dark mode across mid-range Android devices."
        assertTrue(longSquadBody.length > 140)
        val longSquad = SquadThreadItem(
            id = "long-sq1",
            community = "k/tech-ng",
            communityMono = "TN",
            communityBg = 0xFF1D4ED8,
            author = "chidi_yaba",
            campus = "OAU",
            timeAgo = "5m",
            flair = "Guide",
            anonymousMask = false,
            title = "3G Survival Guide",
            body = longSquadBody,
            score = 42,
            commentCount = 4,
        )
        var openedSquadId: String? = null
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzSquadPostCard(item = longSquad, onOpenPost = { openedSquadId = it })
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Read more").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Show less").assertIsDisplayed()
        assertEquals(null, openedSquadId)
    }

    @Test
    fun reelsScrubBar_keepsCircularThumbUnclippedInsideBounds() {
        var barWidthPx = 780f
        composeRule.setContent {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
                    .onGloballyPositioned { barWidthPx = it.size.width.toFloat() },
                contentAlignment = Alignment.BottomStart,
            ) {
                ReelsScrubBarVisual(
                    progress = 1.0f,
                    isScrubbing = true,
                    barWidthPx = barWidthPx,
                    activeColor = Color(0xFFFF4F04),
                )
            }
        }
        composeRule.waitForIdle()

        val containerBounds = composeRule.onNodeWithTag("reels_scrub_container").getUnclippedBoundsInRoot()
        val thumbBounds = composeRule.onNodeWithTag("reels_scrub_thumb").getUnclippedBoundsInRoot()

        assertTrue("Thumb left (${thumbBounds.left}) must not clip past 0.dp", thumbBounds.left >= 0.dp)
        assertTrue("Thumb right (${thumbBounds.right}) must not clip past container right (${containerBounds.right})", thumbBounds.right <= containerBounds.right + 0.5.dp)
        assertTrue("Thumb top (${thumbBounds.top}) must sit cleanly inside container", thumbBounds.top >= containerBounds.top - 0.5.dp)
        assertTrue("Thumb bottom (${thumbBounds.bottom}) must stay at least 9.dp above bottom edge (${32.dp})", thumbBounds.bottom <= 23.5.dp)
    }

    @Test
    fun notificationsScreen_rendersAndFiltersSuggestedAndCommunityPosts() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val items = listOf(
            NotificationItem(
                id = "n-sugg",
                type = "suggested_post",
                category = "campus",
                actorName = "Suggested · Adaeze",
                actorHandle = "ada_creates",
                actorInitials = "AO",
                accentHex = 0xFF3730A3,
                title = "Suggested · Adaeze",
                body = "Moremi walkway sunset walk before evening lecture",
                timeAgo = "3m",
                read = false,
                targetTab = "pulse",
                targetPostId = "p1",
            ),
            NotificationItem(
                id = "n-comm",
                type = "community_post",
                category = "campus",
                actorName = "Chidi Eze",
                actorHandle = "chidi_yaba",
                actorInitials = "CE",
                accentHex = 0xFF0369A1,
                title = "New post in Tech NG",
                body = "Chidi Eze: Hackathon submissions close tonight at midnight",
                timeAgo = "7m",
                read = false,
                targetTab = "squads",
                targetPostId = "sq1",
                targetCommunitySlug = "k/tech-ng",
            ),
        )

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                NotificationsScreen(
                    notifications = items,
                    onMarkAllRead = {},
                    onSelectNotification = {},
                    onOpenSettings = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Suggested · Adaeze").assertIsDisplayed()
        composeRule.onNodeWithText("New post in Tech NG", substring = true).assertIsDisplayed()

        // Filter to Campus — both suggested_post and community_post remain visible
        composeRule.onNodeWithTag("notif_filter_row").performScrollToNode(hasText("Campus"))
        composeRule.onNodeWithText("Campus").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Suggested · Adaeze").assertIsDisplayed()
        composeRule.onNodeWithText("New post in Tech NG", substring = true).assertIsDisplayed()

        // Filter to Visits — neither is a profile visit
        composeRule.onNodeWithTag("notif_filter_row").performScrollToNode(hasText("Visits"))
        composeRule.onNodeWithText("Visits").performClick()
        composeRule.waitForIdle()
        assertFalse(composeRule.onAllNodesWithText("New post in Tech NG", substring = true).fetchSemanticsNodes().isNotEmpty())
    }
}
