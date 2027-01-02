package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import com.kruz.app.data.KruzDeviceGallery
import com.kruz.app.ui.components.KruzChatLocationSheet
import com.kruz.app.ui.components.KruzChatPostPickerSheet
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzMediaViewerPayload
import com.kruz.app.ui.components.KruzVoicePlayer
import com.kruz.app.ui.components.KruzVoiceRecorder
import com.kruz.app.ui.components.LocalOpenInAppBrowser
import com.kruz.app.ui.components.LocalOpenMediaViewer
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.kruz.app.R
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.*
import com.kruz.app.ui.components.EntityFormResult
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.LocalUserAvatarUrl
import com.kruz.app.ui.components.LocalUserIsSquareAvatar
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzEntityEditorScreen
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzSwitch
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.KruzFontFamily
import com.kruz.app.ui.theme.LocalKruzPalette

@Composable
internal fun ChatHubRoomInfoView(
    openThread: ChatThreadItem?,
    activeServer: DiscordServerItem?,
    openChannel: DiscordChannelItem?,
    showRoomInfo: Boolean,
    mutedThreadIds: Set<String>,
    pinnedThreadIds: Set<String>,
    blockedThreadIds: Set<String>,
    snoozeMap: Map<String, String>,
    infoSearchOpen: Boolean,
    infoSearchQuery: String,
    showLeaveConfirm: Boolean,
    onClose: () -> Unit,
    onInfoSearchOpenChange: (Boolean) -> Unit,
    onInfoSearchQueryChange: (String) -> Unit,
    onMutedThreadIdsChange: (Set<String>) -> Unit,
    onPinnedThreadIdsChange: (Set<String>) -> Unit,
    onTogglePinThread: (String) -> Unit = {},
    onToggleJoinAlerts: (String, Boolean) -> Unit = { _, _ -> },
    onSetGroupSlowMode: (String, Int) -> Unit = { _, _ -> },
    pinnedChatsCount: Int = 0,
    maxPinnedChats: Int = 3,
    onBlockedThreadIdsChange: (Set<String>) -> Unit,
    onSnoozeMapChange: (Map<String, String>) -> Unit,
    onShowLeaveConfirmChange: (Boolean) -> Unit,
    onEditGroup: (ChatThreadItem?) -> Unit,
    onMarkUnread: (String) -> Unit,
    onDeleteThread: (String) -> Unit,
    onLeaveGroup: (String) -> Unit,
    onExitRoom: () -> Unit,
    onOpenProfile: (String) -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val clipboard = LocalClipboardManager.current
    if (openThread == null && (openChannel == null || activeServer == null)) return
    val roomKey = openThread?.id ?: openChannel?.id ?: return
    val roomTitle = openThread?.name ?: "#${openChannel?.name.orEmpty()}"
    val roomHandle = openThread?.peerHandle?.takeIf { it.isNotBlank() }
        ?: openThread?.let { if (it.type == "group") resolveThreadHandle(it.name) else "" }
        ?: openChannel?.name.orEmpty().lowercase()
    val isMuted = mutedThreadIds.contains(roomKey)
    val isPinned = openThread?.pinned ?: pinnedThreadIds.contains(roomKey)
    val isBlocked = blockedThreadIds.contains(roomKey)
    val snoozeLabel = snoozeMap[roomKey] ?: "Off"
    val messages = openThread?.messages ?: openChannel?.messages.orEmpty()
        val voiceCount = messages.count { it.isVoiceNote }
        val filteredHits = remember(infoSearchQuery, messages) {
            val q = infoSearchQuery.trim()
            if (q.isEmpty()) emptyList()
            else messages.filter { it.sender != "system" && it.text.contains(q, ignoreCase = true) }
        }
        var groupMembers by remember(roomKey) { mutableStateOf<List<GroupMemberRow>>(emptyList()) }
        var groupMembersLoading by remember(roomKey) { mutableStateOf(false) }
        var groupRoleTarget by remember(roomKey) { mutableStateOf<GroupMemberRow?>(null) }
        val groupScope = rememberCoroutineScope()
        LaunchedEffect(roomKey, showRoomInfo, openThread?.memberCount) {
            if (openThread?.type == "group" && KruzSupabaseClient.isSignedIn) {
                groupMembersLoading = true
                runCatching {
                    val arr = KruzSupabaseClient.listGroupMembers(openThread.id, 60)
                    val parsed = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val h = KruzSupabaseClient.optClean(o, "handle") ?: continue
                            val tier = KruzSupabaseClient.optClean(o, "account_tier") ?: "free"
                            val shape = KruzSupabaseClient.optClean(o, "avatar_shape") ?: "circle"
                            add(
                                GroupMemberRow(
                                    userId = o.optString("user_id"),
                                    handle = h,
                                    displayName = KruzSupabaseClient.optClean(o, "display_name") ?: h,
                                    avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                                    role = (KruzSupabaseClient.optClean(o, "role") ?: "member").lowercase(),
                                    isVerified = tier != "free" && tier.isNotBlank(),
                                    isOrg = shape == "square" || tier.startsWith("org_"),
                                    isGov = tier == "gov",
                                    affiliatedOrg = KruzSupabaseClient.optClean(o, "affiliated_org"),
                                    affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                                ),
                            )
                        }
                    }
                    groupMembers = parsed
                }
                groupMembersLoading = false
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.bgCanvas)
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable {
                            onClose()
                            onInfoSearchOpenChange(false)
                            onInfoSearchQueryChange("")
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(17.dp))
                }
                Text(
                    if (openThread != null) "Conversation info" else "Channel info",
                    color = p.inkPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Hero Identity Block
                item(key = "info-hero") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (openThread?.type == "group" && !openThread.bannerUrl.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle),
                            ) {
                                KruzMediaImage(resId = null, url = openThread.bannerUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                        if (openThread != null) {
                            KruzAvatar(
                                initials = openThread.initials,
                                colorHex = openThread.accentHex,
                                drawableRes = openThread.avatarRes,
                                avatarUrl = openThread.avatarUrl,
                                size = 76.dp,
                                isSquare = openThread.isSquareAvatar || openThread.type == "group",
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(p.bgSubtle),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.Hash, contentDescription = null, tint = p.brand, modifier = Modifier.size(34.dp))
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(top = 4.dp),
                        ) {
                            Text(
                                roomTitle,
                                color = p.inkPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                            )
                            if (openThread?.verified == true) VerifiedBadge(size = 15.dp, isOrg = openThread.isSquareAvatar, isGov = openThread.isGov)
                            if (!openThread?.affiliatedOrg.isNullOrBlank()) {
                                KruzAffiliateBadge(orgName = openThread!!.affiliatedOrg!!, avatarUrl = openThread.affiliatedOrgAvatarUrl, size = 15.dp)
                            }
                        }
                        Text(
                            when {
                                openThread?.type == "group" -> "${openThread.memberCount} ${if (openThread.memberCount == 1) "member" else "members"}" + if (openThread.isPublic) " · Public group" else " · Invite only"
                                openThread != null -> if (roomHandle.isNotBlank()) "@$roomHandle" else "Direct message"
                                else -> "${activeServer?.name.orEmpty()} · ${activeServer?.memberCount ?: 0} ${if ((activeServer?.memberCount ?: 0) == 1) "member" else "members"}"
                            },
                            color = p.inkMuted,
                            fontSize = 13.5.sp,
                        )
                        if (openThread?.type == "group" && openThread.description.isNotBlank()) {
                            Text(openThread.description, color = p.inkSecondary, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
                        }
                        if (openThread?.type == "group" && !openThread.inviteCode.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, CircleShape)
                                    .clickable {
                                        clipboard.setText(AnnotatedString(openThread.inviteCode!!))
                                        onToast("Invite code copied: ${openThread.inviteCode}")
                                    }
                                    .padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("Invite: ${openThread.inviteCode}", color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                                Icon(KruzIcons.LinkSimple, contentDescription = "Copy invite code", tint = p.inkSecondary, modifier = Modifier.size(13.dp))
                            }
                        }
                        if (openThread?.type == "group") {
                            val grpShareCtx = androidx.compose.ui.platform.LocalContext.current
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                Text(
                                    "Share",
                                    color = p.inkPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .clickable {
                                            com.kruz.app.util.KruzShareHelper.shareLink(
                                                grpShareCtx,
                                                "${openThread.name} on Kruz",
                                                openThread.description,
                                                com.kruz.app.util.KruzShareHelper.groupUrl(openThread.inviteCode ?: openThread.id),
                                            )
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                                if (openThread.isAdmin) {
                                    Text(
                                        if (openThread.isGlobalSquare) "Manage Square" else "Edit group",
                                        color = p.btnSolidInk,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.btnSolidBg)
                                            .clickable {
                                                onClose()
                                                onEditGroup(openThread)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                                if (!openThread.isGlobalSquare) {
                                    Text(
                                        "Leave group",
                                        color = p.crimson,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable { onShowLeaveConfirmChange(true) }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        } else if (openThread != null) {
                            Text(
                                if (openThread.online) "Active now" else "Direct message",
                                color = p.inkSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .padding(horizontal = 11.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                if (openThread?.type == "group" && openThread.rules.isNotEmpty()) {
                    item(key = "info-group-rules") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Group rules", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            openThread.rules.forEachIndexed { idx, r ->
                                Text("${idx + 1}. $r", color = p.inkSecondary, fontSize = 13.sp, lineHeight = 18.sp)
                            }
                        }
                    }
                }

                if (openThread?.type == "group") {
                    item(key = "info-group-members") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (openThread.isGlobalSquare) "Members" else "Members & roles",
                                    color = p.inkPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    "${if (groupMembers.isNotEmpty()) groupMembers.size else openThread.memberCount}",
                                    color = p.inkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (groupMembersLoading && groupMembers.isEmpty()) {
                                Text("Loading members…", color = p.inkMuted, fontSize = 12.5.sp)
                            } else if (groupMembers.isEmpty()) {
                                Text("No members loaded yet.", color = p.inkMuted, fontSize = 12.5.sp)
                            } else {
                                groupMembers.forEach { member ->
                                    val canManage = !openThread.isGlobalSquare &&
                                        openThread.isAdmin &&
                                        member.role != "owner" &&
                                        member.userId.isNotBlank() &&
                                        member.userId != KruzSupabaseClient.currentUserId
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onClose()
                                                onOpenProfile(member.handle)
                                            }
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        KruzAvatar(
                                            initials = member.displayName.take(2),
                                            colorHex = 0xFF2E323B,
                                            drawableRes = null,
                                            avatarUrl = member.avatarUrl,
                                            size = 36.dp,
                                            isSquare = member.isOrg,
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(member.displayName, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (member.isVerified) VerifiedBadge(size = 12.dp, isOrg = member.isOrg, isGov = member.isGov)
                                                if (!member.affiliatedOrg.isNullOrBlank()) {
                                                    KruzAffiliateBadge(orgName = member.affiliatedOrg, avatarUrl = member.affiliatedOrgAvatarUrl, size = 12.5.dp)
                                                }
                                            }
                                            Text("@${member.handle}", color = p.inkMuted, fontSize = 12.sp)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                                            if (!openThread.isGlobalSquare && member.role != "member" && member.role.isNotBlank()) {
                                                Text(
                                                    member.role.replaceFirstChar { it.uppercase() },
                                                    color = p.brand,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(p.brand.copy(alpha = 0.14f))
                                                        .let { m -> if (canManage) m.clickable { groupRoleTarget = member } else m }
                                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                                )
                                            }
                                            if (canManage) {
                                                Text(
                                                    "Role",
                                                    color = p.inkPrimary,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .background(p.bgCard)
                                                        .border(1.dp, p.borderHairline, CircleShape)
                                                        .clickable { groupRoleTarget = member }
                                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3-Tile Quick Action Row (Profile | Search | Mute)
                item(key = "info-actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.bgSubtle)
                                .clickable {
                                    if (openThread != null && openThread.type != "group" && roomHandle.isNotBlank()) {
                                        onClose()
                                        onOpenProfile(roomHandle)
                                    } else if (openThread != null && openThread.type == "group") {
                                        onToast("${openThread.name} · ${openThread.memberCount} ${if (openThread.memberCount == 1) "member" else "members"}")
                                    } else if (activeServer != null) {
                                        onToast("${activeServer.name} hub")
                                    } else {
                                        onToast("Profile unavailable")
                                    }
                                },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(if (openThread?.type == "group") KruzIcons.UsersThree else KruzIcons.User, contentDescription = "Profile", tint = p.inkPrimary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.height(5.dp))
                            Text(if (openThread != null && openThread.type != "group") "Profile" else if (openThread?.type == "group") "Group" else "Hub", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (infoSearchOpen) p.brand.copy(alpha = 0.14f) else p.bgSubtle)
                                .clickable { onInfoSearchOpenChange(!infoSearchOpen) },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                KruzIcons.MagnifyingGlassBold,
                                contentDescription = "Search",
                                tint = if (infoSearchOpen) p.brand else p.inkPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.height(5.dp))
                            Text("Search", color = if (infoSearchOpen) p.brand else p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(68.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (isMuted) p.brand.copy(alpha = 0.14f) else p.bgSubtle)
                                .clickable {
                                    onMutedThreadIdsChange(if (isMuted) mutedThreadIds - roomKey else mutedThreadIds + roomKey)
                                    onToast(if (isMuted) "Unmuted $roomTitle" else "Muted $roomTitle")
                                },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                KruzIcons.Bell,
                                contentDescription = "Mute",
                                tint = if (isMuted) p.brand else p.inkPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(if (isMuted) "Muted" else "Mute", color = if (isMuted) p.brand else p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Inline Search in Conversation Card
                if (infoSearchOpen) {
                    item(key = "info-search") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                                BasicTextField(
                                    value = infoSearchQuery,
                                    onValueChange = { onInfoSearchQueryChange(it) },
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                                    cursorBrush = SolidColor(p.brand),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        if (infoSearchQuery.isEmpty()) Text("Search in conversation...", color = p.inkMuted, fontSize = 13.5.sp)
                                        inner()
                                    },
                                )
                            }
                            if (infoSearchQuery.isNotBlank()) {
                                if (filteredHits.isEmpty()) {
                                    Text("No matching messages.", color = p.inkMuted, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 4.dp))
                                } else {
                                    filteredHits.forEach { hit ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(hit.text, color = p.inkPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 8.dp))
                                            Text(hit.time, color = p.inkMuted, fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Notifications & Organization Card
                item(key = "info-prefs") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(p.bgSubtle)
                            .padding(vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val nextIdx = (SNOOZE_CYCLE.indexOf(snoozeLabel) + 1) % SNOOZE_CYCLE.size
                                    val next = SNOOZE_CYCLE[nextIdx]
                                    onSnoozeMapChange(snoozeMap + (roomKey to next))
                                    onToast(if (next == "Off") "Notifications active" else "Snoozed for $next")
                                }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(KruzIcons.Clock, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                                Text("Snooze notifications", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                            }
                            Text(
                                snoozeLabel,
                                color = if (snoozeLabel == "Off") p.inkMuted else p.brand,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                        if (openThread?.type == "group" && !openThread.isGlobalSquare) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(KruzIcons.UsersThree, contentDescription = null, tint = if (openThread.notifyMemberJoins) p.brand else p.inkPrimary, modifier = Modifier.size(18.dp))
                                Column {
                                    Text("New member alerts", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                    Text("Notify when members join", color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                            KruzSwitch(
                                checked = openThread.notifyMemberJoins,
                                onCheckedChange = { checked -> onToggleJoinAlerts(openThread.id, checked) },
                            )
                        }
                        }
                        if (openThread?.isGlobalSquare != true) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(if (isPinned) KruzIcons.PushPinFill else KruzIcons.PushPin, contentDescription = null, tint = if (isPinned) p.brand else p.inkPrimary, modifier = Modifier.size(18.dp))
                                Column {
                                    Text("Pin conversation", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                    if (openThread != null) Text("$pinnedChatsCount/$maxPinnedChats pinned", color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                            KruzSwitch(
                                checked = isPinned,
                                onCheckedChange = { checked ->
                                    if (openThread != null) {
                                        onTogglePinThread(openThread.id)
                                    } else {
                                        onPinnedThreadIdsChange(if (checked) pinnedThreadIds + roomKey else pinnedThreadIds - roomKey)
                                        onToast(if (checked) "Conversation pinned" else "Unpinned")
                                    }
                                },
                            )
                        }
                        }
                        if (openThread != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onMarkUnread(openThread.id)
                                        onExitRoom()
                                        onToast("Marked as unread")
                                    }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(KruzIcons.ChatCircleDotsFill, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                                    Text("Mark as unread", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                                }
                                Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }

                // Admin Slow Mode Card (non-Square groups only; Square lives in Manage Square)
                if (openThread?.type == "group" && !openThread.isGlobalSquare && openThread.isAdmin) {
                    item(key = "info-group-slowmode") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text("Slow mode", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                    Text("Cooldown per member between messages (admins exempt)", color = p.inkMuted, fontSize = 11.5.sp)
                                }
                                Text(
                                    formatSlowModeLabel(openThread.slowModeSeconds),
                                    color = if (openThread.slowModeSeconds > 0) p.brand else p.inkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (openThread.slowModeSeconds > 0) p.brand.copy(alpha = 0.14f) else p.bgCard)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                listOf(0, 10, 15, 30, 60, 120, 300).forEach { sec ->
                                    val sel = openThread.slowModeSeconds == sec
                                    Text(
                                        formatSlowModeLabel(sec),
                                        color = if (sel) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (sel) p.btnSolidBg else p.bgCard)
                                            .clickable { onSetGroupSlowMode(openThread.id, sec) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Shared Media, Voice & Links Card
                item(key = "info-media") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(p.bgSubtle)
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Media, voice & links", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("$voiceCount", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (voiceCount == 0) {
                            Text("No shared media yet.", color = p.inkMuted, fontSize = 12.5.sp)
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(p.bgCard)
                                        .clickable { onToast("$voiceCount voice note(s)") },
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Icon(KruzIcons.MicrophoneFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                                    Text("$voiceCount", color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Encryption & Safety Card
                item(key = "info-safety") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(p.bgSubtle)
                            .padding(vertical = 4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(18.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("End-to-end encrypted", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    if (openThread != null) "Secured between you and ${openThread.name}" else "Protected with Kruz transport encryption",
                                    color = p.inkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        if (openThread != null && openThread.type != "group" && roomHandle.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToast("Report submitted for @$roomHandle") }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(KruzIcons.FlagFill, contentDescription = null, tint = p.crimson, modifier = Modifier.size(17.dp))
                                Text("Report @$roomHandle", color = p.crimson, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onBlockedThreadIdsChange(if (isBlocked) blockedThreadIds - roomKey else blockedThreadIds + roomKey)
                                        onToast(if (isBlocked) "Unblocked @$roomHandle" else "Blocked @$roomHandle")
                                    }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(KruzIcons.HandPalmFill, contentDescription = null, tint = p.crimson, modifier = Modifier.size(17.dp))
                                Text(
                                    if (isBlocked) "Unblock @$roomHandle" else "Block @$roomHandle",
                                    color = p.crimson,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                        if (openThread != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDeleteThread(openThread.id)
                                        onExitRoom()
                                        onToast("Conversation deleted")
                                    }
                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(KruzIcons.MinusBold, contentDescription = null, tint = p.crimson, modifier = Modifier.size(17.dp))
                                Text("Delete conversation", color = p.crimson, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            }
            }
            if (showLeaveConfirm && openThread != null) {
                KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = { onShowLeaveConfirmChange(false) }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Leave ${openThread.name}?", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text("You will stop receiving messages from this group unless you rejoin later.", color = p.inkMuted, fontSize = 13.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier.weight(1f).height(44.dp).clip(CircleShape).background(p.bgCard).clickable { onShowLeaveConfirmChange(false) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Cancel", color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Box(
                                modifier = Modifier.weight(1f).height(44.dp).clip(CircleShape).background(p.crimson).clickable {
                                    val id = openThread.id
                                    onShowLeaveConfirmChange(false)
                                    onClose()
                                    onExitRoom()
                                    onLeaveGroup(id)
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Leave", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                        }
                    }
                }
            }
        groupRoleTarget?.let { target ->
            val roleOptions = listOf(
                Triple("admin", "Admin", "Can edit group details and manage moderators"),
                Triple("mod", "Moderator", "Can edit group details and rules"),
                Triple("vip", "VIP", "Highlighted group member"),
                Triple("member", "Member", "Standard group member"),
                Triple("remove", "Remove from group", "Remove this user from $roomTitle"),
            )
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.6f,
                sheetBg = p.sheetBg,
                topCornerRadius = 24.dp,
                onDismiss = { groupRoleTarget = null },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp)
                        .padding(top = 6.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Manage @${target.handle}", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Current role: ${target.role.replaceFirstChar { it.uppercase() }}", color = p.inkMuted, fontSize = 12.5.sp)
                    Spacer(Modifier.height(4.dp))
                    roleOptions.forEach { (key, label, sub) ->
                        val isDestructive = key == "remove"
                        val isSelected = target.role == key
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) p.brand.copy(alpha = 0.14f) else p.bgSubtle)
                                .border(1.dp, if (isSelected) p.brand else p.borderHairline, RoundedCornerShape(14.dp))
                                .clickable {
                                    groupRoleTarget = null
                                    val convId = openThread?.id ?: return@clickable
                                    groupScope.launch {
                                        val res = KruzSupabaseClient.setGroupMemberRole(convId, target.userId, key)
                                        res.onSuccess {
                                            groupMembers = if (key == "remove") {
                                                groupMembers.filterNot { it.userId == target.userId }
                                            } else {
                                                groupMembers.map { if (it.userId == target.userId) it.copy(role = key) else it }
                                            }
                                            onToast(if (key == "remove") "Removed @${target.handle}" else "@${target.handle} is now $label")
                                        }.onFailure { err ->
                                            onToast(err.message ?: "Could not update role")
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(label, color = if (isDestructive) p.crimson else p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(sub, color = p.inkMuted, fontSize = 11.5.sp)
                            }
                            if (isSelected) {
                                Icon(KruzIcons.CheckBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        }
}

@Composable
internal fun ChatMessageActionAndCallOverlays(
    roomKey: String,
    roomTitle: String,
    isDmRoom: Boolean,
    openThread: ChatThreadItem?,
    activeServer: DiscordServerItem?,
    openChannel: DiscordChannelItem?,
    messages: List<ChatMessageItem>,
    currentUserName: String,
    currentUserTier: SubscriptionTier = SubscriptionTier.FREE,
    currentUserAffiliatedOrg: String? = null,
    currentUserAffiliatedOrgAvatarUrl: String? = null,
    actionMenuMsgId: String?,
    activeCallMode: String?,
    voiceMuted: Boolean,
    onDismissActionMenu: () -> Unit,
    onToggleReaction: (threadId: String, msgId: String, emoji: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit,
    onUnsendMessage: (threadId: String, msgId: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit,
    onEditingMsgChange: (ChatMessageItem?) -> Unit,
    onReplyTargetChange: (ReplyRef?) -> Unit,
    onDraftFieldChange: (androidx.compose.ui.text.input.TextFieldValue) -> Unit,
    onToggleVoiceMuted: () -> Unit,
    onEndCall: () -> Unit,
    onTogglePinMessage: (threadId: String, msgId: String) -> Unit = { _, _ -> },
    onOpenSeenBy: (ChatMessageItem) -> Unit = {},
    onRefreshChats: () -> Unit = {},
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val clipboard = LocalClipboardManager.current
    val modScope = rememberCoroutineScope()
            val menuMsg = actionMenuMsgId?.let { id -> messages.find { it.id == id && !it.unsent } }
            if (menuMsg != null) {
                val menuIsMine = menuMsg.sender == "me"
                val menuIsSticker = menuMsg.mediaType == "sticker" || menuMsg.attachment?.kind == "sticker"
                val menuAuthor = menuMsg.senderName ?: if (menuIsMine) currentUserName.ifBlank { "You" } else (openThread?.name ?: "Member")
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.52f))
                        .clickable { onDismissActionMenu() },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 420.dp)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .clickable(enabled = false) {},
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Emoji reaction pill
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.sheetBg)
                                .border(1.dp, p.borderStrong, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            QUICK_REACTIONS.forEach { emoji ->
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            onToggleReaction(roomKey, menuMsg.id, emoji, !isDmRoom, activeServer?.id, openChannel?.id)
                                            onDismissActionMenu()
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    com.kruz.app.ui.components.KruzAppleEmoji(emoji = emoji, size = 24.dp)
                                }
                            }
                        }

                        // Preview snippet
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (menuIsMine) p.brand else p.bgSubtle)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                menuMsg.text.ifBlank {
                                    if (menuIsSticker) menuMsg.attachment?.label?.ifBlank { "Sticker" } ?: "Sticker"
                                    else "Voice note (${menuMsg.voiceDuration ?: "0:18"})"
                                },
                                color = if (menuIsMine) Color.White else p.inkPrimary,
                                fontSize = 14.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        // Action list card
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.sheetBg)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                .padding(vertical = 4.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onEditingMsgChange(null)
                                        onReplyTargetChange(
                                            buildChatReplyRef(
                                                author = menuAuthor,
                                                text = chatReplyPreviewText(menuMsg),
                                                message = menuMsg,
                                                openThread = openThread,
                                                currentUserTier = currentUserTier,
                                                currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                                currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                            ),
                                        )
                                        onDismissActionMenu()
                                    }
                                    .padding(horizontal = 18.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Reply", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Icon(KruzIcons.ArrowBendUpLeftBold, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                            }
                            if (openThread != null && (!openThread.isGlobalSquare || openThread.isAdmin)) {
                                val isMsgPinned = openThread.pinnedMessageIds.contains(menuMsg.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (openThread.isGlobalSquare) {
                                                modScope.launch {
                                                    KruzSupabaseClient.squarePinMessage(menuMsg.id)
                                                        .onSuccess {
                                                            onToast(if (it.optBoolean("pinned")) "Message pinned in The Square" else "Message unpinned")
                                                            onRefreshChats()
                                                        }
                                                        .onFailure { onToast(it.message ?: "Could not update pin") }
                                                }
                                            } else {
                                                onTogglePinMessage(openThread.id, menuMsg.id)
                                            }
                                            onDismissActionMenu()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (isMsgPinned) "Unpin message" else "Pin message",
                                        color = p.inkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Icon(
                                        if (isMsgPinned) KruzIcons.PushPinFill else KruzIcons.PushPin,
                                        contentDescription = null,
                                        tint = if (isMsgPinned) p.brand else p.inkSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            if (openThread?.isGlobalSquare == true && openThread.isAdmin && !menuIsMine) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onDismissActionMenu()
                                            modScope.launch {
                                                KruzSupabaseClient.squareDeleteMessage(menuMsg.id)
                                                    .onSuccess { onToast("Message deleted"); onRefreshChats() }
                                                    .onFailure { onToast(it.message ?: "Could not delete message") }
                                            }
                                        }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Delete message (Mod)", color = p.crimson, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Icon(KruzIcons.XBold, contentDescription = null, tint = p.crimson, modifier = Modifier.size(16.dp))
                                }
                                if (!menuMsg.senderId.isNullOrBlank()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val sid = menuMsg.senderId
                                                onDismissActionMenu()
                                                modScope.launch {
                                                    KruzSupabaseClient.manageSquareMember(sid, "mute", 60)
                                                        .onSuccess { onToast("Timed out user for 1h"); onRefreshChats() }
                                                        .onFailure { onToast(it.message ?: "Could not time out") }
                                                }
                                            }
                                            .padding(horizontal = 18.dp, vertical = 13.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Timeout 1h", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                        Icon(KruzIcons.SpeakerSimpleSlash, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                val sid = menuMsg.senderId
                                                onDismissActionMenu()
                                                modScope.launch {
                                                    KruzSupabaseClient.manageSquareMember(sid, "ban", reason = "Violation of room guidelines")
                                                        .onSuccess { onToast("Removed & banned from The Square"); onRefreshChats() }
                                                        .onFailure { onToast(it.message ?: "Could not ban user") }
                                                }
                                            }
                                            .padding(horizontal = 18.dp, vertical = 13.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Remove & Ban", color = p.crimson, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                        Icon(KruzIcons.MinusBold, contentDescription = null, tint = p.crimson, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                            if (openThread?.type == "group" && menuIsMine) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onOpenSeenBy(menuMsg)
                                            onDismissActionMenu()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Message info · Seen by", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Icon(KruzIcons.ChecksBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (!menuMsg.isVoiceNote && !menuIsSticker) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            clipboard.setText(AnnotatedString(menuMsg.text))
                                            onToast("Copied message")
                                            onDismissActionMenu()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Copy text", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Icon(KruzIcons.LinkSimple, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (menuIsMine && !menuMsg.isVoiceNote && !menuIsSticker && (menuMsg.createdAtIso.isBlank() || com.kruz.app.util.isWithinKruzEditWindow(menuMsg.createdAtIso))) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onReplyTargetChange(null)
                                            onEditingMsgChange(menuMsg)
                                            onDraftFieldChange(com.kruz.app.ui.components.textFieldValueAtEnd(menuMsg.text))
                                            onDismissActionMenu()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Edit message", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Icon(KruzIcons.PencilSimpleLine, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (menuIsMine) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onUnsendMessage(roomKey, menuMsg.id, !isDmRoom, activeServer?.id, openChannel?.id)
                                            onDismissActionMenu()
                                        }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Unsend", color = p.crimson, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                    Icon(KruzIcons.MinusBold, contentDescription = null, tint = p.crimson, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            // Full-screen Voice / Video Call Overlay
            if (activeCallMode != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0A0A0E))
                        .clickable(enabled = false) {},
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(vertical = 48.dp, horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (openThread != null) {
                                KruzAvatar(openThread.initials, openThread.accentHex, openThread.avatarRes, avatarUrl = openThread.avatarUrl, size = 84.dp, isSquare = openThread.isSquareAvatar)
                            }
                            Text(roomTitle, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                            Text(if (activeCallMode == "video") "Video call · Connecting…" else "Voice call · Connected", color = Color(0xFF9CA3AF), fontSize = 14.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Box(
                                modifier = Modifier.size(54.dp).clip(CircleShape).background(if (voiceMuted) Color.White else Color(0xFF23232A)).clickable { onToggleVoiceMuted() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(if (voiceMuted) KruzIcons.MicrophoneSlashFill else KruzIcons.MicrophoneFill, contentDescription = "Mute", tint = if (voiceMuted) Color.Black else Color.White, modifier = Modifier.size(22.dp))
                            }
                            Box(
                                modifier = Modifier.size(54.dp).clip(CircleShape).background(p.crimson).clickable { onEndCall() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.PhoneDisconnectFill, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
}
