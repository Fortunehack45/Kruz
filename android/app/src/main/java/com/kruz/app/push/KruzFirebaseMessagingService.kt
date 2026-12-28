package com.kruz.app.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.kruz.app.data.KruzSupabaseClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles high-priority Firebase Cloud Messaging pushes even when Kruz is killed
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
        val kind = data["kind"].orEmpty()
        val title = message.notification?.title ?: data["title"].orEmpty().ifBlank { "Kruz" }
        val body = message.notification?.body ?: data["body"].orEmpty()
        val channel = data["channel"]?.takeIf { it.isNotBlank() } ?: KruzNotificationHelper.channelForKind(kind)
        KruzNotificationHelper.showNotification(
            context = applicationContext,
            title = title,
            body = body,
            channelId = channel,
            kind = kind,
            targetTab = data["target_tab"].orEmpty(),
            targetPostId = data["target_post_id"].orEmpty(),
            targetConversationId = data["target_conversation_id"].orEmpty(),
            targetCommunitySlug = data["target_community_slug"].orEmpty(),
            actorHandle = data["visitor_handle"].orEmpty().ifBlank { data["follower_handle"].orEmpty() },
        )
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
