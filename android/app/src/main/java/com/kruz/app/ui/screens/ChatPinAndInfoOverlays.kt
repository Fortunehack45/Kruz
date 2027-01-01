package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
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
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 320.dp),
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
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 280.dp),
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
            if (!thread.isGlobalSquare) {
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
            if (!thread.isGlobalSquare) {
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
}

@Composable
internal fun KruzSquareManageSheet(
    onDismiss: () -> Unit,
    onUpdated: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var activeTab by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var loading by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    var saving by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var canAdmin by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var title by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("The Square") }
    var description by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var avatarUrl by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
    var slowMode by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var readOnly by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var members by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var bans by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var memberQuery by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }

    fun reload(q: String = memberQuery) {
        scope.launch {
            loading = true
            com.kruz.app.data.KruzSupabaseClient.getTheSquareOverview(msgLimit = 20, memberQuery = q, memberLimit = 80)
                .onSuccess { obj ->
                    canAdmin = obj.optBoolean("can_admin", false)
                    obj.optJSONObject("square")?.let { sq ->
                        title = sq.optString("title", "The Square")
                        description = sq.optString("description", "")
                        avatarUrl = sq.optString("avatar_url", "").takeUnless { it == "null" }.orEmpty()
                        slowMode = sq.optInt("slow_mode_seconds", 0)
                        readOnly = sq.optBoolean("is_read_only", false)
                    }
                    val mArr = obj.optJSONArray("members")
                    members = buildList {
                        if (mArr != null) for (i in 0 until mArr.length()) mArr.optJSONObject(i)?.let(::add)
                    }
                    val bArr = obj.optJSONArray("bans")
                    bans = buildList {
                        if (bArr != null) for (i in 0 until bArr.length()) bArr.optJSONObject(i)?.let(::add)
                    }
                    if (!canAdmin && activeTab == 0) activeTab = 1
                }
                .onFailure { onToast(it.message ?: "Could not load The Square") }
            loading = false
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { reload("") }

    KruzDraggableSheet(
        allowExpand = true,
        scrimMaxAlpha = 0.56f,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                    Text("Manage The Square", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                }
                Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkMuted, modifier = Modifier.size(18.dp).clickable(onClick = onDismiss))
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canAdmin) {
                    Text(
                        "Settings",
                        color = if (activeTab == 0) p.btnSolidInk else p.inkSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(if (activeTab == 0) p.btnSolidBg else p.bgCard).clickable { activeTab = 0 }.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
                Text(
                    "Members (${members.size})",
                    color = if (activeTab == 1) p.btnSolidInk else p.inkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(if (activeTab == 1) p.btnSolidBg else p.bgCard).clickable { activeTab = 1 }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    "Banned (${bans.size})",
                    color = if (activeTab == 2) p.btnSolidInk else p.inkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(CircleShape).background(if (activeTab == 2) p.btnSolidBg else p.bgCard).clickable { activeTab = 2 }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            if (loading) {
                Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                    Text("Loading...", color = p.inkMuted, fontSize = 13.5.sp)
                }
            } else if (activeTab == 0 && canAdmin) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Room name", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    androidx.compose.foundation.text.BasicTextField(
                        value = title,
                        onValueChange = { if (it.length <= 40) title = it },
                        textStyle = androidx.compose.ui.text.TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                    Text("Description", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    androidx.compose.foundation.text.BasicTextField(
                        value = description,
                        onValueChange = { if (it.length <= 240) description = it },
                        textStyle = androidx.compose.ui.text.TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).background(p.bgCard).padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                    Text("Slow mode", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(0, 10, 15, 30, 60, 120, 300).forEach { sec ->
                            val sel = slowMode == sec
                            Text(
                                com.kruz.app.model.formatSlowModeLabel(sec),
                                color = if (sel) p.btnSolidInk else p.inkSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(CircleShape).background(if (sel) p.btnSolidBg else p.bgCard).clickable { slowMode = sec }.padding(horizontal = 11.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Read-only lock", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("Only admins and mods can send", color = p.inkMuted, fontSize = 11.5.sp)
                        }
                        com.kruz.app.ui.components.KruzSwitch(checked = readOnly, onCheckedChange = { readOnly = it })
                    }
                    Box(
                        modifier = Modifier.fillMaxWidth().height(42.dp).clip(CircleShape).background(p.btnSolidBg).clickable(enabled = !saving) {
                            scope.launch {
                                saving = true
                                com.kruz.app.data.KruzSupabaseClient.updateTheSquareSettings(
                                    title = title.trim().ifBlank { "The Square" },
                                    description = description.trim(),
                                    avatarUrl = avatarUrl.trim(),
                                    slowModeSeconds = slowMode,
                                    isReadOnly = readOnly,
                                ).onSuccess {
                                    onToast("The Square updated")
                                    onUpdated()
                                }.onFailure { onToast(it.message ?: "Could not save") }
                                saving = false
                            }
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (saving) "Saving..." else "Save changes", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (activeTab == 1) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = memberQuery,
                        onValueChange = { memberQuery = it },
                        textStyle = androidx.compose.ui.text.TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                        singleLine = true,
                        modifier = Modifier.weight(1f).clip(CircleShape).background(p.bgCard).padding(horizontal = 12.dp, vertical = 8.dp),
                        decorationBox = { inner ->
                            if (memberQuery.isEmpty()) Text("Search @handle...", color = p.inkMuted, fontSize = 13.5.sp)
                            inner()
                        },
                    )
                    Text(
                        "Find",
                        color = p.brand,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(p.bgCard).clickable { reload(memberQuery) }.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f, fill = false)) {
                    items(members, key = { it.optString("user_id") }) { m ->
                        val uid = m.optString("user_id")
                        val handle = m.optString("handle")
                        val name = m.optString("display_name", handle)
                        val role = m.optString("role", "member")
                        val isAdminRole = role == "admin" || role == "owner"
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgCard).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("$name (@$handle) · $role", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            if (!isAdminRole) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (canAdmin) {
                                        Text(
                                            if (role == "mod") "Demote" else "Make Mod",
                                            color = p.brand,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clickable {
                                                scope.launch {
                                                    com.kruz.app.data.KruzSupabaseClient.manageSquareMember(uid, if (role == "mod") "demote_mod" else "promote_mod")
                                                        .onSuccess { onToast("Updated @$handle"); reload() }
                                                        .onFailure { onToast(it.message ?: "Failed") }
                                                }
                                            },
                                        )
                                    }
                                    Text(
                                        "Timeout 1h",
                                        color = p.inkSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                com.kruz.app.data.KruzSupabaseClient.manageSquareMember(uid, "mute", 60)
                                                    .onSuccess { onToast("Timed out @$handle for 1h"); reload() }
                                                    .onFailure { onToast(it.message ?: "Failed") }
                                            }
                                        },
                                    )
                                    Text(
                                        "Remove & Ban",
                                        color = p.crimson,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                com.kruz.app.data.KruzSupabaseClient.manageSquareMember(uid, "ban", reason = "Violation of room guidelines")
                                                    .onSuccess { onToast("Banned @$handle"); onUpdated(); reload() }
                                                    .onFailure { onToast(it.message ?: "Failed") }
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (bans.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                        Text("No banned accounts.", color = p.inkMuted, fontSize = 13.5.sp)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f, fill = false)) {
                        items(bans, key = { it.optString("user_id") }) { b ->
                            val uid = b.optString("user_id")
                            val handle = b.optString("handle")
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgCard).padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("@$handle", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                    Text(b.optString("reason", "Banned"), color = p.inkMuted, fontSize = 12.sp)
                                }
                                Text(
                                    "Unban",
                                    color = p.brand,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            com.kruz.app.data.KruzSupabaseClient.manageSquareMember(uid, "unban")
                                                .onSuccess { onToast("Unbanned @$handle"); onUpdated(); reload() }
                                                .onFailure { onToast(it.message ?: "Failed") }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
