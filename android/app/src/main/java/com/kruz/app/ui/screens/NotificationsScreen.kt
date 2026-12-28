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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.NotificationItem
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.theme.LocalKruzPalette

/** Full-Screen Notifications Page — full real Supabase support across all kinds. */
@Composable
fun NotificationsScreen(
    notifications: List<NotificationItem>,
    onMarkAllRead: () -> Unit,
    onSelectNotification: (NotificationItem) -> Unit,
    onOpenSettings: () -> Unit = {},
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val filters = listOf("All", "Visits", "Mentions", "Replies", "Follows", "Wallet", "Campus")
    var selectedFilter by remember { mutableStateOf("All") }

    val filtered = notifications.filter { n ->
        when (selectedFilter) {
            "Visits" -> n.category == "visit" || n.type == "profile_visit"
            "Mentions" -> n.category == "mention" || n.type == "mention" || n.type == "quote"
            "Replies" -> n.category == "reply" || n.type == "reply" || n.type == "comment" || n.type == "comment_reply"
            "Follows" -> n.category == "follow" || n.type == "follow"
            "Wallet" -> n.category == "wallet" || n.type in setOf("tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward")
            "Campus" -> n.category == "campus" || n.category == "space" || n.type in setOf("post", "suggested_post", "suggested", "community_post", "live", "space", "community_join")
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
        KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (unread.isNotEmpty() || notifications.any { !it.read }) {
                        Text(
                            "Mark all read",
                            color = p.brand,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onMarkAllRead),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable(onClick = onOpenSettings),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.GearSix, contentDescription = "Notification settings", tint = p.inkPrimary, modifier = Modifier.size(17.dp))
                    }
                }
            }
        }

        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp).testTag("notif_filter_row"),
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
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(KruzIcons.Bell, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(28.dp))
                        Text("No notifications yet", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Likes, replies, mentions, follows, and messages will show up here.", color = p.inkMuted, fontSize = 13.sp)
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
    }
}

@Composable
private fun NotificationRow(
    n: NotificationItem,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val badgeBg = when (n.type.lowercase()) {
        "like", "story_like", "comment_like" -> p.brand
        "reply", "comment", "comment_reply" -> p.brand
        "repost", "quote" -> p.emerald
        "follow" -> Color(0xFF3B82F6)
        "profile_visit" -> Color(0xFF8B5CF6)
        "mention" -> p.brand
        "message", "message_reaction", "group_join" -> Color(0xFF0EA5E9)
        "pinned_message" -> p.brand
        "vibe", "call" -> p.downvote
        "space", "live" -> p.brand
        "post" -> p.brand
        "suggested_post", "suggested" -> p.amber
        "community_post" -> p.brand
        "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward" -> p.emerald
        "community_join" -> p.amber
        "verification", "affiliate", "account" -> p.emerald
        else -> p.amber
    }
    val badgeIcon = when (n.type.lowercase()) {
        "like", "story_like", "comment_like" -> KruzIcons.HeartFill
        "reply", "comment", "comment_reply" -> KruzIcons.ChatCircleFill
        "repost" -> KruzIcons.RepeatBold
        "quote" -> KruzIcons.PencilSimpleLine
        "follow", "profile_visit" -> KruzIcons.User
        "mention" -> KruzIcons.At
        "message", "message_reaction" -> KruzIcons.ChatCircleDotsFill
        "pinned_message" -> KruzIcons.PushPinFill
        "group_join", "community_join" -> KruzIcons.UsersThree
        "vibe", "call" -> KruzIcons.VideoCameraFill
        "space", "live" -> KruzIcons.Broadcast
        "post" -> KruzIcons.Bell
        "suggested_post", "suggested" -> KruzIcons.SparkleFill
        "community_post" -> KruzIcons.UsersThree
        "tip", "transfer", "subscribe", "market_trade", "withdrawal" -> KruzIcons.Coins
        "kz_reward" -> KruzIcons.GiftFill
        "verification", "affiliate", "account" -> KruzIcons.ShieldCheckFill
        else -> KruzIcons.MapPin
    }

    val isSystemAlert = n.type.lowercase() in setOf("verification", "affiliate", "account")
    val isFollowWithGenericTitle = n.type.equals("follow", ignoreCase = true) && n.title.equals("New follower", ignoreCase = true)
    val titleHasActor = n.actorName.isNotBlank() && n.title.startsWith(n.actorName, ignoreCase = true)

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
                KruzAvatar(
                    initials = n.actorInitials.ifBlank { "K" },
                    colorHex = n.accentHex,
                    drawableRes = n.avatarRes,
                    avatarUrl = n.actorAvatarUrl,
                    size = 42.dp,
                    isSquare = n.actorIsSquare,
                )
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        buildAnnotatedString {
                            when {
                                isSystemAlert || titleHasActor -> {
                                    withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                        append(n.title.ifBlank { n.actorName })
                                    }
                                }
                                isFollowWithGenericTitle -> {
                                    withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                        append(n.actorName)
                                    }
                                }
                                else -> {
                                    withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                        append(n.actorName)
                                    }
                                    if (n.title.isNotBlank()) {
                                        append(" ")
                                        withStyle(SpanStyle(color = p.inkSecondary)) { append(n.title) }
                                    }
                                }
                            }
                        },
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!isSystemAlert && n.actorVerified) {
                        VerifiedBadge(size = 12.5.dp, isOrg = n.actorIsSquare, isGov = n.actorIsGov)
                    }
                    if (!isSystemAlert && !n.affiliatedOrg.isNullOrBlank()) {
                        KruzAffiliateBadge(orgName = n.affiliatedOrg, avatarUrl = n.affiliatedOrgAvatarUrl, size = 12.5.dp)
                    }
                }
                if (n.body.isNotBlank()) {
                    Text(
                        n.body,
                        color = p.inkSecondary,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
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
