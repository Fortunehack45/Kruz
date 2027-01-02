package com.kruz.app.push

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.kruz.app.data.KruzSupabaseClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles background notification actions (DM/Group Reply, Mark as read, Mute,
 * Post Like/Comment, Comment Like/Reply, and Incoming Call Decline) without launching UI.
 * Executes under the notification's target `recipient_user_id` account when multiple accounts
 * are signed into the same device, without disturbing the foreground UI session.
 */
class KruzNotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appCtx = context.applicationContext
        val notifId = intent.getIntExtra(KruzNotificationHelper.EXTRA_NOTIF_INT_ID, 0)
        val convId = intent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_CONV_ID).orEmpty()
        val postId = intent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_POST_ID).orEmpty()
        val commentId = intent.getStringExtra(KruzNotificationHelper.EXTRA_TARGET_COMMENT_ID).orEmpty()
        val callId = intent.getStringExtra(KruzNotificationHelper.EXTRA_CALL_ID).orEmpty()
        val recipientUid = intent.getStringExtra(KruzNotificationHelper.EXTRA_RECIPIENT_USER_ID).orEmpty()

        val remoteResults = RemoteInput.getResultsFromIntent(intent)
        val replyText = remoteResults?.getCharSequence(KruzNotificationHelper.KEY_REPLY_TEXT)?.toString()?.trim().orEmpty()
        val commentText = remoteResults?.getCharSequence(KruzNotificationHelper.KEY_COMMENT_TEXT)?.toString()?.trim().orEmpty()

        if (action == KruzNotificationHelper.ACTION_CALL_DECLINE) {
            KruzIncomingCallService.stop(appCtx)
        }
        if (action == KruzLiveCapsuleHelper.ACTION_CALL_MUTE_TOGGLE) {
            if (callId.isNotBlank()) {
                KruzCallCapsuleBus.emitToggleMute(callId)
            }
            return
        }
        if (action == KruzLiveCapsuleHelper.ACTION_CALL_HANGUP) {
            KruzIncomingCallService.stop(appCtx)
            if (callId.isNotBlank()) {
                KruzLiveCapsuleHelper.stopOngoingCall(appCtx, callId)
                KruzCallCapsuleBus.emitEndCall(callId)
            }
        }
        val spaceId = intent.getStringExtra(KruzLiveCapsuleHelper.EXTRA_SPACE_ID).orEmpty()
        if (action == KruzLiveCapsuleHelper.ACTION_SPACE_MUTE_TOGGLE) {
            if (spaceId.isNotBlank()) KruzSpaceCapsuleBus.emitToggleMute(spaceId)
            return
        }
        if (action == KruzLiveCapsuleHelper.ACTION_SPACE_PLAY_PAUSE) {
            if (spaceId.isNotBlank()) KruzSpaceCapsuleBus.emitTogglePlayPause(spaceId)
            return
        }
        if (action == KruzLiveCapsuleHelper.ACTION_SPACE_LEAVE) {
            if (spaceId.isNotBlank()) {
                KruzLiveCapsuleHelper.stopLiveSpace(appCtx, spaceId)
                KruzSpaceCapsuleBus.emitLeaveSpace(spaceId)
            }
            return
        }

        val pendingResult = goAsync()
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val effectiveNotifId = when {
            notifId != 0 -> notifId
            action == KruzNotificationHelper.ACTION_CALL_DECLINE && callId.isNotBlank() ->
                KruzNotificationHelper.notifIdFor("call", mapOf("call_id" to callId, "recipient_user_id" to recipientUid))
            action == KruzLiveCapsuleHelper.ACTION_CALL_HANGUP && callId.isNotBlank() -> KruzLiveCapsuleHelper.ongoingCallNotifId(callId)
            convId.isNotBlank() ->
                KruzNotificationHelper.notifIdFor("message", mapOf("conversation_id" to convId, "recipient_user_id" to recipientUid))
            postId.isNotBlank() ->
                KruzNotificationHelper.notifIdFor("post", mapOf("post_id" to postId, "recipient_user_id" to recipientUid))
            else -> 0
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                KruzSupabaseClient.restoreSession(appCtx)
                val (targetUid, bearer) = KruzSupabaseClient.resolveAuthForSavedAccount(appCtx, recipientUid)
                    ?: return@launch

                when (action) {
                    KruzNotificationHelper.ACTION_CHAT_REPLY -> {
                        if (convId.isNotBlank() && replyText.isNotBlank()) {
                            KruzSupabaseClient.sendMessage(
                                conversationId = convId,
                                body = replyText,
                                userIdOverride = targetUid,
                                bearerOverride = bearer,
                            )
                            KruzSupabaseClient.markConversationRead(
                                conversationId = convId,
                                userIdOverride = targetUid,
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_CHAT_MARK_READ -> {
                        if (convId.isNotBlank()) {
                            KruzSupabaseClient.markConversationRead(
                                conversationId = convId,
                                userIdOverride = targetUid,
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_CHAT_MUTE -> {
                        if (convId.isNotBlank()) {
                            KruzSupabaseClient.setConversationMuted(
                                conversationId = convId,
                                muted = true,
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_POST_LIKE -> {
                        if (postId.isNotBlank()) {
                            KruzSupabaseClient.togglePostEngagement(
                                postId = postId,
                                kind = "like",
                                active = true,
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_POST_COMMENT -> {
                        if (postId.isNotBlank() && commentText.isNotBlank()) {
                            KruzSupabaseClient.insertComment(
                                postId = postId,
                                body = commentText,
                                userIdOverride = targetUid,
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_COMMENT_LIKE -> {
                        if (commentId.isNotBlank()) {
                            KruzSupabaseClient.likeComment(
                                commentId = commentId,
                                userIdOverride = targetUid,
                                bearerOverride = bearer,
                            )
                        } else if (postId.isNotBlank()) {
                            KruzSupabaseClient.togglePostEngagement(
                                postId = postId,
                                kind = "like",
                                active = true,
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_COMMENT_REPLY -> {
                        if (postId.isNotBlank() && replyText.isNotBlank()) {
                            KruzSupabaseClient.insertComment(
                                postId = postId,
                                body = replyText,
                                parentId = commentId.ifBlank { null },
                                userIdOverride = targetUid,
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_CALL_DECLINE -> {
                        if (callId.isNotBlank()) {
                            KruzSupabaseClient.respondToCall(
                                callId = callId,
                                action = "decline",
                                bearerOverride = bearer,
                            )
                        }
                    }

                    KruzLiveCapsuleHelper.ACTION_CALL_HANGUP -> {
                        if (callId.isNotBlank()) {
                            KruzSupabaseClient.respondToCall(
                                callId = callId,
                                action = "leave",
                                bearerOverride = bearer,
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
                // Ensure spinner is always cleared in finally
            } finally {
                if (effectiveNotifId != 0) {
                    runCatching { nm?.cancel(effectiveNotifId) }
                }
                runCatching { pendingResult.finish() }
            }
        }
    }
}
