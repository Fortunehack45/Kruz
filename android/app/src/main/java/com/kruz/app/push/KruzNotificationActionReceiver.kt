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
 * Always updates or cancels the notification when goAsync() completes so RemoteInput spinners never hang.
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

        val pendingResult = goAsync()
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val effectiveNotifId = when {
            notifId != 0 -> notifId
            action == KruzNotificationHelper.ACTION_CALL_DECLINE && callId.isNotBlank() -> callId.hashCode()
            action == KruzLiveCapsuleHelper.ACTION_CALL_HANGUP && callId.isNotBlank() -> KruzLiveCapsuleHelper.ongoingCallNotifId(callId)
            convId.isNotBlank() -> convId.hashCode()
            postId.isNotBlank() -> postId.hashCode()
            else -> 0
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                KruzSupabaseClient.restoreSession(appCtx)
                val valid = KruzSupabaseClient.isSignedIn && KruzSupabaseClient.validateSession(appCtx)
                if (!valid) return@launch

                when (action) {
                    KruzNotificationHelper.ACTION_CHAT_REPLY -> {
                        if (convId.isNotBlank() && replyText.isNotBlank()) {
                            KruzSupabaseClient.sendMessage(convId, replyText)
                            KruzSupabaseClient.markConversationRead(convId)
                        }
                    }

                    KruzNotificationHelper.ACTION_CHAT_MARK_READ -> {
                        if (convId.isNotBlank()) {
                            KruzSupabaseClient.markConversationRead(convId)
                        }
                    }

                    KruzNotificationHelper.ACTION_CHAT_MUTE -> {
                        if (convId.isNotBlank()) {
                            KruzSupabaseClient.setConversationMuted(convId, muted = true)
                        }
                    }

                    KruzNotificationHelper.ACTION_POST_LIKE -> {
                        if (postId.isNotBlank()) {
                            KruzSupabaseClient.togglePostEngagement(postId, "like", active = true)
                        }
                    }

                    KruzNotificationHelper.ACTION_POST_COMMENT -> {
                        if (postId.isNotBlank() && commentText.isNotBlank()) {
                            KruzSupabaseClient.insertComment(postId, commentText)
                        }
                    }

                    KruzNotificationHelper.ACTION_COMMENT_LIKE -> {
                        if (commentId.isNotBlank()) {
                            KruzSupabaseClient.likeComment(commentId)
                        } else if (postId.isNotBlank()) {
                            KruzSupabaseClient.togglePostEngagement(postId, "like", active = true)
                        }
                    }

                    KruzNotificationHelper.ACTION_COMMENT_REPLY -> {
                        if (postId.isNotBlank() && replyText.isNotBlank()) {
                            KruzSupabaseClient.insertComment(
                                postId = postId,
                                body = replyText,
                                parentId = commentId.ifBlank { null },
                            )
                        }
                    }

                    KruzNotificationHelper.ACTION_CALL_DECLINE -> {
                        if (callId.isNotBlank()) {
                            KruzSupabaseClient.respondToCall(callId, "decline")
                        }
                    }

                    KruzLiveCapsuleHelper.ACTION_CALL_HANGUP -> {
                        if (callId.isNotBlank()) {
                            KruzSupabaseClient.respondToCall(callId, "leave")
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
