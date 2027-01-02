package com.kruz.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import dev.chrisbanes.haze.HazeState
import java.io.File
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.SpaceItem
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

private data class LiveSpaceParticipant(
    val userId: String,
    val name: String,
    val handle: String,
    val avatarUrl: String?,
    val accountTier: String,
    val isSquare: Boolean,
    val affiliatedOrg: String?,
    val affiliatedOrgAvatarUrl: String?,
    val role: String, // host | cohost | speaker | listener
    val isMuted: Boolean,
    val handRaised: Boolean,
    val speaking: Boolean,
) {
    val isOrg: Boolean get() = accountTier.startsWith("org_")
    val isGov: Boolean get() = accountTier == "gov" || accountTier == "gov_school"
    val verified: Boolean get() = accountTier != "free" && accountTier.isNotBlank()
    val initials: String get() = name.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "U" }
    val roleLabel: String
        get() = when {
            speaking -> "Speaking"
            role == "host" -> "Host · Muted"
            role == "cohost" -> "Co-host"
            role == "speaker" -> "Speaker"
            else -> "Listener"
        }
}

private data class LiveSpaceMessage(
    val id: String,
    val userId: String,
    val name: String,
    val body: String,
)

private data class FloatingReaction(
    val localId: String,
    val emoji: String,
    val xFraction: Float,
)

private val SPACE_QUICK_REACTS = listOf("🔥", "😂", "👏", "💯", "❤️")

/** Full-Screen X-style Live Audio Space Room with matching-shape speaking rings, real mic/moderation controls & live floating reactions. */
@Composable
fun SpaceMiniPlayer(
    space: SpaceItem,
    expanded: Boolean = true,
    isHost: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
    onLeave: () -> Unit,
    onEndSpace: () -> Unit = onLeave,
    onRecordingSaved: (spaceId: String, audioUrl: String, durationSec: Int) -> Unit = { _, _, _ -> },
    externalRtcConnected: Boolean? = null,
    externalRtcSpeakingIds: Set<String>? = null,
    externalIsRecordingAudio: Boolean = false,
    externalIsSavingReplay: Boolean = false,
    onSelfMutedChange: (Boolean) -> Unit = {},
    onStageRoleChange: (Boolean) -> Unit = {},
    onMicPermissionChange: (Boolean) -> Unit = {},
    manageRtcExternally: Boolean = false,
    hazeState: HazeState? = LocalKruzHazeState.current,
    blurEnabled: Boolean = LocalKruzBlurEnabled.current,
    onOpenProfile: (String) -> Unit = {},
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUid = KruzSupabaseClient.currentUserId.orEmpty()
    val isUuidSpace = remember(space.id) { Regex("^[0-9a-fA-F-]{36}$").matches(space.id) }

    // Live WebRTC state (no concurrent MediaRecorder stealing AudioSource.MIC)
    var localRtcConnected by remember(space.id) { mutableStateOf(false) }
    var localRtcSpeakingIds by remember(space.id) { mutableStateOf<Set<String>>(emptySet()) }
    var localIsRecording by remember(space.id) { mutableStateOf(false) }
    val rtcConnected = externalRtcConnected ?: localRtcConnected
    val rtcSpeakingIds = externalRtcSpeakingIds ?: localRtcSpeakingIds
    val isRecordingAudio = if (manageRtcExternally) externalIsRecordingAudio else localIsRecording
    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPerm = granted
        onMicPermissionChange(granted)
        if (!granted) {
            onToast("Allow microphone access to speak in this Space")
        }
    }

    var handRaised by remember(space.id) { mutableStateOf(false) }
    var selfMuted by remember(space.id) { mutableStateOf(!isHost) }
    var draft by remember(space.id) { mutableStateOf("") }
    var confirmEnd by remember(space.id) { mutableStateOf(false) }
    var endRecordingNonce by remember(space.id) { mutableIntStateOf(0) }
    var localIsSavingReplay by remember(space.id) { mutableStateOf(false) }
    val isSavingReplay = if (manageRtcExternally) externalIsSavingReplay else localIsSavingReplay
    var endFallbackJob by remember(space.id) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var modTarget by remember(space.id) { mutableStateOf<LiveSpaceParticipant?>(null) }

    var participants by remember(space.id) { mutableStateOf<List<LiveSpaceParticipant>>(emptyList()) }
    var messages by remember(space.id) { mutableStateOf<List<LiveSpaceMessage>>(emptyList()) }
    var listenerCount by remember(space.id) { mutableIntStateOf(space.listeners.coerceAtLeast(1)) }
    var floatingReactions by remember(space.id) { mutableStateOf<List<FloatingReaction>>(emptyList()) }
    var avatarReactions by remember(space.id) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val seenReactionIds = remember(space.id) { mutableStateOf<Set<String>>(emptySet()) }
    var pollNonce by remember(space.id) { mutableIntStateOf(0) }

    fun spawnFloatingEmoji(emoji: String, userId: String?) {
        val id = "${System.nanoTime()}-${Random.nextInt(1000)}"
        val xFrac = 0.14f + Random.nextFloat() * 0.72f
        floatingReactions = (floatingReactions + FloatingReaction(id, emoji, xFrac)).takeLast(18)
        if (!userId.isNullOrBlank()) {
            avatarReactions = avatarReactions + (userId to emoji)
            scope.launch {
                delay(2_800)
                if (avatarReactions[userId] == emoji) {
                    avatarReactions = avatarReactions - userId
                }
            }
        }
        scope.launch {
            delay(2_600)
            floatingReactions = floatingReactions.filterNot { it.localId == id }
        }
    }

    // Seed initial fallback host tile from SpaceItem so the UI renders instantly before first RPC poll
    val effectiveParticipants = remember(participants, space, selfMuted, isHost, currentUid, handRaised) {
        if (participants.isNotEmpty()) {
            participants
        } else {
            val h = space.speakers.firstOrNull()
            listOf(
                LiveSpaceParticipant(
                    userId = space.hostId.ifBlank { if (isHost) currentUid else "host" },
                    name = h?.name ?: space.hostName.ifBlank { "Host" },
                    handle = space.hostHandle.ifBlank { "host" },
                    avatarUrl = h?.avatarUrl ?: space.hostAvatarUrl,
                    accountTier = when {
                        space.hostIsGov -> "gov_school"
                        space.hostIsSquare || h?.isSquare == true -> "org_starter"
                        space.hostVerified -> "premium"
                        else -> "free"
                    },
                    isSquare = space.hostIsSquare || h?.isSquare == true,
                    affiliatedOrg = space.hostAffiliatedOrg,
                    affiliatedOrgAvatarUrl = space.hostAffiliatedOrgAvatarUrl,
                    role = "host",
                    isMuted = if (isHost) selfMuted else !(h?.speaking ?: true),
                    handRaised = false,
                    speaking = if (isHost) !selfMuted else (h?.speaking ?: (space.status == "live")),
                ),
            )
        }
    }

    val meRow = remember(effectiveParticipants, currentUid) {
        effectiveParticipants.firstOrNull { it.userId == currentUid }
    }
    val iAmHost = isHost || (space.hostId.isNotBlank() && space.hostId == currentUid) || meRow?.role == "host"
    val iAmModerator = iAmHost || meRow?.role == "cohost"
    val iAmOnStage = iAmHost || meRow?.role == "cohost" || meRow?.role == "speaker"

    // Request mic permission only when speaking on stage (never prompt listeners!)
    LaunchedEffect(iAmOnStage, selfMuted, hasMicPerm, space.id) {
        onStageRoleChange(iAmOnStage)
        onSelfMutedChange(selfMuted)
        onMicPermissionChange(hasMicPerm)
        if (iAmOnStage && isUuidSpace && !hasMicPerm) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val stageParticipants = remember(effectiveParticipants) {
        effectiveParticipants.filter { it.role == "host" || it.role == "cohost" || it.role == "speaker" }
    }
    val requestParticipants = remember(effectiveParticipants) {
        effectiveParticipants.filter { it.role == "listener" && it.handRaised }
    }
    val listenerParticipants = remember(effectiveParticipants) {
        effectiveParticipants.filter { it.role == "listener" && !it.handRaised }
    }
    val totalListening = listenerCount.coerceAtLeast(effectiveParticipants.size.coerceAtLeast(1))
    val othersListening = (totalListening - stageParticipants.size).coerceAtLeast(0)

    // Live polling loop while Space is open
    LaunchedEffect(space.id, expanded, pollNonce) {
        if (!isUuidSpace || !KruzSupabaseClient.isSignedIn) return@LaunchedEffect
        var initialLoad = seenReactionIds.value.isEmpty()
        while (true) {
            KruzSupabaseClient.getSpaceRoomState(space.id).onSuccess { res ->
                if (!res.optBoolean("ok", false)) return@onSuccess
                val status = res.optString("status", "live")
                if (status == "ended" && expanded && !iAmHost) {
                    onToast("This Space has ended")
                    onLeave()
                    return@LaunchedEffect
                }
                listenerCount = res.optInt("listeners_count", listenerCount).coerceAtLeast(1)
                val pArr = res.optJSONArray("participants")
                val parsedP = buildList {
                    if (pArr != null) {
                        for (i in 0 until pArr.length()) {
                            val o = pArr.optJSONObject(i) ?: continue
                            val tier = KruzSupabaseClient.optClean(o, "account_tier")?.lowercase() ?: "free"
                            val shape = KruzSupabaseClient.optClean(o, "avatar_shape")?.lowercase() ?: "circle"
                            val muted = o.optBoolean("is_muted", true)
                            val role = KruzSupabaseClient.optClean(o, "role") ?: "listener"
                            val isSpk = (role == "host" || role == "cohost" || role == "speaker") && !muted
                            add(
                                LiveSpaceParticipant(
                                    userId = o.optString("user_id"),
                                    name = KruzSupabaseClient.optClean(o, "name") ?: "User",
                                    handle = KruzSupabaseClient.optClean(o, "handle") ?: "user",
                                    avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                                    accountTier = tier,
                                    isSquare = tier.startsWith("org_") && shape == "square",
                                    affiliatedOrg = KruzSupabaseClient.optClean(o, "affiliated_org"),
                                    affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                                    role = role,
                                    isMuted = muted,
                                    handRaised = o.optBoolean("hand_raised", false),
                                    speaking = isSpk,
                                ),
                            )
                        }
                    }
                }
                if (parsedP.isNotEmpty()) {
                    participants = parsedP
                    parsedP.firstOrNull { it.userId == currentUid }?.let { mine ->
                        selfMuted = mine.isMuted
                        handRaised = mine.handRaised
                    }
                }

                val mArr = res.optJSONArray("messages")
                if (mArr != null) {
                    messages = buildList {
                        for (i in 0 until mArr.length()) {
                            val o = mArr.optJSONObject(i) ?: continue
                            add(
                                LiveSpaceMessage(
                                    id = o.optString("id"),
                                    userId = o.optString("user_id"),
                                    name = KruzSupabaseClient.optClean(o, "name") ?: "User",
                                    body = o.optString("body"),
                                ),
                            )
                        }
                    }
                }

                val rArr = res.optJSONArray("reactions")
                if (rArr != null) {
                    val freshSeen = seenReactionIds.value.toMutableSet()
                    for (i in 0 until rArr.length()) {
                        val o = rArr.optJSONObject(i) ?: continue
                        val rid = o.optString("id")
                        if (rid.isBlank() || freshSeen.contains(rid)) continue
                        freshSeen.add(rid)
                        if (!initialLoad && expanded) {
                            spawnFloatingEmoji(o.optString("emoji", "🔥"), KruzSupabaseClient.optClean(o, "user_id"))
                        }
                    }
                    seenReactionIds.value = freshSeen.toList().takeLast(120).toSet()
                }
                initialLoad = false
            }
            if (!expanded) break
            delay(2_500)
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "spacePulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseScale",
    )
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseAlpha",
    )

    fun runModeration(target: LiveSpaceParticipant?, action: String, successMsg: String) {
        scope.launch {
            if (!isUuidSpace) {
                onToast(successMsg)
                modTarget = null
                return@launch
            }
            KruzSupabaseClient.moderateSpaceParticipant(space.id, target?.userId, action)
                .onSuccess {
                    onToast(successMsg)
                    modTarget = null
                    pollNonce += 1
                }
                .onFailure { onToast(it.message ?: "Action failed") }
        }
    }

    fun toggleMic() {
        if (!hasMicPerm) {
            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        val next = !selfMuted
        selfMuted = next
        participants = participants.map {
            if (it.userId == currentUid) it.copy(isMuted = next, speaking = !next) else it
        }
        if (isUuidSpace) {
            scope.launch {
                KruzSupabaseClient.setSpaceMute(space.id, next)
                    .onFailure {
                        selfMuted = !next
                        onToast(it.message ?: "Could not update microphone")
                    }
            }
        }
        onToast(if (next) "Microphone muted" else "You're live — mic on")
    }

    fun toggleHand() {
        val next = !handRaised
        handRaised = next
        if (isUuidSpace) {
            scope.launch {
                KruzSupabaseClient.toggleSpaceHand(space.id, next)
                    .onSuccess { pollNonce += 1 }
                    .onFailure {
                        handRaised = !next
                        onToast(it.message ?: "Could not update request")
                    }
            }
        }
        onToast(if (next) "Requested to speak — host notified" else "Request cancelled")
    }

    fun sendReaction(emoji: String) {
        spawnFloatingEmoji(emoji, currentUid.ifBlank { effectiveParticipants.firstOrNull()?.userId })
        if (isUuidSpace && KruzSupabaseClient.isSignedIn) {
            scope.launch {
                KruzSupabaseClient.sendSpaceReaction(space.id, emoji).onSuccess { res ->
                    val rid = res.optString("id")
                    if (rid.isNotBlank()) seenReactionIds.value = seenReactionIds.value + rid
                }
            }
        }
    }

    fun sendMessage() {
        val clean = draft.trim()
        if (clean.isEmpty()) return
        draft = ""
        val optimisticId = "local-${System.nanoTime()}"
        messages = messages + LiveSpaceMessage(optimisticId, currentUid, "You", clean)
        if (isUuidSpace && KruzSupabaseClient.isSignedIn) {
            scope.launch {
                KruzSupabaseClient.sendSpaceMessage(space.id, clean)
                    .onSuccess { pollNonce += 1 }
                    .onFailure { onToast(it.message ?: "Message failed") }
            }
        }
    }

    val spaceStartedAtMs = remember(space.id) { System.currentTimeMillis() }

    // Sync live Space into Android system MediaSession & Android 16 Live Updates / OEM Dynamic Island
    LaunchedEffect(space.id, space.title, totalListening, selfMuted, isRecordingAudio, iAmOnStage, iAmHost) {
        com.kruz.app.media.KruzMediaSessionBridge.update(
            context = ctx,
            state = com.kruz.app.media.KruzNowPlayingState(
                mediaId = "space:${space.id}",
                kind = "live_space",
                title = space.title.ifBlank { "Live Space" },
                subtitle = "Live Space · $totalListening listening${if (isRecordingAudio) " · REC" else ""}",
                artworkUrl = space.hostAvatarUrl,
                isPlaying = true,
                positionMs = 0L,
                durationMs = 0L,
                canSeek = false,
            ),
            onPlayPause = { toggleMic() },
            onStop = { if (iAmHost) onEndSpace() else onLeave() },
        )
        com.kruz.app.push.KruzLiveCapsuleHelper.startOrUpdateLiveSpace(
            context = ctx,
            spaceId = space.id,
            title = space.title.ifBlank { "Live Space" },
            hostName = space.hostName.ifBlank { "Host" },
            listenersCount = totalListening,
            isPlaying = true,
            isReplay = false,
            isMuted = selfMuted,
            canSpeak = iAmOnStage,
            startedAtMs = spaceStartedAtMs,
            speakerLabel = if (iAmHost) "Hosting" else if (iAmOnStage) "On stage" else "Listening",
        )
    }
    LaunchedEffect(space.id, iAmOnStage) {
        com.kruz.app.push.KruzSpaceCapsuleBus.events.collect { ev ->
            if (ev is com.kruz.app.push.KruzSpaceCapsuleEvent.ToggleMute && ev.spaceId == space.id && iAmOnStage) {
                toggleMic()
            }
        }
    }
    DisposableEffect(space.id) {
        onDispose {
            endFallbackJob?.cancel()
            if (!manageRtcExternally) {
                com.kruz.app.media.KruzMediaSessionBridge.clear(ctx, mediaId = "space:${space.id}")
                com.kruz.app.push.KruzLiveCapsuleHelper.stopLiveSpace(ctx, space.id)
            }
        }
    }

    // Keep real-time WebRTC Space audio alive (when not managed persistently by MainActivity)
    if (!manageRtcExternally && isUuidSpace && KruzSupabaseClient.isSignedIn && (!iAmOnStage || hasMicPerm)) {
        KruzRtcBridge(
            roomKey = "space:${space.id}",
            mode = "space",
            role = if (iAmOnStage) "speaker" else "listener",
            displayName = meRow?.name ?: space.hostName.ifBlank { "Listener" },
            muted = selfMuted,
            camOn = false,
            speakerOn = true,
            showVideoSurface = false,
            recordEnabled = iAmHost && space.recordSpace,
            spaceId = space.id,
            stopAndUploadNonce = endRecordingNonce,
            onConnectionChange = { connected, _, _ ->
                localRtcConnected = connected
            },
            onSpeakingPeersChange = { localRtcSpeakingIds = it },
            onRecordingStateChange = { rec, _ -> localIsRecording = rec },
            onRecordingFinished = { audioUrl, durSec ->
                endFallbackJob?.cancel()
                endFallbackJob = null
                scope.launch {
                    if (!audioUrl.isNullOrBlank() && isUuidSpace) {
                        KruzSupabaseClient.saveSpaceRecording(space.id, audioUrl, durSec.takeIf { it > 0 })
                        onRecordingSaved(space.id, audioUrl, durSec)
                        onToast("Space replay saved")
                    }
                    localIsSavingReplay = false
                    onEndSpace()
                }
            },
            modifier = Modifier.size(1.dp).alpha(0.01f),
        )
    }

    if (expanded) {
        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable { onExpandedChange(false) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.CaretDownBold, contentDescription = "Minimize", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                    }

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.brand.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(p.brand))
                        Text(
                            buildString {
                                append(if (rtcConnected) "LIVE AUDIO" else "LIVE")
                                append(" · $totalListening listening")
                                if (isSavingReplay) append(" · Saving")
                                else if (isRecordingAudio) append(" · REC")
                            },
                            color = p.brand,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Text(
                        if (iAmHost) "End" else "Leave",
                        color = p.crimson,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.crimson.copy(alpha = 0.14f))
                            .clickable { if (iAmHost) confirmEnd = true else onLeave() }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }

                if (confirmEnd) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("End this Space for everyone?", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Cancel", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirmEnd = false }.padding(horizontal = 6.dp, vertical = 4.dp))
                            Text(
                                if (isSavingReplay) "Saving..." else "End",
                                color = Color.White,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.crimson)
                                    .clickable(enabled = !isSavingReplay) {
                                        if (manageRtcExternally) {
                                            confirmEnd = false
                                            onEndSpace()
                                        } else if (iAmHost && space.recordSpace && isUuidSpace) {
                                            localIsSavingReplay = true
                                            endRecordingNonce += 1
                                            endFallbackJob?.cancel()
                                            endFallbackJob = scope.launch {
                                                delay(18_000L)
                                                if (localIsSavingReplay) {
                                                    localIsSavingReplay = false
                                                    confirmEnd = false
                                                    onEndSpace()
                                                }
                                            }
                                        } else {
                                            confirmEnd = false
                                            onEndSpace()
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "${space.campus} · ${space.topic}",
                                color = p.inkSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 11.dp, vertical = 4.dp),
                            )
                            Text(
                                space.title,
                                color = p.inkPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                lineHeight = 28.sp,
                            )
                        }
                    }

                    // STAGE
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "STAGE · ${stageParticipants.size} ${if (stageParticipants.size == 1) "SPEAKER" else "SPEAKERS"}",
                                    color = p.inkMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                )
                                if (iAmModerator && stageParticipants.count { it.userId != space.hostId && !it.isMuted } > 0) {
                                    Text(
                                        "Mute all",
                                        color = p.inkSecondary,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable { runModeration(null, "mute_all", "Muted all speakers") }
                                            .padding(horizontal = 11.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            val cols = when {
                                stageParticipants.size <= 2 -> 2
                                stageParticipants.size == 4 -> 2
                                else -> 3
                            }
                            val rows = stageParticipants.chunked(cols)
                            rows.forEach { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    rowItems.forEach { s ->
                                        val avatarSize = 58.dp
                                        val ringSize = avatarSize + 10.dp
                                        // Speaking ring EXACTLY matches profile frame shape (square strictly for orgs)
                                        val frameShape = if (s.isSquare) RoundedCornerShape(avatarSize * 0.25f) else CircleShape
                                        val outerShape = if (s.isSquare) RoundedCornerShape(ringSize * 0.26f) else CircleShape
                                        val activeEmoji = avatarReactions[s.userId]
                                        val canManage = iAmModerator && s.userId != currentUid
                                        val isActivelySpeaking = rtcSpeakingIds.contains(s.userId) || (!s.isMuted && s.speaking)

                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(p.bgSubtle)
                                                .clickable(enabled = canManage || s.handle.isNotBlank()) {
                                                    if (canManage) {
                                                        modTarget = s
                                                    } else if (s.handle.isNotBlank()) {
                                                        onExpandedChange(false)
                                                        onOpenProfile(s.handle)
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 16.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            Box(
                                                modifier = Modifier.size(ringSize + 8.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                // Animated outer pulse ring matching frame shape
                                                if (isActivelySpeaking) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(ringSize)
                                                            .scale(pulseScale)
                                                            .alpha(pulseAlpha)
                                                            .border(2.5.dp, p.brand, outerShape),
                                                    )
                                                }
                                                // Solid speaking frame hugging avatar in exact same shape
                                                Box(
                                                    modifier = Modifier
                                                        .size(ringSize)
                                                        .border(
                                                            width = if (isActivelySpeaking) 2.5.dp else 1.5.dp,
                                                            color = if (isActivelySpeaking) p.brand else Color.Transparent,
                                                            shape = outerShape,
                                                        )
                                                        .padding(3.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    KruzAvatar(
                                                        initials = s.initials,
                                                        colorHex = 0xFF2E323B,
                                                        avatarUrl = s.avatarUrl,
                                                        size = avatarSize,
                                                        isSquare = s.isSquare,
                                                    )
                                                }

                                                // Reaction bubble on sender's avatar (X Spaces signature)
                                                if (activeEmoji != null) {
                                                    Box(
                                                        modifier = Modifier
                                                            .align(Alignment.TopStart)
                                                            .size(26.dp)
                                                            .clip(CircleShape)
                                                            .background(p.bgCard)
                                                            .border(2.dp, p.bgSubtle, CircleShape),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text(activeEmoji, fontSize = 13.sp)
                                                    }
                                                }

                                                // Mic status badge
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .size(22.dp)
                                                        .clip(if (s.isSquare) RoundedCornerShape(7.dp) else CircleShape)
                                                        .background(if (isActivelySpeaking) p.brand else p.bgCard)
                                                        .border(2.dp, p.bgSubtle, if (s.isSquare) RoundedCornerShape(7.dp) else CircleShape),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        if (isActivelySpeaking) KruzIcons.WaveformBold else KruzIcons.MicrophoneSlashFill,
                                                        contentDescription = if (isActivelySpeaking) "Speaking" else "Muted",
                                                        tint = if (isActivelySpeaking) Color.White else p.inkMuted,
                                                        modifier = Modifier.size(11.dp),
                                                    )
                                                }
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                            ) {
                                                Text(
                                                    s.name,
                                                    color = p.inkPrimary,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (s.verified) {
                                                    VerifiedBadge(size = 12.dp, isOrg = s.isOrg, isGov = s.isGov)
                                                }
                                                if (!s.affiliatedOrg.isNullOrBlank()) {
                                                    KruzAffiliateBadge(orgName = s.affiliatedOrg, avatarUrl = s.affiliatedOrgAvatarUrl, size = 12.dp)
                                                }
                                            }

                                            Text(
                                                if (isActivelySpeaking) "Speaking" else s.roleLabel,
                                                color = if (isActivelySpeaking) p.brand else p.inkMuted,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isActivelySpeaking) FontWeight.SemiBold else FontWeight.Medium,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    repeat(cols - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // HOST SPEAKER REQUESTS ("Opportunity to speak")
                    if (iAmModerator && requestParticipants.isNotEmpty()) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "REQUESTS TO SPEAK · ${requestParticipants.size}",
                                    color = p.brand,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.6.sp,
                                )
                                requestParticipants.forEach { req ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(p.bgSubtle)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            KruzAvatar(req.initials, 0xFF2E323B, avatarUrl = req.avatarUrl, size = 36.dp, isSquare = req.isSquare)
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Text(req.name, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                                    if (req.verified) VerifiedBadge(size = 11.dp, isOrg = req.isOrg, isGov = req.isGov)
                                                }
                                                Text("@${req.handle}", color = p.inkMuted, fontSize = 11.5.sp)
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "Allow",
                                                color = Color.White,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(p.brand)
                                                    .clickable { runModeration(req, "approve_speaker", "${req.name} can now speak") }
                                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(p.bgCard)
                                                    .clickable { runModeration(req, "decline_hand", "Dismissed request") },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(KruzIcons.XBold, contentDescription = "Decline", tint = p.inkSecondary, modifier = Modifier.size(12.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // LISTENERS
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.bgSubtle)
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                                    effectiveParticipants.take(3).forEach { s ->
                                        val sh = if (s.isSquare) RoundedCornerShape(7.dp) else CircleShape
                                        Box(modifier = Modifier.border(2.dp, p.bgSubtle, sh)) {
                                            KruzAvatar(s.initials, 0xFF2E323B, avatarUrl = s.avatarUrl, size = 24.dp, isSquare = s.isSquare)
                                        }
                                    }
                                }
                                Text(
                                    buildAnnotatedString {
                                        if (othersListening == 0) {
                                            withStyle(SpanStyle(color = p.inkSecondary)) {
                                                append("You're the first here · Data Saver audio")
                                            }
                                        } else {
                                            withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                                append("$othersListening ")
                                            }
                                            withStyle(SpanStyle(color = p.inkSecondary)) {
                                                append(if (othersListening == 1) "other listening · Data Saver audio" else "others listening · Data Saver audio")
                                            }
                                        }
                                    },
                                    fontSize = 12.5.sp,
                                )
                            }

                            if (listenerParticipants.isNotEmpty()) {
                                listenerParticipants.chunked(4).forEach { row ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        row.forEach { lp ->
                                            val canInvite = iAmModerator && lp.userId != currentUid
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable(enabled = canInvite || lp.handle.isNotBlank()) {
                                                        if (canInvite) {
                                                            modTarget = lp
                                                        } else if (lp.handle.isNotBlank()) {
                                                            onExpandedChange(false)
                                                            onOpenProfile(lp.handle)
                                                        }
                                                    }
                                                    .padding(vertical = 6.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Box {
                                                    KruzAvatar(lp.initials, 0xFF2E323B, avatarUrl = lp.avatarUrl, size = 40.dp, isSquare = lp.isSquare)
                                                    avatarReactions[lp.userId]?.let { em ->
                                                        Text(
                                                            em,
                                                            fontSize = 12.sp,
                                                            modifier = Modifier
                                                                .align(Alignment.TopEnd)
                                                                .clip(CircleShape)
                                                                .background(p.bgCard)
                                                                .padding(2.dp),
                                                        )
                                                    }
                                                }
                                                Text(lp.name, color = p.inkSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }

                    // LIVE CHAT
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "LIVE CHAT",
                                color = p.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            )
                            if (messages.isEmpty()) {
                                Text(
                                    "No messages yet. Say hello!",
                                    color = p.inkMuted,
                                    fontSize = 12.5.sp,
                                    modifier = Modifier.padding(vertical = 2.dp),
                                )
                            } else {
                                messages.forEach { m ->
                                    Text(
                                        buildAnnotatedString {
                                            withStyle(SpanStyle(color = if (m.userId == currentUid || m.name == "You") p.brand else p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                                append("${m.name}  ")
                                            }
                                            withStyle(SpanStyle(color = p.inkSecondary)) { append(m.body) }
                                        },
                                        fontSize = 13.5.sp,
                                        lineHeight = 19.sp,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(p.bgSubtle)
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    // REACTION BAR
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            SPACE_QUICK_REACTS.forEach { em ->
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(p.bgSubtle)
                                        .clickable { sendReaction(em) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(em, fontSize = 20.sp)
                                }
                            }
                        }
                    }
                }

                // BOTTOM CONTROL DOCK (X Spaces style: Mic toggle for Host/Speaker + Raise hand for Listener)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(p.bgCanvas)
                        .kruzImeNavPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (iAmOnStage) {
                        Row(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(if (!selfMuted) p.brand else p.bgCard)
                                .clickable { toggleMic() }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                if (!selfMuted) KruzIcons.MicrophoneFill else KruzIcons.MicrophoneSlashFill,
                                contentDescription = if (!selfMuted) "Mute microphone" else "Unmute microphone",
                                tint = if (!selfMuted) Color.White else p.inkPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                if (!selfMuted) "Mic on" else "Muted",
                                color = if (!selfMuted) Color.White else p.inkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(if (handRaised) p.btnSolidBg else p.bgCard)
                                .clickable { toggleHand() }
                                .padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                if (handRaised) KruzIcons.HandPalmFill else KruzIcons.HandPalm,
                                contentDescription = "Request to speak",
                                tint = if (handRaised) p.btnSolidInk else p.inkPrimary,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                if (handRaised) "Requested" else "Request",
                                color = if (handRaised) p.btnSolidInk else p.inkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .padding(horizontal = 15.dp)
                            .wrapContentHeight(Alignment.CenterVertically),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) Text("Say something...", color = p.inkMuted, fontSize = 14.sp)
                            inner()
                        },
                    )

                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(if (draft.isNotBlank()) p.brand else p.bgCard)
                            .clickable(enabled = draft.isNotBlank()) { sendMessage() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            KruzIcons.PaperPlaneRightFill,
                            contentDescription = "Send",
                            tint = if (draft.isNotBlank()) Color.White else p.inkMuted,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }

            // FLOATING EMOJI REACTION OVERLAY
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 86.dp),
            ) {
                val maxH = maxHeight
                val maxW = maxWidth
                floatingReactions.forEach { rx ->
                    key(rx.localId) {
                        var started by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { started = true }
                        val progress by animateFloatAsState(
                            targetValue = if (started) 1f else 0f,
                            animationSpec = tween(durationMillis = 2200, easing = LinearEasing),
                            label = "rxFloat",
                        )
                        val sway = kotlin.math.sin(progress * Math.PI * 2.0).toFloat() * 14f
                        val yDp = maxH * (0.94f - progress * 0.68f)
                        val xDp = (maxW * rx.xFraction) + sway.dp
                        val alpha = when {
                            progress < 0.12f -> progress / 0.12f
                            progress > 0.72f -> ((1f - progress) / 0.28f).coerceIn(0f, 1f)
                            else -> 1f
                        }
                        val sc = if (progress < 0.18f) 0.6f + (progress / 0.18f) * 0.65f else 1.1f
                        Text(
                            rx.emoji,
                            fontSize = 30.sp,
                            modifier = Modifier
                                .offset(x = xDp, y = yDp)
                                .graphicsLayer {
                                    this.alpha = alpha
                                    scaleX = sc
                                    scaleY = sc
                                },
                        )
                    }
                }
            }
            }

            // HOST MODERATION SHEET (Tap any speaker/listener)
            modTarget?.let { tgt ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x99000000))
                        .clickable { modTarget = null },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .widthIn(max = 520.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .background(p.sheetBg)
                            .clickable(enabled = false) {}
                            .navigationBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = tgt.handle.isNotBlank()) {
                                    val h = tgt.handle
                                    modTarget = null
                                    onExpandedChange(false)
                                    onOpenProfile(h)
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            KruzAvatar(tgt.initials, 0xFF2E323B, avatarUrl = tgt.avatarUrl, size = 44.dp, isSquare = tgt.isSquare)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(tgt.name, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                    if (tgt.verified) VerifiedBadge(size = 13.dp, isOrg = tgt.isOrg, isGov = tgt.isGov)
                                }
                                Text("@${tgt.handle} · ${tgt.role.replaceFirstChar { it.uppercase() }}", color = p.inkMuted, fontSize = 12.5.sp)
                            }
                            if (tgt.handle.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("Profile", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    Icon(KruzIcons.CaretRightBold, contentDescription = "View profile", tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                }
                            }
                        }

                        if (tgt.role == "listener") {
                            ModActionPill(
                                label = if (tgt.handRaised) "Approve request to speak" else "Invite to speak",
                                tint = p.brand,
                                bg = p.brand.copy(alpha = 0.14f),
                                onClick = { runModeration(tgt, "invite_speaker", "${tgt.name} moved to stage") },
                            )
                        }
                        if ((tgt.role == "speaker" || tgt.role == "cohost") && !tgt.isMuted) {
                            ModActionPill(
                                label = "Mute microphone",
                                tint = p.inkPrimary,
                                bg = p.bgCard,
                                onClick = { runModeration(tgt, "mute", "Muted ${tgt.name}") },
                            )
                        }
                        if (tgt.role == "speaker" || tgt.role == "cohost") {
                            ModActionPill(
                                label = "Move back to listeners",
                                tint = p.inkPrimary,
                                bg = p.bgCard,
                                onClick = { runModeration(tgt, "move_to_listener", "${tgt.name} moved to listeners") },
                            )
                        }
                        if (iAmHost && tgt.role != "cohost" && tgt.role != "host") {
                            ModActionPill(
                                label = "Make co-host",
                                tint = p.inkPrimary,
                                bg = p.bgCard,
                                onClick = { runModeration(tgt, "make_cohost", "${tgt.name} is now a co-host") },
                            )
                        }
                        if (tgt.role != "host") {
                            ModActionPill(
                                label = "Remove from Space",
                                tint = p.crimson,
                                bg = p.crimson.copy(alpha = 0.12f),
                                onClick = { runModeration(tgt, "remove", "Removed ${tgt.name}") },
                            )
                        }
                    }
                }
            }
        }
        return
    }

    // MINIMIZED MINI-PLAYER
    KruzChromeTouchShield(
        modifier = Modifier
            .fillMaxWidth()
            .kruzFrostedSurface(
                hazeState = hazeState,
                palette = p,
                blurEnabled = blurEnabled,
            ),
    ) {
    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(thickness = 0.5.dp, color = kruzGlassEdgeColor(p))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onExpandedChange(true) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(KruzIcons.Broadcast, contentDescription = null, tint = p.brand, modifier = Modifier.size(20.dp))
                Column {
                    Text(
                        space.title,
                        color = p.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "LIVE · $totalListening listening · Tap to open",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (iAmOnStage) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (!selfMuted) p.brand else p.bgCard)
                            .clickable { toggleMic() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (!selfMuted) KruzIcons.MicrophoneFill else KruzIcons.MicrophoneSlashFill,
                            contentDescription = "Toggle mic",
                            tint = if (!selfMuted) Color.White else p.inkPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Box(
                    modifier = Modifier.size(30.dp).clip(CircleShape).clickable(enabled = !isSavingReplay) {
                        if (iAmHost) onEndSpace() else onLeave()
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = if (iAmHost) "End space" else "Leave space", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
    }
}

@Composable
private fun ModActionPill(
    label: String,
    tint: Color,
    bg: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(label, color = tint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
