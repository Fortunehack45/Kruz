package com.kruz.app

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import com.kruz.app.model.ChatThreadItem
import com.kruz.app.model.NotificationPrefs
import com.kruz.app.model.PostDraftItem
import com.kruz.app.model.ScheduledPostItem
import com.kruz.app.push.KruzIncomingCallService
import com.kruz.app.push.KruzNotificationActionReceiver
import com.kruz.app.push.KruzNotificationHelper
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class KruzNotificationAndServiceTest {

    private lateinit var context: Application

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        KruzNotificationHelper.clearDedupCacheForTest()
    }

    @Test
    fun badgedAvatarAndMultiCallerBitmaps_renderDistinctNonEmptyPixels() {
        val sampleAvatar = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.parseColor("#3B82F6"))
        }
        val secondAvatar = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.parseColor("#10B981"))
        }

        val circular = KruzNotificationHelper.composeBadgedAvatarBitmap(
            context = context,
            avatarBitmap = sampleAvatar,
            fallbackLabel = "Adaeze Okafor",
            isSquare = false,
            sizePx = 128,
        )
        val square = KruzNotificationHelper.composeBadgedAvatarBitmap(
            context = context,
            avatarBitmap = null,
            fallbackLabel = "Kruz Campus",
            isSquare = true,
            sizePx = 128,
        )
        val multi = KruzNotificationHelper.composeMultiCallerAvatarBitmap(
            context = context,
            firstAvatar = sampleAvatar,
            secondAvatar = secondAvatar,
            firstLabel = "Adaeze",
            secondLabel = "Tobi",
            sizePx = 128,
        )

        assertEquals(128, circular.width)
        assertEquals(128, circular.height)
        assertEquals(128, square.width)
        assertEquals(128, square.height)
        assertEquals(128, multi.width)
        assertEquals(128, multi.height)

        assertTrue("Center of badged circular avatar should be opaque", Color.alpha(circular.getPixel(64, 64)) > 0)
        assertTrue("Top-left corner of circular avatar should be transparent", Color.alpha(circular.getPixel(1, 1)) == 0)
        assertTrue("Center of fallback square avatar should be opaque", Color.alpha(square.getPixel(64, 64)) > 0)
        assertTrue("Bottom-right badge area should be drawn", Color.alpha(circular.getPixel(104, 104)) > 0)
        assertFalse("Multi-caller bitmap should differ from single caller bitmap", circular.sameAs(multi))
    }

    @Test
    fun notificationPrefs_allowsKindAndJsonRoundtrip() {
        val prefs = NotificationPrefs(
            pushEnabled = true,
            posts = false,
            suggestedPosts = false,
            communityPosts = true,
            campusHighlights = false,
            profileVisits = false,
            newFollowers = false,
            contactJoined = true,
            draftReminders = false,
        )
        assertFalse(prefs.allowsKind("post"))
        assertFalse(prefs.allowsKind("scheduled_published"))
        assertFalse(prefs.allowsKind("suggested_post"))
        assertFalse(prefs.allowsKind("suggested"))
        assertTrue("community_posts should be decoupled from campus_highlights", prefs.allowsKind("community_post"))
        assertFalse(prefs.allowsKind("campus"))
        assertFalse(prefs.allowsKind("profile_visit"))
        assertFalse(prefs.allowsKind("follow"))
        assertTrue("contact_joined should be decoupled from new_followers", prefs.allowsKind("contact_joined"))
        assertFalse(prefs.allowsKind("draft_reminder"))
        assertTrue(prefs.allowsKind("call"))
        assertTrue(prefs.allowsKind("message"))

        val json = prefs.toJson()
        val expectedKeys = setOf(
            "push_enabled", "posts", "suggested_posts", "community_posts",
            "mentions_replies", "likes_reposts", "new_followers", "contact_joined",
            "profile_visits", "direct_messages", "vibe_calls", "live_spaces",
            "campus_highlights", "wallet_monetization", "account_alerts", "draft_reminders",
        )
        assertEquals(16, expectedKeys.size)
        for (k in expectedKeys) {
            assertTrue("Missing notification_preferences key: $k", json.has(k))
        }

        val roundtrip = NotificationPrefs.fromJson(json)
        assertEquals(prefs, roundtrip)

        // Legacy JSON without new keys defaults posts/suggestedPosts/communityPosts/contactJoined/draftReminders to true
        val legacy = NotificationPrefs.fromJson(
            JSONObject().put("push_enabled", true).put("likes_reposts", false),
        )
        assertTrue(legacy.posts)
        assertTrue(legacy.suggestedPosts)
        assertTrue(legacy.communityPosts)
        assertTrue(legacy.contactJoined)
        assertTrue(legacy.draftReminders)
        assertFalse(legacy.likesReposts)

        // ChatThreadItem default muted is false for backward compatibility
        val thread = ChatThreadItem(
            id = "c1",
            type = "dm",
            name = "Ada",
            subtitle = "Hey",
            initials = "A",
            accentHex = 0xFF112233,
            encrypted = true,
            unread = 0,
            lastTime = "now",
        )
        assertFalse(thread.muted)
    }

    @Test
    fun groupChatNotification_usesMessagingStyleWithLast3MessagesAndMutableReply() {
        val convId = "11111111-1111-4111-8111-111111111111"
        val recent = JSONArray()
            .put(JSONObject().put("id", "m1").put("sender_id", "u1").put("sender_name", "Adaeze").put("body", "First message").put("created_at", "2026-12-28T07:00:00Z"))
            .put(JSONObject().put("id", "m2").put("sender_id", "u2").put("sender_name", "Tobi").put("body", "Second message").put("created_at", "2026-12-28T07:01:00Z"))
            .put(JSONObject().put("id", "m3").put("sender_id", "u3").put("sender_name", "Zainab").put("body", "Third message").put("created_at", "2026-12-28T07:02:00Z"))

        val notif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-group-1",
                "kind" to "message",
                "conversation_id" to convId,
                "target_conversation_id" to convId,
                "conversation_kind" to "group",
                "group_title" to "UNILAG Devs",
                "title" to "UNILAG Devs",
                "body" to "Zainab: Third message",
                "recent_messages" to recent.toString(),
            ),
        )

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notif)
        assertNotNull(style)
        assertTrue(style!!.isGroupConversation)
        assertEquals("UNILAG Devs", style.conversationTitle?.toString())
        assertEquals(3, style.messages.size)
        assertEquals("First message", style.messages[0].text.toString())
        assertEquals("Third message", style.messages[2].text.toString())

        val contentShadow = shadowOf(notif.contentIntent)
        assertTrue(contentShadow.isActivityIntent)
        assertEquals(convId, contentShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID))

        val actions = notif.actions.toList()
        assertEquals(3, actions.size)
        assertEquals("Reply", actions[0].title.toString())
        assertEquals("Mark as read", actions[1].title.toString())
        assertEquals("Mute", actions[2].title.toString())

        assertTrue((actions[0].remoteInputs?.size ?: 0) == 1)
        val replyShadow = shadowOf(actions[0].actionIntent)
        assertTrue(replyShadow.isBroadcastIntent)
        assertEquals(KruzNotificationHelper.ACTION_CHAT_REPLY, replyShadow.savedIntent.action)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            assertTrue((replyShadow.flags and PendingIntent.FLAG_MUTABLE) != 0)
        }

        val readShadow = shadowOf(actions[1].actionIntent)
        assertTrue(readShadow.isBroadcastIntent)
        assertEquals(KruzNotificationHelper.ACTION_CHAT_MARK_READ, readShadow.savedIntent.action)
        assertTrue((readShadow.flags and PendingIntent.FLAG_IMMUTABLE) != 0)

        val muteShadow = shadowOf(actions[2].actionIntent)
        assertTrue(muteShadow.isBroadcastIntent)
        assertEquals(KruzNotificationHelper.ACTION_CHAT_MUTE, muteShadow.savedIntent.action)
        assertTrue((muteShadow.flags and PendingIntent.FLAG_IMMUTABLE) != 0)
    }

    @Test
    fun socialNotifications_wireDirectActivitiesAndBackgroundInlineActions() {
        // Profile visit -> direct View account Activity intent (no trampoline)
        val visitNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-visit-1",
                "kind" to "profile_visit",
                "actor_handle" to "ada_creates",
                "actor_name" to "Adaeze",
                "title" to "Adaeze viewed your profile",
                "body" to "@ada_creates checked out your profile",
            ),
        )
        assertEquals(1, visitNotif.actions.size)
        assertEquals("View account", visitNotif.actions[0].title.toString())
        val viewAcctShadow = shadowOf(visitNotif.actions[0].actionIntent)
        assertTrue(viewAcctShadow.isActivityIntent)
        assertEquals("ada_creates", viewAcctShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_ACTOR_HANDLE))

        // Post / Suggested Post / Community Post -> Like (broadcast) + Comment (RemoteInput FLAG_MUTABLE)
        val postId = "22222222-2222-4222-8222-222222222222"
        for (kind in listOf("post", "suggested_post", "community_post")) {
            val postNotif = KruzNotificationHelper.buildRichNotification(
                context = context,
                data = mapOf(
                    "notification_id" to "n-$kind-1",
                    "kind" to kind,
                    "post_id" to postId,
                    "target_post_id" to postId,
                    "actor_name" to "Chidi",
                    "title" to "New post",
                    "body" to "Campus hackathon starts now",
                ),
            )
            assertEquals(2, postNotif.actions.size)
            assertEquals("Like", postNotif.actions[0].title.toString())
            assertEquals("Comment", postNotif.actions[1].title.toString())
            assertEquals(KruzNotificationHelper.ACTION_POST_LIKE, shadowOf(postNotif.actions[0].actionIntent).savedIntent.action)
            val commentShadow = shadowOf(postNotif.actions[1].actionIntent)
            assertEquals(KruzNotificationHelper.ACTION_POST_COMMENT, commentShadow.savedIntent.action)
            assertTrue((postNotif.actions[1].remoteInputs?.size ?: 0) == 1)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                assertTrue((commentShadow.flags and PendingIntent.FLAG_MUTABLE) != 0)
            }
        }

        // Comment -> Like + Reply (RemoteInput FLAG_MUTABLE)
        val commentId = "33333333-3333-4333-8333-333333333333"
        val commentNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-comment-1",
                "kind" to "comment",
                "post_id" to postId,
                "comment_id" to commentId,
                "actor_name" to "Tobi",
                "title" to "Tobi commented",
                "body" to "Count me in!",
            ),
        )
        assertEquals(2, commentNotif.actions.size)
        assertEquals("Like", commentNotif.actions[0].title.toString())
        assertEquals("Reply", commentNotif.actions[1].title.toString())
        val commentLikeShadow = shadowOf(commentNotif.actions[0].actionIntent)
        assertEquals(KruzNotificationHelper.ACTION_COMMENT_LIKE, commentLikeShadow.savedIntent.action)
        assertEquals(commentId, commentLikeShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_COMMENT_ID))
        assertTrue((commentNotif.actions[1].remoteInputs?.size ?: 0) == 1)

        // Like -> direct View Activity intent
        val likeNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-like-1",
                "kind" to "like",
                "post_id" to postId,
                "actor_name" to "Zainab",
                "title" to "Zainab liked your post",
                "body" to "Campus hackathon starts now",
            ),
        )
        assertEquals(1, likeNotif.actions.size)
        assertEquals("View", likeNotif.actions[0].title.toString())
        assertTrue(shadowOf(likeNotif.actions[0].actionIntent).isActivityIntent)

        // Reel repost note copy preserved
        val repostNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-repost-1",
                "kind" to "repost",
                "post_kind" to "reel",
                "post_id" to postId,
                "actor_name" to "Adaeze",
                "title" to "Adaeze reposted this video and said So real!",
                "body" to "Check out this campus clip",
            ),
        )
        assertEquals(
            "Adaeze reposted this video and said So real!",
            repostNotif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
    }

    @Test
    fun incomingCallNotification_usesRingtoneChannelAndInsistentFlagAndDirectAnswerPlusBroadcastDecline() {
        KruzNotificationHelper.ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val callChannel = nm.getNotificationChannel(KruzNotificationHelper.CHANNEL_CALLS)
        assertNotNull(callChannel)
        assertEquals("kruz_calls_v4", callChannel!!.id)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, callChannel.importance)
        assertNotNull("kruz_calls_v4 must carry device ringtone URI", callChannel.sound)
        assertEquals(
            android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
            callChannel.audioAttributes?.usage,
        )

        val fgsChannel = nm.getNotificationChannel(KruzNotificationHelper.CHANNEL_CALLS_FGS)
        assertNotNull(fgsChannel)
        assertNull("FGS call channel must be silent so KruzIncomingCallService owns ringtone", fgsChannel!!.sound)

        val callId = "44444444-4444-4444-8444-444444444444"
        val participants = JSONArray()
            .put(JSONObject().put("user_id", "u1").put("name", "Adaeze").put("handle", "ada"))
            .put(JSONObject().put("user_id", "u2").put("name", "Tobi").put("handle", "tobi"))
            .toString()

        val multiNotif = KruzIncomingCallService.buildIncomingCallNotification(
            context = context,
            data = mapOf(
                "call_id" to callId,
                "call_type" to "video",
                "call_mode" to "multi",
                "caller_name" to "Adaeze",
                "title" to "Adaeze & Tobi",
                "participant_avatars" to participants,
            ),
            insistent = true,
        )

        assertTrue("Insistent incoming call must set FLAG_INSISTENT", (multiNotif.flags and Notification.FLAG_INSISTENT) != 0)
        assertEquals("Incoming call small icon must use Kruz monochrome logo", R.drawable.ic_launcher_monochrome, multiNotif.smallIcon.resId)

        assertEquals(NotificationCompat.CATEGORY_CALL, multiNotif.category)
        assertNotNull(multiNotif.fullScreenIntent)
        val answerShadow = shadowOf(multiNotif.contentIntent)
        assertTrue(answerShadow.isActivityIntent)
        assertEquals(KruzNotificationHelper.ACTION_CALL_ACCEPT, answerShadow.savedIntent.action)
        assertEquals(callId, answerShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_CALL_ID))

        val declinePi = multiNotif.actions.firstOrNull {
            shadowOf(it.actionIntent).isBroadcastIntent &&
                shadowOf(it.actionIntent).savedIntent.action == KruzNotificationHelper.ACTION_CALL_DECLINE
        }?.actionIntent
        assertNotNull("CallStyle notification must expose broadcast decline action", declinePi)
        assertEquals(KruzNotificationActionReceiver::class.java.name, shadowOf(declinePi).savedIntent.component?.className)
        assertEquals(callId, shadowOf(declinePi).savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_CALL_ID))

        val groupNotif = KruzIncomingCallService.buildIncomingCallNotification(
            context = context,
            data = mapOf(
                "call_id" to "55555555-5555-4555-8555-555555555555",
                "call_type" to "voice",
                "call_mode" to "group",
                "group_name" to "Final Year Project",
                "caller_name" to "Chidi",
            ),
        )
        assertEquals(
            "Final Year Project",
            groupNotif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )
    }

    @Test
    fun dedupCache_preventsDuplicatesAndEvictsOldestBeyondCapacity() {
        assertTrue(KruzNotificationHelper.shouldShowNotification(""))
        assertTrue(KruzNotificationHelper.shouldShowNotification("id-1"))
        assertFalse(KruzNotificationHelper.shouldShowNotification("id-1"))

        for (i in 2..260) {
            assertTrue(KruzNotificationHelper.shouldShowNotification("id-$i"))
        }
        // id-1 was evicted when capacity (250) was exceeded
        assertTrue(KruzNotificationHelper.shouldShowNotification("id-1"))
    }

    @Test
    fun dmNotification_nonGroupMessagingStyleAndTapNavigatesToConversation() {
        val convId = "66666666-6666-4666-8666-666666666666"
        val dmNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-dm-1",
                "kind" to "message",
                "conversation_id" to convId,
                "target_conversation_id" to convId,
                "conversation_kind" to "dm",
                "sender_name" to "Adaeze Okafor",
                "sender_handle" to "ada_creates",
                "title" to "Adaeze Okafor",
                "body" to "Are you at the library?",
            ),
        )

        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(dmNotif)
        assertNotNull(style)
        assertFalse(style!!.isGroupConversation)
        assertEquals(1, style.messages.size)
        assertEquals("Are you at the library?", style.messages[0].text.toString())

        val contentShadow = shadowOf(dmNotif.contentIntent)
        assertTrue(contentShadow.isActivityIntent)
        assertEquals(convId, contentShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID))

        val actions = dmNotif.actions.toList()
        assertEquals(listOf("Reply", "Mark as read", "Mute"), actions.map { it.title.toString() })
        assertTrue((actions[0].remoteInputs?.size ?: 0) == 1)
    }

    @Test
    fun reelRepostWithoutNote_andDirectCallNotification_renderExpectedTitles() {
        val reelNoNoteNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-repost-no-note",
                "kind" to "repost",
                "post_kind" to "reel",
                "post_id" to "77777777-7777-4777-8777-777777777777",
                "actor_name" to "Tobi",
                "title" to "Tobi reposted this video",
                "body" to "Watch on Kruz Reels",
            ),
        )
        assertEquals(
            "Tobi reposted this video",
            reelNoNoteNotif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
        )

        val directCallNotif = KruzIncomingCallService.buildIncomingCallNotification(
            context = context,
            data = mapOf(
                "call_id" to "88888888-8888-4888-8888-888888888888",
                "call_type" to "voice",
                "call_mode" to "direct",
                "caller_name" to "Adaeze",
                "title" to "Adaeze",
            ),
        )
        assertEquals(NotificationCompat.CATEGORY_CALL, directCallNotif.category)
        assertEquals("Adaeze", directCallNotif.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertNotNull(directCallNotif.fullScreenIntent)
    }

    @Test
    fun notificationActionReceiver_handlesAllBackgroundActionsAndClearsNotificationSpinner() {
        KruzNotificationHelper.ensureChannels(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = shadowOf(nm)
        val receiver = KruzNotificationActionReceiver()

        data class ActionCase(
            val action: String,
            val notifId: Int,
            val convId: String = "",
            val postId: String = "",
            val commentId: String = "",
            val callId: String = "",
            val remoteInputKey: String? = null,
            val remoteInputText: String? = null,
        )

        val cases = listOf(
            ActionCase(KruzNotificationHelper.ACTION_CHAT_REPLY, 1001, convId = "conv-1", remoteInputKey = KruzNotificationHelper.KEY_REPLY_TEXT, remoteInputText = "On my way!"),
            ActionCase(KruzNotificationHelper.ACTION_CHAT_MARK_READ, 1002, convId = "conv-2"),
            ActionCase(KruzNotificationHelper.ACTION_CHAT_MUTE, 1003, convId = "conv-3"),
            ActionCase(KruzNotificationHelper.ACTION_POST_LIKE, 1004, postId = "post-1"),
            ActionCase(KruzNotificationHelper.ACTION_POST_COMMENT, 1005, postId = "post-2", remoteInputKey = KruzNotificationHelper.KEY_COMMENT_TEXT, remoteInputText = "Awesome!"),
            ActionCase(KruzNotificationHelper.ACTION_COMMENT_LIKE, 1006, postId = "post-3", commentId = "cmt-1"),
            ActionCase(KruzNotificationHelper.ACTION_COMMENT_REPLY, 1007, postId = "post-4", commentId = "cmt-2", remoteInputKey = KruzNotificationHelper.KEY_REPLY_TEXT, remoteInputText = "Thanks!"),
            ActionCase(KruzNotificationHelper.ACTION_CALL_DECLINE, 1008, callId = "call-decline-1"),
        )

        for (c in cases) {
            val dummyNotif = NotificationCompat.Builder(context, KruzNotificationHelper.CHANNEL_SOCIAL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle("Test ${c.action}")
                .build()
            nm.notify(c.notifId, dummyNotif)
            assertNotNull("Precondition: notif ${c.notifId} should exist", shadowNm.getNotification(c.notifId))

            val intent = Intent(context, KruzNotificationActionReceiver::class.java).apply {
                action = c.action
                putExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, c.notifId)
                if (c.convId.isNotBlank()) putExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID, c.convId)
                if (c.postId.isNotBlank()) putExtra(KruzNotificationHelper.EXTRA_TARGET_POST_ID, c.postId)
                if (c.commentId.isNotBlank()) putExtra(KruzNotificationHelper.EXTRA_TARGET_COMMENT_ID, c.commentId)
                if (c.callId.isNotBlank()) putExtra(KruzNotificationHelper.EXTRA_CALL_ID, c.callId)
            }
            if (c.remoteInputKey != null && c.remoteInputText != null) {
                val remoteInput = RemoteInput.Builder(c.remoteInputKey).build()
                val results = Bundle().apply { putCharSequence(c.remoteInputKey, c.remoteInputText) }
                RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, results)
            }

            receiver.onReceive(context, intent)

            // Wait briefly for Dispatchers.IO coroutine + finally cancel() to finish
            val deadline = System.currentTimeMillis() + 2500L
            while (shadowNm.getNotification(c.notifId) != null && System.currentTimeMillis() < deadline) {
                Thread.sleep(25)
            }
            assertNull(
                "Notification ${c.notifId} for ${c.action} must be cancelled on completion so spinner never hangs",
                shadowNm.getNotification(c.notifId),
            )
        }
    }

    @Test
    fun mainActivity_resolveLaunchUri_routesCallChatPostProfileAndKindCorrectly() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val resolveMethod = MainActivity::class.java.getDeclaredMethod("resolveLaunchUri", Intent::class.java).apply {
            isAccessible = true
        }
        fun resolve(intent: Intent?): Uri? = resolveMethod.invoke(activity, intent) as? Uri

        // Call accept action -> kruz://shortcut/call/<id>?accept=1
        val callAcceptIntent = Intent(KruzNotificationHelper.ACTION_CALL_ACCEPT).apply {
            putExtra(KruzNotificationHelper.EXTRA_CALL_ID, "call-abc")
        }
        assertEquals("kruz://shortcut/call/call-abc?accept=1", resolve(callAcceptIntent)?.toString())

        // Call tap without accept -> kruz://shortcut/call/<id>
        val callTapIntent = Intent().apply {
            putExtra(KruzNotificationHelper.EXTRA_CALL_ID, "call-xyz")
        }
        assertEquals("kruz://shortcut/call/call-xyz", resolve(callTapIntent)?.toString())

        // DM / Group chat tap -> kruz://shortcut/chat/<convId>
        val chatIntent = Intent().apply {
            putExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID, "conv-99")
        }
        assertEquals("kruz://shortcut/chat/conv-99", resolve(chatIntent)?.toString())

        // Post tap with post_kind=reel -> kruz://post/<id>?post_kind=reel
        val reelIntent = Intent().apply {
            putExtra(KruzNotificationHelper.EXTRA_TARGET_POST_ID, "post-77")
            putExtra(KruzNotificationHelper.EXTRA_POST_KIND, "reel")
        }
        assertEquals("kruz://post/post-77?post_kind=reel", resolve(reelIntent)?.toString())

        // Profile visit View account -> kruz://u/<handle>
        val profileIntent = Intent().apply {
            putExtra(KruzNotificationHelper.EXTRA_ACTOR_HANDLE, "@ada_creates")
        }
        assertEquals("kruz://u/ada_creates", resolve(profileIntent)?.toString())

        // kind="call" without call_id -> routes to "calls" (NOT "vibe")
        val callTabIntent = Intent().apply {
            putExtra(KruzNotificationHelper.EXTRA_NOTIF_KIND, "call")
        }
        assertEquals("kruz://shortcut/calls", resolve(callTabIntent)?.toString())
    }

    @Test
    fun mediaPlaybackService_usesKruzAppLogoAsSmallIcon() {
        val service = Robolectric.buildService(com.kruz.app.media.KruzMediaPlaybackService::class.java).create().get()
        val state = com.kruz.app.media.KruzNowPlayingState(
            mediaId = "reel:test-1",
            kind = "reel",
            title = "HD",
            subtitle = "Fortune · Reel",
            artworkUrl = null,
            isPlaying = false,
            positionMs = 5_000L,
            durationMs = 20_000L,
            canSeek = true,
        )
        com.kruz.app.media.KruzMediaSessionBridge.activeState.value = state
        try {
            val renderMethod = com.kruz.app.media.KruzMediaPlaybackService::class.java.getDeclaredMethod(
                "renderNotificationAndSession",
                com.kruz.app.media.KruzNowPlayingState::class.java,
                Bitmap::class.java,
            ).apply { isAccessible = true }
            renderMethod.invoke(service, state, null)

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val posted = shadowOf(nm).getNotification(4401)
            assertNotNull("MediaPlaybackService must post media notification 4401", posted)
            assertEquals(
                "Media notification smallIcon must be Kruz monochrome app logo",
                R.drawable.ic_launcher_monochrome,
                posted!!.smallIcon.resId,
            )
            assertTrue(
                "Media notification smallIcon must not be generic ic_media_play",
                posted.smallIcon.resId != android.R.drawable.ic_media_play,
            )
        } finally {
            com.kruz.app.media.KruzMediaSessionBridge.activeState.value = null
            service.onDestroy()
        }
    }

    @Test
    fun multiAccountNotification_scopesIdsAddsSubtextAndPropagatesRecipientExtras() {
        val convId = "99999999-9999-4999-8999-999999999999"
        val idAcctA = KruzNotificationHelper.notifIdFor(
            "message",
            mapOf("conversation_id" to convId, "recipient_user_id" to "uid-acct-a"),
        )
        val idAcctB = KruzNotificationHelper.notifIdFor(
            "message",
            mapOf("conversation_id" to convId, "recipient_user_id" to "uid-acct-b"),
        )
        assertTrue("Two accounts on the same conversation must get distinct notification IDs", idAcctA != idAcctB)

        val notif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-multi-1",
                "kind" to "message",
                "conversation_id" to convId,
                "target_conversation_id" to convId,
                "recipient_user_id" to "uid-acct-b",
                "recipient_handle" to "kruz",
                "saved_account_count" to "2",
                "sender_name" to "Ada",
                "title" to "Ada",
                "body" to "Hey from second account!",
            ),
        )
        assertEquals("@kruz", notif.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())

        val contentIntent = shadowOf(notif.contentIntent).savedIntent
        assertEquals("uid-acct-b", contentIntent.getStringExtra(KruzNotificationHelper.EXTRA_RECIPIENT_USER_ID))
        assertEquals("kruz", contentIntent.getStringExtra(KruzNotificationHelper.EXTRA_RECIPIENT_HANDLE))

        val replyIntent = shadowOf(notif.actions[0].actionIntent).savedIntent
        assertEquals("uid-acct-b", replyIntent.getStringExtra(KruzNotificationHelper.EXTRA_RECIPIENT_USER_ID))

        val callNotif = KruzIncomingCallService.buildIncomingCallNotification(
            context = context,
            data = mapOf(
                "call_id" to "call-multi-1",
                "call_type" to "voice",
                "call_mode" to "direct",
                "caller_name" to "Chidi",
                "recipient_user_id" to "uid-acct-b",
                "recipient_handle" to "kruz",
                "saved_account_count" to "2",
            ),
        )
        assertEquals("@kruz", callNotif.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
        val answerIntent = shadowOf(callNotif.contentIntent).savedIntent
        assertEquals("uid-acct-b", answerIntent.getStringExtra(KruzNotificationHelper.EXTRA_RECIPIENT_USER_ID))
        assertEquals("uid-acct-b", answerIntent.data?.getQueryParameter("acct"))
        assertEquals("kruz", answerIntent.data?.getQueryParameter("acct_handle"))
    }

    @Test
    fun buildNotificationLaunchUri_preservesAcctCommentKindAndVerificationRoutes() {
        val commentUri = buildNotificationLaunchUri(
            postId = "post-42",
            commentId = "cmt-77",
            postKind = "reel",
            commSlug = "k/tech",
            recipientUserId = "uid-acct-b",
            recipientHandle = "@kruz",
        )
        assertNotNull(commentUri)
        assertEquals("kruz", commentUri!!.scheme)
        assertEquals("post", commentUri.host)
        assertEquals("post-42", commentUri.lastPathSegment)
        assertEquals("reel", commentUri.getQueryParameter("post_kind"))
        assertEquals("cmt-77", commentUri.getQueryParameter("comment_id"))
        assertEquals("k/tech", commentUri.getQueryParameter("community_slug"))
        assertEquals("uid-acct-b", commentUri.getQueryParameter("acct"))
        assertEquals("kruz", commentUri.getQueryParameter("acct_handle"))

        val verifyUri = buildNotificationLaunchUri(
            kind = "subscribe",
            txType = "org_verification",
            recipientUserId = "uid-acct-b",
        )
        assertEquals("kruz://shortcut/premium?acct=uid-acct-b", verifyUri?.toString())

        val achUri = buildNotificationLaunchUri(
            kind = "achievement",
            recipientUserId = "uid-acct-b",
            recipientHandle = "kruz",
        )
        assertEquals("kruz://u/kruz/achievements?acct=uid-acct-b&acct_handle=kruz", achUri?.toString())

        val existingDataUri = buildNotificationLaunchUri(
            dataUri = Uri.parse("kruz://shortcut/chat/conv-55"),
            recipientUserId = "uid-acct-b",
            recipientHandle = "kruz",
        )
        assertEquals("uid-acct-b", existingDataUri?.getQueryParameter("acct"))
        assertEquals("kruz", existingDataUri?.getQueryParameter("acct_handle"))
    }

    @Test
    fun savedAccountVault_switchAccountAndPersistence() {
        com.kruz.app.data.KruzSupabaseClient.currentUserId = "uid-1"
        com.kruz.app.data.KruzSupabaseClient.accessToken = "tok-1"
        com.kruz.app.data.KruzSupabaseClient.refreshToken = "ref-1"
        com.kruz.app.data.KruzSupabaseClient.currentEmail = "one@kruz.app"
        com.kruz.app.data.KruzSupabaseClient.upsertSavedAccount(context, displayName = "One", handle = "one")

        com.kruz.app.data.KruzSupabaseClient.currentUserId = "uid-2"
        com.kruz.app.data.KruzSupabaseClient.accessToken = "tok-2"
        com.kruz.app.data.KruzSupabaseClient.refreshToken = "ref-2"
        com.kruz.app.data.KruzSupabaseClient.currentEmail = "two@kruz.app"
        com.kruz.app.data.KruzSupabaseClient.upsertSavedAccount(context, displayName = "Two", handle = "two")

        assertEquals(2, com.kruz.app.data.KruzSupabaseClient.listSavedAccounts(context).size)
        assertTrue(com.kruz.app.data.KruzSupabaseClient.switchAccount(context, "uid-1"))
        assertEquals("uid-1", com.kruz.app.data.KruzSupabaseClient.currentUserId)
        assertEquals("tok-1", com.kruz.app.data.KruzSupabaseClient.accessToken)
        assertEquals("ref-1", com.kruz.app.data.KruzSupabaseClient.refreshToken)
    }

    @Test
    fun draftReminderAndScheduledPublishedNotifications_buildExpectedIntentsAndActions() {
        val draftId = "99999999-9999-4999-8999-999999999999"
        val draftNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-draft-1",
                "kind" to "draft_reminder",
                "draft_id" to draftId,
                "draft_kind" to "squad",
                "title" to "Draft reminder",
                "body" to "Finish your k/tech-ng thread",
            ),
        )
        val draftShadow = shadowOf(draftNotif.contentIntent)
        assertTrue(draftShadow.isActivityIntent)
        assertEquals("draft_reminder", draftShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_NOTIF_KIND))
        assertEquals(draftId, draftShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_DRAFT_ID))
        assertEquals("squad", draftShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_DRAFT_KIND))
        assertEquals(listOf("Resume Draft"), draftNotif.actions.map { it.title.toString() })

        val draftUri = buildNotificationLaunchUri(
            kind = "draft_reminder",
            draftId = draftId,
            draftKind = "squad",
            recipientUserId = "uid-acct-b",
        )
        assertEquals("kruz://shortcut/draft/$draftId?kind=squad&acct=uid-acct-b", draftUri?.toString())

        val postId = "aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa"
        val schedNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-sched-1",
                "kind" to "scheduled_published",
                "post_id" to postId,
                "post_kind" to "pulse",
                "title" to "Scheduled post published",
                "body" to "Your scheduled post is now live",
            ),
        )
        assertEquals(listOf("View Post"), schedNotif.actions.map { it.title.toString() })
        val schedShadow = shadowOf(schedNotif.contentIntent)
        assertEquals(postId, schedShadow.savedIntent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_POST_ID))
    }

    @Test
    fun postDraftAndScheduledPostSerialization_handlesSupabaseJsonShapes() {
        val rawDraft = JSONObject()
            .put("id", "d-1")
            .put("kind", "squad")
            .put("title", "Weekend hackathon")
            .put("community_slug", "k/tech-ng")
            .put("reply_policy", "mentioned")
            .put("reminder_at", "2026-12-30T10:00:00Z")
            .put(
                "thread_items_json",
                JSONArray().put(
                    JSONObject()
                        .put("text", "Sign up before Friday")
                        .put("media_items", JSONArray().put(JSONObject().put("url", "https://cdn.example/a.jpg").put("type", "image"))),
                ),
            )
        val parsedDraft = PostDraftItem.fromJson(rawDraft)
        assertEquals("squad", parsedDraft.kind)
        assertEquals("Weekend hackathon", parsedDraft.title)
        assertEquals("Sign up before Friday", parsedDraft.body)
        assertEquals("mentions", parsedDraft.replyPolicy)
        assertEquals(listOf("https://cdn.example/a.jpg"), parsedDraft.mediaUrls)
        assertTrue(parsedDraft.reminderEnabled)

        val draftRoundtrip = PostDraftItem.fromJson(parsedDraft.toJson())
        assertEquals(parsedDraft, draftRoundtrip)

        // Verify canonical DraftThreadItemPayload serialization uses "text" + "media_items"
        val itemJson = parsedDraft.threadItems.first().toJson()
        assertEquals("Sign up before Friday", itemJson.getString("text"))
        assertEquals("https://cdn.example/a.jpg", itemJson.getJSONArray("media_items").getJSONObject(0).getString("url"))
        assertEquals("image", itemJson.getJSONArray("media_items").getJSONObject(0).getString("type"))

        // Verify KruzRankingSignals tracks blockedUserIds and hiddenPostIds
        val sig = com.kruz.app.core.KruzRankingSignals(
            blockedUserIds = setOf("blk-u1"),
            hiddenPostIds = setOf("hid-p1"),
        )
        assertTrue("blk-u1" in sig.blockedUserIds)
        assertTrue("hid-p1" in sig.hiddenPostIds)

        val rawSched = JSONObject()
            .put("id", "s-1")
            .put("kind", "pulse")
            .put("body", "Morning update")
            .put("reply_policy", "mentions")
            .put("scheduled_for", "2026-12-31T09:00:00Z")
            .put("status", "scheduled")
            .put("media_json", JSONArray().put(JSONObject().put("url", "https://cdn.example/b.jpg")))
        val parsedSched = ScheduledPostItem.fromJson(rawSched)
        assertEquals(parsedSched, ScheduledPostItem.fromJson(parsedSched.toJson()))
    }

    @Test
    fun richNotificationSanitizers_preserveEmojiInAppAndNeverLeakRawTokensInOsText() {
        val rawEmoji = "<a:ggg:1c98f3e8-f7a3-4a53-8c25-81fe13de98f7>"
        assertTrue(KruzNotificationHelper.isCustomEmojiOnly(rawEmoji))
        assertEquals("1c98f3e8-f7a3-4a53-8c25-81fe13de98f7", KruzNotificationHelper.extractFirstCustomEmojiId(rawEmoji))

        // In-app display keeps custom emoji tokens intact for KruzRichText
        assertEquals(rawEmoji, KruzNotificationHelper.sanitizeForInAppDisplay(rawEmoji))
        assertEquals("Yo $rawEmoji", KruzNotificationHelper.sanitizeForInAppDisplay("Yo $rawEmoji"))

        // OS plain-text fallback never leaks raw <a:ggg:uuid> or :ggg:
        assertEquals("Emoji", KruzNotificationHelper.sanitizeGameBody(rawEmoji))
        assertEquals("Yo", KruzNotificationHelper.sanitizeGameBody("Yo $rawEmoji"))
        assertFalse(KruzNotificationHelper.sanitizeGameBody("Yo $rawEmoji").contains("ggg"))

        // Game markers are formatted cleanly in both in-app and OS sanitizers
        val chessMarker = "[KRUZ_GAME:afd3ebdc-fcb3-4c11-9a12-1234567890ab:chess]"
        assertEquals("Challenged you to a 3D Chess match", KruzNotificationHelper.sanitizeForInAppDisplay(chessMarker))
        assertEquals("Challenged you to a 3D Chess match", KruzNotificationHelper.sanitizeGameBody(chessMarker))
        assertEquals("Challenged you to Checkers", KruzNotificationHelper.sanitizeForInAppDisplay("[kruz_game:afd3ebdc-fcb3-4c11-9a12-1234567890ab:Checkers]"))
    }

    @Test
    fun composePostMediaThumbnailBitmap_rendersDistinctSingleMultiAndVideoBadges() {
        val source = Bitmap.createBitmap(120, 80, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.parseColor("#2563EB"))
        }
        val single = KruzNotificationHelper.composePostMediaThumbnailBitmap(source, mediaCount = 1, isVideo = false, sizePx = 160)
        val multi = KruzNotificationHelper.composePostMediaThumbnailBitmap(source, mediaCount = 3, isVideo = false, sizePx = 160)
        val video = KruzNotificationHelper.composePostMediaThumbnailBitmap(source, mediaCount = 1, isVideo = true, sizePx = 160)

        assertEquals(160, single.width)
        assertEquals(160, single.height)
        assertTrue("Outer corner should be rounded transparent", Color.alpha(single.getPixel(0, 0)) == 0)
        assertTrue("Center pixel should be opaque", Color.alpha(single.getPixel(80, 80)) > 0)
        assertFalse("Multi-media thumbnail should render +N badge", single.sameAs(multi))
        assertFalse("Video thumbnail should render play overlay", single.sameAs(video))
    }

    @Suppress("DEPRECATION")
    @Test
    fun buildRichNotification_supportsStickerEmojiAndPostBigPicture() {
        val convId = "33333333-3333-4333-8333-333333333333"
        val stickerUri = Uri.parse("content://com.kruz.app.fileprovider/notif_media/sticker_test.png")
        val stickerNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-sticker-1",
                "kind" to "message",
                "conversation_id" to convId,
                "sender_name" to "Fortune",
                "title" to "Fortune",
                "body" to "Sent a message",
                "media_type" to "sticker",
                "sticker_url" to "https://cdn.example/sticker.png",
            ),
            inlineMediaUris = mapOf("top_sticker" to stickerUri),
        )
        val stickerStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(stickerNotif)
        assertNotNull(stickerStyle)
        assertEquals("Sticker", stickerNotif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals(stickerUri, stickerStyle!!.messages.last().dataUri)
        assertEquals("image/png", stickerStyle.messages.last().dataMimeType)

        val emojiUri = Uri.parse("content://com.kruz.app.fileprovider/notif_media/emoji_test.png")
        val emojiRaw = "<a:ggg:1c98f3e8-f7a3-4a53-8c25-81fe13de98f7>"
        val emojiNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-emoji-1",
                "kind" to "message",
                "conversation_id" to convId,
                "sender_name" to "Fortune",
                "title" to "Fortune",
                "body" to emojiRaw,
                "custom_emoji_url" to "https://cdn.example/ggg.gif",
            ),
            inlineMediaUris = mapOf("top_emoji" to emojiUri),
        )
        val emojiStyle = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(emojiNotif)
        assertNotNull(emojiStyle)
        assertEquals("Emoji", emojiNotif.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals(emojiUri, emojiStyle!!.messages.last().dataUri)

        val postBmp = Bitmap.createBitmap(200, 140, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.parseColor("#FF4F04"))
        }
        val postNotif = KruzNotificationHelper.buildRichNotification(
            context = context,
            data = mapOf(
                "notification_id" to "n-post-media-1",
                "kind" to "post",
                "post_id" to "44444444-4444-4444-8444-444444444444",
                "actor_name" to "Fortune",
                "title" to "Fortune posted",
                "body" to "I prefer Thanos over Doom.",
                "post_media_url" to "https://cdn.example/post.jpg",
                "post_media_count" to "3",
                "post_media_is_video" to "true",
            ),
            postMediaBitmap = postBmp,
        )
        assertEquals(
            Notification.BigPictureStyle::class.java.name,
            postNotif.extras.getString(Notification.EXTRA_TEMPLATE),
        )
        assertNotNull(postNotif.extras.getParcelable<Bitmap>(Notification.EXTRA_PICTURE))
        assertNotNull(postNotif.getLargeIcon())
    }
}
