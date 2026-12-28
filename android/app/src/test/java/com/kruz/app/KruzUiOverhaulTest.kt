package com.kruz.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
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
import com.kruz.app.data.KruzFastCache
import com.kruz.app.ui.components.KruzPulsePostCard
import com.kruz.app.ui.components.KruzRestrictedProfileGate
import com.kruz.app.ui.components.KruzSquadPostCard
import com.kruz.app.ui.components.KruzSuspendedProfileBody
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
    fun pulsePostCard_doesNotInflateSingleReplyAsTwoPosts() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val selfReply = com.kruz.app.model.PulseReplyItem(
            id = "rep-1",
            authorName = "Fortune",
            handle = "fortune",
            initials = "FT",
            accentHex = 0xFFFF4F04,
            verified = true,
            timeAgo = "1d",
            body = "cool reply",
            likes = 0,
        )
        val singleReplyPost = PulsePostItem(
            id = "single-reply-p1",
            authorName = "Fortune",
            handle = "fortune",
            campus = "FUTA",
            initials = "FT",
            accentHex = 0xFFFF4F04,
            isSquareAvatar = false,
            verified = true,
            affiliatedOrg = null,
            timeAgo = "1d",
            timestampFull = "Yesterday",
            body = "cool isn't it",
            views = 10,
            likes = 1,
            reposts = 0,
            replies = listOf(selfReply),
        )
        val multiThreadPost = singleReplyPost.copy(
            id = "multi-thread-p2",
            replies = listOf(selfReply, selfReply.copy(id = "rep-2", body = "second thread part")),
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                Column {
                    KruzPulsePostCard(post = singleReplyPost, onOpenPost = {})
                    KruzPulsePostCard(post = multiThreadPost, onOpenPost = {})
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithText("2 posts", substring = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("3 posts", substring = true).fetchSemanticsNodes().size)
        // Author comments in `replies` are NOT real linked thread posts — never show "Show this thread" for comments
        assertEquals(0, composeRule.onAllNodesWithText("Show this thread").fetchSemanticsNodes().size)
    }

    @Test
    fun pulseThreads_groupRenderAndSeparateFromComments() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val basePost = PulsePostItem(
            id = "root-2",
            authorName = "Fortune",
            handle = "fortune",
            campus = "FUTA",
            initials = "FT",
            accentHex = 0xFFFF4F04,
            isSquareAvatar = false,
            verified = true,
            affiliatedOrg = null,
            timeAgo = "2m",
            timestampFull = "Now",
            body = "Two-post root",
            views = 10,
            likes = 3,
            reposts = 1,
        )
        val twoPartChild = basePost.copy(
            id = "child-2-1",
            body = "Two-post second part",
            parentPostId = "root-2",
            threadRootId = "root-2",
            threadPosition = 1,
        )
        val root3 = basePost.copy(id = "root-3", body = "Three-post root")
        val child3a = basePost.copy(id = "child-3-1", body = "Three-post part 2", parentPostId = "root-3", threadRootId = "root-3", threadPosition = 1)
        val child3b = basePost.copy(id = "child-3-2", body = "Three-post part 3", parentPostId = "child-3-1", threadRootId = "root-3", threadPosition = 2)
        // Also add an unrelated user trying to link to root-2 (must NOT attach to Fortune's thread)
        val otherAuthor = basePost.copy(id = "other-1", handle = "ada", authorName = "Ada", body = "Not a thread part", parentPostId = "root-2", threadRootId = "root-2", threadPosition = 2)

        val assembled = com.kruz.app.model.assemblePulseThreads(listOf(child3b, otherAuthor, child3a, root3, twoPartChild, basePost))
        // Should keep root-3, other-1, and root-2 as top-level posts (attached children omitted)
        assertEquals(3, assembled.size)
        val assembledRoot3 = assembled.first { it.id == "root-3" }
        assertEquals(listOf("child-3-1", "child-3-2"), assembledRoot3.threadChildren.map { it.id })
        val assembledRoot2 = assembled.first { it.id == "root-2" }
        assertEquals(listOf("child-2-1"), assembledRoot2.threadChildren.map { it.id })

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                Column {
                    KruzPulsePostCard(post = assembledRoot2, onOpenPost = {})
                    KruzPulsePostCard(post = assembledRoot3, onOpenPost = {})
                }
            }
        }
        composeRule.waitForIdle()
        // 2-post thread displays BOTH parts inline
        composeRule.onNodeWithText("Two-post root").assertIsDisplayed()
        composeRule.onNodeWithText("Two-post second part").assertIsDisplayed()
        // 3-post thread displays parts 1 & 2 inline and holds part 3 for detail view
        composeRule.onNodeWithText("Three-post root").assertIsDisplayed()
        composeRule.onNodeWithText("Three-post part 2").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithText("Three-post part 3").fetchSemanticsNodes().size)
        // Exactly ONE "Show this thread" link (for the 3-post thread only)
        assertEquals(1, composeRule.onAllNodesWithText("Show this thread").fetchSemanticsNodes().size)
    }

    @Test
    fun overlayContainer_blocksBehindTapsAndAllowsForegroundClicks() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        var behindClicks = 0
        var foregroundClicks = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Underlying feed card that used to receive phantom pass-through taps
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("behind_feed_card")
                            .clickable { behindClicks += 1 },
                    )
                    // Shielded overlay on top
                    com.kruz.app.ui.components.KruzOverlayContainer {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(120.dp)
                                    .testTag("overlay_empty_space"),
                            )
                            Text(
                                "Foreground Button",
                                modifier = Modifier
                                    .testTag("overlay_fg_button")
                                    .clickable { foregroundClicks += 1 },
                            )
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("overlay_empty_space").performClick()
        composeRule.waitForIdle()
        assertEquals("Empty area inside overlay must NOT leak taps to underlying feed", 0, behindClicks)
        composeRule.onNodeWithTag("overlay_fg_button").performClick()
        composeRule.waitForIdle()
        assertEquals("Foreground button inside overlay must still work normally", 1, foregroundClicks)
        assertEquals("Foreground tap must NOT leak to underlying feed", 0, behindClicks)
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
        assertTrue("Thumb bottom (${thumbBounds.bottom}) must stay strictly above bottom nav edge (${32.dp})", thumbBounds.bottom <= 31.5.dp)
        assertTrue("Thumb bottom (${thumbBounds.bottom}) must sit right above nav bar without large gap", thumbBounds.bottom >= 27.dp)
    }

    @Test
    fun notificationsScreen_groupsPostLikesFollowsAndVisitsInXStyle() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        val items = listOf(
            NotificationItem(id = "p1", type = "post", category = "campus", actorName = "MoonPay", actorHandle = "moonpay", actorInitials = "MP", accentHex = 0xFF7C3AED, actorIsSquare = true, actorVerified = true, title = "New post", body = "Hello", timeAgo = "19s", read = false, targetTab = "pulse", targetPostId = "post-a"),
            NotificationItem(id = "p2", type = "post", category = "campus", actorName = "Ada", actorHandle = "ada", actorInitials = "AD", accentHex = 0xFF2563EB, title = "New post", body = "World", timeAgo = "25s", read = false, targetTab = "pulse", targetPostId = "post-b"),
            NotificationItem(id = "p3", type = "post", category = "campus", actorName = "Tobi", actorHandle = "tobi", actorInitials = "TB", accentHex = 0xFF059669, title = "New post", body = "Again", timeAgo = "30s", read = false, targetTab = "pulse", targetPostId = "post-c"),
            NotificationItem(id = "l1", type = "comment_like", category = "like", actorName = "Odds in vegas", actorHandle = "odds", actorInitials = "OV", accentHex = 0xFFEA580C, title = "liked your reply", body = "Superman wey dey face trigon", timeAgo = "1w", read = true, targetTab = "pulse", targetPostId = "post-rep"),
            NotificationItem(id = "l2", type = "comment_like", category = "like", actorName = "Sam", actorHandle = "sam", actorInitials = "SM", accentHex = 0xFF16A34A, title = "liked your reply", body = "Superman wey dey face trigon", timeAgo = "1w", read = true, targetTab = "pulse", targetPostId = "post-rep"),
            NotificationItem(id = "l3", type = "comment_like", category = "like", actorName = "Trinity", actorHandle = "trinity", actorInitials = "TR", accentHex = 0xFF9333EA, title = "liked your reply", body = "Superman wey dey face trigon", timeAgo = "1w", read = true, targetTab = "pulse", targetPostId = "post-rep"),
            NotificationItem(id = "r1", type = "reply", category = "reply", actorName = "Chidi", actorHandle = "chidi", actorInitials = "CH", accentHex = 0xFF0284C7, title = "replied to you", body = "Nice point!", timeAgo = "2m", read = false, targetTab = "pulse", targetPostId = "post-a"),
            NotificationItem(id = "r2", type = "reply", category = "reply", actorName = "Zainab", actorHandle = "zee", actorInitials = "ZB", accentHex = 0xFFD97706, title = "replied to you", body = "Agreed!", timeAgo = "3m", read = false, targetTab = "pulse", targetPostId = "post-a"),
            NotificationItem(id = "f1", type = "follow", category = "follow", actorName = "Bola", actorHandle = "bola", actorInitials = "BL", accentHex = 0xFF3B82F6, title = "New follower", body = "", timeAgo = "5m", read = false, targetTab = "profile"),
            NotificationItem(id = "f1b", type = "follow", category = "follow", actorName = "Bola", actorHandle = "bola", actorInitials = "BL", accentHex = 0xFF3B82F6, title = "New follower", body = "", timeAgo = "4m", read = false, targetTab = "profile"),
            NotificationItem(id = "f2", type = "follow", category = "follow", actorName = "Kola", actorHandle = "kola", actorInitials = "KL", accentHex = 0xFF0EA5E9, title = "New follower", body = "", timeAgo = "6m", read = false, targetTab = "profile"),
        )
        val grouped = com.kruz.app.ui.screens.groupNotifications(items)
        // 3 posts -> 1, 3 comment_likes -> 1, 2 replies -> 2 individual, 3 follows (2 unique) -> 1 deduplicated
        assertEquals(5, grouped.size)
        assertEquals("New post notifications for MoonPay and 2 others", grouped[0].headline)
        assertEquals(3, grouped[0].uniqueActors.size)
        assertEquals("Odds in vegas and 2 others liked your reply", grouped[1].headline)
        assertTrue(grouped[1].isSingleTarget)
        assertEquals("Bola and Kola followed you", grouped[4].headline)
        assertEquals(2, grouped[4].items.size)

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                NotificationsScreen(
                    notifications = items,
                    onMarkAllRead = {},
                    onSelectNotification = {},
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("New post notifications for MoonPay", substring = true).assertIsDisplayed()
        assertEquals(2, composeRule.onAllNodesWithText("and 2 others", substring = true).fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Odds in vegas and 2 others liked your reply", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Bola and Kola followed you", substring = true).assertIsDisplayed()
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
        composeRule.onNodeWithText("Suggested · Adaeze", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("New post in Tech NG", substring = true).assertIsDisplayed()

        // Filter to Campus — both suggested_post and community_post remain visible
        composeRule.onNodeWithTag("notif_filter_row").performScrollToNode(hasText("Campus"))
        composeRule.onNodeWithText("Campus").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Suggested · Adaeze", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("New post in Tech NG", substring = true).assertIsDisplayed()

        // Filter to Visits — neither is a profile visit
        composeRule.onNodeWithTag("notif_filter_row").performScrollToNode(hasText("Visits"))
        composeRule.onNodeWithText("Visits").performClick()
        composeRule.waitForIdle()
        assertFalse(composeRule.onAllNodesWithText("New post in Tech NG", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun suspendedProfileBody_rendersAndOpensRules() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        var learnMoreTapped = false

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzSuspendedProfileBody(
                    handle = "badactor",
                    onLearnMore = { learnMoreTapped = true },
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Account suspended").assertIsDisplayed()
        composeRule.onNodeWithText("Learn more").performClick()
        assertTrue(learnMoreTapped)
    }

    @Test
    fun restrictedProfileGate_rendersAndReveals_andFastCacheUnder10ms() {
        val palette = DesignTokens.paletteFor(KruzThemeMode.DARK)
        var revealTapped = false

        composeRule.setContent {
            CompositionLocalProvider(LocalKruzPalette provides palette) {
                KruzRestrictedProfileGate(
                    handle = "flaggeduser",
                    onReveal = { revealTapped = true },
                    onBack = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Caution: This account is temporarily restricted").assertIsDisplayed()
        composeRule.onNodeWithText("Yes, view profile").performClick()
        assertTrue(revealTapped)

        KruzFastCache.clearAll()
        val prof = JSONObject().put("handle", "speed_user").put("display_name", "Speed User")
        KruzFastCache.putProfile(prof)
        val t0Ns = System.nanoTime()
        val hit = KruzFastCache.getProfile("@Speed_User")
        val elapsedMs = (System.nanoTime() - t0Ns) / 1_000_000.0
        assertEquals("Speed User", hit?.optString("display_name"))
        assertTrue("Expected <10ms cache hit, got ${elapsedMs}ms", elapsedMs < 10.0)
        KruzFastCache.clearAll()
    }
}
