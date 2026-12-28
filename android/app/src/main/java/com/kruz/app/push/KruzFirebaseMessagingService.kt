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
 * or swiped away from Recents. Safe when `google-services.json` is not bundled yet.
 */
class KruzFirebaseMessagingService : FirebaseMessagingService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (token.isBlank()) return
        serviceScope.launch {
            runCatching {
                KruzSupabaseClient.restoreSession(applicationContext)
                if (KruzSupabaseClient.isSignedIn) {
                    KruzSupabaseClient.registerPushToken(token, "android")
                }
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val data = message.data
        val kind = data["kind"].orEmpty().lowercase()
        val actorHandle = KruzNotificationHelper.firstNonBlank(
            data["actor_handle"],
            data["visitor_handle"],
            data["follower_handle"],
        )

        val mergedData = HashMap<String, String>(data.size + 4).apply {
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
        }

        val cachedPrefs = runCatching {
            val np = KruzSupabaseClient.loadCachedProfile(applicationContext)?.optJSONObject("notification_preferences")
            NotificationPrefs.fromJson(np)
        }.getOrDefault(NotificationPrefs())

        if (!cachedPrefs.pushEnabled) return
        if (kind.isNotBlank() && !cachedPrefs.allowsKind(kind)) return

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
                    if (!token.isNullOrBlank() && KruzSupabaseClient.isSignedIn) {
                        CoroutineScope(Dispatchers.IO).launch {
                            runCatching { KruzSupabaseClient.registerPushToken(token, "android") }
                        }
                    }
                }
            }
        }
    }
}
