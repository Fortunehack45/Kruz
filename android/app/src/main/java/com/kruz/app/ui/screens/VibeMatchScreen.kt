package com.kruz.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import android.os.Build
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.VibePeerItem
import com.kruz.app.push.KruzCallCapsuleBus
import com.kruz.app.push.KruzCallCapsuleEvent
import com.kruz.app.push.KruzLiveCapsuleHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzSwitch
import com.kruz.app.ui.components.KruzTabletopSplitLayout
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.LocalUserIsSquareAvatar
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.util.KruzErrorFormatter
import kotlinx.coroutines.delay
import java.util.Locale

private val VIBE_BG = Color(0xFF0B0C0F)
private val VIBE_BRAND = Color(0xFFFF4F04)
private val VIBE_TOPICS = listOf("Any", "Late Night", "Music", "Tech", "Study", "Banter")
private val VIBE_REGIONS = listOf("All Regions", "Lagos", "Abuja", "UNILAG", "OAU", "UI", "Port Harcourt")

private fun formatCallTimer(sec: Int): String =
    String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)

data class VibeMatchResponse(
    val matched: Boolean = false,
    val queued: Boolean = false,
    val sessionId: String = "",
    val roomKey: String = "",
    val peer: VibePeerItem? = null,
    val selfAnonymous: Boolean = false,
)

fun parseVibePeerJson(obj: JSONObject?): VibePeerItem? {
    if (obj == null) return null
    val id = KruzSupabaseClient.optClean(obj, "id") ?: return null
    val isAnon = obj.optBoolean("is_anonymous", false)
    val handle = if (isAnon) "anonymous" else KruzSupabaseClient.optClean(obj, "handle").orEmpty()
    val name = if (isAnon) "Anonymous" else (
        KruzSupabaseClient.optClean(obj, "display_name")
            ?: KruzSupabaseClient.optClean(obj, "name")
            ?: handle.ifBlank { "Kruz Member" }
        )
    val tier = if (isAnon) "free" else (KruzSupabaseClient.optClean(obj, "account_tier") ?: "free").lowercase()
    val shape = if (isAnon) "circle" else (KruzSupabaseClient.optClean(obj, "avatar_shape") ?: "square").lowercase()
    val avatarUrl = if (isAnon) null else KruzSupabaseClient.optClean(obj, "avatar_url")
    val initials = if (isAnon) "?" else name.split(Regex("\\s+")).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").take(2).ifBlank { "KV" }
    return VibePeerItem(
        id = id,
        name = name,
        handle = handle,
        campus = KruzSupabaseClient.optClean(obj, "campus") ?: "Nigeria",
        course = if (isAnon) "" else (KruzSupabaseClient.optClean(obj, "department") ?: "Campus"),
        level = if (isAnon) "" else KruzSupabaseClient.optClean(obj, "academic_level").orEmpty(),
        initials = initials,
        accentHex = if (isAnon) 0xFF2C2C32 else 0xFF2E323B,
        avatarUrl = avatarUrl,
        isSquareAvatar = !isAnon && tier.startsWith("org_") && shape == "square",
        posterUrl = avatarUrl,
        interest = KruzSupabaseClient.optClean(obj, "topic") ?: "Any",
        icebreaker = "What's keeping you up tonight?",
        verified = !isAnon && tier != "free" && tier.isNotBlank(),
        isOrg = !isAnon && tier.startsWith("org_"),
        isGov = !isAnon && tier.startsWith("gov_"),
        affiliatedOrg = if (isAnon) null else KruzSupabaseClient.optClean(obj, "affiliated_org"),
        affiliatedOrgAvatarUrl = if (isAnon) null else KruzSupabaseClient.optClean(obj, "affiliated_org_avatar_url"),
        isAnonymous = isAnon,
    )
}

fun parseVibeMatchResponse(obj: JSONObject?): VibeMatchResponse {
    if (obj == null) return VibeMatchResponse()
    val matched = obj.optBoolean("matched", false)
    val queued = obj.optBoolean("queued", !matched)
    val sessionId = KruzSupabaseClient.optClean(obj, "session_id").orEmpty()
    val rawRoomKey = KruzSupabaseClient.optClean(obj, "room_key").orEmpty()
    val roomKey = when {
        rawRoomKey.isNotBlank() -> rawRoomKey
        sessionId.isNotBlank() -> "vibe:${sessionId.replace("-", "")}"
        else -> ""
    }
    val peer = parseVibePeerJson(obj.optJSONObject("peer"))
    return VibeMatchResponse(
        matched = matched && peer != null,
        queued = queued,
        sessionId = sessionId,
        roomKey = roomKey,
        peer = peer,
        selfAnonymous = obj.optBoolean("self_anonymous", false),
    )
}

/**
 * Full-bleed editorial VibeMatch v26 (ZERO Liquid Glass / RenderEffect, ZERO radar rings,
 * ZERO glowing orange shield box, ZERO AI sparkle icons).
 */
internal fun shouldApplyVibeMatchAttempt(capturedAttemptId: Int, currentAttemptId: Int): Boolean =
    capturedAttemptId == currentAttemptId

@Composable
fun VibeMatchScreen(
    campus: String,
    peers: List<VibePeerItem> = emptyList(),
    currentUserName: String = "You",
    currentUserHandle: String = "",
    currentUserAvatarUrl: String? = null,
    currentUserIsSquare: Boolean = false,
    currentUserVerified: Boolean = false,
    currentUserIsOrg: Boolean = false,
    currentUserIsGov: Boolean = false,
    currentUserAffiliatedOrg: String? = null,
    currentUserAffiliatedOrgAvatarUrl: String? = null,
    initialPhase: String = "lobby", // "lobby" | "matching" | "connected"
    initialMode: String = "video",  // "video" | "voice"
    incomingSessionEvent: JSONObject? = null,
    incomingSessionNonce: Int = 0,
    incomingVibeMessage: JSONObject? = null,
    incomingVibeMessageNonce: Int = 0,
    onAddFriend: (VibePeerItem) -> Unit = {},
    onOpenDm: (String) -> Unit = {},
    bottomChromeInsetDp: androidx.compose.ui.unit.Dp = 0.dp,
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val layout = LocalKruzLayoutInfo.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    var phase by remember { mutableStateOf(initialPhase) }
    var matchMode by remember { mutableStateOf("vibe") } // "vibe" | "spark"
    var voiceOnly by remember { mutableStateOf(initialMode == "voice") }
    var peerIdx by remember { mutableIntStateOf(0) }
    var liveMatchedPeer by remember { mutableStateOf<VibePeerItem?>(null) }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var activeRoomKey by remember { mutableStateOf<String?>(null) }
    var isQueued by remember { mutableStateOf(false) }
    var matchAttemptId by remember { mutableIntStateOf(0) }
    var privacyVeil by remember { mutableStateOf(false) }
    var frontCamera by remember { mutableStateOf(true) }
    var splitScreen by remember { mutableStateOf(true) }
    var micMuted by remember { mutableStateOf(false) }
    var camOff by remember { mutableStateOf(false) }
    var rtcConnected by remember { mutableStateOf(false) }
    var rtcStatusText by remember { mutableStateOf("Connecting...") }
    var speakingPeerIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var remoteHasVideo by remember { mutableStateOf(false) }
    var localHasVideo by remember { mutableStateOf(false) }
    var chatOpen by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var whispers by remember { mutableStateOf(listOf<Pair<Boolean, String>>()) }
    var addedIds by remember { mutableStateOf(setOf<String>()) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedTopic by remember { mutableStateOf("Any") }
    var filterRegion by remember { mutableStateOf("All Regions") }
    var verifiedOnly by remember { mutableStateOf(true) }
    var anonymousMode by rememberSaveable { mutableStateOf(false) }
    var callSeconds by remember(phase, peerIdx, activeSessionId) { mutableIntStateOf(if (initialPhase == "connected") 84 else 0) }

    val peer = liveMatchedPeer ?: if (peers.isEmpty()) null else peers[peerIdx % peers.size]
    val alreadyAdded = peer != null && addedIds.contains(peer.id)
    val hasCustomFilter = filterRegion != "All Regions" || !verifiedOnly || anonymousMode
    val vibeCapsuleId = activeSessionId?.takeIf { it.isNotBlank() }?.let { "vibe_$it" }
        ?: peer?.id?.takeIf { it.isNotBlank() }?.let { "vibe_$it" }
        ?: "vibe_active"
    val capsuleStartedAtMs = remember(activeSessionId, peer?.id) { System.currentTimeMillis() }

    // 20s queue heartbeat while waiting for a match
    LaunchedEffect(isQueued) {
        if (!isQueued || isRobolectric || !KruzSupabaseClient.isSignedIn) return@LaunchedEffect
        while (isQueued) {
            delay(20_000)
            if (isQueued) {
                runCatching { KruzSupabaseClient.heartbeatVibeQueue() }
            }
        }
    }

    // Sync active VibeMatch Live Capsule with connected session & mute state
    LaunchedEffect(phase, peer?.id, vibeCapsuleId, voiceOnly, micMuted) {
        if (phase == "connected" && peer != null) {
            KruzLiveCapsuleHelper.startOrUpdateOngoingCall(
                context = ctx,
                callId = vibeCapsuleId,
                displayName = peer.name,
                isVideo = !voiceOnly,
                isMuted = micMuted,
                startedAtMs = capsuleStartedAtMs,
            )
        } else {
            KruzLiveCapsuleHelper.stopOngoingCall(ctx, vibeCapsuleId)
        }
    }

    // Leave queue / end active session / stop Live Capsule cleanly on dispose
    DisposableEffect(Unit) {
        onDispose {
            matchAttemptId += 1
            val sid = activeSessionId
            val wasQueued = isQueued
            val capId = sid?.takeIf { it.isNotBlank() }?.let { "vibe_$it" }
                ?: peer?.id?.takeIf { it.isNotBlank() }?.let { "vibe_$it" }
                ?: "vibe_active"
            KruzLiveCapsuleHelper.stopOngoingCall(ctx, capId)
            if (!isRobolectric && KruzSupabaseClient.isSignedIn && (wasQueued || sid != null)) {
                CoroutineScope(Dispatchers.IO).launch {
                    if (wasQueued) runCatching { KruzSupabaseClient.leaveVibeQueue() }
                    if (sid != null) runCatching { KruzSupabaseClient.endVibeSession(sid, "ended") }
                }
            }
        }
    }

    LaunchedEffect(phase, peerIdx, activeSessionId, matchAttemptId) {
        if (phase == "matching" && !KruzSupabaseClient.isSignedIn) {
            val captured = matchAttemptId
            delay(550)
            if (shouldApplyVibeMatchAttempt(captured, matchAttemptId) && phase == "matching") {
                phase = "connected"
            }
        }
    }

    LaunchedEffect(phase, peerIdx, activeSessionId) {
        if (phase == "connected" && peer != null) {
            while (true) {
                delay(1000)
                callSeconds += 1
            }
        }
    }

    fun leaveOrEndToLobby() {
        matchAttemptId += 1
        val sid = activeSessionId
        val wasQueued = isQueued
        val capId = vibeCapsuleId
        KruzLiveCapsuleHelper.stopOngoingCall(ctx, capId)
        isQueued = false
        activeSessionId = null
        activeRoomKey = null
        liveMatchedPeer = null
        whispers = emptyList()
        chatOpen = false
        phase = "lobby"
        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
            scope.launch {
                if (wasQueued) runCatching { KruzSupabaseClient.leaveVibeQueue() }
                if (sid != null) runCatching { KruzSupabaseClient.endVibeSession(sid, "ended") }
            }
        }
    }

    // Bidirectional Live Capsule controls (Mute / End) -> VibeMatch
    LaunchedEffect(vibeCapsuleId, phase) {
        if (phase != "connected") return@LaunchedEffect
        KruzCallCapsuleBus.events.collect { ev ->
            if (ev.callId != vibeCapsuleId) return@collect
            when (ev) {
                is KruzCallCapsuleEvent.ToggleMute -> micMuted = !micMuted
                is KruzCallCapsuleEvent.EndCall -> leaveOrEndToLobby()
            }
        }
    }

    fun startMatch(nextPeer: Boolean = false) {
        val attempt = ++matchAttemptId
        val prevSid = activeSessionId
        val prevCapId = vibeCapsuleId
        if (nextPeer) {
            KruzLiveCapsuleHelper.stopOngoingCall(ctx, prevCapId)
            if (peers.isNotEmpty()) peerIdx = (peerIdx + 1) % peers.size
            liveMatchedPeer = null
            activeSessionId = null
            activeRoomKey = null
            whispers = emptyList()
            chatOpen = false
        }
        phase = "matching"
        if (!isRobolectric && KruzSupabaseClient.isSignedIn) {
            isQueued = true
            scope.launch {
                if (nextPeer && prevSid != null) {
                    runCatching { KruzSupabaseClient.endVibeSession(prevSid, "skipped") }
                }
                val regionArg = if (filterRegion == "All Regions") campus.ifBlank { "ALL" } else filterRegion
                KruzSupabaseClient.joinVibeQueue(
                    mode = if (voiceOnly) "voice" else "video",
                    campus = regionArg,
                    topic = selectedTopic,
                    verifiedOnly = verifiedOnly && !anonymousMode,
                    anonymous = anonymousMode,
                ).onSuccess { obj ->
                    val parsed = parseVibeMatchResponse(obj)
                    if (!shouldApplyVibeMatchAttempt(attempt, matchAttemptId)) {
                        // User tapped Cancel or Next while joinVibeQueue was in flight — undo stale match/queue
                        runCatching { KruzSupabaseClient.leaveVibeQueue() }
                        if (parsed.matched && parsed.sessionId.isNotBlank()) {
                            runCatching { KruzSupabaseClient.endVibeSession(parsed.sessionId, "cancelled") }
                        }
                        return@onSuccess
                    }
                    if (parsed.matched && parsed.peer != null) {
                        isQueued = false
                        activeSessionId = parsed.sessionId.ifBlank { null }
                        activeRoomKey = parsed.roomKey.ifBlank { null }
                        liveMatchedPeer = parsed.peer
                        whispers = emptyList()
                        phase = "connected"
                    } else {
                        isQueued = true
                        phase = "connected"
                    }
                }.onFailure { err ->
                    if (!shouldApplyVibeMatchAttempt(attempt, matchAttemptId)) return@onFailure
                    isQueued = false
                    phase = "lobby"
                    onToast(KruzErrorFormatter.friendly(err, "Could not start VibeMatch."))
                }
            }
        }
    }

    // Handle Realtime vibe_sessions INSERT/UPDATE events (instant pairing + partner Next/disconnect teardown)
    LaunchedEffect(incomingSessionNonce) {
        val ev = incomingSessionEvent ?: return@LaunchedEffect
        if (incomingSessionNonce == 0) return@LaunchedEffect
        val myUid = KruzSupabaseClient.currentUserId.orEmpty()
        val userA = KruzSupabaseClient.optClean(ev, "user_a").orEmpty()
        val userB = KruzSupabaseClient.optClean(ev, "user_b").orEmpty()
        if (myUid.isNotBlank() && userA != myUid && userB != myUid) return@LaunchedEffect

        val sid = KruzSupabaseClient.optClean(ev, "id").orEmpty()
        val status = (KruzSupabaseClient.optClean(ev, "status") ?: "active").lowercase()
        val rKey = KruzSupabaseClient.optClean(ev, "room_key")
            ?: sid.takeIf { it.isNotBlank() }?.let { "vibe:${it.replace("-", "")}" }.orEmpty()

        if (status == "active" && sid.isNotBlank()) {
            if (activeSessionId != sid && (isQueued || phase == "matching" || (phase == "connected" && peer == null))) {
                val partnerId = if (userA == myUid) userB else userA
                var resolvedPeer: VibePeerItem? = null
                if (partnerId.isNotBlank() && !isRobolectric) {
                    val arr = runCatching { KruzSupabaseClient.fetchProfilesByIds(listOf(partnerId)) }.getOrNull()
                    resolvedPeer = parseVibePeerJson(arr?.optJSONObject(0))
                }
                if (resolvedPeer == null && partnerId.isNotBlank()) {
                    resolvedPeer = VibePeerItem(
                        id = partnerId,
                        name = "Kruz Match",
                        campus = filterRegion,
                        course = "Campus",
                        level = "",
                        initials = "KM",
                        accentHex = 0xFF2E323B,
                        interest = selectedTopic,
                        icebreaker = "What's keeping you up tonight?",
                    )
                }
                if (resolvedPeer != null) {
                    isQueued = false
                    activeSessionId = sid
                    activeRoomKey = rKey.ifBlank { null }
                    liveMatchedPeer = resolvedPeer
                    whispers = emptyList()
                    phase = "connected"
                }
            }
        } else if (status in setOf("ended", "skipped", "reported") && sid == activeSessionId) {
            activeSessionId = null
            activeRoomKey = null
            liveMatchedPeer = null
            whispers = emptyList()
            chatOpen = false
            if (status == "skipped") {
                onToast("Partner moved to next. Finding a new match...")
                startMatch(nextPeer = false)
            } else {
                isQueued = false
                phase = "lobby"
                onToast("VibeMatch ended")
            }
        }
    }

    // Handle Realtime vibe_messages INSERT events for live ephemeral whispers
    LaunchedEffect(incomingVibeMessageNonce) {
        val msgObj = incomingVibeMessage ?: return@LaunchedEffect
        if (incomingVibeMessageNonce == 0) return@LaunchedEffect
        val sid = KruzSupabaseClient.optClean(msgObj, "session_id").orEmpty()
        val senderId = KruzSupabaseClient.optClean(msgObj, "sender_id").orEmpty()
        val body = KruzSupabaseClient.optClean(msgObj, "body").orEmpty()
        val myUid = KruzSupabaseClient.currentUserId.orEmpty()
        if (sid.isNotBlank() && sid == activeSessionId && body.isNotBlank() && senderId != myUid) {
            whispers = whispers + (false to body)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(VIBE_BG)) {
        when (phase) {
            "lobby" -> {
                if (matchMode == "spark") {
                    CampusSparkPanel(
                        campus = campus,
                        bottomChromeInsetDp = bottomChromeInsetDp,
                        onOpenChat = onOpenDm,
                        onToast = onToast,
                    )
                } else {
                // Background: full-bleed viewfinder (Video) or calm matte stage (Voice)
                if (!voiceOnly) {
                    com.kruz.app.ui.components.KruzLiveCameraView(
                        frontCamera = frontCamera,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (privacyVeil) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xE00C0E13)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(bottom = 110.dp),
                            ) {
                                Icon(
                                    KruzIcons.EyeSlashFill,
                                    contentDescription = null,
                                    tint = Color(0xFFD1D5DB),
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    "Camera hidden until match",
                                    color = Color(0xFFE5E7EB),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    // Clean top & bottom legibility gradients (no blur)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(124.dp)
                            .align(Alignment.TopCenter)
                            .background(Brush.verticalGradient(listOf(Color(0xA6000000), Color.Transparent))),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                            .align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF008090C)))),
                    )
                } else {
                    // Calm matte Voice Match stage (ZERO radar rings, ZERO glowing orange pill)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(VIBE_BG)
                            .padding(bottom = 140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            val selfRingShape = if (LocalUserIsSquareAvatar.current) RoundedCornerShape(24.dp) else CircleShape
                            Box(
                                modifier = Modifier
                                    .size(104.dp)
                                    .clip(selfRingShape)
                                    .border(1.5.dp, Color.White.copy(alpha = 0.14f), selfRingShape)
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                KruzAvatar("K", 0xFF2E323B, size = 96.dp, isSelfAvatar = true)
                            }
                            Row(
                                modifier = Modifier.height(18.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf(7, 13, 18, 11, 8).forEach { barH ->
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(barH.dp)
                                            .clip(CircleShape)
                                            .background(VIBE_BRAND),
                                    )
                                }
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        currentUserName.ifBlank { "You" },
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (currentUserVerified || currentUserIsOrg || currentUserIsGov) {
                                        VerifiedBadge(size = 13.dp, isOrg = currentUserIsOrg, isGov = currentUserIsGov)
                                    }
                                    if (!currentUserAffiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(
                                            orgName = currentUserAffiliatedOrg,
                                            avatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                            size = 13.5.dp,
                                        )
                                    }
                                }
                                Text(
                                    "Voice Match",
                                    color = Color.White,
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.5).sp,
                                )
                                Text(
                                    "Audio only · Camera stays off",
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    }
                }

                // Floating Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(start = 16.dp, end = 16.dp, top = 54.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showFilterSheet = true },
                    ) {
                        Text(
                            "VibeMatch",
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Box(Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF22C55E)))
                            Text(
                                if (peers.isNotEmpty()) "${peers.size} online · $filterRegion" else "Live · $filterRegion",
                                color = Color.White.copy(alpha = 0.82f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Icon(
                                KruzIcons.CaretDownBold,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.size(10.dp),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!voiceOnly) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x9E12141A))
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                    .clickable { frontCamera = !frontCamera },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.CameraRotateFill, contentDescription = "Flip camera", tint = Color.White, modifier = Modifier.size(17.dp))
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(if (privacyVeil) Color.White else Color(0x9E12141A))
                                    .border(1.dp, Color.White.copy(alpha = if (privacyVeil) 1f else 0.12f), CircleShape)
                                    .clickable { privacyVeil = !privacyVeil },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (privacyVeil) KruzIcons.EyeSlashFill else KruzIcons.ShieldCheckFill,
                                    contentDescription = "Hide camera until match",
                                    tint = if (privacyVeil) VIBE_BG else Color.White,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0x9E12141A))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                .clickable { showFilterSheet = true },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.SlidersHorizontal, contentDescription = "Match filters", tint = Color.White, modifier = Modifier.size(17.dp))
                            if (hasCustomFilter) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = (-7).dp, y = 7.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(VIBE_BRAND),
                                )
                            }
                        }
                    }
                }

                // Bottom Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 18.dp + bottomChromeInsetDp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .width(184.dp)
                            .height(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xC714161C))
                            .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                            .padding(3.dp),
                    ) {
                        listOf(false to "Video", true to "Voice").forEach { (isVoice, label) ->
                            val active = voiceOnly == isVoice
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(if (active) Color.White else Color.Transparent)
                                    .clickable { voiceOnly = isVoice },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    if (isVoice) KruzIcons.WaveformBold else KruzIcons.VideoCameraFill,
                                    contentDescription = null,
                                    tint = if (active) VIBE_BG else Color(0xFFC7CCD6),
                                    modifier = Modifier.size(13.5.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    label,
                                    color = if (active) VIBE_BG else Color(0xFFC7CCD6),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        items(VIBE_TOPICS, key = { it }) { topic ->
                            val active = selectedTopic == topic
                            Text(
                                topic,
                                color = if (active) VIBE_BG else Color(0xFFD1D5DB),
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (active) Color.White else Color(0xB8161820))
                                    .border(1.dp, if (active) Color.White else Color.White.copy(alpha = 0.10f), CircleShape)
                                    .clickable { selectedTopic = topic }
                                    .padding(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(Color.White)
                                .clickable { startMatch(false) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                if (voiceOnly) "Start voice match" else "Start video match",
                                color = VIBE_BG,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                            Spacer(Modifier.width(8.dp))
                            Icon(KruzIcons.ArrowRightBold, contentDescription = null, tint = VIBE_BG, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            "Verified accounts · Instant skip anytime",
                            color = Color.White.copy(alpha = 0.58f),
                            fontSize = 11.5.sp,
                        )
                    }
                }
                }

                // Centered Live Vibe | Spark mode switcher
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 8.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC12141A))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    listOf("vibe" to "Live Vibe", "spark" to "Spark").forEach { (id, label) ->
                        val active = matchMode == id
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) VIBE_BRAND else Color.Transparent)
                                .clickable { matchMode = id }
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                        ) {
                            Text(label, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }

            "matching" -> {
                val transition = rememberInfiniteTransition(label = "vibeArc")
                val angle by transition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
                    label = "arcRot",
                )
                Box(modifier = Modifier.fillMaxSize().background(VIBE_BG), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        Box(modifier = Modifier.size(96.dp), contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.10f),
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                                drawArc(
                                    color = VIBE_BRAND,
                                    startAngle = angle,
                                    sweepAngle = 90f,
                                    useCenter = false,
                                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                                )
                            }
                            KruzAvatar("K", 0xFF2E323B, size = 80.dp, isSelfAvatar = true)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Finding someone...", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                            Text("$filterRegion · $selectedTopic", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .clickable { leaveOrEndToLobby() }
                                .padding(horizontal = 24.dp, vertical = 10.dp),
                        ) {
                            Text("Cancel", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            else -> {
                // Connected Video OR Voice Call (or calm waiting queue when no peers online yet)
                if (peer == null) {
                    Box(modifier = Modifier.fillMaxSize().background(VIBE_BG), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.06f))
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.WaveformBold, contentDescription = null, tint = VIBE_BRAND, modifier = Modifier.size(26.dp))
                            }
                            Text("Waiting for a live match", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "No one else is in the ${if (voiceOnly) "Voice" else "Video"} queue right now ($filterRegion · $selectedTopic). You will pair automatically as soon as someone joins.",
                                color = Color(0xFF9CA3AF),
                                fontSize = 13.5.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                    .clickable { leaveOrEndToLobby() }
                                    .padding(horizontal = 26.dp, vertical = 10.dp),
                            ) {
                                Text("Back to lobby", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                val myUid = com.kruz.app.data.KruzSupabaseClient.currentUserId.orEmpty()
                val vibeRoomId = remember(myUid, peer.id, activeRoomKey) {
                    activeRoomKey?.takeIf { it.isNotBlank() } ?: run {
                        val ids = listOf(myUid.ifBlank { "local" }, peer.id).sorted()
                        val raw = "vibe:${ids[0]}_${ids[1]}".replace(Regex("[^A-Za-z0-9:_-]"), "")
                        raw.take(72)
                    }
                }
                val sendWhisper: (String) -> Unit = { text ->
                    val clean = text.trim()
                    if (clean.isNotEmpty()) {
                        whispers = whispers + (true to clean)
                        val sid = activeSessionId
                        if (!sid.isNullOrBlank() && !isRobolectric && KruzSupabaseClient.isSignedIn) {
                            scope.launch { runCatching { KruzSupabaseClient.sendVibeMessage(sid, clean) } }
                        }
                    }
                }
                val reportAndLeave: () -> Unit = {
                    matchAttemptId += 1
                    KruzLiveCapsuleHelper.stopOngoingCall(ctx, vibeCapsuleId)
                    val sid = activeSessionId
                    if (!sid.isNullOrBlank() && !isRobolectric && KruzSupabaseClient.isSignedIn) {
                        scope.launch { runCatching { KruzSupabaseClient.reportVibeSession(sid, "reported") } }
                    }
                    activeSessionId = null
                    activeRoomKey = null
                    liveMatchedPeer = null
                    isQueued = false
                    whispers = emptyList()
                    chatOpen = false
                    phase = "lobby"
                    onToast("Report submitted")
                }

                val selfDisplayName = currentUserName.ifBlank { "You" }
                val selfInitials = remember(selfDisplayName) {
                    selfDisplayName.split(Regex("\\s+")).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").take(2).ifBlank { "K" }
                }
                val cleanSelfHandle = currentUserHandle.trim().removePrefix("@")
                val selfSpeaking = !micMuted && speakingPeerIds.any { it == myUid || it == "__self__" }
                val peerSpeaking = speakingPeerIds.any { it != myUid && it != "__self__" }

                val stageContent: @Composable BoxScope.() -> Unit = {
                    // Layer 1: Matte 50/50 Two-Sides Fallback Stage (Peer Left | You Right)
                    Row(modifier = Modifier.fillMaxSize().background(Color(0xFF06070A))) {
                        // Left Half: Matched Peer Fallback
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(Color(0xFF11131A)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (voiceOnly || !remoteHasVideo) {
                                val peerRingShape = if (peer.isSquareAvatar) RoundedCornerShape(24.dp) else CircleShape
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(bottom = 28.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .clip(peerRingShape)
                                            .border(
                                                width = if (peerSpeaking) 2.5.dp else 1.5.dp,
                                                color = if (peerSpeaking) VIBE_BRAND else Color.White.copy(alpha = 0.14f),
                                                shape = peerRingShape,
                                            )
                                            .padding(4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KruzAvatar(
                                            initials = peer.initials,
                                            colorHex = peer.accentHex,
                                            drawableRes = peer.avatarRes,
                                            avatarUrl = peer.avatarUrl,
                                            isSquare = peer.isSquareAvatar,
                                            size = 84.dp,
                                        )
                                    }
                                    Text(
                                        if (voiceOnly) "Voice live" else if (rtcConnected) "Camera off" else rtcStatusText,
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        // Subtle center seam
                        Box(modifier = Modifier.width(1.5.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.10f)))

                        // Right Half: You Fallback
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(Color(0xFF151822)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (voiceOnly || camOff || !localHasVideo) {
                                val selfRingShape = if (currentUserIsSquare) RoundedCornerShape(24.dp) else CircleShape
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(bottom = 28.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .clip(selfRingShape)
                                            .border(
                                                width = if (selfSpeaking) 2.5.dp else 1.5.dp,
                                                color = if (selfSpeaking) Color(0xFF22C55E) else Color.White.copy(alpha = 0.14f),
                                                shape = selfRingShape,
                                            )
                                            .padding(4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KruzAvatar(
                                            initials = selfInitials,
                                            colorHex = 0xFF2E323B,
                                            avatarUrl = currentUserAvatarUrl,
                                            isSquare = currentUserIsSquare,
                                            isSelfAvatar = true,
                                            size = 84.dp,
                                        )
                                    }
                                    Text(
                                        if (micMuted) "Muted" else if (voiceOnly) "Voice live" else "Camera off",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }

                    // Layer 2: Transparent Live WebRTC 2-Sides Split Overlay (Video Mode)
                    if (!isRobolectric) {
                        com.kruz.app.ui.components.KruzRtcBridge(
                            roomKey = vibeRoomId,
                            mode = "call",
                            role = "caller",
                            displayName = selfDisplayName,
                            muted = micMuted,
                            camOn = !voiceOnly && !camOff,
                            speakerOn = true,
                            facingMode = if (frontCamera) "user" else "environment",
                            layoutMode = "vibe-split",
                            showVideoSurface = !voiceOnly && (remoteHasVideo || !camOff),
                            onConnectionChange = { conn, _, status ->
                                rtcConnected = conn
                                rtcStatusText = status
                            },
                            onSpeakingPeersChange = { speakingPeerIds = it },
                            onRemoteVideoChange = { remoteHasVideo = it },
                            onLocalVideoChange = { localHasVideo = it },
                            modifier = if (!voiceOnly) Modifier.fillMaxSize() else Modifier.size(1.dp),
                        )
                    }

                    // Layer 3: Legibility Scrims & Identity Pills (BOTH Verified & Affiliate Badges!)
                    Row(modifier = Modifier.fillMaxSize()) {
                        // Left Half Overlay: Peer
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(86.dp)
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC7000000)))),
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xB80A0C10))
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                                ) {
                                    Text(
                                        if (peer.isAnonymous) "Anonymous" else peer.name,
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (!peer.isAnonymous && peer.verified) {
                                        VerifiedBadge(size = 12.dp, isOrg = peer.isOrg, isGov = peer.isGov)
                                    }
                                    if (!peer.isAnonymous && !peer.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(
                                            orgName = peer.affiliatedOrg,
                                            avatarUrl = peer.affiliatedOrgAvatarUrl,
                                            size = 12.5.dp,
                                        )
                                    }
                                }
                                Text(
                                    if (peer.isAnonymous) peer.campus else "${if (peer.handle.isNotBlank()) "@${peer.handle} · " else ""}${peer.campus}",
                                    color = Color.White.copy(alpha = 0.72f),
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Spacer(Modifier.width(1.5.dp))

                        // Right Half Overlay: You
                        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                            if (micMuted) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp)
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xC70C0E13))
                                        .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.MicrophoneSlashFill, contentDescription = "Muted", tint = Color(0xFFF87171), modifier = Modifier.size(13.dp))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(86.dp)
                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xC7000000)))),
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xB80A0C10))
                                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                                ) {
                                    Text(
                                        selfDisplayName,
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (currentUserVerified || currentUserIsOrg || currentUserIsGov) {
                                        VerifiedBadge(size = 12.dp, isOrg = currentUserIsOrg, isGov = currentUserIsGov)
                                    }
                                    if (!currentUserAffiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(
                                            orgName = currentUserAffiliatedOrg,
                                            avatarUrl = currentUserAffiliatedOrgAvatarUrl,
                                            size = 12.5.dp,
                                        )
                                    }
                                    Text(
                                        "You",
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.14f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp),
                                    )
                                }
                                if (cleanSelfHandle.isNotBlank()) {
                                    Text(
                                        "@$cleanSelfHandle · $campus",
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                val topHeaderBar: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VIBE_BG)
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (peer.isAnonymous) {
                                Box(
                                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xFF2C2C32)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.EyeSlashFill, contentDescription = "Anonymous", tint = Color(0xFFA1A1AA), modifier = Modifier.size(16.dp))
                                }
                            } else {
                                KruzAvatar(peer.initials, peer.accentHex, peer.avatarRes, avatarUrl = peer.avatarUrl, isSquare = peer.isSquareAvatar, size = 34.dp)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(if (peer.isAnonymous) "Anonymous" else peer.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    if (!peer.isAnonymous && peer.verified) VerifiedBadge(size = 12.5.dp, isOrg = peer.isOrg, isGov = peer.isGov)
                                    if (!peer.isAnonymous && !peer.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = peer.affiliatedOrg, avatarUrl = peer.affiliatedOrgAvatarUrl, size = 13.5.dp)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (rtcConnected) Color(0xFF22C55E) else Color(0xFFF59E0B)))
                                    Text(
                                        "${peer.campus} · ${formatCallTimer(callSeconds)} · ${if (rtcConnected) "Live" else rtcStatusText}",
                                        color = Color.White.copy(alpha = 0.78f),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!peer.isAnonymous) {
                                Text(
                                    if (alreadyAdded) "Added" else "+ Add",
                                    color = if (alreadyAdded) Color.White else VIBE_BG,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (alreadyAdded) Color(0xFF1F2330) else Color.White)
                                        .clickable {
                                            if (!alreadyAdded) {
                                                addedIds = addedIds + peer.id
                                                onAddFriend(peer)
                                            }
                                        }
                                        .padding(horizontal = 13.dp, vertical = 7.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.08f))
                                    .clickable { reportAndLeave() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.FlagFill, contentDescription = "Report", tint = Color.White, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }

                val controlsContent: @Composable ColumnScope.() -> Unit = {
                    if (whispers.isNotEmpty()) {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            whispers.takeLast(3).forEach { (isMe, msg) ->
                                Box(
                                    modifier = Modifier
                                        .align(if (isMe) Alignment.End else Alignment.Start)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isMe) VIBE_BRAND else Color(0xD9151821))
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(msg, color = Color.White, fontSize = 13.sp)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xCC12141A))
                                .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                .clickable { sendWhisper(peer.icebreaker) }
                                .padding(horizontal = 13.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(KruzIcons.ChatCircle, contentDescription = null, tint = Color(0xFFD1D5DB), modifier = Modifier.size(13.dp))
                            Text("Prompt: ${peer.icebreaker}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }

                    if (chatOpen) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(Color(0xE812141A))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicTextField(
                                value = draft,
                                onValueChange = { draft = it },
                                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                                cursorBrush = SolidColor(VIBE_BRAND),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner ->
                                    if (draft.isEmpty()) Text("Send ephemeral message...", color = Color(0xFF9CA3AF), fontSize = 13.5.sp)
                                    inner()
                                },
                            )
                            Icon(
                                KruzIcons.PaperPlaneRightFill,
                                contentDescription = "Send",
                                tint = if (draft.isNotBlank()) VIBE_BRAND else Color(0xFF6B7280),
                                modifier = Modifier.size(18.dp).clickable(enabled = draft.isNotBlank()) {
                                    sendWhisper(draft)
                                    draft = ""
                                },
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .height(58.dp)
                            .clip(RoundedCornerShape(29.dp))
                            .background(Color(0xE812141A))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(29.dp))
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        CallControlButton(
                            icon = if (micMuted) KruzIcons.MicrophoneSlashFill else KruzIcons.MicrophoneFill,
                            active = micMuted,
                            onClick = { micMuted = !micMuted },
                        )
                        CallControlButton(
                            icon = KruzIcons.VideoCameraFill,
                            active = camOff || voiceOnly,
                            onClick = { if (!voiceOnly) camOff = !camOff },
                        )
                        if (!voiceOnly) {
                            CallControlButton(
                                icon = KruzIcons.CameraRotateFill,
                                active = false,
                                onClick = { frontCamera = !frontCamera },
                            )
                        }
                        CallControlButton(
                            icon = KruzIcons.ChatCircleFill,
                            active = chatOpen,
                            activeBg = Color(0x38FF4F04),
                            activeTint = VIBE_BRAND,
                            onClick = { chatOpen = !chatOpen },
                        )
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                                .clickable { leaveOrEndToLobby() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.PhoneDisconnectFill, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(19.dp))
                        }
                        Row(
                            modifier = Modifier
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable { startMatch(true) }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Text("Next", color = VIBE_BG, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                            Icon(KruzIcons.ArrowRightBold, contentDescription = null, tint = VIBE_BG, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                if (layout.posture == KruzPosture.TABLETOP) {
                    Column(modifier = Modifier.fillMaxSize().background(VIBE_BG)) {
                        topHeaderBar()
                        HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.08f))
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            KruzTabletopSplitLayout(
                                topBackground = VIBE_BG,
                                bottomBackground = VIBE_BG,
                                topPane = stageContent,
                                bottomPane = {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .then(
                                                if (bottomChromeInsetDp > 0.dp) {
                                                    Modifier.imePadding().padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + bottomChromeInsetDp)
                                                } else {
                                                    Modifier.kruzImeNavPadding().padding(horizontal = 14.dp, vertical = 14.dp)
                                                },
                                            ),
                                        verticalArrangement = Arrangement.Bottom,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        content = controlsContent,
                                    )
                                },
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize().background(VIBE_BG)) {
                        topHeaderBar()
                        HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.08f))
                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            stageContent()
                        }
                        HorizontalDivider(thickness = 1.dp, color = Color.White.copy(alpha = 0.08f))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(VIBE_BG)
                                .then(
                                    if (bottomChromeInsetDp > 0.dp) {
                                        Modifier.imePadding().padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 12.dp + bottomChromeInsetDp)
                                    } else {
                                        Modifier.kruzImeNavPadding().padding(horizontal = 14.dp, vertical = 12.dp)
                                    },
                                ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            content = controlsContent,
                        )
                    }
                }
                }
            }
        }

        if (showFilterSheet) {
            KruzDraggableSheet(
                defaultHeightFraction = null,
                allowExpand = false,
                scrimMaxAlpha = 0.6f,
                sheetBg = p.sheetBg,
                onDismiss = { showFilterSheet = false },
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("Match filters", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Region or campus", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items((VIBE_REGIONS + campus).distinct(), key = { it }) { c ->
                                val active = filterRegion == c
                                Text(
                                    c,
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { filterRegion = c }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = p.borderHairline)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                            Text("Verified accounts only", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("Match with confirmed profiles first", color = p.inkMuted, fontSize = 12.sp)
                        }
                        KruzSwitch(checked = verifiedOnly && !anonymousMode, onCheckedChange = { verifiedOnly = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                            Text("Join Anonymously", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("Hide your name, handle & photo during match", color = p.inkMuted, fontSize = 12.sp)
                        }
                        KruzSwitch(checked = anonymousMode, onCheckedChange = { anonymousMode = it })
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(p.btnSolidBg)
                            .clickable { showFilterSheet = false },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Done", color = p.btnSolidInk, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun CallControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    activeBg: Color = Color(0x38FFFFFF),
    activeTint: Color = Color.White,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) activeBg else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (active) activeTint else Color(0xFFD1D5DB),
            modifier = Modifier.size(19.dp),
        )
    }
}
