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
    fun syncDynamicShortcuts(
        context: Context,
        communities: List<CommunityItem> = emptyList(),
        chats: List<ChatThreadItem> = emptyList(),
    ) {
        runCatching {
            val dynamic = mutableListOf<ShortcutInfoCompat>()

            val topCommunity = communities.firstOrNull { it.joined }
            if (topCommunity != null) {
                val slugClean = topCommunity.slug.removePrefix("k/").removePrefix("K/")
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("kruz://k/$slugClean"), context, MainActivity::class.java)
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_community")
                        .setShortLabel(topCommunity.name.ifBlank { slugClean }.take(18))
                        .setLongLabel(topCommunity.slug)
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_community))
                        .setIntent(intent)
                        .setRank(0)
                        .build(),
                )
            } else {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("kruz://shortcut/squads"), context, MainActivity::class.java)
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_squads")
                        .setShortLabel(context.getString(R.string.shortcut_squads_short))
                        .setLongLabel(context.getString(R.string.shortcut_squads_long))
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_squads))
                        .setIntent(intent)
                        .setRank(0)
                        .build(),
                )
            }

            val topChat = chats.firstOrNull()
            if (topChat != null && topChat.id.isNotBlank()) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("kruz://shortcut/chat/${topChat.id}"), context, MainActivity::class.java)
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_chat_recent")
                        .setShortLabel(topChat.name.ifBlank { "Messages" }.take(18))
                        .setLongLabel("Chat with ${topChat.name.ifBlank { "Messages" }}")
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_chat))
                        .setIntent(intent)
                        .setRank(1)
                        .build(),
                )
            } else {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("kruz://shortcut/chat"), context, MainActivity::class.java)
                dynamic.add(
                    ShortcutInfoCompat.Builder(context, "kruz_dyn_chat")
                        .setShortLabel(context.getString(R.string.shortcut_chat_short))
                        .setLongLabel(context.getString(R.string.shortcut_chat_long))
                        .setIcon(IconCompat.createWithResource(context, R.drawable.ic_shortcut_chat))
                        .setIntent(intent)
                        .setRank(1)
                        .build(),
                )
            }

            ShortcutManagerCompat.setDynamicShortcuts(context, dynamic)
        }
    }
}
