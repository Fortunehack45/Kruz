package com.kruz.app

import android.app.Application
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.push.KruzIncomingCallService
import com.kruz.app.push.KruzNotificationActionReceiver
import com.kruz.app.push.KruzNotificationHelper
import com.kruz.app.ui.screens.KruzCallParticipant
import com.kruz.app.ui.screens.KruzCallRecord
import com.kruz.app.ui.screens.KruzCallVisualKind
import com.kruz.app.ui.screens.ReelsScrubBarVisual
import com.kruz.app.ui.screens.resolveCallVisualKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xhdpi")
class KruzChallengerRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        KruzNotificationHelper.clearDedupCacheForTest()
        KruzSupabaseClient.signOut(context)
    }

    @Test
    fun shouldShowNotification_isThreadSafeUnderConcurrentRapidCalls() {
        val threads = 8
        val pool = Executors.newFixedThreadPool(threads)
        val startLatch = CountDownLatch(1)
        val doneLatch = CountDownLatch(threads)
        val acceptedSameId = AtomicInteger(0)

        for (i in 0 until threads) {
            pool.submit {
                startLatch.await()
                if (KruzNotificationHelper.shouldShowNotification("race-notif-1")) {
                    acceptedSameId.incrementAndGet()
                }
                doneLatch.countDown()
            }
        }
        startLatch.countDown()
        doneLatch.await()
        pool.shutdown()

        assertEquals("Only one concurrent caller may pass dedup for the same ID", 1, acceptedSameId.get())
    }

    @Test
    fun emptyAndMalformedExtras_doNotCrashAndFallBackCleanly() {
        val chatNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-malformed-1",
                "kind" to "message",
                "conversation_id" to "conv-malformed",
                "conversation_kind" to "group",
                "group_title" to "Broken JSON Squad",
                "title" to "Broken JSON Squad",
                "body" to "Fallback body",
                "recent_messages" to "{not-valid-json",
            ),
        )
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(chatNotif)
        assertNotNull(style)
        assertEquals(1, style!!.messages.size)
        assertEquals("Fallback body", style.messages[0].text.toString())

        val callNotif = KruzIncomingCallService.buildIncomingCallNotification(
            context = context,
            data = mapOf(
                "call_id" to "call-malformed",
                "call_type" to "voice",
                "call_mode" to "multi",
                "caller_name" to "Ada",
                "participant_avatars" to "[{bad json",
            ),
        )
        assertEquals(NotificationCompat.CATEGORY_CALL, callNotif.category)
    }

    @Test
    fun REGRESSION_parseRecentMessages_ignoresJsonNullSenderNameAndBody() {
        val recentJson = """
            [
              {"id":"m1","sender_id":"u1","sender_name":null,"sender_handle":"ada_dev","body":"Real message","created_at":"2026-12-28T07:00:00Z"},
              {"id":"m2","sender_id":"u2","sender_name":"Tobi","body":null,"created_at":"2026-12-28T07:01:00Z"}
            ]
        """.trimIndent()

        val notif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-json-null-1",
                "kind" to "message",
                "conversation_id" to "conv-json-null",
                "conversation_kind" to "group",
                "group_title" to "Null Guard Squad",
                "title" to "Null Guard Squad",
                "body" to "Real message",
                "recent_messages" to recentJson,
            ),
        )

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notif)
        assertNotNull(style)
        assertEquals("Null-body message m2 must be skipped", 1, style!!.messages.size)
        assertEquals("Real message", style.messages[0].text.toString())
        assertEquals(
            "JSON null sender_name must fall back to sender_handle, not literal 'null'",
            "ada_dev",
            style.messages[0].person?.name?.toString(),
        )
    }

    @Test
    fun simultaneousNotifications_haveDistinctMutableRemoteInputAndImmutableActionPendingIntents() {
        val post1 = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-p1",
                "kind" to "post",
                "post_id" to "post-aaa",
                "title" to "Post A",
                "body" to "Body A",
            ),
        )
        val post2 = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-p2",
                "kind" to "post",
                "post_id" to "post-bbb",
                "title" to "Post B",
                "body" to "Body B",
            ),
        )

        val commentPi1 = shadowOf(post1.actions[1].actionIntent)
        val commentPi2 = shadowOf(post2.actions[1].actionIntent)
        assertNotEquals(commentPi1.requestCode, commentPi2.requestCode)
        assertNotEquals(commentPi1.savedIntent.data, commentPi2.savedIntent.data)
        assertEquals("post-aaa", commentPi1.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_POST_ID))
        assertEquals("post-bbb", commentPi2.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_POST_ID))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertTrue((commentPi1.flags and PendingIntent.FLAG_MUTABLE) != 0)
            assertTrue((shadowOf(post1.actions[0].actionIntent).flags and PendingIntent.FLAG_IMMUTABLE) != 0)
        }

        val chat1 = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-c1",
                "kind" to "message",
                "conversation_id" to "conv-aaa",
                "title" to "Chat A",
                "body" to "Hi A",
            ),
        )
        val chat2 = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-c2",
                "kind" to "message",
                "conversation_id" to "conv-bbb",
                "title" to "Chat B",
                "body" to "Hi B",
            ),
        )
        val reply1 = shadowOf(chat1.actions[0].actionIntent)
        val reply2 = shadowOf(chat2.actions[0].actionIntent)
        assertNotEquals(reply1.requestCode, reply2.requestCode)
        assertNotEquals(reply1.savedIntent.data, reply2.savedIntent.data)
        assertEquals("conv-aaa", reply1.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID))
        assertEquals("conv-bbb", reply2.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID))
    }

    @Test
    fun notificationActionReceiver_missingSessionAndBlankRemoteInput_clearSpinnerWithoutCrash() {
        KruzNotificationHelper.ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)
        val receiver = KruzNotificationActionReceiver()

        val notifId = 4242
        nm.notify(
            notifId,
            NotificationCompat.Builder(context, KruzNotificationHelper.CHANNEL_MESSAGES)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("Chat")
                .build(),
        )
        assertNotNull(shadowNm.getNotification(notifId))

        val blankReplyIntent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
            action = KruzNotificationHelper.ACTION_CHAT_REPLY
            putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, notifId)
            putExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID, "conv-1")
        }
        val remoteInput = RemoteInput.Builder(KruzNotificationHelper.KEY_REPLY_TEXT).build()
        val results = Bundle().apply { putCharSequence(KruzNotificationHelper.KEY_REPLY_TEXT, "   ") }
        RemoteInput.addResultsToIntent(arrayOf(remoteInput), blankReplyIntent, results)

        receiver.onReceive(context, blankReplyIntent)

        val deadline = System.currentTimeMillis() + 2500L
        while (shadowNm.getNotification(notifId) != null && System.currentTimeMillis() < deadline) {
            Thread.sleep(25)
        }
        assertNull("Notification spinner must be cancelled when session is missing / reply is blank", shadowNm.getNotification(notifId))
    }

    @Test
    fun reelsScrubBar_boundaryProgressAndNarrowWidths_remainUnclipped() {
        var prog by mutableFloatStateOf(0f)
        var widthDp by mutableFloatStateOf(360f)
        val density = context.resources.displayMetrics.density

        composeRule.setContent {
            Box(
                modifier = Modifier.width(widthDp.dp).height(32.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                ReelsScrubBarVisual(
                    progress = prog,
                    isScrubbing = true,
                    barWidthPx = widthDp * density,
                    activeColor = Color(0xFFFF4F04),
                )
            }
        }

        for ((targetProg, targetWidthDp) in listOf(0f to 360f, 0.5f to 360f, 1f to 360f, 1f to 8f)) {
            composeRule.runOnUiThread {
                prog = targetProg
                widthDp = targetWidthDp
            }
            composeRule.waitForIdle()
            val containerBounds = composeRule.onNodeWithTag("reels_scrub_container").getUnclippedBoundsInRoot()
            val thumbBounds = composeRule.onNodeWithTag("reels_scrub_thumb").getUnclippedBoundsInRoot()
            assertTrue("progress=$targetProg width=$targetWidthDp left >= 0", thumbBounds.left >= 0.dp)
            assertTrue("progress=$targetProg width=$targetWidthDp bottom <= 31.5.dp", thumbBounds.bottom <= 31.5.dp)
            assertTrue("progress=$targetProg width=$targetWidthDp bottom >= 27.dp", thumbBounds.bottom >= 27.dp)
            if (targetWidthDp >= 13f) {
                assertTrue("progress=$targetProg right <= container", thumbBounds.right <= containerBounds.right + 0.5.dp)
            }
        }
    }

    @Test
    fun REGRESSION_resolveCallVisualKind_directDmConversationCall_isNotClassifiedAsGroup() {
        // Matches live list_my_calls() output for create_call(..., p_conversation_id = <dm_conv_id>):
        // mode="direct", group_name=null, conversation_id!=null, 2 participants.
        val dmCall = KruzCallRecord(
            id = "call-dm-1",
            hostId = "u1",
            callType = "voice",
            mode = "direct",
            title = "Voice Call",
            status = "ringing",
            inviteCode = "44CC2A21",
            scheduledFor = null,
            myStatus = "ringing",
            participants = listOf(
                KruzCallParticipant("u1", "Fortune", "fortune", null, "host", "joined"),
                KruzCallParticipant("u2", "Kruz", "kruz", null, "participant", "ringing"),
            ),
            groupName = null,
            groupAvatarUrl = null,
            conversationId = "dm-conv-1",
        )
        assertEquals(
            "1-on-1 DM call with conversationId and mode='direct' must resolve to DIRECT, not GROUP",
            KruzCallVisualKind.DIRECT,
            resolveCallVisualKind(dmCall),
        )
    }
}
