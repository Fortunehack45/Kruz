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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import com.kruz.app.ui.components.KruzRichText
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
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzEntityEditorScreen
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzSwitch
import com.kruz.app.ui.components.KruzTwoPaneLayout
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.KruzFontFamily
import com.kruz.app.ui.theme.LocalKruzPalette

private val VOICE_BAR_HEIGHTS = listOf(8, 14, 20, 12, 17, 22, 10, 16, 19, 9, 15, 11)

private data class DmSearchUser(
    val id: String,
    val name: String,
    val handle: String,
    val avatarUrl: String?,
    val isSquare: Boolean,
)

private val SENDER_ACCENTS_DARK = listOf(Color(0xFFFF7E66), Color(0xFF60A5FA), Color(0xFF34D399), Color(0xFFF472B6), Color(0xFFF5B82E))
private val SENDER_ACCENTS_LIGHT = listOf(Color(0xFFD94426), Color(0xFF2563EB), Color(0xFF059669), Color(0xFFDB2777), Color(0xFFB45309))

private fun senderAccent(name: String, isDark: Boolean, fallback: Color): Color {
    if (name.isBlank()) return fallback
    val palette = if (isDark) SENDER_ACCENTS_DARK else SENDER_ACCENTS_LIGHT
    val idx = (name.hashCode() and 0x7FFFFFFF) % palette.size
    return palette[idx]
}

private fun avatarForName(name: String): Int? = null

internal fun resolveThreadHandle(name: String): String =
    name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "kruz_user" }

internal val SNOOZE_CYCLE = listOf("Off", "1 hour", "8 hours", "24 hours")

internal val QUICK_REACTIONS = listOf("❤️", "😂", "🔥", "😮", "😢", "👍")

internal data class GroupMemberRow(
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
internal fun chatReplyPreviewText(m: ChatMessageItem): String = when {
    m.text.isNotBlank() -> com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(m.text)
    m.isVoiceNote || m.mediaType == "audio" -> "Voice note"
    m.mediaType == "sticker" || m.attachment?.kind == "sticker" -> "Sticker"
    m.mediaType == "video" -> "Video"
    m.mediaType == "image" -> "Photo"
    m.attachment?.kind == "location" -> m.attachment.label?.ifBlank { "Location" } ?: "Location"
    m.attachment?.kind == "post" -> "Shared post"
    else -> "Message"
}

internal data class ChatSenderBadge(
    val verified: Boolean = false,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
)

internal fun resolveChatSenderBadge(
    message: ChatMessageItem?,
    openThread: ChatThreadItem?,
    currentUserTier: SubscriptionTier,
    currentUserAffiliatedOrg: String?,
    currentUserAffiliatedOrgAvatarUrl: String?,
): ChatSenderBadge {
    if (message == null) return ChatSenderBadge()
    if (message.sender == "me") {
        return ChatSenderBadge(
            verified = message.senderVerified || currentUserTier != SubscriptionTier.FREE,
            isOrg = message.senderIsOrg || currentUserTier.isOrg,
            isGov = message.senderIsGov || currentUserTier.isGov,
            affiliatedOrg = message.senderAffiliatedOrg?.takeIf { it.isNotBlank() } ?: currentUserAffiliatedOrg?.takeIf { it.isNotBlank() },
            affiliatedOrgAvatarUrl = message.senderAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() } ?: currentUserAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() },
        )
    }
    val dmFallback = if (openThread?.type == "dm") openThread else null
    return ChatSenderBadge(
        verified = message.senderVerified || (dmFallback?.verified == true),
        isOrg = message.senderIsOrg || (dmFallback?.isSquareAvatar == true),
        isGov = message.senderIsGov || (dmFallback?.isGov == true),
        affiliatedOrg = message.senderAffiliatedOrg?.takeIf { it.isNotBlank() } ?: dmFallback?.affiliatedOrg?.takeIf { it.isNotBlank() },
        affiliatedOrgAvatarUrl = message.senderAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() } ?: dmFallback?.affiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() },
    )
}

internal fun buildChatReplyRef(
    author: String,
    text: String,
    message: ChatMessageItem,
    openThread: ChatThreadItem?,
    currentUserTier: SubscriptionTier,
    currentUserAffiliatedOrg: String?,
    currentUserAffiliatedOrgAvatarUrl: String?,
): ReplyRef {
    val badge = resolveChatSenderBadge(
        message = message,
        openThread = openThread,
        currentUserTier = currentUserTier,
        currentUserAffiliatedOrg = currentUserAffiliatedOrg,
        currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
    )
    return ReplyRef(
        author = author,
        text = text,
        messageId = message.id,
        authorVerified = badge.verified,
        authorIsOrg = badge.isOrg,
        authorIsGov = badge.isGov,
        authorAffiliatedOrg = badge.affiliatedOrg,
        authorAffiliatedOrgAvatarUrl = badge.affiliatedOrgAvatarUrl,
    )
}

internal fun resolveReplyQuoteBadge(
    reply: ReplyRef,
    messages: List<ChatMessageItem>,
    openThread: ChatThreadItem?,
    currentUserName: String,
    currentUserTier: SubscriptionTier,
    currentUserAffiliatedOrg: String?,
    currentUserAffiliatedOrgAvatarUrl: String?,
    messagesById: Map<String, ChatMessageItem>? = null,
): ChatSenderBadge {
    val matched = if (reply.messageId.isNotBlank()) {
        if (messagesById != null) messagesById[reply.messageId]
        else messages.firstOrNull { it.id == reply.messageId }
    } else null
    if (matched != null) {
        val mb = resolveChatSenderBadge(
            message = matched,
            openThread = openThread,
            currentUserTier = currentUserTier,
            currentUserAffiliatedOrg = currentUserAffiliatedOrg,
            currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
        )
        return ChatSenderBadge(
            verified = reply.authorVerified || mb.verified,
            isOrg = reply.authorIsOrg || mb.isOrg,
            isGov = reply.authorIsGov || mb.isGov,
            affiliatedOrg = reply.authorAffiliatedOrg?.takeIf { it.isNotBlank() } ?: mb.affiliatedOrg,
            affiliatedOrgAvatarUrl = reply.authorAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() } ?: mb.affiliatedOrgAvatarUrl,
        )
    }
    val isSelfAuthor = reply.author.equals("You", ignoreCase = true) ||
        (currentUserName.isNotBlank() && reply.author.equals(currentUserName, ignoreCase = true))
    if (isSelfAuthor) {
        return ChatSenderBadge(
            verified = reply.authorVerified || currentUserTier != SubscriptionTier.FREE,
            isOrg = reply.authorIsOrg || currentUserTier.isOrg,
            isGov = reply.authorIsGov || currentUserTier.isGov,
            affiliatedOrg = reply.authorAffiliatedOrg?.takeIf { it.isNotBlank() } ?: currentUserAffiliatedOrg?.takeIf { it.isNotBlank() },
            affiliatedOrgAvatarUrl = reply.authorAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() } ?: currentUserAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() },
        )
    }
    val dmFallback = if (openThread?.type == "dm") openThread else null
    return ChatSenderBadge(
        verified = reply.authorVerified || (dmFallback?.verified == true),
        isOrg = reply.authorIsOrg || (dmFallback?.isSquareAvatar == true),
        isGov = reply.authorIsGov || (dmFallback?.isGov == true),
        affiliatedOrg = reply.authorAffiliatedOrg?.takeIf { it.isNotBlank() } ?: dmFallback?.affiliatedOrg?.takeIf { it.isNotBlank() },
        affiliatedOrgAvatarUrl = reply.authorAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() } ?: dmFallback?.affiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() },
    )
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (isVideo) "Video ready" else "Photo ready",
                    color = p.inkPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "HD",
                    color = p.brand,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(p.brand.copy(alpha = 0.16f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                )
            }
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
    currentUserTier: SubscriptionTier = SubscriptionTier.FREE,
    currentUserAffiliatedOrg: String? = null,
    currentUserAffiliatedOrgAvatarUrl: String? = null,
    isRoomReportedOpen: Boolean = false,
    initialThreadId: String? = null,
    initialScrollTop: Boolean = false,
    initialShowInfo: Boolean = false,
    initialActionMsgId: String? = null,
    initialGroupEditorMode: String? = null,
    initialShowJoinSheet: Boolean = false,
    onMarkRead: (String) -> Unit = {},
    onMarkUnread: (String) -> Unit = {},
    onDeleteThread: (String) -> Unit = {},
    onTogglePinThread: (String) -> Unit = {},
    onToggleJoinAlerts: (String, Boolean) -> Unit = { _, _ -> },
    onSetGroupSlowMode: (String, Int) -> Unit = { _, _ -> },
    onTogglePinMessage: (threadId: String, msgId: String) -> Unit = { _, _ -> },
    onOpenStoryReply: (storyId: String, authorHandle: String, fallbackMediaUrl: String?, fallbackIsVideo: Boolean, fallbackAuthorName: String, fallbackCaption: String) -> Unit = { _, _, _, _, _, _ -> },
    onLoadMessageReaders: suspend (String) -> Pair<Int, List<MessageReaderItem>> = { 0 to emptyList() },
    onOpenProfile: (String) -> Unit = {},
    onToggleReaction: (threadId: String, msgId: String, emoji: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit = { _, _, _, _, _, _ -> },
    onEditMessage: (threadId: String, msgId: String, newText: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit = { _, _, _, _, _, _ -> },
    onUnsendMessage: (threadId: String, msgId: String, isServer: Boolean, serverId: String?, channelId: String?) -> Unit = { _, _, _, _, _ -> },
    onSendMessage: (String, String, ReplyRef?, com.kruz.app.ui.components.KruzLinkPreview?) -> Unit = { _, _, _, _ -> },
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
    onStartGroupCall: (thread: ChatThreadItem, mode: String) -> Unit = { _, _ -> },
    onToggleMuteThread: (threadId: String, muted: Boolean, snoozeHours: Int?) -> Unit = { _, _, _ -> },
    onRefreshChats: () -> Unit = {},
    onConsumeInitialThreadId: () -> Unit = {},
    onEditorOpenChange: (Boolean) -> Unit = {},
    onThreadOpenChange: (Boolean) -> Unit = {},
    bottomChromeInsetDp: androidx.compose.ui.unit.Dp = 0.dp,
    typingByConversation: Map<String, List<com.kruz.app.model.TypingUserInfo>> = emptyMap(),
    onTypingSignal: (threadId: String, isTyping: Boolean) -> Unit = { _, _ -> },
    onEnterChatRoom: (threadId: String) -> Unit = {},
    onLeaveChatRoom: (threadId: String) -> Unit = {},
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
    val voicePlayer = remember { KruzVoicePlayer(ctx.applicationContext) }
    val voiceState by voicePlayer.uiState.collectAsState()
    var isRecordingVoice by remember { mutableStateOf(false) }
    var recElapsedSec by remember { mutableIntStateOf(0) }
    var gifEmojiSheetTab by remember { mutableStateOf<String?>(null) }
    var inspectedStickerMsg by remember { mutableStateOf<ChatMessageItem?>(null) }
    var lastTypingSentMs by remember { mutableStateOf(0L) }
    var isLocalTyping by remember { mutableStateOf(false) }
    val lastDmTypingPushMap = remember { mutableMapOf<String, Long>() }
    var showLocationSheet by remember { mutableStateOf(false) }
    var showPostPickerSheet by remember { mutableStateOf(false) }
    var isUploadingMedia by remember { mutableStateOf(false) }
    var hasLocPerm by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    var selectedServerId by remember { mutableStateOf("dm") }
    var openThreadId by remember { mutableStateOf(initialThreadId) }
    var openChannelId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(initialThreadId) {
        if (!initialThreadId.isNullOrBlank()) {
            openThreadId = initialThreadId
            onThreadOpenChange(true)
            onConsumeInitialThreadId()
        }
    }
    val hasOpenRoom = openThreadId != null || openChannelId != null
    LaunchedEffect(hasOpenRoom, isRoomReportedOpen) {
        if (isRoomReportedOpen != hasOpenRoom) {
            onThreadOpenChange(hasOpenRoom)
        }
    }
    DisposableEffect(Unit) {
        onDispose { onThreadOpenChange(false) }
    }
    var actionMenuMsgId by remember(initialThreadId, initialActionMsgId) { mutableStateOf(initialActionMsgId) }
    var editingMsg by remember { mutableStateOf<ChatMessageItem?>(null) }
    var showRoomInfo by remember(initialThreadId, initialShowInfo) { mutableStateOf(initialShowInfo && initialThreadId != null) }
    var showSquareManage by remember { mutableStateOf(false) }
    var slowModeLeft by remember(openThreadId) { mutableIntStateOf(0) }
    var nowTick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(slowModeLeft) {
        if (slowModeLeft > 0) {
            kotlinx.coroutines.delay(1000L)
            slowModeLeft = (slowModeLeft - 1).coerceAtLeast(0)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(15_000L)
            nowTick = System.currentTimeMillis()
        }
    }
    var mutedThreadIds by remember { mutableStateOf(threads.filter { it.muted }.map { it.id }.toSet()) }
    LaunchedEffect(threads) {
        mutedThreadIds = threads.filter { it.muted }.map { it.id }.toSet()
    }
    var pinnedThreadIds by remember { mutableStateOf(setOf<String>()) }
    var inboxActionThreadId by remember { mutableStateOf<String?>(null) }
    var blockedThreadIds by remember { mutableStateOf(setOf<String>()) }
    var snoozeMap by remember { mutableStateOf(mapOf<String, String>()) }
    var infoSearchOpen by remember { mutableStateOf(false) }
    var infoSearchQuery by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var dmFilter by remember { mutableStateOf("All") }
    var draftField by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val draft = draftField.text
    var draftLinkPreview by remember { mutableStateOf<com.kruz.app.ui.components.KruzLinkPreview?>(null) }
    var draftFetchingPreview by remember { mutableStateOf(false) }
    var draftDismissedUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(draft, draftDismissedUrls) {
        val detected = com.kruz.app.ui.components.kruzExtractFirstUrl(draft)
        if (detected == null || !com.kruz.app.ui.components.kruzShouldAutoFetchPreview(detected) || detected in draftDismissedUrls) {
            if (detected == null) draftLinkPreview = null
            draftFetchingPreview = false
            return@LaunchedEffect
        }
        if (draftLinkPreview?.url == detected) return@LaunchedEffect
        kotlinx.coroutines.delay(450)
        draftFetchingPreview = true
        val fetched = com.kruz.app.data.KruzSupabaseClient.fetchLinkPreview(detected)
        draftFetchingPreview = false
        if (fetched != null) draftLinkPreview = fetched
    }
    var replyTarget by remember { mutableStateOf<ReplyRef?>(null) }
    var reactedMap by remember { mutableStateOf(mapOf<String, Boolean>()) }
    var showTextCh by remember { mutableStateOf(true) }
    var showVoiceCh by remember { mutableStateOf(true) }
    val chatScope = rememberCoroutineScope()
    var pendingRequests by remember { mutableStateOf<List<KruzSupabaseClient.MessageRequestItem>>(emptyList()) }
    var requestsLoaded by remember { mutableStateOf(false) }
    var requestBusyId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(dmFilter, KruzSupabaseClient.isSignedIn) {
        if (!KruzSupabaseClient.isSignedIn) return@LaunchedEffect
        KruzSupabaseClient.listMessageRequests().onSuccess { (_, list) ->
            pendingRequests = list
            requestsLoaded = true
        }
    }

    var activeCallMode by remember { mutableStateOf<String?>(null) }
    var showAttachStrip by remember { mutableStateOf(false) }
    var showArCamera by remember { mutableStateOf(false) }
    var showGamesHub by remember { mutableStateOf(false) }
    var activeGameSessionId by remember { mutableStateOf<String?>(null) }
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
    var dmResults by remember { mutableStateOf<List<DmSearchUser>>(emptyList()) }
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
                val tier = KruzSupabaseClient.optClean(o, "account_tier").orEmpty().lowercase()
                val shape = (KruzSupabaseClient.optClean(o, "avatar_shape") ?: "square").lowercase()
                val isSq = tier.startsWith("org_") && shape == "square"
                add(DmSearchUser(uid, dName, dHandle, avUrl, isSq))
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
    val layoutInfo = LocalKruzLayoutInfo.current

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
    val renderRoomInfo: @Composable () -> Unit = {
        ChatHubRoomInfoView(
            openThread = openThread,
            activeServer = activeServer,
            openChannel = openChannel,
            showRoomInfo = showRoomInfo,
            mutedThreadIds = mutedThreadIds,
            pinnedThreadIds = pinnedThreadIds,
            onTogglePinThread = onTogglePinThread,
            onToggleJoinAlerts = onToggleJoinAlerts,
            onSetGroupSlowMode = onSetGroupSlowMode,
            pinnedChatsCount = threads.count { it.pinned && !it.isGlobalSquare },
            maxPinnedChats = currentUserTier.maxPinnedChats(),
            blockedThreadIds = blockedThreadIds,
            snoozeMap = snoozeMap,
            infoSearchOpen = infoSearchOpen,
            infoSearchQuery = infoSearchQuery,
            showLeaveConfirm = showLeaveConfirm,
            onClose = { showRoomInfo = false },
            onInfoSearchOpenChange = { infoSearchOpen = it },
            onInfoSearchQueryChange = { infoSearchQuery = it },
            onMutedThreadIdsChange = { nextSet ->
                val targetId = openThread?.id ?: openChannel!!.id
                val wasMuted = mutedThreadIds.contains(targetId)
                val nowMuted = nextSet.contains(targetId)
                mutedThreadIds = nextSet
                if (openThread != null && wasMuted != nowMuted) {
                    onToggleMuteThread(openThread.id, nowMuted, null)
                }
            },
            onPinnedThreadIdsChange = { pinnedThreadIds = it },
            onBlockedThreadIdsChange = { blockedThreadIds = it },
            onSnoozeMapChange = { nextMap ->
                snoozeMap = nextMap
                if (openThread != null) {
                    val label = nextMap[openThread.id] ?: "Off"
                    val hrs = when (label) {
                        "1 hour" -> 1
                        "8 hours" -> 8
                        "24 hours" -> 24
                        else -> null
                    }
                    onToggleMuteThread(openThread.id, hrs != null, hrs)
                }
            },
            onShowLeaveConfirmChange = { showLeaveConfirm = it },
            onEditGroup = { grp ->
                if (grp?.isGlobalSquare == true) showSquareManage = true
                else editingGroup = grp
            },
            onMarkUnread = onMarkUnread,
            onDeleteThread = onDeleteThread,
            onLeaveGroup = onLeaveGroup,
            onExitRoom = { setRoom(null, null) },
            onOpenProfile = onOpenProfile,
            onToast = onToast,
        )
    }

    // ─── FULL-SCREEN KRUZ MESSAGE ROOM ──────────────────────────────────────────
    val renderRoom: @Composable () -> Unit = {
        val isDmRoom = openThread != null
        val roomTitle = openThread?.name ?: "#${openChannel!!.name}"
        val roomSub = when {
            openThread?.isGlobalSquare == true -> "${openThread.memberCount} members" + when {
                openThread.isReadOnly -> " · Read-only"
                openThread.slowModeSeconds > 0 -> " · Slow mode ${formatSlowModeLabel(openThread.slowModeSeconds)}"
                else -> " · Global public chat"
            }
            openThread?.type == "group" -> "${openThread.memberCount} members" + if (openThread.slowModeSeconds > 0) " · Slow mode ${formatSlowModeLabel(openThread.slowModeSeconds)}" else ""
            openThread != null && openThread.online -> "Active now"
            openThread != null && openThread.encrypted -> "End-to-end encrypted"
            openThread != null -> "${openThread.memberCount} online"
            else -> openChannel!!.topic
        }
        val rawMessages = (openThread?.messages ?: openChannel?.messages).orEmpty()
        val hideJoinRows = openThread?.isGlobalSquare == true || openThread?.notifyMemberJoins == false
        val messages = remember(rawMessages, hideJoinRows) {
            val base = if (!hideJoinRows) rawMessages
            else rawMessages.filterNot { it.sender == "system" && it.text.contains("joined", ignoreCase = true) }
            val seen = HashSet<String>(base.size)
            base.mapIndexedNotNull { idx, msg ->
                val safeId = msg.id.ifBlank { "msg-$idx-${msg.createdAtIso}-${msg.text.hashCode()}" }
                if (!seen.add(safeId)) null
                else if (safeId != msg.id) msg.copy(id = safeId) else msg
            }
        }
        val isSlowModeThrottled = openThread?.type == "group" &&
            !isSlowModeExempt(openThread.isAdmin, openThread.isGlobalSquare, openThread.myRole) &&
            slowModeLeft > 0
        val roomKey = openThread?.id ?: openChannel!!.id
        val listState = rememberLazyListState()
        val roomScope = rememberCoroutineScope()
        var stagedMediaUri by remember(roomKey) { mutableStateOf<android.net.Uri?>(null) }
        var stagedMediaIsVideo by remember(roomKey) { mutableStateOf(false) }
        var highlightedMsgId by remember(roomKey) { mutableStateOf<String?>(null) }
        var activePinnedIdx by remember(roomKey) { mutableIntStateOf(0) }
        var showPinnedSheet by remember(roomKey) { mutableStateOf(false) }
        var seenByMsg by remember(roomKey) { mutableStateOf<ChatMessageItem?>(null) }
        var seenByReaders by remember(roomKey) { mutableStateOf<List<MessageReaderItem>>(emptyList()) }
        var seenByTotalMembers by remember(roomKey) { mutableIntStateOf(0) }
        var seenByLoading by remember(roomKey) { mutableStateOf(false) }
        val pinnedIdSet = remember(openThread?.pinnedMessageIds) {
            openThread?.pinnedMessageIds?.toSet() ?: emptySet()
        }
        val messagesById = remember(messages) { messages.associateBy { it.id } }
        val lastOutgoingMsgId = remember(messages) { messages.lastOrNull { it.sender == "me" && !it.unsent }?.id }
        val pinnedMessages = remember(openThread?.pinnedMessageIds, messagesById) {
            (openThread?.pinnedMessageIds ?: emptyList()).mapNotNull { pid -> messagesById[pid]?.takeIf { !it.unsent } }
        }
        var lastMarkedReadKey by remember(roomKey) { mutableStateOf("") }
        LaunchedEffect(highlightedMsgId) {
            if (highlightedMsgId != null) {
                kotlinx.coroutines.delay(1400L)
                highlightedMsgId = null
            }
        }
        LaunchedEffect(seenByMsg?.id) {
            val sm = seenByMsg ?: return@LaunchedEffect
            seenByLoading = true
            seenByReaders = emptyList()
            runCatching {
                val (total, list) = onLoadMessageReaders(sm.id)
                seenByTotalMembers = total
                seenByReaders = list
            }
            seenByLoading = false
        }
        fun jumpToMessage(targetId: String?, fallbackText: String?) {
            val idx = when {
                !targetId.isNullOrBlank() -> messages.indexOfFirst { it.id == targetId }
                !fallbackText.isNullOrBlank() -> messages.indexOfLast {
                    !it.unsent && (it.text == fallbackText || chatReplyPreviewText(it) == fallbackText)
                }
                else -> -1
            }
            if (idx >= 0) {
                val hitId = messages[idx].id
                roomScope.launch {
                    listState.animateScrollToItem((idx + 2).coerceIn(0, (messages.size + 1).coerceAtLeast(0)))
                    highlightedMsgId = hitId
                }
            } else {
                onToast("Original message not found in this view")
            }
        }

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
            if (openThread != null) onEnterChatRoom(openThread.id)
            onDispose {
                if (openThread != null) {
                    if (isLocalTyping) {
                        onTypingSignal(openThread.id, false)
                        isLocalTyping = false
                    }
                    onLeaveChatRoom(openThread.id)
                }
                voiceRecorder.cancel()
                voicePlayer.stop()
                isRecordingVoice = false
            }
        }
        LaunchedEffect(openThread?.id, messages.size, openThread?.unread) {
            val tid = openThread?.id ?: return@LaunchedEffect
            val unreadCount = openThread?.unread ?: 0
            val unseenIncomingId = messages.lastOrNull { it.sender == "them" && !it.unsent && it.status != "seen" }?.id
            if (unseenIncomingId != null || unreadCount > 0) {
                val markKey = "$tid|$unreadCount|${unseenIncomingId.orEmpty()}"
                if (markKey != lastMarkedReadKey) {
                    lastMarkedReadKey = markKey
                    onMarkRead(tid)
                }
            }
        }
        LaunchedEffect(draftField.text, isLocalTyping, openThread?.id) {
            val tid = openThread?.id ?: return@LaunchedEffect
            if (!isLocalTyping) return@LaunchedEffect
            kotlinx.coroutines.delay(3500L)
            if (isLocalTyping) {
                isLocalTyping = false
                lastTypingSentMs = 0L
                onTypingSignal(tid, false)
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
        val totalItems = messages.size + 2
        val chatDensity = LocalDensity.current
        val chatImeInsets = WindowInsets.ime
        val chatImeOpen by remember(chatImeInsets, chatDensity) {
            derivedStateOf { chatImeInsets.getBottom(chatDensity) > 0 }
        }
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
        LaunchedEffect(chatImeOpen) {
            if (chatImeOpen && !showScrollToBottom && totalItems > 0) {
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
                                        val orgName = openThread?.affiliatedOrg
                                        if (!orgName.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = orgName, avatarUrl = openThread?.affiliatedOrgAvatarUrl, size = 13.5.dp)
                                        }
                                    }
                                    val roomTypers = openThread?.let { typingByConversation[it.id].orEmpty() }.orEmpty()
                                    val headerTypingLabel = when {
                                        roomTypers.isEmpty() -> null
                                        roomTypers.size == 1 -> if (openThread?.type == "group") "${roomTypers[0].name.substringBefore(" ")} is typing..." else "typing..."
                                        else -> "${roomTypers.take(2).joinToString(", ") { it.name.substringBefore(" ") }} typing..."
                                    }
                                    Text(
                                        headerTypingLabel ?: roomSub,
                                        color = if (headerTypingLabel != null) p.brand else p.inkMuted,
                                        fontWeight = if (headerTypingLabel != null) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (openThread?.isGlobalSquare == true && openThread.isAdmin) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .clickable { showSquareManage = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.ShieldCheckFill, contentDescription = "Manage The Square", tint = p.brand, modifier = Modifier.size(17.dp))
                                }
                            }
                            if (openThread?.isGlobalSquare != true) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable {
                                        val handle = openThread?.peerHandle?.trim()?.removePrefix("@").orEmpty()
                                        when {
                                            openThread?.type == "dm" && handle.isNotBlank() -> {
                                                onStartDirectCall(handle, openThread.name.ifBlank { handle }, "voice")
                                            }
                                            openThread?.type == "group" -> {
                                                onStartGroupCall(openThread, "voice")
                                            }
                                            else -> {
                                                activeCallMode = "audio"
                                            }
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
                                        when {
                                            openThread?.type == "dm" && handle.isNotBlank() -> {
                                                onStartDirectCall(handle, openThread.name.ifBlank { handle }, "video")
                                            }
                                            openThread?.type == "group" -> {
                                                onStartGroupCall(openThread, "video")
                                            }
                                            else -> {
                                                activeCallMode = "video"
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.VideoCamera, contentDescription = "Video call", tint = p.inkPrimary, modifier = Modifier.size(17.dp))
                            }
                            }
                        }
                    }
                }

                // Compact WhatsApp-style Pinned Messages Banner
                if (openThread != null && pinnedMessages.isNotEmpty()) {
                    KruzPinnedMessagesBanner(
                        pinnedMessages = pinnedMessages,
                        currentIndex = activePinnedIdx,
                        onCycleAndJump = { target ->
                            jumpToMessage(target.id, null)
                            activePinnedIdx = (activePinnedIdx + 1) % pinnedMessages.size
                        },
                        onOpenAllPinned = { showPinnedSheet = true },
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().background(p.bgCanvas),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 38.dp, start = 14.dp, end = 14.dp),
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        roomTitle,
                                        color = p.inkPrimary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 19.sp,
                                        letterSpacing = (-0.4).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (openThread?.verified == true) {
                                        VerifiedBadge(size = 16.dp, isOrg = openThread.isSquareAvatar, isGov = openThread.isGov)
                                    }
                                    val introOrg = openThread?.affiliatedOrg
                                    if (!introOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = introOrg, avatarUrl = openThread?.affiliatedOrgAvatarUrl, size = 16.dp)
                                    }
                                }
                                Text(
                                    if (openThread != null) "Private conversation with ${openThread.name}" else openChannel?.topic.orEmpty(),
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
                            val isStoryRow = m.storyReply != null || m.text.startsWith("Story reply:", ignoreCase = true)
                            val authorName = m.senderName ?: if (isMine) fallbackSelf else (openThread?.name ?: "Member")
                            val prevAuthor = prev?.takeIf { it.sender != "system" }?.let {
                                it.senderName ?: if (it.sender == "me") fallbackSelf else (openThread?.name ?: "Member")
                            }
                            val nextAuthor = next?.takeIf { it.sender != "system" }?.let {
                                it.senderName ?: if (it.sender == "me") fallbackSelf else (openThread?.name ?: "Member")
                            }
                            val groupedWithPrev = prevAuthor == authorName && m.replyTo == null && !isStoryRow
                            val showAvatar = !isMine && (nextAuthor != authorName || !isDmRoom)
                            val rowFlashColor by animateColorAsState(
                                targetValue = if (highlightedMsgId == m.id) p.brand.copy(alpha = 0.22f) else Color.Transparent,
                                animationSpec = tween(durationMillis = 320),
                                label = "msgFlash",
                            )

                            val baseReactions = if (m.discordReactions.isNotEmpty()) {
                                m.discordReactions
                            } else {
                                m.reactions.map { ChatReactionItem(it, 1, true) }
                            }
                            val isPlaying = voiceState.activeId == m.id && voiceState.isPlaying
                            val isLastOutgoing = isMine && lastOutgoingMsgId == m.id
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
                                                    replyTarget = buildChatReplyRef(
                                                        author = authorName,
                                                        text = chatReplyPreviewText(m),
                                                        message = m,
                                                        openThread = openThread,
                                                        currentUserTier = currentUserTier,
                                                        currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                                        currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                    )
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
                                // ── KRUZ ASYMMETRIC DM & GROUP BUBBLES (No avatar/time overlap!) ──
                                val sr = m.storyReply
                                val isLegacyStory = sr == null && m.text.startsWith("Story reply:", ignoreCase = true)
                                val displayBody = if (sr != null || isLegacyStory) {
                                    m.text.replaceFirst(Regex("^story reply:\\s*", RegexOption.IGNORE_CASE), "").trim().ifBlank { m.text }
                                } else m.text
                                val isGroupDm = openThread?.type == "group"
                                val incomingAvatarUrl = if (isGroupDm) m.senderAvatarUrl else openThread?.avatarUrl
                                val incomingIsSquare = if (isGroupDm) m.senderIsSquare else (openThread?.isSquareAvatar == true)
                                val hasMetaRow = baseReactions.isNotEmpty() || m.edited || pinnedIdSet.contains(m.id) || nextAuthor != authorName || isMine

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(rowFlashColor)
                                        .padding(top = if (groupedWithPrev) 1.dp else 8.dp, bottom = 2.dp),
                                    horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
                                        verticalAlignment = Alignment.Bottom,
                                    ) {
                                        if (!isMine) {
                                            if (showAvatar) {
                                                KruzAvatar(
                                                    initials = authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" },
                                                    colorHex = 0xFF2E323B,
                                                    drawableRes = if (!isGroupDm) openThread?.avatarRes else avatarForName(authorName),
                                                    avatarUrl = incomingAvatarUrl,
                                                    size = 28.dp,
                                                    isSquare = incomingIsSquare,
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
                                            if (isGroupDm && !isMine && !groupedWithPrev) {
                                                val sBadge = resolveChatSenderBadge(
                                                    message = m,
                                                    openThread = openThread,
                                                    currentUserTier = currentUserTier,
                                                    currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                                    currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
                                                ) {
                                                    Text(
                                                        authorName,
                                                        color = senderAccent(authorName, p.isDark, p.brand),
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    if (sBadge.verified) {
                                                        VerifiedBadge(size = 11.5.dp, isOrg = sBadge.isOrg, isGov = sBadge.isGov)
                                                    }
                                                    if (!sBadge.affiliatedOrg.isNullOrBlank()) {
                                                        KruzAffiliateBadge(orgName = sBadge.affiliatedOrg, avatarUrl = sBadge.affiliatedOrgAvatarUrl, size = 11.5.dp)
                                                    }
                                                }
                                            }
                                            if (sr != null || isLegacyStory) {
                                                val storyAuthorHandle = sr?.authorHandle?.takeIf { it.isNotBlank() }
                                                    ?: if (!isMine) currentUserHandle else openThread?.peerHandle.orEmpty()
                                                val storyAuthorName = sr?.authorName?.takeIf { it.isNotBlank() }
                                                    ?: if (!isMine) currentUserName else (openThread?.name ?: authorName)
                                                Text(
                                                    when {
                                                        isMine && !sr?.authorName.isNullOrBlank() -> "You replied to ${sr!!.authorName.substringBefore(" ")}'s story"
                                                        isMine -> "You replied to a story"
                                                        else -> "Replied to your story"
                                                    },
                                                    color = p.inkMuted,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier.padding(bottom = 5.dp),
                                                )
                                                Row(
                                                    modifier = Modifier
                                                        .padding(bottom = 6.dp)
                                                        .clickable {
                                                            onOpenStoryReply(
                                                                sr?.storyId.orEmpty(),
                                                                storyAuthorHandle,
                                                                sr?.mediaUrl,
                                                                sr?.slideType == "video",
                                                                storyAuthorName,
                                                                sr?.textOverlay?.ifBlank { sr.caption }.orEmpty(),
                                                            )
                                                        },
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    if (!isMine) {
                                                        Box(Modifier.width(2.5.dp).height(if (sr != null) 144.dp else 48.dp).clip(CircleShape).background(p.brand))
                                                    }
                                                    if (sr != null) {
                                                        Box(
                                                            modifier = Modifier
                                                                .width(96.dp)
                                                                .height(144.dp)
                                                                .clip(RoundedCornerShape(14.dp))
                                                                .background(
                                                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                                                        listOf(Color(sr.bgHexStart), Color(sr.bgHexEnd)),
                                                                    ),
                                                                )
                                                                .border(1.dp, p.brand.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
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
                                                            Text(
                                                                "View story ›",
                                                                color = Color.White,
                                                                fontSize = 9.5.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                modifier = Modifier
                                                                    .align(Alignment.BottomCenter)
                                                                    .padding(bottom = 6.dp)
                                                                    .clip(CircleShape)
                                                                    .background(Color(0xBB000000))
                                                                    .padding(horizontal = 8.dp, vertical = 2.5.dp),
                                                            )
                                                        }
                                                    } else {
                                                        Row(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(p.brand.copy(alpha = 0.12f))
                                                                .border(1.dp, p.brand.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                                                .padding(horizontal = 11.dp, vertical = 9.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Icon(KruzIcons.SparkleFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                                                            Column {
                                                                Text("Story highlight", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                                Text("Tap to view story ›", color = p.brand, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
                                                            }
                                                        }
                                                    }
                                                    if (isMine) {
                                                        Box(Modifier.width(2.5.dp).height(if (sr != null) 144.dp else 48.dp).clip(CircleShape).background(p.brand))
                                                    }
                                                }
                                            }
                                            val bubbleShape = if (isMine) {
                                                RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 6.dp)
                                            } else {
                                                RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 18.dp)
                                            }
                                            val isStickerMsg = (m.mediaType == "sticker" || m.attachment?.kind == "sticker") && !m.mediaUrl.isNullOrBlank()
                                            val bubbleBg = if (isStickerMsg) Color.Transparent else if (isMine) p.brand else p.bgSubtle
                                            val textInk = if (isMine) Color.White else p.inkPrimary
                                            val subtleInk = if (isMine) Color.White.copy(alpha = 0.78f) else p.inkMuted

                                            Column(
                                                modifier = Modifier
                                                    .clip(bubbleShape)
                                                    .background(bubbleBg)
                                                    .combinedClickable(
                                                        onClick = {
                                                            if (isStickerMsg) {
                                                                inspectedStickerMsg = m
                                                            } else if (m.isVoiceNote) {
                                                                if (!m.mediaUrl.isNullOrBlank()) {
                                                                    voicePlayer.toggle(
                                                                        msgId = m.id,
                                                                        url = m.mediaUrl,
                                                                        durationHintLabel = m.voiceDuration,
                                                                        onFinished = {},
                                                                        onError = { onToast(it) },
                                                                    )
                                                                } else {
                                                                    onToast("Audio unavailable")
                                                                }
                                                            } else {
                                                                editingMsg = null
                                                                replyTarget = buildChatReplyRef(
                                                                    author = authorName,
                                                                    text = displayBody,
                                                                    message = m,
                                                                    openThread = openThread,
                                                                    currentUserTier = currentUserTier,
                                                                    currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                                                    currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                                )
                                                            }
                                                        },
                                                        onLongClick = {
                                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            actionMenuMsgId = m.id
                                                        },
                                                    )
                                                    .padding(
                                                        horizontal = if (isStickerMsg) 2.dp else 14.dp,
                                                        vertical = if (isStickerMsg) 2.dp else 10.dp,
                                                    ),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                if (m.replyTo != null) {
                                                    val rBadge = resolveReplyQuoteBadge(
                                                        reply = m.replyTo,
                                                        messages = messages,
                                                        openThread = openThread,
                                                        currentUserName = currentUserName,
                                                        currentUserTier = currentUserTier,
                                                        currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                                        currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                        messagesById = messagesById,
                                                    )
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .background(if (isMine) Color.Black.copy(alpha = 0.18f) else p.bgCard)
                                                            .clickable { jumpToMessage(m.replyTo.messageId, m.replyTo.text) }
                                                            .padding(horizontal = 9.dp, vertical = 6.dp),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Box(Modifier.width(2.5.dp).height(26.dp).clip(CircleShape).background(if (isMine) Color.White else p.brand))
                                                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                            ) {
                                                                Text(
                                                                    m.replyTo.author,
                                                                    color = if (isMine) Color.White else p.brand,
                                                                    fontSize = 11.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f, fill = false),
                                                                )
                                                                if (rBadge.verified) {
                                                                    VerifiedBadge(size = 11.5.dp, isOrg = rBadge.isOrg, isGov = rBadge.isGov)
                                                                }
                                                                if (!rBadge.affiliatedOrg.isNullOrBlank()) {
                                                                    KruzAffiliateBadge(orgName = rBadge.affiliatedOrg, avatarUrl = rBadge.affiliatedOrgAvatarUrl, size = 11.5.dp)
                                                                }
                                                            }
                                                            com.kruz.app.ui.components.KruzRichText(
                                                                text = com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(m.replyTo.text),
                                                                color = subtleInk,
                                                                fontSize = 12.sp,
                                                                lineHeight = 16.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                }
                                            if (m.isVoiceNote) {
                                                val isActiveTrack = voiceState.activeId == m.id
                                                val isTrackPlaying = isActiveTrack && voiceState.isPlaying
                                                val isTrackBuffering = isActiveTrack && voiceState.isBuffering
                                                val realProgress = if (isActiveTrack) voiceState.progress else 0f
                                                val activeBars = if (isActiveTrack) (VOICE_BAR_HEIGHTS.size * realProgress).roundToInt().coerceIn(0, VOICE_BAR_HEIGHTS.size) else 0
                                                val elapsedSec = if (isActiveTrack) (voiceState.positionMs / 1000L).toInt() else 0
                                                val timerText = if (isActiveTrack) {
                                                    String.format(java.util.Locale.US, "%d:%02d", elapsedSec / 60, elapsedSec % 60)
                                                } else {
                                                    m.voiceDuration ?: "0:05"
                                                }
                                                val speedLabel = when {
                                                    voiceState.speed < 1.25f -> "1x"
                                                    voiceState.speed < 1.75f -> "1.5x"
                                                    else -> "2x"
                                                }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(32.dp)
                                                            .clip(CircleShape)
                                                            .background(if (isMine) Color.White else p.btnSolidBg)
                                                            .clickable {
                                                                if (!m.mediaUrl.isNullOrBlank()) {
                                                                    voicePlayer.toggle(
                                                                        msgId = m.id,
                                                                        url = m.mediaUrl,
                                                                        durationHintLabel = m.voiceDuration,
                                                                        onFinished = {},
                                                                        onError = { onToast(it) },
                                                                    )
                                                                } else {
                                                                    onToast("Audio unavailable")
                                                                }
                                                            },
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        if (isTrackBuffering) {
                                                            androidx.compose.material3.CircularProgressIndicator(
                                                                color = if (isMine) p.brand else p.btnSolidInk,
                                                                strokeWidth = 2.dp,
                                                                modifier = Modifier.size(14.dp),
                                                            )
                                                        } else {
                                                            Icon(
                                                                if (isTrackPlaying) KruzIcons.PauseFill else KruzIcons.PlayFill,
                                                                contentDescription = if (isTrackPlaying) "Pause voice note" else "Play voice note",
                                                                tint = if (isMine) p.brand else p.btnSolidInk,
                                                                modifier = Modifier.size(13.dp),
                                                            )
                                                        }
                                                    }
                                                    Row(
                                                        modifier = Modifier
                                                            .height(32.dp)
                                                            .pointerInput(m.id, m.mediaUrl) {
                                                                detectTapGestures { offset ->
                                                                    val url = m.mediaUrl
                                                                    if (url.isNullOrBlank() || size.width <= 0) {
                                                                        onToast("Audio unavailable")
                                                                        return@detectTapGestures
                                                                    }
                                                                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                                    if (voicePlayer.activeId != m.id) {
                                                                        voicePlayer.play(
                                                                            msgId = m.id,
                                                                            url = url,
                                                                            durationHintLabel = m.voiceDuration,
                                                                            onFinished = {},
                                                                            onError = { onToast(it) },
                                                                        )
                                                                    }
                                                                    voicePlayer.seekToFraction(frac)
                                                                }
                                                            }
                                                            .pointerInput(m.id, m.mediaUrl) {
                                                                detectHorizontalDragGestures { change, _ ->
                                                                    val url = m.mediaUrl
                                                                    if (url.isNullOrBlank() || size.width <= 0) return@detectHorizontalDragGestures
                                                                    change.consume()
                                                                    val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                                                    if (voicePlayer.activeId != m.id) {
                                                                        voicePlayer.play(
                                                                            msgId = m.id,
                                                                            url = url,
                                                                            durationHintLabel = m.voiceDuration,
                                                                            onFinished = {},
                                                                            onError = { onToast(it) },
                                                                        )
                                                                    }
                                                                    voicePlayer.seekToFraction(frac)
                                                                }
                                                            },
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
                                                                    .width(3.dp)
                                                                    .height(bh.dp)
                                                                    .clip(CircleShape)
                                                                    .background(barColor),
                                                            )
                                                        }
                                                    }
                                                    Text(timerText, color = subtleInk, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                                    if (isActiveTrack) {
                                                        Text(
                                                            speedLabel,
                                                            color = if (isMine) p.brand else Color.White,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            modifier = Modifier
                                                                .clip(CircleShape)
                                                                .background(if (isMine) Color.White else p.brand)
                                                                .clickable { voicePlayer.cycleSpeed() }
                                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                                        )
                                                    }
                                                }
                                            } else if (isStickerMsg && !m.mediaUrl.isNullOrBlank()) {
                                                Box(
                                                    modifier = Modifier.size(156.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    com.kruz.app.ui.components.KruzStickerImage(
                                                        url = m.mediaUrl,
                                                        isAnimated = m.mediaUrl.substringBefore('?').endsWith(".gif", ignoreCase = true) || m.attachment?.isVideo == true,
                                                        contentDescription = m.attachment?.label?.ifBlank { "Sticker" } ?: "Sticker",
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            } else if (m.mediaType == "gif" && !m.mediaUrl.isNullOrBlank()) {
                                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(220.dp)
                                                            .heightIn(min = 120.dp, max = 240.dp)
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(p.bgCard),
                                                    ) {
                                                        com.kruz.app.ui.components.KruzAnimatedImage(
                                                            url = m.mediaUrl,
                                                            contentDescription = "GIF",
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )
                                                        Text(
                                                            "GIF",
                                                            color = Color.White,
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            modifier = Modifier
                                                                .align(Alignment.BottomStart)
                                                                .padding(6.dp)
                                                                .clip(RoundedCornerShape(4.dp))
                                                                .background(Color(0x99000000))
                                                                .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                                        )
                                                    }
                                                    if (displayBody.isNotBlank()) {
                                                        KruzRichText(
                                                            text = displayBody,
                                                            color = textInk,
                                                            fontSize = 14.sp,
                                                            lineHeight = 19.sp,
                                                            jumboIfEmojiOnly = false,
                                                        )
                                                    }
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
                                                                        authorVerified = if (isMine) currentUserTier != SubscriptionTier.FREE else (openThread?.verified == true),
                                                                        authorIsOrg = if (isMine) (selfIsSquare || currentUserTier.isOrg) else (openThread?.isSquareAvatar == true),
                                                                        authorIsGov = if (isMine) currentUserTier.isGov else (openThread?.isGov == true),
                                                                        authorAffiliatedOrg = if (isMine) currentUserAffiliatedOrg else openThread?.affiliatedOrg,
                                                                        authorAffiliatedOrgAvatarUrl = if (isMine) currentUserAffiliatedOrgAvatarUrl else openThread?.affiliatedOrgAvatarUrl,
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
                                                                        authorVerified = if (isMine) currentUserTier != SubscriptionTier.FREE else (openThread?.verified == true),
                                                                        authorIsOrg = if (isMine) (selfIsSquare || currentUserTier.isOrg) else (openThread?.isSquareAvatar == true),
                                                                        authorIsGov = if (isMine) currentUserTier.isGov else (openThread?.isGov == true),
                                                                        authorAffiliatedOrg = if (isMine) currentUserAffiliatedOrg else openThread?.affiliatedOrg,
                                                                        authorAffiliatedOrgAvatarUrl = if (isMine) currentUserAffiliatedOrgAvatarUrl else openThread?.affiliatedOrgAvatarUrl,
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
                                                        val vidDur = m.attachment?.durationLabel
                                                        if (!vidDur.isNullOrBlank()) {
                                                            Text(
                                                                vidDur,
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
                                                val fallbackPost = if (pa.authorAffiliatedOrg.isNullOrBlank()) {
                                                    feedPosts.firstOrNull { (!pa.postId.isNullOrBlank() && it.id == pa.postId) || (!pa.authorHandle.isNullOrBlank() && it.handle.equals(pa.authorHandle.removePrefix("@"), ignoreCase = true)) }
                                                } else null
                                                val fallbackSquad = if (pa.authorAffiliatedOrg.isNullOrBlank() && fallbackPost == null) {
                                                    feedSquads.firstOrNull { !it.anonymousMask && ((!pa.postId.isNullOrBlank() && it.id == pa.postId) || (!pa.authorHandle.isNullOrBlank() && it.author.equals(pa.authorHandle.removePrefix("@"), ignoreCase = true))) }
                                                } else null
                                                val resolvedAffOrg = pa.authorAffiliatedOrg?.takeIf { it.isNotBlank() }
                                                    ?: fallbackPost?.affiliatedOrg?.takeIf { it.isNotBlank() }
                                                    ?: fallbackSquad?.affiliatedOrg?.takeIf { it.isNotBlank() }
                                                val resolvedAffUrl = pa.authorAffiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() }
                                                    ?: fallbackPost?.affiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() }
                                                    ?: fallbackSquad?.affiliatedOrgAvatarUrl?.takeIf { it.isNotBlank() }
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
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                        KruzAvatar(
                                                            initials = (pa.authorName ?: "K").take(2).uppercase(),
                                                            colorHex = 0xFF2E323B,
                                                            drawableRes = null,
                                                            avatarUrl = pa.authorAvatarUrl,
                                                            size = 20.dp,
                                                            isSquare = pa.authorIsSquare,
                                                        )
                                                        Text(
                                                            pa.authorName ?: "Post",
                                                            color = textInk,
                                                            fontSize = 12.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false),
                                                        )
                                                        if (pa.authorVerified) VerifiedBadge(size = 12.dp, isOrg = pa.authorIsSquare, isGov = pa.authorIsGov)
                                                        if (!resolvedAffOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = resolvedAffOrg, avatarUrl = resolvedAffUrl, size = 12.dp)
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
                                                val msgLp = m.linkPreview
                                                val msgCleanBody = if (msgLp != null) com.kruz.app.ui.components.kruzStripPreviewUrl(displayBody, msgLp) else displayBody
                                                if (msgLp != null) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(if (msgCleanBody.isNotBlank()) 6.dp else 0.dp)) {
                                                        if (msgCleanBody.isNotBlank()) {
                                                            Text(msgCleanBody, color = textInk, fontSize = 14.5.sp, lineHeight = 20.sp)
                                                        }
                                                        com.kruz.app.ui.components.KruzLinkPreviewCard(
                                                            preview = msgLp,
                                                            compact = true,
                                                            modifier = Modifier.widthIn(max = 260.dp),
                                                        )
                                                    }
                                                } else {
                                                    val gameMatch = Regex("^\\[KRUZ_GAME:([^:\\]]+):([^:\\]\\s]+)\\s*\\]", RegexOption.IGNORE_CASE).find(displayBody.trim())
                                                    if (gameMatch != null) {
                                                        val gSid = gameMatch.groupValues[1]
                                                        val gType = gameMatch.groupValues[2].lowercase()
                                                        val gTitle = when (gType) {
                                                            "chess" -> "Chess"
                                                            "connect4" -> "Connect 4"
                                                            "checkers" -> "Checkers"
                                                            else -> "Tic-Tac-Toe"
                                                        }
                                                        Row(
                                                            modifier = Modifier
                                                                .widthIn(min = 200.dp, max = 250.dp)
                                                                .clip(RoundedCornerShape(14.dp))
                                                                .background(if (isMine) Color.Black.copy(alpha = 0.28f) else Color(0xFF141418))
                                                                .border(1.dp, Color(0xFFFF4F04).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                                                .clickable { activeGameSessionId = gSid }
                                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                        ) {
                                                            Box(
                                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFFFF4F04)),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Icon(KruzIcons.CrownFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(17.dp))
                                                            }
                                                            Column {
                                                                Text("Campus Game · $gTitle", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                                                Text("Tap to play now", color = Color(0xFFFF8A50), fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                                            }
                                                        }
                                                    } else {
                                                        KruzRichText(
                                                            text = displayBody,
                                                            color = textInk,
                                                            fontSize = 14.5.sp,
                                                            lineHeight = 20.sp,
                                                            jumboIfEmojiOnly = true,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        }
                                    }

                                    // Reaction pills + Pin badge + Edited + Timestamp + Sent/Delivered/Seen status
                                    // Offset incoming meta row by avatar slot width so avatar & time NEVER overlap!
                                    if (hasMetaRow) {
                                        Row(
                                            modifier = Modifier.padding(
                                                top = 4.dp,
                                                start = if (!isMine) 40.dp else 4.dp,
                                                end = 4.dp,
                                            ),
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
                                                        KruzRichText(
                                                            text = rx.emoji,
                                                            fontSize = 12.sp,
                                                            lineHeight = 16.sp,
                                                            color = if (rx.reacted) p.brand else p.inkPrimary,
                                                        )
                                                        Text(
                                                            "${rx.count}",
                                                            color = if (rx.reacted) p.brand else p.inkSecondary,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                    }
                                                }
                                            }
                                            if (pinnedIdSet.contains(m.id)) {
                                                Icon(KruzIcons.PushPinFill, contentDescription = "Pinned", tint = p.brand, modifier = Modifier.size(10.dp))
                                            }
                                            if (m.edited) {
                                                Text("Edited", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                            }
                                            if (nextAuthor != authorName || isLastOutgoing) {
                                                Text(m.time, color = p.inkMuted, fontSize = 10.5.sp)
                                            }
                                            if (isMine) {
                                                when (m.status.lowercase()) {
                                                    "seen" -> {
                                                        Icon(KruzIcons.ChecksBold, contentDescription = "Seen", tint = p.brand, modifier = Modifier.size(13.dp))
                                                        if (isLastOutgoing) {
                                                            Text("Seen", color = p.brand, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                                            if (openThread.type != "group") {
                                                                KruzAvatar(openThread.initials, openThread.accentHex, openThread.avatarRes, avatarUrl = openThread.avatarUrl, size = 13.dp, isSquare = openThread.isSquareAvatar)
                                                            }
                                                        }
                                                    }
                                                    "delivered" -> {
                                                        Icon(KruzIcons.ChecksBold, contentDescription = "Delivered", tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                                        if (isLastOutgoing) Text("Delivered", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                                    }
                                                    else -> {
                                                        Icon(KruzIcons.CheckBold, contentDescription = "Sent", tint = p.inkMuted, modifier = Modifier.size(11.dp))
                                                        if (isLastOutgoing) Text("Sent", color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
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
                                                replyTarget = buildChatReplyRef(
                                                    author = authorName,
                                                    text = chatReplyPreviewText(m),
                                                    message = m,
                                                    openThread = openThread,
                                                    currentUserTier = currentUserTier,
                                                    currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                                    currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                                )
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
                                        val rBadge = resolveReplyQuoteBadge(
                                            reply = m.replyTo,
                                            messages = messages,
                                            openThread = openThread,
                                            currentUserName = currentUserName,
                                            currentUserTier = currentUserTier,
                                            currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                                            currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                        )
                                        Row(
                                            modifier = Modifier.clickable { jumpToMessage(m.replyTo.messageId, m.replyTo.text) },
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(Modifier.width(2.dp).height(14.dp).clip(CircleShape).background(p.brand))
                                            Text(m.replyTo.author, color = p.inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (rBadge.verified) {
                                                VerifiedBadge(size = 11.dp, isOrg = rBadge.isOrg, isGov = rBadge.isGov)
                                            }
                                            if (!rBadge.affiliatedOrg.isNullOrBlank()) {
                                                KruzAffiliateBadge(orgName = rBadge.affiliatedOrg, avatarUrl = rBadge.affiliatedOrgAvatarUrl, size = 11.dp)
                                            }
                                            com.kruz.app.ui.components.KruzRichText(
                                                text = ": ${com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(m.replyTo.text)}",
                                                color = p.inkMuted,
                                                fontSize = 11.5.sp,
                                                lineHeight = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                                        val isMine = m.sender == "me"
                                        val msgAvatarUrl = if (isMine) selfAvatarUrl else (m.senderAvatarUrl ?: if (isDmRoom) openThread?.avatarUrl else null)
                                        val msgIsSquare = if (isMine) selfIsSquare else (m.senderIsSquare || (isDmRoom && openThread?.isSquareAvatar == true))
                                        KruzAvatar(
                                            initials = authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2),
                                            colorHex = 0xFF2E323B,
                                            drawableRes = if (isDmRoom) openThread?.avatarRes else avatarForName(authorName),
                                            avatarUrl = msgAvatarUrl,
                                            isSelfAvatar = isMine,
                                            isSquare = msgIsSquare,
                                            size = 32.dp,
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(authorName, color = roleColor, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                                Text(m.time, color = p.inkMuted, fontSize = 11.sp)
                                                if (m.edited) Text("Edited", color = p.inkMuted, fontSize = 10.5.sp)
                                            }
                                            val chGameMatch = Regex("^\\[KRUZ_GAME:([^:\\]]+):([^:\\]\\s]+)\\s*\\]", RegexOption.IGNORE_CASE).find(m.text.trim())
                                            if (chGameMatch != null) {
                                                val gSid = chGameMatch.groupValues[1]
                                                val gType = chGameMatch.groupValues[2].lowercase()
                                                val gTitle = when (gType) {
                                                    "chess" -> "Chess"
                                                    "connect4" -> "Connect 4"
                                                    "checkers" -> "Checkers"
                                                    else -> "Tic-Tac-Toe"
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(Color(0xFF141418))
                                                        .border(1.dp, Color(0xFFFF4F04).copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                                        .clickable { activeGameSessionId = gSid }
                                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Icon(KruzIcons.CrownFill, contentDescription = null, tint = Color(0xFFFF4F04), modifier = Modifier.size(16.dp))
                                                    Text("Campus Game · $gTitle · Tap to play", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                                }
                                            } else {
                                                Text(m.text, color = p.inkPrimary, fontSize = 14.sp, lineHeight = 19.5.sp)
                                            }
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
                                                            KruzRichText(
                                                                text = rx.emoji,
                                                                fontSize = 12.sp,
                                                                lineHeight = 16.sp,
                                                                color = if (rx.reacted) p.brand else p.inkPrimary,
                                                            )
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
                        if (openThread != null) {
                            val activeTypers = typingByConversation[openThread.id].orEmpty()
                            if (activeTypers.isNotEmpty()) {
                                item(key = "typing-indicator-bubble") {
                                    KruzTypingIndicatorRow(
                                        typers = activeTypers,
                                        isGroup = openThread.type == "group",
                                        fallbackAvatarUrl = if (openThread.type != "group") openThread.avatarUrl else null,
                                    )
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
                            "Camera" to KruzIcons.CameraBold,
                            "Game" to KruzIcons.Crown,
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
                                            "Camera" -> showArCamera = true
                                            "Game" -> showGamesHub = true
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
                if (draftFetchingPreview && draftLinkPreview == null && stagedMediaUri == null && editingMsg == null) {
                    Text(
                        "Loading link preview...",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                    )
                }
                val curDraftLp = draftLinkPreview
                if (curDraftLp != null && stagedMediaUri == null && editingMsg == null) {
                    com.kruz.app.ui.components.KruzLinkPreviewCard(
                        preview = curDraftLp,
                        compact = true,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        onRemove = {
                            val typed = com.kruz.app.ui.components.kruzExtractFirstUrl(draft)
                            draftDismissedUrls = buildSet {
                                addAll(draftDismissedUrls)
                                add(curDraftLp.url)
                                if (typed != null) add(typed)
                            }
                            draftLinkPreview = null
                        },
                    )
                }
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
                                Text(com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(em.text), color = p.inkSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    val rBadge = resolveReplyQuoteBadge(
                        reply = rt,
                        messages = messages,
                        openThread = openThread,
                        currentUserName = currentUserName,
                        currentUserTier = currentUserTier,
                        currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                        currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                    )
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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Replying to ${rt.author}", color = p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (rBadge.verified) {
                                        VerifiedBadge(size = 11.5.dp, isOrg = rBadge.isOrg, isGov = rBadge.isGov)
                                    }
                                    if (!rBadge.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = rBadge.affiliatedOrg, avatarUrl = rBadge.affiliatedOrgAvatarUrl, size = 11.5.dp)
                                    }
                                }
                                com.kruz.app.ui.components.KruzRichText(
                                    text = com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(rt.text),
                                    color = p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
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
                                                KruzSupabaseClient.uploadMedia(
                                                    folder = "voice-notes",
                                                    fileName = "vn.m4a",
                                                    bytes = bytes,
                                                    contentType = "audio/mp4",
                                                    context = ctx,
                                                    uploadLabel = "Sending voice note...",
                                                )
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
                } else if (openThread?.isGlobalSquare == true && !openThread.isAdmin && openThread.isReadOnly) {
                    Row(
                        modifier = Modifier.fillMaxWidth().background(p.bgCanvas).padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("The Square is currently read-only. Only admins can post.", color = p.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                } else if (openThread?.isGlobalSquare == true && !openThread.isAdmin && !openThread.mutedUntil.isNullOrBlank() && runCatching { java.time.Instant.parse(openThread.mutedUntil).toEpochMilli() }.getOrDefault(0L) > nowTick) {
                    val minsLeft = ((runCatching { java.time.Instant.parse(openThread.mutedUntil).toEpochMilli() }.getOrDefault(nowTick) - nowTick) / 60_000L).coerceAtLeast(1L)
                    Row(
                        modifier = Modifier.fillMaxWidth().background(p.bgCanvas).padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(KruzIcons.SpeakerSimpleSlash, contentDescription = null, tint = p.crimson, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Timed out in The Square (${minsLeft}m remaining)", color = p.crimson, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
                        com.kruz.app.ui.components.KruzRichTextField(
                            value = draftField,
                            onValueChange = { next ->
                                draftField = next
                                if (openThread != null) {
                                    val now = System.currentTimeMillis()
                                    if (next.text.isBlank()) {
                                        if (isLocalTyping) {
                                            isLocalTyping = false
                                            lastTypingSentMs = 0L
                                            onTypingSignal(openThread.id, false)
                                        }
                                    } else {
                                        val wasIdle = !isLocalTyping
                                        isLocalTyping = true
                                        if (wasIdle || now - lastTypingSentMs >= 2800L) {
                                            lastTypingSentMs = now
                                            onTypingSignal(openThread.id, true)
                                        }
                                        // Snapchat-style push-only typing notification: STRICTLY 1:1 DMs only
                                        if (openThread.type != "group" && !openThread.isGlobalSquare) {
                                            val lastPush = lastDmTypingPushMap[openThread.id] ?: 0L
                                            if (now - lastPush >= 20_000L) {
                                                lastDmTypingPushMap[openThread.id] = now
                                                val targetConvId = openThread.id
                                                roomScope.launch {
                                                    val ok = KruzSupabaseClient.triggerDmTypingPush(targetConvId)
                                                    if (!ok) lastDmTypingPushMap.remove(targetConvId)
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            placeholder = when {
                                stagedMediaUri != null -> "Add a caption..."
                                isSlowModeThrottled -> "Slow mode: wait ${slowModeLeft}s..."
                                openThread != null -> "Message ${if (openThread.isGlobalSquare) openThread.name else openThread.name.substringBefore(" ")}"
                                else -> "Message #${openChannel!!.name}"
                            },
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp),
                            placeholderColor = p.inkMuted,
                            maxLines = 6,
                            modifier = Modifier.weight(1f),
                        )
                        if (isSlowModeThrottled) {
                            Text(
                                "${slowModeLeft}s",
                                color = p.brand,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.brand.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                        if (openThread != null) {
                            Text(
                                "GIF",
                                color = if (gifEmojiSheetTab == "gif") p.brand else p.inkSecondary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .border(1.dp, if (gifEmojiSheetTab == "gif") p.brand else p.inkSecondary, RoundedCornerShape(4.dp))
                                    .clickable { gifEmojiSheetTab = "gif"; showAttachStrip = false; showEmojiStrip = false }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                        Icon(
                            KruzIcons.Smiley,
                            contentDescription = "Emoji",
                            tint = if (showEmojiStrip || gifEmojiSheetTab == "custom") p.brand else p.inkSecondary,
                            modifier = Modifier.size(20.dp).clickable { gifEmojiSheetTab = "custom"; showAttachStrip = false; showEmojiStrip = false },
                        )
                    }
                    val canSend = draft.isNotBlank() || stagedMediaUri != null
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (canSend && !isSlowModeThrottled) p.brand else p.bgCard)
                            .clickable(enabled = !isUploadingMedia && !isSlowModeThrottled) {
                                val pendingUri = stagedMediaUri
                                val pendingIsVid = stagedMediaIsVideo
                                if (pendingUri != null) {
                                    if (openThread?.type == "group" && !isSlowModeExempt(openThread.isAdmin, openThread.isGlobalSquare, openThread.myRole)) {
                                        if (slowModeLeft > 0) {
                                            onToast("Slow mode active. Wait ${slowModeLeft}s.")
                                            return@clickable
                                        }
                                        if (openThread.slowModeSeconds > 0) slowModeLeft = openThread.slowModeSeconds
                                    }
                                    val cap = draft.trim()
                                    stagedMediaUri = null
                                    stagedMediaIsVideo = false
                                    draftField = androidx.compose.ui.text.input.TextFieldValue("")
                                    replyTarget = null
                                    roomScope.launch {
                                        isUploadingMedia = true
                                        val durLabel = if (pendingIsVid) KruzDeviceGallery.resolveVideoDurationLabel(ctx, pendingUri) else ""
                                        val uploadedUrl = if (KruzSupabaseClient.isSignedIn) {
                                            KruzSupabaseClient.uploadMediaUri(
                                                context = ctx,
                                                folder = "chat",
                                                uriString = pendingUri.toString(),
                                                isVideo = pendingIsVid,
                                                uploadLabel = if (pendingIsVid) "Sending chat video..." else "Sending chat photo...",
                                            ) ?: pendingUri.toString()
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
                                        if (openThread.type == "group" && !isSlowModeExempt(openThread.isAdmin, openThread.isGlobalSquare, openThread.myRole)) {
                                            if (slowModeLeft > 0) {
                                                onToast("Slow mode active. Wait ${slowModeLeft}s.")
                                                return@clickable
                                            }
                                            if (openThread.slowModeSeconds > 0) {
                                                slowModeLeft = openThread.slowModeSeconds
                                            }
                                        }
                                        onSendMessage(openThread.id, txt, replyTarget, draftLinkPreview)
                                    } else {
                                        onSendServerMessage(activeServer!!.id, openChannel!!.id, txt, replyTarget)
                                    }
                                    if (openThread != null && isLocalTyping) {
                                        isLocalTyping = false
                                        lastTypingSentMs = 0L
                                        onTypingSignal(openThread.id, false)
                                    }
                                    com.kruz.app.ui.components.KruzCustomEmojiRegistry.trackUsageInText(txt)
                                    draftField = androidx.compose.ui.text.input.TextFieldValue("")
                                    draftLinkPreview = null
                                    draftDismissedUrls = emptySet()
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
                val scq = com.kruz.app.ui.components.activeEmojiShortcodeQuery(draftField.text)
                if (scq != null) {
                    val isDirectDm = openThread != null && openThread.type != "group" && !openThread.isGlobalSquare
                    com.kruz.app.ui.components.KruzEmojiShortcodeSuggestions(
                        query = scq,
                        dmPeerUserId = if (isDirectDm) openThread?.peerUserId else null,
                        onSelect = { em ->
                            val nextText = com.kruz.app.ui.components.insertCustomEmojiTokenAtTail(draftField.text, em)
                            draftField = androidx.compose.ui.text.input.TextFieldValue(
                                nextText,
                                androidx.compose.ui.text.TextRange(nextText.length),
                            )
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }
                }
            }

            gifEmojiSheetTab?.let { tab ->
                if (openThread != null) {
                    val isDirectDm = openThread.type != "group" && !openThread.isGlobalSquare
                    com.kruz.app.ui.components.KruzGifEmojiSheet(
                        initialTab = tab,
                        allowGif = true,
                        dmPeerUserId = if (isDirectDm) openThread.peerUserId else null,
                        dmPeerLabel = if (isDirectDm) openThread.name.substringBefore(" ") else null,
                        onSelectGif = { gif ->
                            onSendAttachment(
                                openThread.id,
                                draft.trim(),
                                gif.url,
                                "gif",
                                false,
                                null,
                                null,
                                false,
                                null,
                                null,
                            )
                            if (isLocalTyping) {
                                isLocalTyping = false
                                lastTypingSentMs = 0L
                                onTypingSignal(openThread.id, false)
                            }
                            draftField = androidx.compose.ui.text.input.TextFieldValue("")
                            gifEmojiSheetTab = null
                        },
                        onSelectSticker = { sticker ->
                            onSendAttachment(
                                openThread.id,
                                "",
                                sticker.imageUrl,
                                "sticker",
                                false,
                                null,
                                ChatAttachment(
                                    kind = "sticker",
                                    label = sticker.title,
                                    body = sticker.packName,
                                    postId = sticker.id,
                                    authorHandle = sticker.creatorHandle,
                                    mediaUrl = sticker.imageUrl,
                                    isVideo = sticker.isAnimated,
                                ),
                                false,
                                null,
                                null,
                            )
                            if (isLocalTyping) {
                                isLocalTyping = false
                                lastTypingSentMs = 0L
                                onTypingSignal(openThread.id, false)
                            }
                            gifEmojiSheetTab = null
                        },
                        onSelectEmoji = { token ->
                            val nextText = draftField.text + token
                            draftField = androidx.compose.ui.text.input.TextFieldValue(
                                nextText,
                                androidx.compose.ui.text.TextRange(nextText.length),
                            )
                            gifEmojiSheetTab = null
                        },
                        onToast = onToast,
                        onDismiss = { gifEmojiSheetTab = null },
                    )
                }
            }

            inspectedStickerMsg?.let { sm ->
                val sUrl = sm.mediaUrl
                if (!sUrl.isNullOrBlank()) {
                    com.kruz.app.ui.components.KruzStickerInfoSheet(
                        stickerId = sm.attachment?.postId,
                        imageUrl = sUrl,
                        title = sm.attachment?.label.orEmpty(),
                        packName = sm.attachment?.body?.ifBlank { "Kruz Stickers" } ?: "Kruz Stickers",
                        creatorHandle = sm.attachment?.authorHandle,
                        onDismiss = { inspectedStickerMsg = null },
                        onToast = onToast,
                    )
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

            if (showArCamera) {
                com.kruz.app.ui.components.KruzArCameraSheet(
                    onPhotoCaptured = { uri, _ ->
                        showArCamera = false
                        stagedMediaUri = uri
                        stagedMediaIsVideo = false
                    },
                    onClose = { showArCamera = false },
                )
            }

            if (showGamesHub) {
                com.kruz.app.ui.components.KruzGamesHubSheet(
                    campus = campus,
                    currentUserId = KruzSupabaseClient.currentUserId.orEmpty(),
                    conversationId = openThread?.id?.takeIf { it.length == 36 },
                    opponentId = openThread?.peerUserId?.takeIf { it.length == 36 },
                    onOpenGame = { sid ->
                        showGamesHub = false
                        activeGameSessionId = sid
                    },
                    onClose = { showGamesHub = false },
                    onToast = onToast,
                )
            }

            activeGameSessionId?.let { gid ->
                com.kruz.app.ui.components.KruzGameBoardSheet(
                    sessionId = gid,
                    currentUserId = KruzSupabaseClient.currentUserId.orEmpty(),
                    onClose = { activeGameSessionId = null },
                    onToast = onToast,
                )
            }

            // Floating Long-Press Reactions + Reply / Copy / Edit / Unsend Card (ZERO Liquid Glass)
            ChatMessageActionAndCallOverlays(
                roomKey = roomKey,
                roomTitle = roomTitle,
                isDmRoom = isDmRoom,
                openThread = openThread,
                activeServer = activeServer,
                openChannel = openChannel,
                messages = messages,
                currentUserName = currentUserName,
                currentUserTier = currentUserTier,
                currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                actionMenuMsgId = actionMenuMsgId,
                activeCallMode = activeCallMode,
                voiceMuted = voiceMuted,
                onDismissActionMenu = { actionMenuMsgId = null },
                onToggleReaction = onToggleReaction,
                onUnsendMessage = onUnsendMessage,
                onEditingMsgChange = { editingMsg = it },
                onReplyTargetChange = { replyTarget = it },
                onDraftFieldChange = { draftField = it },
                onToggleVoiceMuted = { voiceMuted = !voiceMuted },
                onEndCall = { activeCallMode = null },
                onTogglePinMessage = onTogglePinMessage,
                onOpenSeenBy = { target -> seenByMsg = target },
                onRefreshChats = onRefreshChats,
                onToast = onToast,
            )

            if (showPinnedSheet && openThread != null) {
                KruzPinnedMessagesSheet(
                    pinnedMessages = pinnedMessages,
                    maxPins = currentUserTier.maxPinnedMessages(),
                    openThread = openThread,
                    currentUserTier = currentUserTier,
                    currentUserAffiliatedOrg = currentUserAffiliatedOrg,
                    currentUserAffiliatedOrgAvatarUrl = currentUserAffiliatedOrgAvatarUrl,
                    onJumpToMessage = { id -> jumpToMessage(id, null) },
                    onUnpin = { id -> onTogglePinMessage(openThread.id, id) },
                    onDismiss = { showPinnedSheet = false },
                )
            }

            seenByMsg?.let { sm ->
                KruzMessageSeenBySheet(
                    message = sm,
                    readers = seenByReaders,
                    totalMembers = seenByTotalMembers,
                    isLoading = seenByLoading,
                    onOpenProfile = { handle -> onOpenProfile(handle) },
                    onDismiss = { seenByMsg = null },
                )
            }
        }
    }

    // ─── FULL-WIDTH KRUZ BREATHE MESSAGES HUB (No Discord vertical rail!) ──────
    val filteredThreads = threads
        .distinctBy { it.id }
        .filter { t ->
            val qOk = searchQuery.isBlank() || t.name.contains(searchQuery, ignoreCase = true) || t.subtitle.contains(searchQuery, ignoreCase = true)
            val fOk = when (dmFilter) {
                "Unread" -> t.unread > 0
                "Groups" -> t.type != "dm"
                else -> true
            }
            qOk && fOk
        }
        .sortedWith(
            compareByDescending<ChatThreadItem> { it.isGlobalSquare }
                .thenByDescending { it.pinned }
                .thenByDescending { it.lastActivityAtMs }
                .thenByDescending { it.pinnedAtMs },
        )
    val activeNow = threads.distinctBy { it.id }.filter { it.online }
    val totalDmUnread = threads.sumOf { it.unread }

    val renderInbox: @Composable () -> Unit = {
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
                            avatarUrl = srv.avatarUrl,
                            isSquare = true,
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
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp + bottomChromeInsetDp),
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
                                                avatarUrl = t.avatarUrl,
                                                isSquare = t.isSquareAvatar,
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
                        val unreadChatsCount = remember(threads) { threads.count { it.unread > 0 } }
                        val groupsCount = remember(threads) { threads.count { it.type != "dm" } }
                        val reqCount = pendingRequests.size
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("All", "Unread", "Groups", "Requests").forEach { mode ->
                                val active = dmFilter == mode
                                val badgeCount = when (mode) {
                                    "Unread" -> unreadChatsCount
                                    "Groups" -> groupsCount
                                    "Requests" -> reqCount
                                    else -> 0
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { dmFilter = mode }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        mode,
                                        color = if (active) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                        softWrap = false,
                                    )
                                    if (badgeCount > 0) {
                                        Text(
                                            if (badgeCount > 99) "99+" else "$badgeCount",
                                            color = if (active) p.btnSolidInk.copy(alpha = 0.85f) else p.inkMuted,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (dmFilter == "Requests") {
                        if (!requestsLoaded && pendingRequests.isEmpty()) {
                            items(3, key = { "req-skel-$it" }) {
                                com.kruz.app.ui.components.ChatRowSkeleton(isGroup = false)
                            }
                        } else if (pendingRequests.isEmpty()) {
                            item(key = "empty-requests") {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("No message requests", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                    Text(
                                        "Messages from people you don't follow appear here for you to review first.",
                                        color = p.inkMuted,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        } else {
                            items(pendingRequests, key = { "req-${it.conversationId}" }) { req ->
                                val reasonLabel = when (req.reason) {
                                    "campus_match" -> if (!req.campus.isNullOrBlank()) "Same campus · ${req.campus}" else "Same campus"
                                    "verified_sender" -> "Verified account"
                                    "subscriber" -> "Subscriber"
                                    else -> "Not following"
                                }
                                val ageLabel = if (req.accountAgeDays < 1) "New today" else "Joined ${req.accountAgeDays}d ago"
                                val busy = requestBusyId == req.conversationId
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.bgCard)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        KruzAvatar(
                                            initials = req.displayName.take(1).uppercase(),
                                            colorHex = 0xFFFF5A1F,
                                            avatarUrl = req.avatarUrl,
                                            size = 44.dp,
                                            isSquare = req.accountTier.startsWith("org_"),
                                        )
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(req.displayName, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (req.verified) {
                                                    VerifiedBadge(size = 13.dp, isOrg = req.accountTier.startsWith("org_"), isGov = req.accountTier == "gov_school")
                                                }
                                            }
                                            Text(
                                                "@${req.handle} · $reasonLabel · $ageLabel",
                                                color = p.inkMuted,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        com.kruz.app.push.KruzNotificationHelper.sanitizeGameBody(req.lastMessageBody),
                                        color = p.inkSecondary,
                                        fontSize = 13.5.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "Accept",
                                            color = p.btnSolidInk,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.btnSolidBg)
                                                .clickable(enabled = !busy) {
                                                    requestBusyId = req.conversationId
                                                    chatScope.launch {
                                                        KruzSupabaseClient.respondToMessageRequest(req.conversationId, "accept")
                                                            .onSuccess {
                                                                pendingRequests = pendingRequests.filterNot { it.conversationId == req.conversationId }
                                                                onToast("Message request accepted")
                                                            }
                                                            .onFailure { err ->
                                                                onToast(com.kruz.app.util.KruzErrorFormatter.friendly(err))
                                                            }
                                                        requestBusyId = null
                                                    }
                                                }
                                                .padding(horizontal = 16.dp, vertical = 7.dp),
                                        )
                                        Text(
                                            "Delete",
                                            color = p.inkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.bgSubtle)
                                                .clickable(enabled = !busy) {
                                                    requestBusyId = req.conversationId
                                                    chatScope.launch {
                                                        KruzSupabaseClient.respondToMessageRequest(req.conversationId, "decline")
                                                            .onSuccess {
                                                                pendingRequests = pendingRequests.filterNot { it.conversationId == req.conversationId }
                                                                onToast("Request deleted")
                                                            }
                                                            .onFailure { err ->
                                                                onToast(com.kruz.app.util.KruzErrorFormatter.friendly(err))
                                                            }
                                                        requestBusyId = null
                                                    }
                                                }
                                                .padding(horizontal = 16.dp, vertical = 7.dp),
                                        )
                                        Text(
                                            "Block",
                                            color = p.crimson,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.bgSubtle)
                                                .clickable(enabled = !busy) {
                                                    requestBusyId = req.conversationId
                                                    chatScope.launch {
                                                        KruzSupabaseClient.respondToMessageRequest(req.conversationId, "block")
                                                            .onSuccess {
                                                                pendingRequests = pendingRequests.filterNot { it.conversationId == req.conversationId }
                                                                onToast("Blocked @${req.handle}")
                                                            }
                                                            .onFailure { err ->
                                                                onToast(com.kruz.app.util.KruzErrorFormatter.friendly(err))
                                                            }
                                                        requestBusyId = null
                                                    }
                                                }
                                                .padding(horizontal = 16.dp, vertical = 7.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else if (isLoading && filteredThreads.isEmpty()) {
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
                                .combinedClickable(
                                    onClick = {
                                        onMarkRead(t.id)
                                        setRoom(t.id, null)
                                    },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        inboxActionThreadId = t.id
                                    },
                                )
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
                                    if (t.isGlobalSquare) {
                                        Text(
                                            "Global",
                                            color = p.brand,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.brand.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
                                    if (t.isGlobalSquare && t.isReadOnly) {
                                        Icon(KruzIcons.LockSimpleFill, contentDescription = "Read-only", tint = p.inkMuted, modifier = Modifier.size(11.dp))
                                    }
                                    if (t.verified) VerifiedBadge(size = 13.dp, isOrg = t.isSquareAvatar, isGov = t.isGov)
                                    if (!t.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = t.affiliatedOrg, avatarUrl = t.affiliatedOrgAvatarUrl, size = 13.dp)
                                    if (t.encrypted) Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(11.dp))
                                }
                                val displaySub = remember(t.subtitle) {
                                    com.kruz.app.push.KruzNotificationHelper.sanitizeForInAppDisplay(t.subtitle)
                                }
                                com.kruz.app.ui.components.KruzRichText(
                                    text = displaySub,
                                    color = if (t.unread > 0) p.inkPrimary else p.inkSecondary,
                                    fontWeight = if (t.unread > 0) FontWeight.Medium else FontWeight.Normal,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (t.pinned) {
                                        Icon(KruzIcons.PushPinFill, contentDescription = "Pinned", tint = p.brand, modifier = Modifier.size(11.dp))
                                    }
                                    Text(
                                        t.lastTime,
                                        color = if (t.unread > 0) p.brand else p.inkMuted,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (t.unread > 0) FontWeight.Bold else FontWeight.Normal,
                                        softWrap = false,
                                    )
                                }
                                if (t.unread > 0 || t.muted) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (t.muted) {
                                            Icon(
                                                KruzIcons.SpeakerSimpleSlash,
                                                contentDescription = "Muted",
                                                tint = p.inkMuted,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                        if (t.unread > 0) {
                                            Box(
                                                modifier = Modifier
                                                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                                                    .clip(CircleShape)
                                                    .background(p.brand)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    if (t.unread > 99) "99+" else "${t.unread}",
                                                    color = Color.White,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    softWrap = false,
                                                )
                                            }
                                        }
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
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp + bottomChromeInsetDp),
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
                            KruzAvatar(activeServer.initials, activeServer.colorHex, activeServer.avatarRes, avatarUrl = activeServer.avatarUrl, size = 46.dp, isSquare = true)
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
    }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isTwoPane = maxWidth >= 680.dp || layoutInfo.posture == KruzPosture.BOOK
        if (isTwoPane) {
            KruzTwoPaneLayout(
                pane1Weight = 0.36f,
                minPane1Width = 280.dp,
                maxPane1Width = 380.dp,
                pane1 = { renderInbox() },
                pane2 = {
                    when {
                        showRoomInfo && (openThread != null || (activeServer != null && openChannel != null)) -> renderRoomInfo()
                        openThread != null || (activeServer != null && openChannel != null) -> renderRoom()
                        else -> Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(p.bgCanvas)
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(p.bgSubtle),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.ChatCircleFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(26.dp))
                                }
                                Text("Select a conversation", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    "Choose a DM or group on the left, or start a new chat.",
                                    color = p.inkMuted,
                                    fontSize = 13.5.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .clip(CircleShape)
                                        .background(p.btnSolidBg)
                                        .clickable { showNewActionSheet = true }
                                        .padding(horizontal = 20.dp, vertical = 10.dp),
                                ) {
                                    Text("New Message", color = p.btnSolidInk, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                },
            )
        } else if (layoutInfo.isTabletOrWide) {
            com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 720.dp) {
                when {
                    showRoomInfo && (openThread != null || (activeServer != null && openChannel != null)) -> renderRoomInfo()
                    openThread != null || (activeServer != null && openChannel != null) -> renderRoom()
                    else -> renderInbox()
                }
            }
        } else {
            when {
                showRoomInfo && (openThread != null || (activeServer != null && openChannel != null)) -> renderRoomInfo()
                openThread != null || (activeServer != null && openChannel != null) -> renderRoom()
                else -> renderInbox()
            }
        }

        if (showNewActionSheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                onDismiss = { showNewActionSheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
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
                        dmResults.take(5).forEach { u ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        showNewActionSheet = false
                                        onStartDmWithUser(u.id, u.name, u.handle, u.avatarUrl)
                                    }
                                    .padding(horizontal = 4.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                KruzAvatar(u.name.take(2), 0xFF2E323B, null, avatarUrl = u.avatarUrl, isSquare = u.isSquare, size = 36.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(u.name, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("@${u.handle}", color = p.inkMuted, fontSize = 12.sp)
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
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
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
        inboxActionThreadId?.let { tid ->
            val target = threads.firstOrNull { it.id == tid }
            if (target != null) {
                KruzInboxThreadActionSheet(
                    thread = target,
                    pinnedChatsCount = threads.count { it.pinned && !it.isGlobalSquare },
                    maxPinnedChats = currentUserTier.maxPinnedChats(),
                    onTogglePin = { onTogglePinThread(target.id) },
                    onMarkUnread = { onMarkUnread(target.id) },
                    onDeleteOrLeave = {
                        if (target.type == "group") onLeaveGroup(target.id) else onDeleteThread(target.id)
                    },
                    onDismiss = { inboxActionThreadId = null },
                )
            }
        }
        if (showSquareManage) {
            KruzSquareManageSheet(
                onDismiss = { showSquareManage = false },
                onUpdated = onRefreshChats,
                onToast = onToast,
            )
        }
    }
}

@Composable
private fun KruzTypingIndicatorRow(
    typers: List<com.kruz.app.model.TypingUserInfo>,
    isGroup: Boolean,
    fallbackAvatarUrl: String?,
) {
    val p = LocalKruzPalette.current
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "kruzTypingWave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * kotlin.math.PI).toFloat(),
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(durationMillis = 1200, easing = androidx.compose.animation.core.LinearEasing),
            repeatMode = androidx.compose.animation.core.RepeatMode.Restart,
        ),
        label = "typingPhase",
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-8).dp), verticalAlignment = Alignment.CenterVertically) {
            typers.take(3).forEach { tp ->
                Box(
                    modifier = Modifier
                        .border(1.5.dp, p.bgCanvas, CircleShape)
                        .clip(CircleShape),
                ) {
                    KruzAvatar(
                        initials = (tp.name.ifBlank { tp.handle }.ifBlank { "K" }).take(2).uppercase(),
                        colorHex = 0xFF2E323BL,
                        drawableRes = null,
                        avatarUrl = tp.avatarUrl ?: fallbackAvatarUrl,
                        size = 24.dp,
                        isSquare = false,
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (isGroup) {
                val label = if (typers.size == 1) {
                    typers[0].name.substringBefore(" ")
                } else {
                    typers.take(2).joinToString(", ") { it.name.substringBefore(" ") }
                }
                Text(label, color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp))
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 5.dp))
                    .background(p.bgCard)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 5.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for (i in 0..2) {
                    val wave = kotlin.math.sin(phase - i * 0.85f).coerceAtLeast(0f)
                    val liftDp = -4.5f * wave
                    val scale = 0.88f + 0.26f * wave
                    val alpha = 0.42f + 0.58f * wave
                    Box(
                        modifier = Modifier
                            .size(6.5.dp)
                            .graphicsLayer {
                                translationY = liftDp * density
                                scaleX = scale
                                scaleY = scale
                                this.alpha = alpha
                            }
                            .clip(CircleShape)
                            .background(p.inkSecondary),
                    )
                }
            }
        }
    }
}

