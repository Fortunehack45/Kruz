package com.kruz.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.kruz.app.MainActivity
import com.kruz.app.R
import com.kruz.app.model.ChatThreadItem
import com.kruz.app.model.CommunityItem

/**
 * Publishes up to 2 dynamic Kruz launcher shortcuts beneath the 2 static XML shortcuts
 * (Search, Post) so long-pressing the Kruz icon stays clean and X/Reddit-style (4 slots).
 */
object KruzShortcutsHelper {
    private fun shortcutIntent(context: Context, uriString: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(uriString), context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }

    fun syncDynamicShortcuts(
        context: Context,
        communities: List<CommunityItem> = emptyList(),
        chats: List<ChatThreadItem> = emptyList(),
        onlyIfEmpty: Boolean = false,
    ) {
        runCatching {
            if (onlyIfEmpty && ShortcutManagerCompat.getDynamicShortcuts(context).isNotEmpty()) {
                return@runCatching
            }
            val dynamic = mutableListOf<ShortcutInfoCompat>()

            val topCommunity = communities.firstOrNull { it.joined } ?: communities.firstOrNull()
            if (topCommunity != null) {
                val slugClean = topCommunity.slug.removePrefix("k/").removePrefix("K/").trim()
                val shortLabel = topCommunity.name.trim().ifBlank { slugClean }.take(20)
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_community")
                        .setShortLabel(shortLabel)
                        .setLongLabel(topCommunity.slug)
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_community))
                        .setIntent(shortcutIntent(context, "kruz://k/$slugClean"))
                        .setRank(0)
                        .build(),
                )
            } else {
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_squads")
                        .setShortLabel(context.getString(R.string.shortcut_squads_short))
                        .setLongLabel(context.getString(R.string.shortcut_squads_long))
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_squads))
                        .setIntent(shortcutIntent(context, "kruz://shortcut/squads"))
                        .setRank(0)
                        .build(),
                )
            }

            val topChat = chats.firstOrNull { it.id.isNotBlank() }
            if (topChat != null) {
                val chatName = topChat.name.trim().ifBlank { "Messages" }
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_chat_recent")
                        .setShortLabel(chatName.take(20))
                        .setLongLabel("Chat with $chatName")
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_chat))
                        .setIntent(shortcutIntent(context, "kruz://shortcut/chat/${Uri.encode(topChat.id)}"))
                        .setRank(1)
                        .build(),
                )
            } else {
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_chat")
                        .setShortLabel(context.getString(R.string.shortcut_chat_short))
                        .setLongLabel(context.getString(R.string.shortcut_chat_long))
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_chat))
                        .setIntent(shortcutIntent(context, "kruz://shortcut/chat"))
                        .setRank(1)
                        .build(),
                )
            }

            ShortcutManagerCompat.setDynamicShortcuts(context, dynamic)
        }
    }
}
