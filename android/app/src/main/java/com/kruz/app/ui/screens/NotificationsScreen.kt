package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.NotificationItem
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.theme.LocalKruzPalette

/** Full-Screen Notifications Page — exact 1:1 parity with web NotificationsPage.tsx. */
@Composable
fun NotificationsScreen(
    notifications: List<NotificationItem>,
    onMarkAllRead: () -> Unit,
    onSelectNotification: (NotificationItem) -> Unit,
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val filters = listOf("All", "Mentions", "Replies", "Campus")
    var selectedFilter by remember { mutableStateOf("All") }

    val filtered = notifications.filter { n ->
        when (selectedFilter) {
            "Mentions" -> n.category == "mention"
            "Replies" -> n.category == "reply"
            "Campus" -> n.category == "campus" || n.category == "space"
            else -> true
        }
    }
    val unread = filtered.filter { !it.read }
    val earlier = filtered.filter { it.read }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Text("Notifications", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                }
                Text(
                    "Mark all read",
                    color = p.brand,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = onMarkAllRead),
                )
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(filters) { label ->
                val active = selectedFilter == label
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(if (active) p.btnSolidBg else p.bgCard)
                        .clickable { selectedFilter = label }
                        .padding(horizontal = 15.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (active) p.btnSolidInk else p.inkSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    )
                }
            }
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            if (filtered.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        Text("Nothing here yet.", color = p.inkMuted, fontSize = 14.sp)
                    }
                }
            } else {
                if (unread.isNotEmpty()) {
                    item {
                        Text(
                            "NEW",
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 6.dp),
                        )
                    }
                    items(unread, key = { it.id }) { item ->
                        NotificationRow(item) { onSelectNotification(item) }
                    }
                }
                if (earlier.isNotEmpty()) {
                    item {
                        Text(
                            "EARLIER",
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp),
                        )
                    }
                    items(earlier, key = { it.id }) { item ->
                        NotificationRow(item) { onSelectNotification(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(
    n: NotificationItem,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val badgeBg = when (n.type) {
        "like", "reply", "space" -> p.brand
        "repost" -> p.emerald
        "vibe" -> p.downvote
        else -> p.amber
    }
    val badgeIcon = when (n.type) {
        "like" -> KruzIcons.HeartFill
        "reply" -> KruzIcons.ChatCircleFill
        "repost" -> KruzIcons.RepeatBold
        "vibe" -> KruzIcons.VideoCameraFill
        "space" -> KruzIcons.Broadcast
        else -> KruzIcons.MapPin
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (!n.read) p.brand.copy(alpha = 0.06f) else p.bgCanvas)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box {
                KruzAvatar(n.actorInitials, n.accentHex, n.avatarRes, size = 42.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(badgeBg)
                        .border(2.dp, p.bgCanvas, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(badgeIcon, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) { append(n.actorName) }
                        append(" ")
                        withStyle(SpanStyle(color = p.inkSecondary)) { append(n.title) }
                    },
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                )
                Text(
                    n.body,
                    color = p.inkSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(n.timeAgo, color = p.inkMuted, fontSize = 11.5.sp)
            }

            if (!n.read) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(p.brand),
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
    }
}
