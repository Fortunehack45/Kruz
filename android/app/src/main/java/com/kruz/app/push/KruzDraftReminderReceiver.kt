package com.kruz.app.push

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.NotificationPrefs
import com.kruz.app.model.PostDraftItem
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Local AlarmManager-backed receiver for scheduled draft reminder notifications.
 * Respects NotificationPrefs.pushEnabled and NotificationPrefs.draftReminders.
 */
class KruzDraftReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val draftId = intent.getStringExtra(EXTRA_DRAFT_ID).orEmpty().trim()
        if (draftId.isEmpty()) return
        val draftKind = intent.getStringExtra(EXTRA_DRAFT_KIND).orEmpty().ifBlank { "pulse" }
        val preview = intent.getStringExtra(EXTRA_DRAFT_PREVIEW).orEmpty().trim()

        KruzSupabaseClient.restoreSession(context.applicationContext)
        val cachedPrefs = runCatching {
            val np = KruzSupabaseClient.loadCachedProfile(context.applicationContext)
                ?.optJSONObject("notification_preferences")
            NotificationPrefs.fromJson(np)
        }.getOrDefault(NotificationPrefs())

        if (!cachedPrefs.pushEnabled || !cachedPrefs.allowsKind("draft_reminder")) {
            return
        }

        val data = buildMap {
            put("kind", "draft_reminder")
            put("draft_id", draftId)
            put("draft_kind", draftKind)
            put("post_kind", draftKind)
            put("target_tab", "compose")
            put("title", "Draft reminder · Finish your ${draftKind.replaceFirstChar { it.uppercase() }} post")
            put(
                "body",
                if (preview.isNotBlank()) preview.take(140) else "Tap to resume editing and publish your saved draft.",
            )
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
        if (!KruzNotificationHelper.hasNotificationPermission(context)) return
        val notifId = KruzNotificationHelper.notifIdFor("draft_reminder", data)
        val notif = KruzNotificationHelper.buildRichNotification(
            context = context.applicationContext,
            data = data,
            notifId = notifId,
            primaryAvatar = null,
        )
        nm.notify(notifId, notif)
    }

    companion object {
        const val EXTRA_DRAFT_ID = "draft_id"
        const val EXTRA_DRAFT_KIND = "draft_kind"
        const val EXTRA_DRAFT_PREVIEW = "draft_preview"
    }
}

object KruzDraftReminderScheduler {
    fun scheduleReminder(context: Context, draft: PostDraftItem) {
        val appCtx = context.applicationContext
        val iso = draft.reminderAt?.trim().orEmpty()
        if (!draft.reminderEnabled || iso.isEmpty()) {
            cancelReminder(appCtx, draft.id)
            return
        }
        val triggerAtMs = parseIsoMillis(iso) ?: return
        if (triggerAtMs <= System.currentTimeMillis() + 5_000L) return

        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(
            context = appCtx,
            draftId = draft.id,
            draftKind = draft.kind,
            preview = draft.title?.takeIf { it.isNotBlank() } ?: draft.body,
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pi)
            }
        }
    }

    fun cancelReminder(context: Context, draftId: String) {
        if (draftId.isBlank()) return
        val appCtx = context.applicationContext
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildPendingIntent(appCtx, draftId, "pulse", "")
        runCatching { alarmManager.cancel(pi) }
        runCatching { pi.cancel() }
    }

    fun syncDraftReminders(context: Context, drafts: List<PostDraftItem>) {
        drafts.forEach { d ->
            if (d.reminderEnabled && !d.reminderAt.isNullOrBlank()) {
                scheduleReminder(context, d)
            } else {
                cancelReminder(context, d.id)
            }
        }
    }

    private fun buildPendingIntent(
        context: Context,
        draftId: String,
        draftKind: String,
        preview: String,
    ): PendingIntent {
        val intent = Intent(context, KruzDraftReminderReceiver::class.java).apply {
            action = "com.kruz.app.action.DRAFT_REMINDER"
            data = Uri.parse("kruz://draft-reminder/${Uri.encode(draftId)}")
            putExtra(KruzDraftReminderReceiver.EXTRA_DRAFT_ID, draftId)
            putExtra(KruzDraftReminderReceiver.EXTRA_DRAFT_KIND, draftKind)
            putExtra(KruzDraftReminderReceiver.EXTRA_DRAFT_PREVIEW, preview)
        }
        return PendingIntent.getBroadcast(
            context,
            draftId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun parseIsoMillis(iso: String): Long? {
        if (iso.isBlank()) return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm'Z'",
        )
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(iso)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}
