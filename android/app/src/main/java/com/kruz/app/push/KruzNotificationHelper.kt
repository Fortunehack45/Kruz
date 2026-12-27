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
 * Supports high-priority calls, messages, social alerts, and account verification/affiliate badges.
 */
object KruzNotificationHelper {
    const val CHANNEL_CALLS = "kruz_calls"
    const val CHANNEL_MESSAGES = "kruz_messages"
    const val CHANNEL_SOCIAL = "kruz_social"
    const val CHANNEL_ACCOUNT = "kruz_account"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val calls = NotificationChannel(CHANNEL_CALLS, "Voice & Video Calls", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Incoming voice, video, group, and scheduled calls"
            enableVibration(true)
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE), null)
        }
        val messages = NotificationChannel(CHANNEL_MESSAGES, "Direct & Group Messages", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "New chat messages and group replies"
            enableVibration(true)
        }
        val social = NotificationChannel(CHANNEL_SOCIAL, "Posts, Likes & Replies", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Replies, comments, likes, reposts, quotes, live spaces, and suggested posts"
        }
        val account = NotificationChannel(CHANNEL_ACCOUNT, "Account & Verification", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Verification badges, affiliate badges, and security alerts"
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
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                notifId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val priority = if (channelId == CHANNEL_CALLS || channelId == CHANNEL_MESSAGES || channelId == CHANNEL_ACCOUNT) {
                NotificationCompat.PRIORITY_HIGH
            } else {
                NotificationCompat.PRIORITY_DEFAULT
            }
            val notif = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setPriority(priority)
                .setContentIntent(pi)
                .build()
            nm.notify(notifId, notif)
        }
    }
}
