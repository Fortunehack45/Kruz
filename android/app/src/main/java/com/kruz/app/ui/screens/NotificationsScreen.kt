package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.CustomEmojiItem
import com.kruz.app.model.NotificationItem
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzCustomEmojiRegistry
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.theme.LocalKruzPalette

internal data class GroupedNotification(
    val key: String,
    val type: String,
    val items: List<NotificationItem>,
    val uniqueActors: List<NotificationItem>,
    val latest: NotificationItem,
    val headline: String,
    val preview: String,
    val unread: Boolean,
    val isSingleTarget: Boolean,
)

private fun notificationGroupKey(n: NotificationItem): String? {
    val t = n.type.lowercase()
    return when (t) {
        "post" -> "post"
        "like", "comment_like", "story_like" -> {
            val target = n.targetPostId?.takeIf { it.isNotBlank() } ?: n.body.trim().take(40).lowercase()
            "like:$t:$target"
        }
        "repost" -> {
            val target = n.targetPostId?.takeIf { it.isNotBlank() } ?: n.body.trim().take(40).lowercase()
            "repost:$target"
        }
        "follow" -> "follow"
        "contact_joined" -> "contact_joined"
        "profile_visit" -> "profile_visit"
        "community_post" -> {
            val slug = n.targetCommunitySlug?.takeIf { it.isNotBlank() } ?: n.title.trim().lowercase()
            "community_post:$slug"
        }
        else -> null
    }
}

private fun cleanActorLabel(n: NotificationItem): String =
    n.actorName.trim().ifBlank { n.actorHandle.trim().ifBlank { "Someone" } }

private fun buildGroupHeadline(type: String, items: List<NotificationItem>, uniqueActors: List<NotificationItem>): String {
    val primary = cleanActorLabel(uniqueActors.firstOrNull() ?: items.first())
    val second = uniqueActors.getOrNull(1)?.let(::cleanActorLabel)
    val actorCount = uniqueActors.size
    val totalCount = items.size
    return when (type.lowercase()) {
        "post" -> when {
            actorCount <= 1 -> "$totalCount new posts from $primary"
            actorCount == 2 && second != null -> "New post notifications for $primary and $second"
            else -> "New post notifications for $primary and ${actorCount - 1} others"
        }
        "like", "comment_like", "story_like" -> {
            val noun = when (type.lowercase()) {
                "comment_like" -> "reply"
                "story_like" -> "story"
                else -> "post"
            }
            when {
                actorCount <= 1 -> "$primary liked $totalCount of your ${if (noun == "reply") "replies" else "${noun}s"}"
                actorCount == 2 && second != null -> "$primary and $second liked your $noun"
                else -> "$primary and ${actorCount - 1} others liked your $noun"
            }
        }
        "repost" -> when {
            actorCount <= 1 -> "$primary reposted $totalCount times"
            actorCount == 2 && second != null -> "$primary and $second reposted your post"
            else -> "$primary and ${actorCount - 1} others reposted your post"
        }
        "follow" -> when {
            actorCount == 2 && second != null -> "$primary and $second followed you"
            actorCount > 2 -> "$primary and ${actorCount - 1} others followed you"
            else -> "$primary followed you"
        }
        "contact_joined" -> when {
            actorCount == 2 && second != null -> "$primary and $second joined Kruz"
            actorCount > 2 -> "$primary and ${actorCount - 1} other contacts joined Kruz"
            else -> items.first().title.ifBlank { "$primary just joined Kruz!" }
        }
        "profile_visit" -> when {
            actorCount == 2 && second != null -> "$primary and $second viewed your profile"
            actorCount > 2 -> "$primary and ${actorCount - 1} others viewed your profile"
            else -> "$primary viewed your profile"
        }
        "community_post" -> {
            val latest = items.first()
            val commName = latest.targetCommunitySlug?.takeIf { it.isNotBlank() }
                ?: latest.title.removePrefix("New post in ").trim().ifBlank { "Community" }
            when {
                actorCount <= 1 -> "$totalCount new posts in $commName"
                actorCount == 2 && second != null -> "New posts in $commName from $primary and $second"
                else -> "New posts in $commName from $primary and ${actorCount - 1} others"
            }
        }
        else -> items.first().title
    }
}

internal fun groupNotifications(items: List<NotificationItem>): List<GroupedNotification> {
    val buckets = LinkedHashMap<String, MutableList<NotificationItem>>()
    for (item in items) {
        val gKey = notificationGroupKey(item) ?: "single:${item.id}"
        buckets.getOrPut(gKey) { mutableListOf() }.add(item)
    }
    return buckets.map { (key, list) ->
        val latest = list.first()
        val seenActors = LinkedHashSet<String>()
        val uniqueActors = buildList {
            for (n in list) {
                val aid = n.actorHandle.trim().lowercase().ifBlank { n.actorName.trim().lowercase().ifBlank { n.id } }
                if (seenActors.add(aid)) add(n)
            }
        }
        val t = latest.type.lowercase()
        val dedupItems = if (t == "follow" || t == "profile_visit") uniqueActors else list
        val isSingleTarget = t in setOf("like", "comment_like", "story_like", "repost") &&
            !latest.targetPostId.isNullOrBlank()
        val preview = when {
            dedupItems.size >= 2 && t in setOf("like", "comment_like", "story_like", "repost") -> latest.body
            dedupItems.size >= 2 && t == "community_post" -> latest.body
            else -> latest.body
        }
        val headline = if (dedupItems.size >= 2) buildGroupHeadline(t, dedupItems, uniqueActors) else latest.title
        GroupedNotification(
            key = key,
            type = t,
            items = dedupItems,
            uniqueActors = uniqueActors,
            latest = latest,
            headline = headline,
            preview = preview,
            unread = list.any { !it.read },
            isSingleTarget = isSingleTarget,
        )
    }
}

/** Full-Screen Notifications Page — X-style grouped stacks + full real Supabase support across all kinds. */
@Composable
fun NotificationsScreen(
    notifications: List<NotificationItem>,
    onMarkAllRead: () -> Unit,
    onSelectNotification: (NotificationItem) -> Unit,
    onOpenProfile: (String) -> Unit = {},
    onConfirmLoginSession: (String) -> Unit = {},
    onRevokeLoginSession: (String) -> Unit = {},
    onOpenDevicesSettings: () -> Unit = {},
    onMarkNotificationsRead: (List<String>) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val filters = listOf("All", "Visits", "Mentions", "Replies", "Follows", "Wallet", "Campus")
    var selectedFilter by remember { mutableStateOf("All") }
    var expandedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }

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
    val unreadGroups = remember(filtered) { groupNotifications(filtered.filter { !it.read }) }
    val earlierGroups = remember(filtered) { groupNotifications(filtered.filter { it.read }) }

    fun handleGroupClick(group: GroupedNotification) {
        val unreadIds = group.items.filter { !it.read }.map { it.id }
        if (unreadIds.isNotEmpty()) {
            onMarkNotificationsRead(unreadIds)
        }
        if (group.items.size == 1) {
            onSelectNotification(group.latest)
        } else if (group.isSingleTarget) {
            onSelectNotification(group.latest)
        } else {
            expandedGroups = if (group.key in expandedGroups) expandedGroups - group.key else expandedGroups + group.key
        }
    }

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
                            if (notifications.any { !it.read }) {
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
                        if (unreadGroups.isNotEmpty()) {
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
                            items(unreadGroups, key = { "new:${it.key}" }) { group ->
                                if (group.items.size >= 2) {
                                    val isExp = group.key in expandedGroups
                                    GroupedNotificationRow(
                                        group = group,
                                        expanded = isExp,
                                        onClick = { handleGroupClick(group) },
                                        onSelectItem = onSelectNotification,
                                        onOpenProfile = onOpenProfile,
                                    )
                                } else {
                                    NotificationRow(
                                        n = group.latest,
                                        onOpenProfile = onOpenProfile,
                                        onConfirmLoginSession = onConfirmLoginSession,
                                        onRevokeLoginSession = onRevokeLoginSession,
                                        onOpenDevicesSettings = onOpenDevicesSettings,
                                    ) { onSelectNotification(group.latest) }
                                }
                            }
                        }
                        if (earlierGroups.isNotEmpty()) {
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
                            items(earlierGroups, key = { "earlier:${it.key}" }) { group ->
                                if (group.items.size >= 2) {
                                    val isExp = group.key in expandedGroups
                                    GroupedNotificationRow(
                                        group = group,
                                        expanded = isExp,
                                        onClick = { handleGroupClick(group) },
                                        onSelectItem = onSelectNotification,
                                        onOpenProfile = onOpenProfile,
                                    )
                                } else {
                                    NotificationRow(
                                        n = group.latest,
                                        onOpenProfile = onOpenProfile,
                                        onConfirmLoginSession = onConfirmLoginSession,
                                        onRevokeLoginSession = onRevokeLoginSession,
                                        onOpenDevicesSettings = onOpenDevicesSettings,
                                    ) { onSelectNotification(group.latest) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun notificationCategoryStyle(type: String): Pair<Color, ImageVector> {
    val p = LocalKruzPalette.current
    return when (type.lowercase()) {
        "like", "story_like", "comment_like" -> Color(0xFFF91880) to KruzIcons.HeartFill
        "reply", "comment", "comment_reply" -> p.brand to KruzIcons.ChatCircleFill
        "repost" -> p.emerald to KruzIcons.RepeatBold
        "quote" -> p.emerald to KruzIcons.PencilSimpleLine
        "follow" -> Color(0xFF1D9BF0) to KruzIcons.UserFill
        "contact_joined" -> Color(0xFF10B981) to KruzIcons.UserFill
        "profile_visit" -> Color(0xFF8B5CF6) to KruzIcons.UserFill
        "mention" -> p.brand to KruzIcons.At
        "message", "message_reaction", "group_join" -> Color(0xFF0EA5E9) to KruzIcons.ChatCircleDotsFill
        "pinned_message" -> p.brand to KruzIcons.PushPinFill
        "vibe", "call" -> p.downvote to KruzIcons.VideoCameraFill
        "missed_call" -> Color(0xFFEF4444) to KruzIcons.PhoneDisconnectFill
        "game" -> p.brand to KruzIcons.SparkleFill
        "space", "live" -> p.brand to KruzIcons.Broadcast
        "post" -> p.brand to KruzIcons.BellFill
        "suggested_post", "suggested" -> p.amber to KruzIcons.SparkleFill
        "community_post" -> p.brand to KruzIcons.UsersThreeFill
        "tip", "transfer", "subscribe", "market_trade", "withdrawal" -> p.emerald to KruzIcons.CoinsFill
        "kz_reward" -> p.emerald to KruzIcons.GiftFill
        "community_join" -> p.amber to KruzIcons.UsersThreeFill
        "verification", "affiliate", "account" -> p.emerald to KruzIcons.ShieldCheckFill
        "achievement" -> p.amber to KruzIcons.SparkleFill
        "draft_reminder" -> p.amber to KruzIcons.PencilSimpleLine
        "scheduled_published" -> p.emerald to KruzIcons.SparkleFill
        else -> p.amber to KruzIcons.MapPin
    }
}

private fun buildBadgeInlineContent(
    showVerified: Boolean,
    isOrg: Boolean,
    isGov: Boolean,
    affiliatedOrg: String?,
    affiliatedOrgAvatarUrl: String?,
): Map<String, InlineTextContent> = buildMap {
    if (showVerified) {
        put(
            "v_badge",
            InlineTextContent(
                Placeholder(width = 14.sp, height = 14.sp, placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    VerifiedBadge(size = 12.5.dp, isOrg = isOrg, isGov = isGov)
                }
            },
        )
    }
    if (!affiliatedOrg.isNullOrBlank()) {
        put(
            "a_badge",
            InlineTextContent(
                Placeholder(width = 14.sp, height = 14.sp, placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    KruzAffiliateBadge(orgName = affiliatedOrg, avatarUrl = affiliatedOrgAvatarUrl, size = 12.5.dp)
                }
            },
        )
    }
}

@Composable
private fun GroupedNotificationRow(
    group: GroupedNotification,
    expanded: Boolean,
    onClick: () -> Unit,
    onSelectItem: (NotificationItem) -> Unit,
    onOpenProfile: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val (accentColor, glyph) = notificationCategoryStyle(group.type)
    val primary = group.uniqueActors.firstOrNull() ?: group.latest
    val shownActors = group.uniqueActors.take(6)
    val overflowCount = (group.uniqueActors.size - shownActors.size).coerceAtLeast(0)
    val overlapStack = shownActors.size > 4
    val rowBg = if (group.unread) p.brand.copy(alpha = 0.06f).compositeOver(p.bgCanvas) else p.bgCanvas
    val showVerified = primary.actorVerified
    val showAffiliate = !primary.affiliatedOrg.isNullOrBlank()
    val inlineBadges = remember(showVerified, primary.actorIsSquare, primary.actorIsGov, primary.affiliatedOrg, primary.affiliatedOrgAvatarUrl) {
        buildBadgeInlineContent(showVerified, primary.actorIsSquare, primary.actorIsGov, primary.affiliatedOrg, primary.affiliatedOrgAvatarUrl)
    }
    val primaryLabel = cleanActorLabel(primary)
    val showExpandLink = !group.isSingleTarget && (
        group.type !in setOf("follow", "profile_visit") || group.uniqueActors.size > 2
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .testTag("notif_group_${group.key}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            // Left gutter icon (X-style solid glyph)
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .padding(top = 4.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                Icon(
                    glyph,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(21.dp),
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Horizontal avatar stack row — borderless when spaced, concentric cutout only when overlapping
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (overlapStack) (-6).dp else 5.dp),
                ) {
                    shownActors.forEach { actor ->
                        val actorHandle = actor.actorHandle.trim().removePrefix("@")
                        if (overlapStack) {
                            val cutoutShape = if (actor.actorIsSquare) {
                                RoundedCornerShape(32.dp * 0.24f + 1.5.dp)
                            } else {
                                CircleShape
                            }
                            Box(
                                modifier = Modifier
                                    .background(rowBg, cutoutShape)
                                    .clip(cutoutShape)
                                    .clickable(enabled = actorHandle.isNotBlank()) { onOpenProfile(actorHandle) }
                                    .padding(1.5.dp),
                            ) {
                                KruzAvatar(
                                    initials = actor.actorInitials.ifBlank { "K" },
                                    colorHex = actor.accentHex,
                                    drawableRes = actor.avatarRes,
                                    avatarUrl = actor.actorAvatarUrl,
                                    size = 32.dp,
                                    isSquare = actor.actorIsSquare,
                                )
                            }
                        } else {
                            val avShape = if (actor.actorIsSquare) RoundedCornerShape(32.dp * 0.24f) else CircleShape
                            Box(
                                modifier = Modifier
                                    .clip(avShape)
                                    .clickable(enabled = actorHandle.isNotBlank()) { onOpenProfile(actorHandle) },
                            ) {
                                KruzAvatar(
                                    initials = actor.actorInitials.ifBlank { "K" },
                                    colorHex = actor.accentHex,
                                    drawableRes = actor.avatarRes,
                                    avatarUrl = actor.actorAvatarUrl,
                                    size = 32.dp,
                                    isSquare = actor.actorIsSquare,
                                )
                            }
                        }
                    }
                    if (overflowCount > 0) {
                        Box(
                            modifier = Modifier
                                .padding(start = 6.dp)
                                .height(22.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .padding(horizontal = 7.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "+$overflowCount",
                                color = p.inkSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Headline with inline verified/affiliate badges right next to primary name and non-breaking timestamp
                val headlineText = remember(group.headline, primaryLabel, showVerified, showAffiliate, group.latest.timeAgo, p.inkPrimary, p.inkMuted) {
                    buildAnnotatedString {
                        val idx = if (showVerified || showAffiliate) group.headline.indexOf(primaryLabel) else -1
                        if (idx >= 0) {
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(group.headline.substring(0, idx + primaryLabel.length))
                            }
                            if (showVerified) {
                                append("\u00A0")
                                appendInlineContent("v_badge", " ")
                            }
                            if (showAffiliate) {
                                append("\u00A0")
                                appendInlineContent("a_badge", " ")
                            }
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(group.headline.substring(idx + primaryLabel.length))
                            }
                        } else {
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(group.headline)
                            }
                            if (showVerified) {
                                append("\u00A0")
                                appendInlineContent("v_badge", " ")
                            }
                            if (showAffiliate) {
                                append("\u00A0")
                                appendInlineContent("a_badge", " ")
                            }
                        }
                        withStyle(SpanStyle(color = p.inkMuted, fontWeight = FontWeight.Normal)) {
                            append(" \u00B7\u00A0${group.latest.timeAgo}")
                        }
                    }
                }
                Text(
                    text = headlineText,
                    inlineContent = inlineBadges,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (group.preview.isNotBlank() && group.type in setOf("like", "comment_like", "story_like", "repost", "community_post")) {
                    val safePreview = remember(group.preview) {
                        com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(group.preview)
                    }
                    KruzRichText(
                        text = safePreview,
                        color = p.inkMuted,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (showExpandLink) {
                    Text(
                        if (expanded) "Hide details" else "Show all ${group.items.size}",
                        color = p.brand,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (group.isSingleTarget && !group.latest.postMediaUrl.isNullOrBlank()) {
                NotificationMediaSquareThumb(
                    url = group.latest.postMediaUrl,
                    mediaCount = group.latest.postMediaCount,
                    isVideo = group.latest.postMediaIsVideo,
                    size = 46.dp,
                )
            }

            if (group.unread) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(p.brand),
                )
            }
        }

        if (expanded && showExpandLink) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 42.dp)
                    .background(p.bgSubtle.copy(alpha = 0.45f)),
            ) {
                group.items.forEach { child ->
                    NotificationRow(child, compact = true) { onSelectItem(child) }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
    }
}

@Composable
private fun NotificationRow(
    n: NotificationItem,
    compact: Boolean = false,
    onOpenProfile: (String) -> Unit = {},
    onConfirmLoginSession: (String) -> Unit = {},
    onRevokeLoginSession: (String) -> Unit = {},
    onOpenDevicesSettings: () -> Unit = {},
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    if (n.type.equals("login_alert", ignoreCase = true)) {
        val meta = n.metadataJson
        val sessionId = meta?.optString("session_id").orEmpty()
        val deviceName = meta?.optString("device_name").orEmpty().ifBlank { "Unknown device" }
        val osLine = listOf(meta?.optString("os_name").orEmpty(), meta?.optString("os_version").orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
        val appBrowser = meta?.optString("browser_or_app").orEmpty().ifBlank { meta?.optString("app_or_browser").orEmpty() }
        val location = meta?.optString("location_label").orEmpty()
        val ip = meta?.optString("ip_address").orEmpty()
        val verifiedByUser = meta?.optBoolean("verified_by_user", false) == true
        val resolvedStatus = meta?.optString("resolution").orEmpty().ifBlank { meta?.optString("resolved_status").orEmpty() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(if (!n.read) p.brand.copy(alpha = 0.06f) else Color.Transparent)
                .clickable(onClick = onOpenDevicesSettings)
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(p.brand.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(n.title.ifBlank { "New login detected" }, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    Text(n.timeAgo, color = p.inkMuted, fontSize = 12.sp)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(deviceName, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                val details = listOf(osLine, appBrowser, location, ip).filter { it.isNotBlank() }.joinToString(" · ")
                if (details.isNotBlank()) {
                    Text(details, color = p.inkSecondary, fontSize = 12.5.sp)
                }
                if (n.body.isNotBlank() && details.isBlank()) {
                    Text(n.body, color = p.inkSecondary, fontSize = 12.5.sp)
                }
            }
            when {
                resolvedStatus == "revoked" -> {
                    Text("Device signed out", color = p.crimson, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                verifiedByUser || resolvedStatus == "verified" || resolvedStatus == "confirmed" -> {
                    Text("Confirmed as you", color = p.emerald, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
                sessionId.isNotBlank() -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable { onConfirmLoginSession(sessionId) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text("Yes, it was me", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.crimson.copy(alpha = 0.14f))
                                .clickable { onRevokeLoginSession(sessionId) }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        ) {
                            Text("Log out device", color = p.crimson, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            "Manage devices",
                            color = p.brand,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onOpenDevicesSettings),
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
        return
    }
    val (badgeBg, badgeIcon) = notificationCategoryStyle(n.type)
    val isMarketSelfReceipt = n.type.equals("market_trade", ignoreCase = true) && (
        n.actorHandle.isBlank() ||
            n.title.startsWith("You ", ignoreCase = true) ||
            n.metadataJson?.optBoolean("is_self_receipt", false) == true
    )
    val isSystemAlert = n.type.lowercase() in setOf("verification", "affiliate", "account") || isMarketSelfReceipt
    val safeTitle = remember(n.title) { n.title.replace(Regex("\\$([A-Z0-9]{2,10})"), "$1") }
    val safeBody = remember(n.body) { com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(n.body) }
    val isStickerNotif = !n.stickerUrl.isNullOrBlank() || n.mediaType.equals("sticker", ignoreCase = true)
    val isEmojiOnlyBody = remember(safeBody) { com.kruz.app.push.KruzNotificationHelper.isCustomEmojiOnly(safeBody) }
    LaunchedEffect(n.metadataJson, n.customEmojiUrl) {
        val m = n.metadataJson
        val ceId = m?.optString("custom_emoji_id")?.takeIf { it.isNotBlank() && it != "null" }
        val ceUrl = n.customEmojiUrl?.takeIf { it.isNotBlank() }
            ?: m?.optString("custom_emoji_url")?.takeIf { it.isNotBlank() && it != "null" }
        if (!ceId.isNullOrBlank() && !ceUrl.isNullOrBlank()) {
            KruzCustomEmojiRegistry.registerDisplayOnly(
                CustomEmojiItem(
                    id = ceId,
                    shortcode = m?.optString("custom_emoji_shortcode")?.takeIf { it.isNotBlank() && it != "null" } ?: "emoji",
                    imageUrl = ceUrl,
                    isAnimated = m?.optBoolean("custom_emoji_animated", false) == true,
                    creatorId = "",
                ),
            )
        }
    }
    val isFollowWithGenericTitle = n.type.equals("follow", ignoreCase = true) && safeTitle.equals("New follower", ignoreCase = true)
    val titleHasActor = n.actorName.isNotBlank() && safeTitle.startsWith(n.actorName, ignoreCase = true)
    val useGutterStyle = !compact && n.type.lowercase() in setOf("suggested_post", "suggested", "post", "like", "comment_like", "story_like", "follow")
    val showVerified = !isSystemAlert && n.actorVerified
    val showAffiliate = !isSystemAlert && !n.affiliatedOrg.isNullOrBlank()
    val inlineBadges = remember(showVerified, n.actorIsSquare, n.actorIsGov, n.affiliatedOrg, n.affiliatedOrgAvatarUrl) {
        buildBadgeInlineContent(showVerified, n.actorIsSquare, n.actorIsGov, n.affiliatedOrg, n.affiliatedOrgAvatarUrl)
    }
    val cleanActorHandle = n.actorHandle.trim().removePrefix("@")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (!compact && !n.read) p.brand.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 13.dp),
            horizontalArrangement = Arrangement.spacedBy(if (useGutterStyle) 10.dp else 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (useGutterStyle) {
                Box(
                    modifier = Modifier.width(34.dp).padding(top = 6.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Icon(badgeIcon, contentDescription = null, tint = badgeBg, modifier = Modifier.size(21.dp))
                }
            }

            Box(
                modifier = Modifier.clickable(enabled = !isSystemAlert && cleanActorHandle.isNotBlank()) {
                    onOpenProfile(cleanActorHandle)
                },
            ) {
                KruzAvatar(
                    initials = if (isMarketSelfReceipt) "KZ" else n.actorInitials.ifBlank { "K" },
                    colorHex = if (isMarketSelfReceipt) 0xFF22C55E else n.accentHex,
                    drawableRes = if (isMarketSelfReceipt) null else n.avatarRes,
                    avatarUrl = if (isMarketSelfReceipt) null else n.actorAvatarUrl,
                    size = if (compact) 34.dp else if (useGutterStyle) 36.dp else 42.dp,
                    isSquare = if (isMarketSelfReceipt) false else n.actorIsSquare,
                )
                if (!useGutterStyle) {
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
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val rowText = buildAnnotatedString {
                    when {
                        isSystemAlert -> {
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(safeTitle.ifBlank { n.actorName })
                            }
                        }
                        titleHasActor -> {
                            val actorEnd = n.actorName.length
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(safeTitle.substring(0, actorEnd))
                            }
                            if (showVerified) {
                                append("\u00A0")
                                appendInlineContent("v_badge", " ")
                            }
                            if (showAffiliate) {
                                append("\u00A0")
                                appendInlineContent("a_badge", " ")
                            }
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(safeTitle.substring(actorEnd))
                            }
                        }
                        isFollowWithGenericTitle -> {
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(n.actorName)
                            }
                            if (showVerified) {
                                append("\u00A0")
                                appendInlineContent("v_badge", " ")
                            }
                            if (showAffiliate) {
                                append("\u00A0")
                                appendInlineContent("a_badge", " ")
                            }
                        }
                        else -> {
                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                append(n.actorName)
                            }
                            if (showVerified) {
                                append("\u00A0")
                                appendInlineContent("v_badge", " ")
                            }
                            if (showAffiliate) {
                                append("\u00A0")
                                appendInlineContent("a_badge", " ")
                            }
                            if (safeTitle.isNotBlank()) {
                                append(" ")
                                withStyle(SpanStyle(color = p.inkSecondary)) { append(safeTitle) }
                            }
                        }
                    }
                    if (useGutterStyle) {
                        withStyle(SpanStyle(color = p.inkMuted, fontWeight = FontWeight.Normal)) {
                            append(" \u00B7\u00A0${n.timeAgo}")
                        }
                    }
                }
                Text(
                    text = rowText,
                    inlineContent = inlineBadges,
                    fontSize = if (compact) 13.5.sp else 14.sp,
                    lineHeight = 19.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (isStickerNotif && !n.stickerUrl.isNullOrBlank()) {
                    KruzMediaImage(
                        resId = null,
                        url = n.stickerUrl,
                        contentDescription = "Sticker",
                        contentScale = ContentScale.Fit,
                        maxDecodeDim = 256,
                        showPlaceholderBackground = false,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                } else if (isStickerNotif) {
                    Text(
                        "Sticker",
                        color = p.inkSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                } else if (safeBody.isNotBlank()) {
                    KruzRichText(
                        text = safeBody,
                        color = p.inkSecondary,
                        fontSize = if (isEmojiOnlyBody) 24.sp else 13.5.sp,
                        lineHeight = if (isEmojiOnlyBody) 28.sp else 19.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!useGutterStyle) {
                    Text(n.timeAgo, color = p.inkMuted, fontSize = 11.5.sp)
                }
            }

            if (!n.postMediaUrl.isNullOrBlank()) {
                NotificationMediaSquareThumb(
                    url = n.postMediaUrl,
                    mediaCount = n.postMediaCount,
                    isVideo = n.postMediaIsVideo,
                    size = if (compact) 42.dp else 46.dp,
                )
            }

            if (!compact && !n.read) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(p.brand),
                )
            }
        }
        if (!compact) {
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
        }
    }
}

@Composable
fun NotificationMediaSquareThumb(
    url: String,
    mediaCount: Int,
    isVideo: Boolean,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(p.bgSubtle)
            .border(0.5.dp, p.borderHairline, shape),
    ) {
        KruzMediaImage(
            resId = null,
            url = url,
            contentDescription = if (isVideo) "Video thumbnail" else "Post media",
            contentScale = ContentScale.Crop,
            maxDecodeDim = 256,
            modifier = Modifier.fillMaxSize(),
        )
        if (isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    KruzIcons.PlayFill,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(10.dp),
                )
            }
        }
        if (mediaCount > 1) {
            Text(
                text = "+${mediaCount - 1}",
                color = Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 3.5.dp, vertical = 1.dp),
            )
        }
    }
}
