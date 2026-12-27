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

private val VOICE_BAR_HEIGHTS = listOf(8, 14, 20, 12, 17, 22, 10, 16, 19, 9, 15, 11)

private val SENDER_ACCENTS_DARK = listOf(Color(0xFFFF7E66), Color(0xFF60A5FA), Color(0xFF34D399), Color(0xFFF472B6), Color(0xFFF5B82E))
private val SENDER_ACCENTS_LIGHT = listOf(Color(0xFFD94426), Color(0xFF2563EB), Color(0xFF059669), Color(0xFFDB2777), Color(0xFFB45309))

private fun senderAccent(name: String, isDark: Boolean, fallback: Color): Color {
    if (name.isBlank()) return fallback
    val palette = if (isDark) SENDER_ACCENTS_DARK else SENDER_ACCENTS_LIGHT
    val idx = (name.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[idx]
}

private fun avatarForName(name: String): Int? = null

private fun resolveThreadHandle(name: String): String =
    name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "kruz_user" }

private val SNOOZE_CYCLE = listOf("Off", "1 hour", "8 hours", "24 hours")

private val QUICK_REACTIONS = listOf("❤️", "😂", "🔥", "😮", "😢", "👍")

private data class GroupMemberRow(
    val userId: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String?,
    val role: String,
    val isVerified: Boolean,
    val isOrg: Boolean,
    val isGov: Boolean,
    val affiliatedOrg: String?,
    val affiliatedOrgAvatarUrl: String?,
)

/**
 * Kruz Breathe Chat & Messaging UI — primarily Kruz's warm, rounded, card-based design language
 * with subtle Discord touches (hub pill switcher, collapsible #channels, reply quotes, reactions).
 */
private fun chatReplyPreviewText(m: ChatMessageItem): String = when {
    m.text.isNotBlank() -> m.text
    m.isVoiceNote || m.mediaType == "audio" -> "Voice note"
    m.mediaType == "video" -> "Video"
    m.mediaType == "image" -> "Photo"
    m.attachment?.kind == "location" -> m.attachment.label?.ifBlank { "Location" } ?: "Location"
    m.attachment?.kind == "post" -> "Shared post"
    else -> "Message"
}

@Composable
private fun ChatStagedMediaPreviewBar(
    mediaUri: android.net.Uri,
    isVideo: Boolean,
    onRemove: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bgSubtle)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            KruzMediaImage(
                resId = null,
                url = mediaUri.toString(),
                contentDescription = "Selected media",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (isVideo) {
                Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (isVideo) "Video ready" else "Photo ready",
                color = p.inkPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Text("Add a caption below or tap send", color = p.inkMuted, fontSize = 11.5.sp)
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(p.bgCard)
                .clickable(onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Icon(KruzIcons.XBold, contentDescription = "Remove media", tint = p.inkPrimary, modifier = Modifier.size(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatHubScreen(
    threads: List<ChatThreadItem>,
    servers: List<DiscordServerItem> = emptyList(),
    isLoading: Boolean = false,
    currentUserName: String = "You",
    currentUserHandle: String = "",
    initialThreadId: String? = null,
    initialScrollTop: Boolean = false,
    initialShowInfo: Boolean = false,
    initialActionMsgId: String? = null,
    initialGroupEditorMode: String? = null,
    initialShowJoinSheet: Boolean = false,
    onMarkRead: (String) -> Unit = {},
    onMarkUnread: (String) -> Unit = {},
    onDeleteThread: (String) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onToggleReaction: (threadId: String, msgId: String, emoji: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit = { _, _, _, _, _, _ -> },
    onEditMessage: (threadId: String, msgId: String, newText: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit = { _, _, _, _, _, _ -> },
    onUnsendMessage: (threadId: String, msgId: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit = { _, _, _, _, _ -> },
    onSendMessage: (String, String, ReplyRef?) -> Unit = { _, _, _ -> },
    onSendServerMessage: (String, String, String, ReplyRef?) -> Unit = { _, _, _, _ -> },
    feedPosts: List<PulsePostItem> = emptyList(),
    feedSquads: List<SquadThreadItem> = emptyList(),
    campus: String = "ALL",
    onSendAttachment: (
        threadId: String,
        text: String,
        mediaUrl: String?,
        mediaType: String?,
        isVoiceNote: Boolean,
        voiceDuration: String?,
        attachment: ChatAttachment?,
        isServer: Boolean,
        serverId: String?,
        channelId: String?,
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onOpenSharedPost: (postId: String, postKind: String) -> Unit = { _, _ -> },
    onSendMoneyInChat: (ChatThreadItem) -> Unit = {},
    onOpenWallet: () -> Unit = {},
    onJoinServer: (DiscordServerItem) -> Unit = {},
    onCreateGroup: (EntityFormResult) -> Unit = {},
    onUpdateGroup: (String, EntityFormResult) -> Unit = { _, _ -> },
    onJoinGroupByCode: (String) -> Unit = {},
    onJoinPublicGroup: (ChatThreadItem) -> Unit = {},
    onLeaveGroup: (String) -> Unit = {},
    onStartDmWithUser: (userId: String, name: String, handle: String, avatarUrl: String?) -> Unit = { _, _, _, _ -> },
    onStartDirectCall: (peerHandle: String, peerName: String, mode: String) -> Unit = { _, _, _ -> },
    onEditorOpenChange: (Boolean) -> Unit = {},
    onThreadOpenChange: (Boolean) -> Unit = {},
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val openMediaViewer = LocalOpenMediaViewer.current
    val selfAvatarUrl = LocalUserAvatarUrl.current
    val selfIsSquare = LocalUserIsSquareAvatar.current
    val openBrowser = LocalOpenInAppBrowser.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val voiceRecorder = remember { KruzVoiceRecorder(ctx) }
    val voicePlayer = remember { KruzVoicePlayer() }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recElapsedSec by remember { mutableIntStateOf(0) }
    var voiceProgress by remember { mutableFloatStateOf(0f) }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showPostPickerSheet by remember { mutableStateOf(false) }
    var isUploadingMedia by remember { mutableStateOf(false) }
    var hasLocPerm by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    var selectedServerId by remember { mutableStateOf("dm") }
    var openThreadId by remember(initialThreadId) { mutableStateOf(initialThreadId) }
    var openChannelId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(initialThreadId) {
        if (!initialThreadId.isNullOrBlank()) {
            openThreadId = initialThreadId
            onThreadOpenChange(true)
        }
    }
    LaunchedEffect(openThreadId, openChannelId) {
        onThreadOpenChange(openThreadId != null || openChannelId != null)
    }
    DisposableEffect(Unit) {
        onDispose { onThreadOpenChange(false) }
    }
    var actionMenuMsgId by remember(initialThreadId, initialActionMsgId) { mutableStateOf(initialActionMsgId) }
    var editingMsg by remember { mutableStateOf<ChatMessageItem?>(null) }
    var showRoomInfo by remember(initialThreadId, initialShowInfo) { mutableStateOf(initialShowInfo && initialThreadId != null) }
    var mutedThreadIds by remember { mutableStateOf(setOf<String>()) }
    var pinnedThreadIds by remember { mutableStateOf(setOf<String>()) }
    var blockedThreadIds by remember { mutableStateOf(setOf<String>()) }
    var snoozeMap by remember { mutableStateOf(mapOf<String, String>()) }
    var infoSearchOpen by remember { mutableStateOf(false) }
    var infoSearchQuery by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var dmFilter by remember { mutableStateOf("All") }
    var draftField by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val draft = draftField.text
    var replyTarget by remember { mutableStateOf<ReplyRef?>(null) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }
    var reactedMap by remember { mutableStateOf(mapOf<String, Boolean>()) }
    var showTextCh by remember { mutableStateOf(true) }
    var showVoiceCh by remember { mutableStateOf(true) }
    var activeCallMode by remember { mutableStateOf<String?>(null) }
    var showAttachStrip by remember { mutableStateOf(false) }
    var showEmojiStrip by remember { mutableStateOf(false) }
    var showJoinServer by remember(initialShowJoinSheet) { mutableStateOf(initialShowJoinSheet) }
    var showNewActionSheet by remember { mutableStateOf(false) }
    var showCreateGroup by remember(initialGroupEditorMode) { mutableStateOf(initialGroupEditorMode == "create") }
    var editingGroup by remember(initialGroupEditorMode) { mutableStateOf<ChatThreadItem?>(if (initialGroupEditorMode == "edit") threads.firstOrNull { it.type == "group" } else null) }
    val groupEditorOpen = showCreateGroup || editingGroup != null
    LaunchedEffect(groupEditorOpen) { onEditorOpenChange(groupEditorOpen) }
    DisposableEffect(Unit) { onDispose { onEditorOpenChange(false) } }
    var showLeaveConfirm by remember { mutableStateOf(false) }
    var inviteCodeDraft by remember { mutableStateOf("") }
    var discoverQuery by remember { mutableStateOf("") }
    var discoverGroups by remember { mutableStateOf<List<ChatThreadItem>>(emptyList()) }
    var dmSearchQuery by remember { mutableStateOf("") }
    var dmResults by remember { mutableStateOf<List<Pair<Triple<String, String, String>, String?>>>(emptyList()) }
    var voiceMuted by remember { mutableStateOf(false) }

    LaunchedEffect(showJoinServer, discoverQuery) {
        if (!showJoinServer || !KruzSupabaseClient.isSignedIn) return@LaunchedEffect
        val arr = KruzSupabaseClient.fetchPublicGroups(discoverQuery)
        val parsed = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (id.isBlank()) continue
                val title = KruzSupabaseClient.optClean(obj, "title") ?: "Group"
                val desc = KruzSupabaseClient.optClean(obj, "description").orEmpty()
                val rulesArr = obj.optJSONArray("rules")
                val parsedRules = buildList {
                    if (rulesArr != null) for (ri in 0 until rulesArr.length()) rulesArr.optString(ri).takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }?.let { add(it) }
                }
                add(
                    ChatThreadItem(
                        id = id,
                        type = "group",
                        name = title,
                        subtitle = desc.ifBlank { "Public group" },
                        initials = title.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "GC" },
                        accentHex = runCatching { android.graphics.Color.parseColor(KruzSupabaseClient.optClean(obj, "accent_color") ?: "#FF4F04").toLong() and 0xFFFFFFFFL }.getOrDefault(0xFFFF4F04),
                        avatarUrl = KruzSupabaseClient.optClean(obj, "avatar_url"),
                        bannerUrl = KruzSupabaseClient.optClean(obj, "banner_url"),
                        description = desc,
                        rules = parsedRules,
                        inviteCode = KruzSupabaseClient.optClean(obj, "invite_code"),
                        isPublic = obj.optBoolean("is_public", true),
                        memberCount = obj.optInt("members_count", 1),
                        encrypted = false,
                        unread = 0,
                        lastTime = "",
                    ),
                )
            }
        }
        discoverGroups = parsed
    }

    LaunchedEffect(showNewActionSheet, dmSearchQuery) {
        if (!showNewActionSheet || !KruzSupabaseClient.isSignedIn) return@LaunchedEffect
        val arr = KruzSupabaseClient.searchProfiles(dmSearchQuery, limit = 12)
        val out = buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val uid = o.optString("id")
                if (uid.isBlank() || uid == KruzSupabaseClient.currentUserId) continue
                val dName = KruzSupabaseClient.optClean(o, "display_name") ?: o.optString("handle")
                val dHandle = KruzSupabaseClient.optClean(o, "handle").orEmpty()
                val avUrl = KruzSupabaseClient.optClean(o, "avatar_url")
                add(Triple(uid, dName, dHandle) to avUrl)
            }
        }
        dmResults = out
    }

    BackHandler(enabled = activeCallMode != null || showCreateGroup || editingGroup != null || showNewActionSheet || showRoomInfo || openThreadId != null || openChannelId != null || showJoinServer) {
        when {
            activeCallMode != null -> activeCallMode = null
            showCreateGroup -> showCreateGroup = false
            editingGroup != null -> editingGroup = null
            showNewActionSheet -> showNewActionSheet = false
            showRoomInfo -> {
                showRoomInfo = false
                infoSearchOpen = false
                infoSearchQuery = ""
            }
            showJoinServer -> showJoinServer = false
            else -> {
                openThreadId = null
                openChannelId = null
                replyTarget = null
                onThreadOpenChange(false)
            }
        }
    }

    if (showCreateGroup || editingGroup != null) {
        val editing = editingGroup
        KruzEntityEditorScreen(
            modeTitle = if (editing != null) "Edit group" else "New group chat",
            ctaLabel = if (editing != null) "Save" else "Create",
            isCommunity = false,
            isEdit = editing != null,
            initialName = editing?.name ?: "",
            initialDescription = editing?.description ?: "",
            initialRules = editing?.rules ?: emptyList(),
            initialAvatarUrl = editing?.avatarUrl,
            initialBannerUrl = editing?.bannerUrl,
            initialToggleValue = editing?.isPublic ?: true,
            toggleLabel = "Public group",
            toggleSubtitle = "Anyone can discover and join from Join",
            onCancel = {
                showCreateGroup = false
                editingGroup = null
            },
            onSubmit = { res ->
                if (editing != null) {
                    onUpdateGroup(editing.id, res)
                    editingGroup = null
                } else {
                    onCreateGroup(res)
                    showCreateGroup = false
                }
            },
        )
        return
    }

    val openThread = threads.find { it.id == openThreadId }
    val activeServer = servers.find { it.id == selectedServerId }
    val openChannel = activeServer?.channels?.find { it.id == openChannelId }

    fun setRoom(dmId: String?, chId: String?) {
        openThreadId = dmId
        openChannelId = chId
        showRoomInfo = false
        infoSearchOpen = false
        infoSearchQuery = ""
        replyTarget = null
        showAttachStrip = false
        showEmojiStrip = false
        onThreadOpenChange(dmId != null || chId != null)
    }

    // ─── X-STYLE CONVERSATION / CHANNEL INFO PAGE ──────────────────────────────
    if (showRoomInfo && (openThread != null || (activeServer != null && openChannel != null))) {
        val roomKey = openThread?.id ?: openChannel!!.id
        val roomTitle = openThread?.name ?: "#${openChannel!!.name}"
        val roomHandle = openThread?.peerHandle?.takeIf { it.isNotBlank() }
            ?: openThread?.let { if (it.type == "group") resolveThreadHandle(it.name) else "" }
            ?: openChannel!!.name.lowercase()
        val isMuted = mutedThreadIds.contains(roomKey)
        val isPinned = pinnedThreadIds.contains(roomKey)
        val isBlocked = blockedThreadIds.contains(roomKey)
        val snoozeLabel = snoozeMap[roomKey] ?: "Off"
        val messages = openThread?.messages ?: openChannel!!.messages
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
                            showRoomInfo = false
                            infoSearchOpen = false
                            infoSearchQuery = ""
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
                            if (!openThread?.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = openThread!!.affiliatedOrg!!, avatarUrl = openThread.affiliatedOrgAvatarUrl, size = 14.dp)
                            if (!openThread?.affiliatedOrg.isNullOrBlank()) {
                                KruzAffiliateBadge(orgName = openThread!!.affiliatedOrg!!, avatarUrl = openThread.affiliatedOrgAvatarUrl, size = 15.dp)
                            }
                        }
                        Text(
                            when {
                                openThread?.type == "group" -> "${openThread.memberCount} ${if (openThread.memberCount == 1) "member" else "members"}" + if (openThread.isPublic) " · Public group" else " · Invite only"
                                openThread != null -> if (roomHandle.isNotBlank()) "@$roomHandle" else "Direct message"
                                else -> "${activeServer!!.name} · ${activeServer.memberCount} ${if (activeServer.memberCount == 1) "member" else "members"}"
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
                                        "Edit group",
                                        color = p.btnSolidInk,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.btnSolidBg)
                                            .clickable {
                                                showRoomInfo = false
                                                editingGroup = openThread
                                            }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                                Text(
                                    "Leave group",
                                    color = p.crimson,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .clickable { showLeaveConfirm = true }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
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
                                Text("Members & roles", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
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
                                    val canManage = openThread.isAdmin &&
                                        member.role != "owner" &&
                                        member.userId.isNotBlank() &&
                                        member.userId != KruzSupabaseClient.currentUserId
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                showRoomInfo = false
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
                                            if (member.role != "member" && member.role.isNotBlank()) {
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
                                        showRoomInfo = false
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
                                .clickable { infoSearchOpen = !infoSearchOpen },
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
                                    mutedThreadIds = if (isMuted) mutedThreadIds - roomKey else mutedThreadIds + roomKey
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
                                    onValueChange = { infoSearchQuery = it },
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
                                    snoozeMap = snoozeMap + (roomKey to next)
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
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(KruzIcons.BookmarkSimple, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                                Text("Pin conversation", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                            }
                            KruzSwitch(
                                checked = isPinned,
                                onCheckedChange = { checked ->
                                    pinnedThreadIds = if (checked) pinnedThreadIds + roomKey else pinnedThreadIds - roomKey
                                    onToast(if (checked) "Conversation pinned" else "Unpinned")
                                },
                            )
                        }
                        if (openThread != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onMarkUnread(openThread.id)
                                        setRoom(null, null)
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
                                        blockedThreadIds = if (isBlocked) blockedThreadIds - roomKey else blockedThreadIds + roomKey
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
                                        setRoom(null, null)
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
            if (showLeaveConfirm && openThread != null) {
                KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = { showLeaveConfirm = false }) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("Leave ${openThread.name}?", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text("You will stop receiving messages from this group unless you rejoin later.", color = p.inkMuted, fontSize = 13.5.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier.weight(1f).height(44.dp).clip(CircleShape).background(p.bgCard).clickable { showLeaveConfirm = false },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Cancel", color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            }
                            Box(
                                modifier = Modifier.weight(1f).height(44.dp).clip(CircleShape).background(p.crimson).clickable {
                                    val id = openThread.id
                                    showLeaveConfirm = false
                                    showRoomInfo = false
                                    setRoom(null, null)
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99000000))
                    .clickable { groupRoleTarget = null },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                        .background(p.sheetBg)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                        .navigationBarsPadding()
                        .clickable(enabled = false) {}
                        .padding(horizontal = 18.dp, vertical = 18.dp),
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
        return
    }

    // ─── FULL-SCREEN KRUZ MESSAGE ROOM ──────────────────────────────────────────
    if (openThread != null || (activeServer != null && openChannel != null)) {
        val isDmRoom = openThread != null
        val roomTitle = openThread?.name ?: "#${openChannel!!.name}"
        val roomSub = when {
            openThread != null && openThread.online -> "Active now"
            openThread != null && openThread.encrypted -> "End-to-end encrypted"
            openThread != null -> "${openThread.memberCount} online"
            else -> openChannel!!.topic
        }
        val messages = openThread?.messages ?: openChannel!!.messages
        val roomKey = openThread?.id ?: openChannel!!.id
        val listState = rememberLazyListState()
        val roomScope = rememberCoroutineScope()
        var stagedMediaUri by remember(roomKey) { mutableStateOf<android.net.Uri?>(null) }
        var stagedMediaIsVideo by remember(roomKey) { mutableStateOf(false) }

        val photoAttachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            stagedMediaUri = uri
            stagedMediaIsVideo = false
            showAttachStrip = false
        }
        val videoAttachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            stagedMediaUri = uri
            stagedMediaIsVideo = true
            showAttachStrip = false
        }
        val micAttachLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && !isRecordingVoice) {
                if (voiceRecorder.start()) isRecordingVoice = true else onToast("Could not access microphone")
            } else if (!granted) {
                onToast("Microphone permission required")
            }
        }
        val locPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasLocPerm = granted
        }

        DisposableEffect(roomKey) {
            onDispose {
                voiceRecorder.cancel()
                voicePlayer.stop()
                isRecordingVoice = false
                playingVoiceId = null
            }
        }
        LaunchedEffect(isRecordingVoice) {
            if (!isRecordingVoice) {
                recElapsedSec = 0
                return@LaunchedEffect
            }
            while (isRecordingVoice) {
                recElapsedSec = voiceRecorder.elapsedSec()
                kotlinx.coroutines.delay(400)
            }
        }
        LaunchedEffect(playingVoiceId) {
            if (playingVoiceId == null) {
                voiceProgress = 0f
                return@LaunchedEffect
            }
            while (playingVoiceId != null) {
                voiceProgress = voicePlayer.progress()
                kotlinx.coroutines.delay(150)
            }
        }
        val totalItems = messages.size + 2
        val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
        var prevMsgCount by remember(roomKey) { mutableIntStateOf(messages.size) }

        val showScrollToBottom by remember(totalItems, initialScrollTop) {
            derivedStateOf {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()
                if (last == null) {
                    initialScrollTop
                } else {
                    last.index < info.totalItemsCount - 1 ||
                        (last.offset + last.size) > info.viewportEndOffset + 24
                }
            }
        }

        LaunchedEffect(roomKey) {
            if (!initialScrollTop && totalItems > 0) {
                listState.scrollToItem(totalItems - 1)
            }
        }
        LaunchedEffect(roomKey, messages.size) {
            if (messages.size > prevMsgCount && totalItems > 0) {
                listState.animateScrollToItem(totalItems - 1)
            }
            prevMsgCount = messages.size
        }
        LaunchedEffect(imeBottomPx) {
            if (imeBottomPx > 0 && !showScrollToBottom && totalItems > 0) {
                listState.animateScrollToItem(totalItems - 1)
            }
        }

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.bgCanvas)
                    .kruzImeNavPadding(),
            ) {
                // Borderless Kruz Room Header + subtle 16dp downward fade
                Box(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable { setRoom(null, null) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(17.dp))
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { showRoomInfo = true }
                                    .padding(vertical = 4.dp),
                            ) {
                                if (openThread != null) {
                                    Box {
                                        KruzAvatar(
                                            initials = openThread.initials,
                                            colorHex = openThread.accentHex,
                                            drawableRes = openThread.avatarRes,
                                            avatarUrl = openThread.avatarUrl,
                                            size = 36.dp,
                                            isSquare = openThread.isSquareAvatar,
                                        )
                                        if (openThread.online) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(11.dp)
                                                    .clip(CircleShape)
                                                    .background(p.emerald)
                                                    .border(2.dp, p.bgCanvas, CircleShape),
                                            )
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.bgCard),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.Hash, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            roomTitle,
                                            color = p.inkPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (openThread?.verified == true) VerifiedBadge(size = 13.dp, isOrg = openThread.isSquareAvatar, isGov = openThread.isGov)
                                        if (!openThread?.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = openThread!!.affiliatedOrg!!, avatarUrl = openThread.affiliatedOrgAvatarUrl, size = 13.dp)
                                        if (!openThread?.affiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = openThread!!.affiliatedOrg!!, avatarUrl = openThread.affiliatedOrgAvatarUrl, size = 13.5.dp)
                                        }
                                    }
                                    Text(
                                        roomSub,
                                        color = p.inkMuted,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable {
                                        val handle = openThread?.peerHandle?.trim()?.removePrefix("@").orEmpty()
                                        if (openThread?.type == "dm" && handle.isNotBlank()) {
                                            onStartDirectCall(handle, openThread?.name ?: handle, "voice")
                                        } else {
                                            activeCallMode = "audio"
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.Phone, contentDescription = "Voice call", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable {
                                        val handle = openThread?.peerHandle?.trim()?.removePrefix("@").orEmpty()
                                        if (openThread?.type == "dm" && handle.isNotBlank()) {
                                            onStartDirectCall(handle, openThread?.name ?: handle, "video")
                                        } else {
                                            activeCallMode = "video"
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.VideoCamera, contentDescription = "Video call", tint = p.inkPrimary, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().background(p.bgCanvas),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 22.dp, start = 14.dp, end = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Centered Kruz Room Intro Card (tappable to open Conversation Info)
                        item(key = "intro") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable { showRoomInfo = true }
                                    .padding(top = 12.dp, bottom = 14.dp, start = 12.dp, end = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (openThread != null) {
                                    KruzAvatar(
                                        initials = openThread.initials,
                                        colorHex = openThread.accentHex,
                                        drawableRes = openThread.avatarRes,
                                        avatarUrl = openThread.avatarUrl,
                                        size = 56.dp,
                                        isSquare = openThread.isSquareAvatar,
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(p.bgSubtle),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.Hash, contentDescription = null, tint = p.brand, modifier = Modifier.size(26.dp))
                                    }
                                }
                                Text(
                                    roomTitle,
                                    color = p.inkPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 19.sp,
                                    letterSpacing = (-0.4).sp,
                                )
                                Text(
                                    if (openThread != null) "Private conversation with ${openThread.name}" else openChannel!!.topic,
                                    color = p.inkMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Row(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(CircleShape)
                                        .background(p.bgSubtle)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(11.dp))
                                    Text("Encrypted · Kruz", color = p.inkSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        // Today Pill Divider
                        item(key = "today") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    "Today",
                                    color = p.inkMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgSubtle)
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                )
                            }
                        }

                        items(messages.size, key = { messages[it].id }) { idx ->
                            val m = messages[idx]
                            val prev = if (idx > 0) messages[idx - 1] else null
                            val next = if (idx < messages.lastIndex) messages[idx + 1] else null

                            if (m.sender == "system") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        m.text,
                                        color = p.inkSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        lineHeight = 15.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .widthIn(max = 280.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(p.bgCard.copy(alpha = 0.8f))
                                            .border(0.5.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    )
                                }
                                return@items
                            }

                            val isMine = m.sender == "me"
                            val fallbackSelf = currentUserName.ifBlank { "You" }
                            val authorName = m.senderName ?: if (isMine) fallbackSelf else (openThread?.name ?: "Member")
                            val prevAuthor = prev?.takeIf { it.sender != "system" }?.let {
                                it.senderName ?: if (it.sender == "me") fallbackSelf else (openThread?.name ?: "Member")
                            }
                            val nextAuthor = next?.takeIf { it.sender != "system" }?.let {
                                it.senderName ?: if (it.sender == "me") fallbackSelf else (openThread?.name ?: "Member")
                            }
                            val groupedWithPrev = prevAuthor == authorName && m.replyTo == null
                            val showAvatar = !isMine && (nextAuthor != authorName || !isDmRoom)

                            val baseReactions = if (m.discordReactions.isNotEmpty()) {
                                m.discordReactions
                            } else {
                                m.reactions.map { ChatReactionItem(it, 1, true) }
                            }
                            val isPlaying = playingVoiceId == m.id
                            val isLastOutgoing = isMine && messages.lastOrNull { it.sender == "me" && !it.unsent }?.id == m.id
                            val densityLocal = LocalDensity.current
                            val maxSwipePx = with(densityLocal) { 64.dp.toPx() }
                            val triggerSwipePx = with(densityLocal) { 42.dp.toPx() }
                            val swipeX = remember(m.id) { Animatable(0f) }
                            var triggeredHaptic by remember(m.id) { mutableStateOf(false) }

                            if (m.unsent) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                ) {
                                    Text(
                                        if (isMine) "You unsent a message" else "Message unsent",
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                        fontStyle = FontStyle.Italic,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .border(1.dp, p.borderHairline, CircleShape)
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    )
                                }
                                return@items
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pointerInput(m.id) {
                                        detectHorizontalDragGestures(
                                            onDragEnd = {
                                                val shouldReply = swipeX.value >= triggerSwipePx
                                                triggeredHaptic = false
                                                roomScope.launch {
                                                    swipeX.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                                                }
                                                if (shouldReply) {
                                                    editingMsg = null
                                                replyTarget = ReplyRef(authorName, chatReplyPreviewText(m))
                                                }
                                            },
                                            onDragCancel = {
                                                triggeredHaptic = false
                                                roomScope.launch { swipeX.animateTo(0f, spring()) }
                                            },
                                            onHorizontalDrag = { change, dragAmount ->
                                                val next = (swipeX.value + dragAmount).coerceIn(0f, maxSwipePx)
                                                if (swipeX.value > 0f || dragAmount > 1f) {
                                                    change.consume()
                                                    roomScope.launch { swipeX.snapTo(next) }
                                                    if (next >= triggerSwipePx && !triggeredHaptic) {
                                                        triggeredHaptic = true
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    }
                                                }
                                            },
                                        )
                                    },
                            ) {
                                // Left-side swipe-right-to-reply glyph
                                if (swipeX.value > 6f) {
                                    val prog = (swipeX.value / triggerSwipePx).coerceIn(0f, 1f)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .padding(start = 6.dp)
                                            .size((26 + 4 * prog).dp)
                                            .clip(CircleShape)
                                            .background(p.bgSubtle),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            KruzIcons.ArrowBendUpLeftBold,
                                            contentDescription = "Reply",
                                            tint = if (prog >= 1f) p.brand else p.inkMuted,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }

                                Box(modifier = Modifier.fillMaxWidth().offset { IntOffset(swipeX.value.roundToInt(), 0) }) {
                            if (isDmRoom) {
                                // ── KRUZ ASYMMETRIC DM BUBBLES (Coral outgoing / Tonal incoming) ──
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (groupedWithPrev) 0.dp else 6.dp),
                                    horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                    verticalAlignment = Alignment.Bottom,
                                ) {
                                    if (!isMine) {
                                        if (showAvatar) {
                                            KruzAvatar(
                                                initials = authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2),
                                                colorHex = 0xFF2E323B,
                                                drawableRes = if (isDmRoom) openThread?.avatarRes else avatarForName(authorName),
                                                avatarUrl = if (isDmRoom) openThread?.avatarUrl else null,
                                                size = 28.dp,
                                            )
                                        } else {
                                            Spacer(Modifier.width(28.dp))
                                        }
                                        Spacer(Modifier.width(8.dp))
                                    }

                                    Column(
                                        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                                        modifier = Modifier.widthIn(max = 276.dp),
                                    ) {
                                        val sr = m.storyReply
                                        val isLegacyStory = sr == null && m.text.startsWith("Story reply:", ignoreCase = true)
                                        val displayBody = if (sr != null || isLegacyStory) {
                                            m.text.replaceFirst(Regex("^story reply:\\s*", RegexOption.IGNORE_CASE), "").trim().ifBlank { m.text }
                                        } else m.text
                                        if (sr != null || isLegacyStory) {
                                            Text(
                                                when {
                                                    isMine && !sr?.authorName.isNullOrBlank() -> "You replied to ${sr!!.authorName.substringBefore(" ")}'s story"
                                                    isMine -> "You replied to a story"
                                                    else -> "Replied to your story"
                                                },
                                                color = p.inkMuted,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(bottom = 3.dp),
                                            )
                                            if (sr != null) {
                                                Row(
                                                    modifier = Modifier.padding(bottom = 4.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    if (!isMine) {
                                                        Box(Modifier.width(2.5.dp).height(148.dp).clip(CircleShape).background(p.borderStrong))
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .width(96.dp)
                                                            .height(148.dp)
                                                            .clip(RoundedCornerShape(14.dp))
                                                            .background(
                                                                androidx.compose.ui.graphics.Brush.linearGradient(
                                                                    listOf(Color(sr.bgHexStart), Color(sr.bgHexEnd)),
                                                                ),
                                                            )
                                                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                                            .clickable(enabled = !sr.mediaUrl.isNullOrBlank()) {
                                                                sr.mediaUrl?.let { mUrl ->
                                                                    openMediaViewer(
                                                                        KruzMediaViewerPayload(
                                                                            items = listOf(PostMediaItem(url = mUrl, isVideo = sr.slideType == "video")),
                                                                            authorName = sr.authorName.ifBlank { authorName },
                                                                            authorHandle = sr.authorHandle,
                                                                            caption = sr.textOverlay.ifBlank { sr.caption },
                                                                            isChatMedia = true,
                                                                        ),
                                                                    )
                                                                }
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (!sr.mediaUrl.isNullOrBlank()) {
                                                            com.kruz.app.ui.components.KruzMediaImage(
                                                                resId = null,
                                                                url = sr.mediaUrl,
                                                                contentDescription = "Story preview",
                                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                                modifier = Modifier.fillMaxSize(),
                                                            )
                                                            if (sr.slideType == "video") {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(30.dp)
                                                                        .clip(CircleShape)
                                                                        .background(Color(0x88000000)),
                                                                    contentAlignment = Alignment.Center,
                                                                ) {
                                                                    Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                                                }
                                                            }
                                                        } else {
                                                            Text(
                                                                sr.textOverlay.ifBlank { sr.caption.ifBlank { "Story" } },
                                                                color = Color.White,
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                maxLines = 4,
                                                                overflow = TextOverflow.Ellipsis,
                                                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                                                modifier = Modifier.padding(8.dp),
                                                            )
                                                        }
                                                    }
                                                    if (isMine) {
                                                        Box(Modifier.width(2.5.dp).height(148.dp).clip(CircleShape).background(p.borderStrong))
                                                    }
                                                }
                                            }
                                        }
                                        val bubbleShape = if (isMine) {
                                            RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 6.dp)
                                        } else {
                                            RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 18.dp)
                                        }
                                        val bubbleBg = if (isMine) p.brand else p.bgSubtle
                                        val textInk = if (isMine) Color.White else p.inkPrimary
                                        val subtleInk = if (isMine) Color.White.copy(alpha = 0.78f) else p.inkMuted

                                        Column(
                                            modifier = Modifier
                                                .clip(bubbleShape)
                                                .background(bubbleBg)
                                                .combinedClickable(
                                                    onClick = {
                                                        if (m.isVoiceNote) playingVoiceId = if (isPlaying) null else m.id
                                                        else {
                                                            editingMsg = null
                                                            replyTarget = ReplyRef(authorName, displayBody)
                                                        }
                                                    },
                                                    onLongClick = {
                                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        actionMenuMsgId = m.id
                                                    },
                                                )
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            if (m.replyTo != null) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(if (isMine) Color.Black.copy(alpha = 0.18f) else p.bgCard)
                                                        .padding(horizontal = 9.dp, vertical = 6.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Box(Modifier.width(2.5.dp).height(26.dp).clip(CircleShape).background(if (isMine) Color.White else p.brand))
                                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                        Text(m.replyTo.author, color = if (isMine) Color.White else p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(m.replyTo.text, color = subtleInk, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                            if (m.isVoiceNote) {
                                                val realProgress = if (isPlaying) voiceProgress else 0f
                                                val activeBars = if (isPlaying) (VOICE_BAR_HEIGHTS.size * realProgress).roundToInt().coerceIn(1, VOICE_BAR_HEIGHTS.size) else 0
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    modifier = Modifier.clickable {
                                                        if (isPlaying) {
                                                            voicePlayer.stop()
                                                            playingVoiceId = null
                                                        } else if (!m.mediaUrl.isNullOrBlank()) {
                                                            playingVoiceId = m.id
                                                            voicePlayer.play(m.id, m.mediaUrl) { playingVoiceId = null }
                                                        } else {
                                                            onToast("Audio unavailable")
                                                        }
                                                    },
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(30.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isMine) Color.White else p.btnSolidBg),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(
                                                            if (isPlaying) KruzIcons.PauseFill else KruzIcons.PlayFill,
                                                            contentDescription = "Play voice note",
                                                            tint = if (isMine) p.brand else p.btnSolidInk,
                                                            modifier = Modifier.size(13.dp),
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                                                    ) {
                                                        VOICE_BAR_HEIGHTS.forEachIndexed { bi, bh ->
                                                            val barColor = if (isMine) {
                                                                if (bi < activeBars) Color.White else Color.White.copy(alpha = 0.42f)
                                                            } else {
                                                                if (bi < activeBars) p.brand else p.inkMuted.copy(alpha = 0.45f)
                                                            }
                                                            Box(
                                                                modifier = Modifier
                                                                    .width(2.5.dp)
                                                                    .height(bh.dp)
                                                                    .clip(CircleShape)
                                                                    .background(barColor),
                                                            )
                                                        }
                                                    }
                                                    Text(m.voiceDuration ?: "0:05", color = subtleInk, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            } else if (m.mediaType == "image" && !m.mediaUrl.isNullOrBlank()) {
                                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    KruzMediaImage(
                                                        resId = null,
                                                        url = m.mediaUrl,
                                                        contentDescription = "Photo",
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier
                                                            .width(220.dp)
                                                            .heightIn(min = 120.dp, max = 260.dp)
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .clickable {
                                                                openMediaViewer(
                                                                    KruzMediaViewerPayload(
                                                                        items = listOf(PostMediaItem(url = m.mediaUrl, isVideo = false)),
                                                                        authorName = authorName,
                                                                        authorAvatarUrl = if (isMine) selfAvatarUrl else openThread?.avatarUrl,
                                                                        authorIsSquare = if (isMine) selfIsSquare else (openThread?.isSquareAvatar == true),
                                                                        authorVerified = if (isMine) false else (openThread?.verified == true),
                                                                        authorIsOrg = if (isMine) selfIsSquare else (openThread?.isSquareAvatar == true),
                                                                        authorAffiliatedOrg = if (isMine) null else openThread?.affiliatedOrg,
                                                                        caption = m.text,
                                                                        isChatMedia = true,
                                                                    ),
                                                                )
                                                            },
                                                    )
                                                    if (displayBody.isNotBlank()) {
                                                        Text(displayBody, color = textInk, fontSize = 14.sp, lineHeight = 19.sp)
                                                    }
                                                }
                                            } else if (m.mediaType == "video" && !m.mediaUrl.isNullOrBlank()) {
                                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(220.dp)
                                                            .height(168.dp)
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(Color.Black)
                                                            .clickable {
                                                                openMediaViewer(
                                                                    KruzMediaViewerPayload(
                                                                        items = listOf(
                                                                            PostMediaItem(
                                                                                url = m.mediaUrl,
                                                                                thumbnailUrl = m.attachment?.thumbnailUrl,
                                                                                isVideo = true,
                                                                                durationLabel = m.attachment?.durationLabel.orEmpty(),
                                                                            ),
                                                                        ),
                                                                        authorName = authorName,
                                                                        authorAvatarUrl = if (isMine) selfAvatarUrl else openThread?.avatarUrl,
                                                                        authorIsSquare = if (isMine) selfIsSquare else (openThread?.isSquareAvatar == true),
                                                                        authorVerified = if (isMine) false else (openThread?.verified == true),
                                                                        authorIsOrg = if (isMine) selfIsSquare else (openThread?.isSquareAvatar == true),
                                                                        authorAffiliatedOrg = if (isMine) null else openThread?.affiliatedOrg,
                                                                        caption = m.text,
                                                                        isChatMedia = true,
                                                                    ),
                                                                )
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        KruzMediaImage(
                                                            resId = null,
                                                            url = m.attachment?.thumbnailUrl ?: m.mediaUrl,
                                                            contentDescription = "Video",
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                        Box(
                                                            modifier = Modifier
                                                                .size(44.dp)
                                                                .clip(CircleShape)
                                                                .background(Color(0xA6000000)),
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            Icon(KruzIcons.PlayFill, contentDescription = "Play video", tint = Color.White, modifier = Modifier.size(20.dp))
                                                        }
                                                        if (!m.attachment?.durationLabel.isNullOrBlank()) {
                                                            Text(
                                                                m.attachment!!.durationLabel!!,
                                                                color = Color.White,
                                                                fontSize = 10.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomStart)
                                                                    .padding(6.dp)
                                                                    .clip(RoundedCornerShape(6.dp))
                                                                    .background(Color(0xCC000000))
                                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                            )
                                                        }
                                                    }
                                                    if (displayBody.isNotBlank()) {
                                                        Text(displayBody, color = textInk, fontSize = 14.sp, lineHeight = 19.sp)
                                                    }
                                                }
                                            } else if (m.attachment?.kind == "location") {
                                                val loc = m.attachment
                                                Row(
                                                    modifier = Modifier
                                                        .widthIn(min = 190.dp, max = 240.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (isMine) Color.Black.copy(alpha = 0.2f) else p.bgCard)
                                                        .clickable {
                                                            val mapUrl = if (loc.lat != null && loc.lng != null) {
                                                                "https://maps.google.com/?q=${loc.lat},${loc.lng}"
                                                            } else {
                                                                "https://maps.google.com/?q=${java.net.URLEncoder.encode(loc.label ?: loc.address ?: campus, "UTF-8")}"
                                                            }
                                                            openBrowser(mapUrl)
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                                ) {
                                                    Box(
                                                        modifier = Modifier.size(34.dp).clip(CircleShape).background(if (isMine) Color.White else p.brand),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Icon(KruzIcons.MapPin, contentDescription = null, tint = if (isMine) p.brand else Color.White, modifier = Modifier.size(17.dp))
                                                    }
                                                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                        Text(loc.label ?: "Location", color = textInk, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text(loc.address ?: "Tap to open map", color = subtleInk, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            } else if (m.attachment?.kind == "wallet_transfer") {
                                                val wa = m.attachment
                                                Column(
                                                    modifier = Modifier
                                                        .widthIn(min = 195.dp, max = 240.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (isMine) Color.White.copy(alpha = 0.16f) else Color(0x1F10B981))
                                                        .border(1.dp, if (isMine) Color.White.copy(alpha = 0.28f) else Color(0x5510B981), RoundedCornerShape(12.dp))
                                                        .clickable { onOpenWallet() }
                                                        .padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(KruzIcons.Coins, contentDescription = null, tint = if (isMine) Color.White else p.emerald, modifier = Modifier.size(14.dp))
                                                        Text("Kruz Wallet Transfer", color = textInk, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                    Text("₦${String.format("%,.2f", wa.amountKobo / 100.0)}", color = textInk, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                                                    if (!wa.note.isNullOrBlank()) Text(wa.note, color = textInk, fontSize = 12.sp)
                                                    Text("Instant · Tap to view wallet →", color = subtleInk, fontSize = 10.5.sp)
                                                }
                                            } else if (m.attachment?.kind == "post") {
                                                val pa = m.attachment
                                                Column(
                                                    modifier = Modifier
                                                        .widthIn(min = 200.dp, max = 248.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(if (isMine) Color.Black.copy(alpha = 0.2f) else p.bgCard)
                                                        .clickable {
                                                            if (!pa.postId.isNullOrBlank()) {
                                                                onOpenSharedPost(pa.postId, pa.postKind ?: "pulse")
                                                            }
                                                        }
                                                        .padding(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        KruzAvatar(
                                                            initials = (pa.authorName ?: "K").take(2).uppercase(),
                                                            colorHex = 0xFF2E323B,
                                                            drawableRes = null,
                                                            avatarUrl = pa.authorAvatarUrl,
                                                            size = 20.dp,
                                                            isSquare = pa.authorIsSquare,
                                                        )
                                                        Text(pa.authorName ?: "Post", color = textInk, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        if (pa.authorVerified) VerifiedBadge(size = 11.dp, isOrg = pa.authorIsSquare, isGov = pa.authorIsGov)
                                                        if (!pa.authorAffiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = pa.authorAffiliatedOrg, avatarUrl = pa.authorAffiliatedOrgAvatarUrl, size = 11.5.dp)
                                                    }
                                                    if (!pa.body.isNullOrBlank()) {
                                                        Text(pa.body, color = textInk, fontSize = 12.5.sp, lineHeight = 17.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    if (!pa.mediaUrl.isNullOrBlank()) {
                                                        KruzMediaImage(
                                                            resId = null,
                                                            url = pa.mediaUrl,
                                                            contentDescription = null,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(8.dp)),
                                                        )
                                                    }
                                                }
                                            } else {
                                                Text(displayBody, color = textInk, fontSize = 14.5.sp, lineHeight = 20.sp)
                                            }
                                        }

                                        // Reaction pills + Edited + Timestamp + Sent/Delivered/Seen status
                                        if (baseReactions.isNotEmpty() || m.edited || nextAuthor != authorName || isMine) {
                                            Row(
                                                modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                if (baseReactions.isNotEmpty()) {
                                                    baseReactions.forEach { rx ->
                                                        Row(
                                                            modifier = Modifier
                                                                .clip(CircleShape)
                                                                .background(if (rx.reacted) p.brand.copy(alpha = 0.16f) else p.bgSubtle)
                                                                .clickable {
                                                                    onToggleReaction(roomKey, m.id, rx.emoji, false, null, null)
                                                                }
                                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                        ) {
                                                            Text(rx.emoji, fontSize = 11.5.sp)
                                                            Text(
                                                                "${rx.count}",
                                                                color = if (rx.reacted) p.brand else p.inkSecondary,
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                            )
                                                        }
                                                    }
                                                }
                                                if (m.edited) {
                                                    Text("Edited", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                                }
                                                if (nextAuthor != authorName || isLastOutgoing) {
                                                    Text(m.time, color = p.inkMuted, fontSize = 10.5.sp)
                                                }
                                                if (isMine) {
                                                    when (m.status) {
                                                        "sent" -> {
                                                            Icon(KruzIcons.CheckBold, contentDescription = "Sent", tint = p.inkMuted, modifier = Modifier.size(11.dp))
                                                            if (isLastOutgoing) Text("Sent", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                                        }
                                                        "delivered" -> {
                                                            Icon(KruzIcons.ChecksBold, contentDescription = "Delivered", tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                                            if (isLastOutgoing) Text("Delivered", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                                        }
                                                        else -> {
                                                            Icon(KruzIcons.ChecksBold, contentDescription = "Seen", tint = p.brand, modifier = Modifier.size(13.dp))
                                                            if (isLastOutgoing) {
                                                                Text("Seen", color = p.brand, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                                                KruzAvatar(openThread.initials, openThread.accentHex, openThread.avatarRes, avatarUrl = openThread.avatarUrl, size = 13.dp, isSquare = openThread.isSquareAvatar)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // ── CHANNEL MESSAGES (Subtle Discord grouping inside Kruz cards) ──
                                val roleColor = senderAccent(authorName, p.isDark, p.inkPrimary)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (groupedWithPrev) 0.dp else 4.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.bgSubtle)
                                        .combinedClickable(
                                            onClick = {
                                                editingMsg = null
                                                replyTarget = ReplyRef(authorName, chatReplyPreviewText(m))
                                            },
                                            onLongClick = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                actionMenuMsgId = m.id
                                            },
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (m.replyTo != null) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(Modifier.width(2.dp).height(14.dp).clip(CircleShape).background(p.brand))
                                            Text("${m.replyTo.author}: ${m.replyTo.text}", color = p.inkMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                                        KruzAvatar(
                                            initials = authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2),
                                            colorHex = 0xFF2E323B,
                                            drawableRes = if (isDmRoom) openThread?.avatarRes else avatarForName(authorName),
                                            avatarUrl = if (isDmRoom) openThread?.avatarUrl else null,
                                            size = 32.dp,
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(authorName, color = roleColor, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                                Text(m.time, color = p.inkMuted, fontSize = 11.sp)
                                                if (m.edited) Text("Edited", color = p.inkMuted, fontSize = 10.5.sp)
                                            }
                                            Text(m.text, color = p.inkPrimary, fontSize = 14.sp, lineHeight = 19.5.sp)
                                            if (baseReactions.isNotEmpty()) {
                                                Row(
                                                    modifier = Modifier.padding(top = 4.dp),
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    baseReactions.forEach { rx ->
                                                        Row(
                                                            modifier = Modifier
                                                                .clip(CircleShape)
                                                                .background(if (rx.reacted) p.brand.copy(alpha = 0.16f) else p.bgCard)
                                                                .clickable {
                                                                    onToggleReaction(roomKey, m.id, rx.emoji, true, activeServer?.id, openChannel?.id)
                                                                }
                                                                .padding(horizontal = 8.dp, vertical = 3.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        ) {
                                                            Text(rx.emoji, fontSize = 11.5.sp)
                                                            Text("${rx.count}", color = if (rx.reacted) p.brand else p.inkSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                                }
                            }
                        }
                    }

                    // Soft 16dp top fade under borderless room header
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                            .align(Alignment.TopCenter)
                            .background(Brush.verticalGradient(listOf(p.bgCanvas, Color.Transparent))),
                    )

                    // Floating scroll-to-latest chevron FAB (WhatsApp / Telegram / Discord pattern)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom || initialScrollTop && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0,
                        enter = fadeIn(tween(150)) + scaleIn(tween(150), initialScale = 0.85f),
                        exit = fadeOut(tween(130)) + scaleOut(tween(130), targetScale = 0.85f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 14.dp, bottom = 12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .shadow(6.dp, CircleShape)
                                .clip(CircleShape)
                                .background(p.sheetBg)
                                .border(1.dp, p.borderStrong, CircleShape)
                                .clickable {
                                    roomScope.launch {
                                        if (totalItems > 0) listState.animateScrollToItem(totalItems - 1)
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                KruzIcons.CaretDownBold,
                                contentDescription = "Scroll to latest",
                                tint = p.inkPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }

                // Expandable Attach & Emoji Quick Strips (100% real actions!)
                if (isUploadingMedia) {
                    Text(
                        "Uploading media...",
                        color = p.brand,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                if (showAttachStrip) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.bgCanvas)
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOfNotNull(
                            "Photo" to KruzIcons.Image,
                            "Video" to KruzIcons.VideoCamera,
                            "Voice" to KruzIcons.MicrophoneFill,
                            if (openThread?.type == "dm") ("Send ₦" to KruzIcons.Coins) else null,
                            "Location" to KruzIcons.MapPin,
                            "Post" to KruzIcons.ShareFat,
                        ).forEach { (label, icon) ->
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .border(0.5.dp, p.borderHairline, CircleShape)
                                    .clickable {
                                        showAttachStrip = false
                                        when (label) {
                                            "Photo" -> photoAttachLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                            "Video" -> videoAttachLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                                            "Voice" -> {
                                                val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                                if (!hasMic) micAttachLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                                else if (voiceRecorder.start()) isRecordingVoice = true
                                                else onToast("Could not access microphone")
                                            }
                                            "Send ₦" -> openThread?.let(onSendMoneyInChat)
                                            "Location" -> showLocationSheet = true
                                            "Post" -> showPostPickerSheet = true
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(icon, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                                Text(label, color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                if (showEmojiStrip) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("🔥", "😂", "❤️", "🙌", "🫡", "💯").forEach { em ->
                            Text(
                                em,
                                fontSize = 19.sp,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgSubtle)
                                    .clickable {
                                        val cur = draftField
                                        val start = cur.selection.min.coerceIn(0, cur.text.length)
                                        val end = cur.selection.max.coerceIn(0, cur.text.length)
                                        val next = cur.text.substring(0, start) + em + cur.text.substring(end)
                                        draftField = androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(start + em.length))
                                        showEmojiStrip = false
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                // Editing message banner
                editingMsg?.let { em ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.brand.copy(alpha = 0.10f))
                            .border(1.dp, p.brand.copy(alpha = 0.30f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Icon(KruzIcons.PencilSimpleLine, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Editing message", color = p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                Text(em.text, color = p.inkSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Box(
                            modifier = Modifier.size(24.dp).clip(CircleShape).background(p.bgCard).clickable { editingMsg = null; draftField = androidx.compose.ui.text.input.TextFieldValue("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Cancel edit", tint = p.inkMuted, modifier = Modifier.size(12.dp))
                        }
                    }
                }

                // Upgraded Replying-to banner with message snippet preview
                if (editingMsg == null) replyTarget?.let { rt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Box(Modifier.width(2.5.dp).height(28.dp).clip(CircleShape).background(p.brand))
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Replying to ${rt.author}", color = p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(rt.text, color = p.inkSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Box(
                            modifier = Modifier.size(24.dp).clip(CircleShape).background(p.bgCard).clickable { replyTarget = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Cancel reply", tint = p.inkMuted, modifier = Modifier.size(12.dp))
                        }
                    }
                }

                // Floating Kruz Capsule Composer (opaque surface + hairline divider eliminates any bleed behind mic!)
                androidx.compose.material3.HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                if (isRecordingVoice) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.bgCanvas)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(p.crimson.copy(alpha = 0.16f))
                                .clickable {
                                    voiceRecorder.cancel()
                                    isRecordingVoice = false
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Cancel voice note", tint = p.crimson, modifier = Modifier.size(17.dp))
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(22.dp))
                                .background(p.bgCard)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(p.brand))
                            Text(
                                "Recording ${recElapsedSec / 60}:${(recElapsedSec % 60).toString().padStart(2, '0')}",
                                color = p.inkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(p.brand)
                                .clickable {
                                    isRecordingVoice = false
                                    val res = voiceRecorder.stopAndRead()
                                    if (res == null) {
                                        onToast("Recording too short")
                                    } else {
                                        val (bytes, durLabel) = res
                                        roomScope.launch {
                                            isUploadingMedia = true
                                            val audioUrl = if (KruzSupabaseClient.isSignedIn) {
                                                KruzSupabaseClient.uploadMedia("voice-notes", "vn.m4a", bytes, "audio/mp4")
                                            } else null
                                            isUploadingMedia = false
                                            if (!audioUrl.isNullOrBlank()) {
                                                onSendAttachment(roomKey, "", audioUrl, "audio", true, durLabel, null, !isDmRoom, activeServer?.id, openChannel?.id)
                                            } else {
                                                onToast("Could not upload voice note")
                                            }
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.PaperPlaneRightFill, contentDescription = "Send voice note", tint = Color.White, modifier = Modifier.size(17.dp))
                        }
                    }
                } else {
                // Staged media preview bar so users can type a caption before sending
                stagedMediaUri?.let { mediaUri ->
                    ChatStagedMediaPreviewBar(
                        mediaUri = mediaUri,
                        isVideo = stagedMediaIsVideo,
                        onRemove = { stagedMediaUri = null; stagedMediaIsVideo = false },
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.bgCanvas)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (showAttachStrip) p.brand else p.bgCard)
                            .clickable { showAttachStrip = !showAttachStrip; showEmojiStrip = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (showAttachStrip) KruzIcons.XBold else KruzIcons.PlusBold,
                            contentDescription = "Attach",
                            tint = if (showAttachStrip) Color.White else p.inkPrimary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(p.bgCard)
                            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BasicTextField(
                            value = draftField,
                            onValueChange = { draftField = it },
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (draft.isEmpty()) {
                                    Text(
                                        when {
                                            stagedMediaUri != null -> "Add a caption..."
                                            openThread != null -> "Message ${openThread.name.substringBefore(" ")}"
                                            else -> "Message #${openChannel!!.name}"
                                        },
                                        color = p.inkMuted,
                                        fontSize = 14.5.sp,
                                    )
                                }
                                inner()
                            },
                        )
                        Icon(
                            KruzIcons.Smiley,
                            contentDescription = "Emoji",
                            tint = if (showEmojiStrip) p.brand else p.inkSecondary,
                            modifier = Modifier.size(20.dp).clickable { showEmojiStrip = !showEmojiStrip; showAttachStrip = false },
                        )
                    }
                    val canSend = draft.isNotBlank() || stagedMediaUri != null
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (canSend) p.brand else p.bgCard)
                            .clickable(enabled = !isUploadingMedia) {
                                val pendingUri = stagedMediaUri
                                val pendingIsVid = stagedMediaIsVideo
                                if (pendingUri != null) {
                                    val cap = draft.trim()
                                    stagedMediaUri = null
                                    stagedMediaIsVideo = false
                                    draftField = androidx.compose.ui.text.input.TextFieldValue("")
                                    replyTarget = null
                                    roomScope.launch {
                                        isUploadingMedia = true
                                        val durLabel = if (pendingIsVid) KruzDeviceGallery.resolveVideoDurationLabel(ctx, pendingUri) else ""
                                        val uploadedUrl = if (KruzSupabaseClient.isSignedIn) {
                                            KruzSupabaseClient.uploadMediaUri(ctx, "chat", pendingUri.toString(), isVideo = pendingIsVid) ?: pendingUri.toString()
                                        } else pendingUri.toString()
                                        val thumbUrl = if (pendingIsVid && KruzSupabaseClient.isSignedIn) {
                                            KruzSupabaseClient.extractVideoThumbnailJpeg(ctx, pendingUri.toString())?.let { jpg ->
                                                KruzSupabaseClient.uploadMedia("chat", "thumb.jpg", jpg, "image/jpeg")
                                            }
                                        } else null
                                        isUploadingMedia = false
                                        onSendAttachment(
                                            roomKey,
                                            cap,
                                            uploadedUrl,
                                            if (pendingIsVid) "video" else "image",
                                            false,
                                            null,
                                            if (pendingIsVid) ChatAttachment(kind = "video", thumbnailUrl = thumbUrl, durationLabel = durLabel) else null,
                                            !isDmRoom,
                                            activeServer?.id,
                                            openChannel?.id,
                                        )
                                    }
                                } else if (draft.isNotBlank()) {
                                    val txt = draft.trim()
                                    val ed = editingMsg
                                    if (ed != null) {
                                        onEditMessage(roomKey, ed.id, txt, !isDmRoom, activeServer?.id, openChannel?.id)
                                        editingMsg = null
                                    } else if (openThread != null) {
                                        onSendMessage(openThread.id, txt, replyTarget)
                                    } else {
                                        onSendServerMessage(activeServer!!.id, openChannel!!.id, txt, replyTarget)
                                    }
                                    draftField = androidx.compose.ui.text.input.TextFieldValue("")
                                    replyTarget = null
                                } else {
                                    val hasMic = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (!hasMic) micAttachLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                    else if (voiceRecorder.start()) isRecordingVoice = true
                                    else onToast("Could not access microphone")
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (canSend) KruzIcons.PaperPlaneRightFill else KruzIcons.MicrophoneFill,
                            contentDescription = if (canSend) "Send" else "Voice note",
                            tint = if (canSend) Color.White else p.inkPrimary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
                }
            }

            if (showLocationSheet) {
                KruzChatLocationSheet(
                    campus = campus,
                    hasLocationPerm = hasLocPerm,
                    onRequestPerm = { locPermLauncher.launch(android.Manifest.permission.ACCESS_FINE_LOCATION) },
                    onSendLocation = { locAtt ->
                        showLocationSheet = false
                        onSendAttachment(roomKey, "", null, null, false, null, locAtt, !isDmRoom, activeServer?.id, openChannel?.id)
                    },
                    onDismiss = { showLocationSheet = false },
                )
            }

            if (showPostPickerSheet) {
                KruzChatPostPickerSheet(
                    posts = feedPosts,
                    squads = feedSquads,
                    currentUserHandle = currentUserHandle,
                    currentUserName = currentUserName,
                    onPick = { postAtt ->
                        showPostPickerSheet = false
                        onSendAttachment(roomKey, "", null, null, false, null, postAtt, !isDmRoom, activeServer?.id, openChannel?.id)
                    },
                    onDismiss = { showPostPickerSheet = false },
                )
            }

            // Floating Long-Press Reactions + Reply / Copy / Edit / Unsend Card (ZERO Liquid Glass)
            val menuMsg = actionMenuMsgId?.let { id -> messages.find { it.id == id && !it.unsent } }
            if (menuMsg != null) {
                val menuIsMine = menuMsg.sender == "me"
                val menuAuthor = menuMsg.senderName ?: if (menuIsMine) currentUserName.ifBlank { "You" } else (openThread?.name ?: "Member")
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.52f))
                        .clickable { actionMenuMsgId = null },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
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
                                            actionMenuMsgId = null
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(emoji, fontSize = 22.sp)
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
                                menuMsg.text.ifBlank { "Voice note (${menuMsg.voiceDuration ?: "0:18"})" },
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
                                        editingMsg = null
                                        replyTarget = ReplyRef(menuAuthor, chatReplyPreviewText(menuMsg))
                                        actionMenuMsgId = null
                                    }
                                    .padding(horizontal = 18.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Reply", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                Icon(KruzIcons.ArrowBendUpLeftBold, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                            }
                            if (!menuMsg.isVoiceNote) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            clipboard.setText(AnnotatedString(menuMsg.text))
                                            onToast("Copied message")
                                            actionMenuMsgId = null
                                        }
                                        .padding(horizontal = 18.dp, vertical = 13.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Copy text", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                                    Icon(KruzIcons.LinkSimple, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                                }
                            }
                            if (menuIsMine && !menuMsg.isVoiceNote) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            replyTarget = null
                                            editingMsg = menuMsg
                                            draftField = com.kruz.app.ui.components.textFieldValueAtEnd(menuMsg.text)
                                            actionMenuMsgId = null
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
                                            actionMenuMsgId = null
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
                                modifier = Modifier.size(54.dp).clip(CircleShape).background(if (voiceMuted) Color.White else Color(0xFF23232A)).clickable { voiceMuted = !voiceMuted },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(if (voiceMuted) KruzIcons.MicrophoneSlashFill else KruzIcons.MicrophoneFill, contentDescription = "Mute", tint = if (voiceMuted) Color.Black else Color.White, modifier = Modifier.size(22.dp))
                            }
                            Box(
                                modifier = Modifier.size(54.dp).clip(CircleShape).background(p.crimson).clickable { activeCallMode = null },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.PhoneDisconnectFill, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
        return
    }

    // ─── FULL-WIDTH KRUZ BREATHE MESSAGES HUB (No Discord vertical rail!) ──────
    val filteredThreads = threads.filter { t ->
        val qOk = searchQuery.isBlank() || t.name.contains(searchQuery, ignoreCase = true) || t.subtitle.contains(searchQuery, ignoreCase = true)
        val fOk = when (dmFilter) {
            "Unread" -> t.unread > 0
            "Groups" -> t.type != "dm"
            else -> true
        }
        qOk && fOk
    }
    val activeNow = threads.filter { it.online }
    val totalDmUnread = threads.sumOf { it.unread }

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            // Borderless Kruz Editorial Header (matches Home & Squads)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Messages",
                    color = p.inkPrimary,
                    fontFamily = KruzFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 23.sp,
                    letterSpacing = (-0.8).sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(p.brand.copy(alpha = 0.14f))
                            .clickable { showCreateGroup = true }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(KruzIcons.Users, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                        Text("New group", color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { showNewActionSheet = true }
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(KruzIcons.PlusBold, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                        Text("New", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Horizontal Kruz Hub Switcher Pills (subtle Discord server access in Kruz style)
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "hub-dm") {
                    val active = selectedServerId == "dm"
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(if (active) p.btnSolidBg else p.bgCard)
                            .clickable { selectedServerId = "dm"; openChannelId = null }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "Direct",
                            color = if (active) p.btnSolidInk else p.inkSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        )
                        if (totalDmUnread > 0) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.brand)
                                    .padding(horizontal = 5.dp, vertical = 1.dp),
                            ) {
                                Text(
                                    if (totalDmUnread > 99) "99+" else "$totalDmUnread",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
                items(servers, key = { it.id }) { srv ->
                    val active = selectedServerId == srv.id
                    val unread = srv.channels.sumOf { it.unread }
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(if (active) p.btnSolidBg else p.bgCard)
                            .clickable { selectedServerId = srv.id; openChannelId = null }
                            .padding(start = 6.dp, end = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        KruzAvatar(
                            initials = srv.initials,
                            colorHex = srv.colorHex,
                            drawableRes = srv.avatarRes,
                            size = 24.dp,
                        )
                        Text(
                            srv.name,
                            color = if (active) p.btnSolidInk else p.inkSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        if (unread > 0) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(p.brand))
                        }
                    }
                }
                item(key = "hub-join") {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .clickable { showJoinServer = true }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(KruzIcons.PlusBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                        Text("Join", color = p.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            if (selectedServerId == "dm") {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Rounded Search Capsule
                    item(key = "search") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(p.bgSubtle)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(p.brand),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (searchQuery.isEmpty()) Text("Search conversations...", color = p.inkMuted, fontSize = 14.sp)
                                    inner()
                                },
                            )
                        }
                    }

                    // Active Now Circular Strip
                    if (activeNow.isNotEmpty()) {
                        item(key = "active-now") {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(activeNow, key = { "act-${it.id}" }) { t ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.clickable {
                                            onMarkRead(t.id)
                                            setRoom(t.id, null)
                                        },
                                    ) {
                                        Box {
                                            KruzAvatar(
                                                initials = t.initials,
                                                colorHex = t.accentHex,
                                                drawableRes = t.avatarRes,
                                                size = 50.dp,
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(13.dp)
                                                    .clip(CircleShape)
                                                    .background(p.emerald)
                                                    .border(2.5.dp, p.bgCanvas, CircleShape),
                                            )
                                        }
                                        Text(
                                            t.name.substringBefore(" "),
                                            color = p.inkSecondary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Compact Kruz Filter Pills
                    item(key = "filters") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("All", "Unread", "Groups").forEach { mode ->
                                val active = dmFilter == mode
                                Text(
                                    mode,
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { dmFilter = mode }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    if (isLoading && filteredThreads.isEmpty()) {
                        items(6, key = { "chat-skel-$it" }) { idx ->
                            com.kruz.app.ui.components.ChatRowSkeleton(isGroup = idx == 1 || idx == 4)
                        }
                    } else if (filteredThreads.isEmpty()) {
                        item(key = "empty-dm") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(52.dp).clip(CircleShape).background(p.bgCard),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.Users, contentDescription = null, tint = p.brand, modifier = Modifier.size(24.dp))
                                }
                                Text(
                                    if (dmFilter == "Groups") "No group chats yet" else "No conversations yet",
                                    color = p.inkPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                                Text(
                                    "Start a direct message, create a group chat, or join one with an invite code.",
                                    color = p.inkMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(top = 6.dp),
                                ) {
                                    Text(
                                        "Create group chat",
                                        color = p.btnSolidInk,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.btnSolidBg)
                                            .clickable { showCreateGroup = true }
                                            .padding(horizontal = 18.dp, vertical = 10.dp),
                                    )
                                    Text(
                                        "Join group",
                                        color = p.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable { showJoinServer = true }
                                            .padding(horizontal = 18.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Kruz Breathe Rounded Conversation Cards
                    items(filteredThreads, key = { it.id }) { t ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .clickable {
                                    onMarkRead(t.id)
                                    setRoom(t.id, null)
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box {
                                KruzAvatar(
                                    initials = t.initials,
                                    colorHex = t.accentHex,
                                    drawableRes = t.avatarRes,
                                    avatarUrl = t.avatarUrl,
                                    size = 46.dp,
                                    isSquare = t.isSquareAvatar,
                                )
                                if (t.online) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(p.emerald)
                                            .border(2.dp, p.bgSubtle, CircleShape),
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        t.name,
                                        color = p.inkPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (t.verified) VerifiedBadge(size = 13.dp, isOrg = t.isSquareAvatar, isGov = t.isGov)
                                    if (!t.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = t.affiliatedOrg, avatarUrl = t.affiliatedOrgAvatarUrl, size = 13.dp)
                                    if (!t.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = t.affiliatedOrg, avatarUrl = t.affiliatedOrgAvatarUrl, size = 13.dp)
                                    if (t.encrypted) Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(11.dp))
                                }
                                Text(
                                    t.subtitle,
                                    color = if (t.unread > 0) p.inkPrimary else p.inkSecondary,
                                    fontWeight = if (t.unread > 0) FontWeight.Medium else FontWeight.Normal,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    t.lastTime,
                                    color = if (t.unread > 0) p.brand else p.inkMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (t.unread > 0) FontWeight.Bold else FontWeight.Normal,
                                    softWrap = false,
                                )
                                if (t.unread > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.brand)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("${t.unread}", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeServer != null) {
                // ── CAMPUS HUB CHANNELS (Subtle Discord structure in Kruz cards) ──
                val textCh = activeServer.channels.filter { it.type != "voice" }
                val voiceCh = activeServer.channels.filter { it.type == "voice" }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "srv-hero") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(p.bgSubtle)
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KruzAvatar(activeServer.initials, activeServer.colorHex, activeServer.avatarRes, size = 46.dp, isSquare = true)
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Text(activeServer.name, color = p.inkPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                    if (activeServer.verifiedOrg) VerifiedBadge(size = 14.dp, isOrg = true)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(p.emerald))
                                    Text("${activeServer.onlineCount} online · ${activeServer.memberCount} members", color = p.inkMuted, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }

                    item(key = "srv-text") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(p.bgSubtle)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { showTextCh = !showTextCh }.padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(if (showTextCh) KruzIcons.CaretDownBold else KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(12.dp))
                                Text("CHANNELS", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                            }
                            if (showTextCh) {
                                textCh.forEach { ch ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { setRoom(null, ch.id) }
                                            .padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(KruzIcons.Hash, contentDescription = null, tint = if (ch.unread > 0) p.brand else p.inkMuted, modifier = Modifier.size(17.dp))
                                            Column {
                                                Text(ch.name, color = p.inkPrimary, fontWeight = if (ch.unread > 0) FontWeight.Bold else FontWeight.SemiBold, fontSize = 14.sp)
                                                Text(ch.topic, color = p.inkMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        if (ch.unread > 0) {
                                            Box(Modifier.clip(CircleShape).background(p.brand).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                                Text("${ch.unread}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (voiceCh.isNotEmpty()) {
                        item(key = "srv-voice") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(p.bgSubtle)
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { showVoiceCh = !showVoiceCh }.padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(if (showVoiceCh) KruzIcons.CaretDownBold else KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(12.dp))
                                    Text("VOICE LOUNGES", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                                }
                                if (showVoiceCh) {
                                    voiceCh.forEach { ch ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { onToast("Joined voice lounge: ${ch.name}") }
                                                .padding(horizontal = 10.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Icon(KruzIcons.SpeakerSimpleHigh, contentDescription = null, tint = p.emerald, modifier = Modifier.size(17.dp))
                                                Text(ch.name, color = p.inkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            }
                                            Text("${ch.activeCount} live", color = p.emerald, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showNewActionSheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                onDismiss = { showNewActionSheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("New message", color = p.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgCard)
                            .clickable {
                                showNewActionSheet = false
                                showCreateGroup = true
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(CircleShape).background(p.brand.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.Users, contentDescription = null, tint = p.brand, modifier = Modifier.size(19.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Create group chat", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("Add name, banner, photo, rules & invite code", color = p.inkMuted, fontSize = 12.sp)
                        }
                        Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                        BasicTextField(
                            value = dmSearchQuery,
                            onValueChange = { dmSearchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (dmSearchQuery.isEmpty()) Text("Search @username to message...", color = p.inkMuted, fontSize = 14.sp)
                                inner()
                            },
                        )
                    }
                    if (dmResults.isEmpty()) {
                        Text(
                            if (KruzSupabaseClient.isSignedIn) "No users found yet." else "Sign in to search and message people.",
                            color = p.inkMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                        )
                    } else {
                        dmResults.take(5).forEach { (triple, avUrl) ->
                            val (uid, dName, dHandle) = triple
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        showNewActionSheet = false
                                        onStartDmWithUser(uid, dName, dHandle, avUrl)
                                    }
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                KruzAvatar(dName.take(2), 0xFF2E323B, null, avatarUrl = avUrl, size = 36.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("@$dHandle", color = p.inkMuted, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showJoinServer) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                onDismiss = { showJoinServer = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Join a group chat", color = p.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicTextField(
                                value = inviteCodeDraft,
                                onValueChange = { inviteCodeDraft = it.uppercase().take(12) },
                                singleLine = true,
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                                cursorBrush = SolidColor(p.brand),
                                modifier = Modifier.fillMaxWidth(),
                                decorationBox = { inner ->
                                    if (inviteCodeDraft.isEmpty()) Text("Invite code (e.g. KRZ-7X2M)", color = p.inkMuted, fontSize = 13.5.sp)
                                    inner()
                                },
                            )
                        }
                        val codeReady = inviteCodeDraft.trim().length >= 4
                        Text(
                            "Join",
                            color = if (codeReady) p.btnSolidInk else p.inkMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .height(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (codeReady) p.btnSolidBg else p.bgCard)
                                .clickable(enabled = codeReady) {
                                    onJoinGroupByCode(inviteCodeDraft.trim())
                                    inviteCodeDraft = ""
                                    showJoinServer = false
                                }
                                .wrapContentHeight(Alignment.CenterVertically)
                                .padding(horizontal = 16.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                        BasicTextField(
                            value = discoverQuery,
                            onValueChange = { discoverQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (discoverQuery.isEmpty()) Text("Search public groups...", color = p.inkMuted, fontSize = 13.5.sp)
                                inner()
                            },
                        )
                    }
                    if (discoverGroups.isEmpty()) {
                        Text(
                            "No public groups yet. Create the first one with + New.",
                            color = p.inkMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                        )
                    } else {
                        discoverGroups.forEach { grp ->
                            val alreadyIn = threads.any { it.id == grp.id }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.bgCard)
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                ) {
                                    KruzAvatar(grp.initials, grp.accentHex, null, avatarUrl = grp.avatarUrl, size = 38.dp, isSquare = true)
                                    Column {
                                        Text(grp.name, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${grp.memberCount} members", color = p.inkMuted, fontSize = 12.sp)
                                    }
                                }
                                Text(
                                    if (alreadyIn) "Open" else "Join",
                                    color = if (alreadyIn) p.inkPrimary else p.btnSolidInk,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (alreadyIn) p.bgSubtle else p.btnSolidBg)
                                        .clickable {
                                            if (alreadyIn) setRoom(grp.id, null) else onJoinPublicGroup(grp)
                                            showJoinServer = false
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
