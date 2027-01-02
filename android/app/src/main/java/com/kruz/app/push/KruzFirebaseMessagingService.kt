package com.kruz.app.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.NotificationPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles high-priority Firebase Cloud Messaging data-only pushes even when Kruz is killed
 * or swiped away from Recents. Supports multi-account vaults on a single device.
 */
class KruzFirebaseMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank()) return
        serviceScope.launch {
            runCatching {
                KruzSupabaseClient.restoreSession(applicationContext)
                KruzSupabaseClient.syncPushTokenForAllSavedAccounts(applicationContext, token)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        KruzSupabaseClient.restoreSession(applicationContext)
        val data = message.data
        val kind = data["kind"].orEmpty().lowercase()
        val actorHandle = KruzNotificationHelper.firstNonBlank(
            data["actor_handle"],
            data["visitor_handle"],
            data["follower_handle"],
        )

        val savedAccounts = KruzSupabaseClient.listSavedAccounts(applicationContext)
        val activeUid = KruzSupabaseClient.currentUserId.orEmpty()
        val recipientUid = KruzNotificationHelper.firstNonBlank(data["recipient_user_id"], data["user_id"])

        // Drop stale pushes for accounts no longer signed into this device
        if (recipientUid.isNotBlank() && recipientUid != activeUid && savedAccounts.none { it.userId == recipientUid }) {
            return
        }

        val matchingSaved = if (recipientUid.isNotBlank()) savedAccounts.firstOrNull { it.userId == recipientUid } else null
        val recipientHandle = KruzNotificationHelper.firstNonBlank(
            data["recipient_handle"],
            matchingSaved?.handle,
        )
        val totalAccounts = maxOf(
            savedAccounts.size,
            if (activeUid.isNotBlank() && savedAccounts.none { it.userId == activeUid }) savedAccounts.size + 1 else savedAccounts.size,
        )

        val mergedData = HashMap<String, String>(data.size + 8).apply {
            putAll(data)
            if (get("title").isNullOrBlank()) {
                put("title", message.notification?.title?.takeIf { it.isNotBlank() } ?: "Kruz")
            }
            if (get("body").isNullOrBlank() && !message.notification?.body.isNullOrBlank()) {
                put("body", message.notification!!.body!!)
            }
            if (actorHandle.isNotBlank() && get("actor_handle").isNullOrBlank()) {
                put("actor_handle", actorHandle)
            }
            if (recipientUid.isNotBlank()) {
                put("recipient_user_id", recipientUid)
            }
            if (recipientHandle.isNotBlank()) {
                put("recipient_handle", recipientHandle)
            }
            put("saved_account_count", totalAccounts.toString())
        }

        // Only filter against active account's cached prefs when this push targets the active account.
        // Background saved accounts are already filtered server-side inside private.enqueue_kruz_notification.
        val targetsActiveAccount = recipientUid.isBlank() || recipientUid == activeUid
        val isSecurityAlert = kind == "login_alert"
        if (targetsActiveAccount && !isSecurityAlert) {
            val cachedPrefs = runCatching {
                val np = KruzSupabaseClient.loadCachedProfile(applicationContext)?.optJSONObject("notification_preferences")
                NotificationPrefs.fromJson(np)
            }.getOrDefault(NotificationPrefs())

            if (!cachedPrefs.pushEnabled) return
            if (kind.isNotBlank() && !cachedPrefs.allowsKind(kind)) return
        }

        if (kind == "dm_typing") {
            val convId = KruzNotificationHelper.firstNonBlank(mergedData["conversation_id"], mergedData["target_conversation_id"])
            if (KruzNotificationHelper.isAppInForeground && convId.isNotBlank() && KruzNotificationHelper.activeForegroundConversationId == convId) {
                return
            }
            serviceScope.launch {
                KruzNotificationHelper.showRichNotification(applicationContext, mergedData)
            }
            return
        }

        if (kind == "message") {
            val convId = KruzNotificationHelper.firstNonBlank(mergedData["conversation_id"], mergedData["target_conversation_id"])
            if (convId.isNotBlank()) KruzNotificationHelper.cancelTypingNotification(applicationContext, convId)
        }

        if (kind == "call") {
            val status = mergedData["status"].orEmpty().lowercase()
            val isScheduledReminder = mergedData["scheduled"].equals("true", ignoreCase = true)
            if (status == "ended" || status == "declined") {
                KruzIncomingCallService.stop(applicationContext)
                return
            }
            if (!isScheduledReminder) {
                KruzIncomingCallService.startIncomingCall(applicationContext, mergedData)
                return
            }
        } else if (kind == "missed_call") {
            KruzIncomingCallService.stop(applicationContext)
        }

        val notificationId = mergedData["notification_id"].orEmpty()
        if (!KruzNotificationHelper.shouldShowNotification(notificationId)) return

        serviceScope.launch {
            KruzNotificationHelper.showRichNotification(applicationContext, mergedData)
        }
    }

    companion object {
        fun trySyncFcmToken(context: Context) {
            runCatching {
                val app = FirebaseApp.getApps(context).firstOrNull()
                    ?: FirebaseApp.initializeApp(context)
                    ?: return
                if (app.name.isBlank()) return
                FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                    if (!token.isNullOrBlank()) {
                        CoroutineScope(Dispatchers.IO).launch {
                            runCatching { KruzSupabaseClient.syncPushTokenForAllSavedAccounts(context.applicationContext, token) }
                        }
                    }
                }
            }
        }
    }
}
