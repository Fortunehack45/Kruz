package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.ChatMessageItem
import com.kruz.app.model.ChatThreadItem
import com.kruz.app.model.MessageReaderItem
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.theme.LocalKruzPalette

@Composable
internal fun KruzPinnedMessagesBanner(
    pinnedMessages: List<ChatMessageItem>,
    currentIndex: Int,
    onCycleAndJump: (ChatMessageItem) -> Unit,
    onOpenAllPinned: () -> Unit,
) {
    if (pinnedMessages.isEmpty()) return
    val p = LocalKruzPalette.current
    val safeIdx = currentIndex.coerceIn(0, pinnedMessages.lastIndex)
    val active = pinnedMessages[safeIdx]
    val preview = chatReplyPreviewText(active)

    Column(modifier = Modifier.fillMaxWidth().background(p.bgSubtle)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clickable { onCycleAndJump(active) }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height(28.dp)
                    .clip(CircleShape)
                    .background(p.brand),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        KruzIcons.PushPinFill,
                        contentDescription = null,
                        tint = p.brand,
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        if (pinnedMessages.size > 1) "Pinned message ${safeIdx + 1}/${pinnedMessages.size}" else "Pinned message",
                        color = p.brand,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    preview,
                    color = p.inkPrimary,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .clickable(onClick = onOpenAllPinned)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (pinnedMessages.size > 1) "All (${pinnedMessages.size})" else "View",
                    color = p.inkSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
    }
}

@Composable
internal fun KruzPinnedMessagesSheet(
    pinnedMessages: List<ChatMessageItem>,
    maxPins: Int,
    openThread: ChatThreadItem? = null,
    currentUserTier: SubscriptionTier = SubscriptionTier.FREE,
    currentUserAffiliatedOrg: String? = null,
    currentUserAffiliatedOrgAvatarUrl: String? = null,
    onJumpToMessage: (String) -> Unit,
    onUnpin: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(KruzIcons.PushPinFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                    Text("Pinned messages", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    "${pinnedMessages.size}/$maxPins",
                    color = p.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (pinnedMessages.isEmpty()) {
                Text(
                    "No pinned messages yet. Long-press any message to pin it here.",
                    color = p.inkMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(pinnedMessages, key = { it.id }) { msg ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgCard)
                                .clickable {
                                    onDismiss()
                                    onJumpToMessage(msg.id)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier.width(2.5.dp).height(30.dp).clip(CircleShape).background(p.brand),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val badge = resolveChatSenderBadge(
                                    message = msg,
                                    openThread = openThread,
                                    currentUserTier = currentUserTier,
                                    currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                    currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        msg.senderName?.ifBlank { if (msg.sender == "me") "You" else "Member" }
                                            ?: if (msg.sender == "me") "You" else "Member",
                                        color = p.brand,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (badge.verified) {
                                        VerifiedBadge(size = 11.5.dp, isOrg = badge.isOrg, isGov = badge.isGov)
                                    }
                                    if (!badge.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = badge.affiliatedOrg, avatarUrl = badge.affiliatedOrgAvatarUrl, size = 11.5.dp)
                                    }
                                }
                                Text(
                                    chatReplyPreviewText(msg),
                                    color = p.inkPrimary,
                                    fontSize = 13.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                "Unpin",
                                color = p.inkSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .clickable { onUnpin(msg.id) }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun KruzMessageSeenBySheet(
    message: ChatMessageItem,
    readers: List<MessageReaderItem>,
    totalMembers: Int,
    isLoading: Boolean,
    onOpenProfile: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Message info", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.brand)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    chatReplyPreviewText(message),
                    color = Color.White,
                    fontSize = 13.5.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(message.time, color = Color.White.copy(alpha = 0.78f), fontSize = 10.5.sp)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(KruzIcons.ChecksBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(15.dp))
                Text(
                    if (totalMembers > 0) "Seen by ${readers.size} of $totalMembers" else "Seen by ${readers.size}",
                    color = p.inkPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            when {
                isLoading -> {
                    Text("Checking who has seen this message…", color = p.inkMuted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                }
                readers.isEmpty() -> {
                    Text("No one has seen this message yet.", color = p.inkMuted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(readers, key = { it.userId.ifBlank { it.handle } }) { r ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (r.handle.isNotBlank()) {
                                            onDismiss()
                                            onOpenProfile(r.handle)
                                        }
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                KruzAvatar(
                                    initials = r.displayName.take(2).ifBlank { "K" },
                                    colorHex = 0xFF2E323B,
                                    drawableRes = null,
                                    avatarUrl = r.avatarUrl,
                                    size = 38.dp,
                                    isSquare = r.isSquareAvatar,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            r.displayName,
                                            color = p.inkPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (r.verified) VerifiedBadge(size = 12.dp, isOrg = r.isSquareAvatar, isGov = r.isGov)
                                        if (!r.affiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = r.affiliatedOrg, avatarUrl = r.affiliatedOrgAvatarUrl, size = 12.5.dp)
                                        }
                                    }
                                    Text("@${r.handle}", color = p.inkMuted, fontSize = 12.sp)
                                }
                                if (r.readAt.isNotBlank()) {
                                    Text(r.readAt, color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium)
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
internal fun KruzInboxThreadActionSheet(
    thread: ChatThreadItem,
    pinnedChatsCount: Int,
    maxPinnedChats: Int,
    onTogglePin: () -> Unit,
    onMarkUnread: () -> Unit,
    onDeleteOrLeave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(bottom = 4.dp),
            ) {
                KruzAvatar(
                    initials = thread.initials,
                    colorHex = thread.accentHex,
                    drawableRes = thread.avatarRes,
                    avatarUrl = thread.avatarUrl,
                    size = 38.dp,
                    isSquare = thread.isSquareAvatar,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(thread.name, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$pinnedChatsCount/$maxPinnedChats chats pinned", color = p.inkMuted, fontSize = 12.sp)
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.bgCard)
                    .clickable {
                        onDismiss()
                        onTogglePin()
                    }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (thread.pinned) "Unpin chat" else "Pin chat",
                    color = p.inkPrimary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    if (thread.pinned) KruzIcons.PushPinFill else KruzIcons.PushPin,
                    contentDescription = null,
                    tint = if (thread.pinned) p.brand else p.inkSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.bgCard)
                    .clickable {
                        onDismiss()
                        onMarkUnread()
                    }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Mark as unread", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Icon(KruzIcons.ChatCircleDotsFill, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.bgCard)
                    .border(0.5.dp, p.crimson.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .clickable {
                        onDismiss()
                        onDeleteOrLeave()
                    }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (thread.type == "group") "Leave group" else "Delete chat",
                    color = p.crimson,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(KruzIcons.MinusBold, contentDescription = null, tint = p.crimson, modifier = Modifier.size(16.dp))
            }
        }
    }
}
