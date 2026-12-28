package com.kruz.app.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.kruz.app.MainActivity
import com.kruz.app.R

/**
 * Native Android Notification Channel & Delivery Helper for Kruz.
 * Supports high-priority calls, messages, social alerts, profile visits,
 * wallet alerts, and account verification/affiliate badges with deep links.
 */
object KruzNotificationHelper {
    const val CHANNEL_CALLS = "kruz_calls"
    const val CHANNEL_MESSAGES = "kruz_messages"
    const val CHANNEL_SOCIAL = "kruz_social_v2"
    const val CHANNEL_ACCOUNT = "kruz_account"

    const val EXTRA_NOTIF_KIND = "kruz_notif_kind"
    const val EXTRA_TARGET_TAB = "kruz_target_tab"
    const val EXTRA_TARGET_POST_ID = "kruz_target_post_id"
    const val EXTRA_TARGET_CONV_ID = "kruz_target_conv_id"
    const val EXTRA_TARGET_COMMUNITY_SLUG = "kruz_target_comm_slug"
    const val EXTRA_ACTOR_HANDLE = "kruz_actor_handle"

    fun channelForKind(kind: String): String = when (kind.lowercase()) {
        "call" -> CHANNEL_CALLS
        "message", "message_reaction", "pinned_message", "group_join" -> CHANNEL_MESSAGES
        "verification", "affiliate", "account", "tip", "transfer", "subscribe" -> CHANNEL_ACCOUNT
        else -> CHANNEL_SOCIAL
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val calls = NotificationChannel(CHANNEL_CALLS, "Voice & Video Calls", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Incoming voice, video, group, and scheduled calls"
            enableVibration(true)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), null)
        }
        val messages = NotificationChannel(CHANNEL_MESSAGES, "Direct & Group Messages", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "New chat messages, reactions, pinned messages, and group updates"
            enableVibration(true)
        }
        val social = NotificationChannel(CHANNEL_SOCIAL, "Activity & Profile Visits", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Likes, replies, comments, mentions, follows, profile visits, stories, and live spaces"
            enableVibration(true)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION), null)
        }
        val account = NotificationChannel(CHANNEL_ACCOUNT, "Wallet, Tips & Verification", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Transfers, tips, creator subscriptions, verification, and security alerts"
            enableVibration(true)
        }

        nm.createNotificationChannel(calls)
        nm.createNotificationChannel(messages)
        nm.createNotificationChannel(social)
        nm.createNotificationChannel(account)
    }

    fun showNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String = CHANNEL_SOCIAL,
        notifId: Int = (System.currentTimeMillis() % Int.MAX_VALUE).toInt(),
        kind: String = "",
        targetTab: String = "",
        targetPostId: String = "",
        targetConversationId: String = "",
        targetCommunitySlug: String = "",
        actorHandle: String = "",
    ) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }
            ensureChannels(context)
            val resolvedChannel = if (channelId.isBlank() || channelId == "kruz_social") CHANNEL_SOCIAL else channelId
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (kind.isNotBlank()) putExtra(EXTRA_NOTIF_KIND, kind)
                if (targetTab.isNotBlank()) putExtra(EXTRA_TARGET_TAB, targetTab)
                if (targetPostId.isNotBlank()) putExtra(EXTRA_TARGET_POST_ID, targetPostId)
                if (targetConversationId.isNotBlank()) putExtra(EXTRA_TARGET_CONV_ID, targetConversationId)
                if (targetCommunitySlug.isNotBlank()) putExtra(EXTRA_TARGET_COMMUNITY_SLUG, targetCommunitySlug)
                if (actorHandle.isNotBlank()) putExtra(EXTRA_ACTOR_HANDLE, actorHandle)
            }
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notif = NotificationCompat.Builder(context, resolvedChannel)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setColor(0xFFFF4F04.toInt())
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(pi)
                .build()
            nm.notify(notifId, notif)
        }
    }
}
