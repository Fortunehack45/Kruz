package com.kruz.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.push.KruzCallCapsuleBus
import com.kruz.app.push.KruzCallCapsuleEvent
import com.kruz.app.push.KruzLiveCapsuleHelper
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzPosture
import com.kruz.app.ui.components.KruzRtcBridge
import com.kruz.app.ui.components.KruzTabletopSplitLayout
import com.kruz.app.ui.components.KruzTwoPaneLayout
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

data class MutualFriendItem(
    val id: String,
    val displayName: String,
    val handle: String,
    val avatarUrl: String?,
    val campus: String,
    val isSquareAvatar: Boolean = false,
)

data class KruzCallParticipant(
    val userId: String,
    val displayName: String,
    val handle: String,
    val avatarUrl: String?,
    val role: String,
    val status: String,
    val isSquareAvatar: Boolean = false,
)

data class KruzCallRecord(
    val id: String,
    val hostId: String,
    val callType: String, // "voice" | "video"
    val mode: String, // "direct" | "group" | "scheduled"
    val title: String,
    val status: String, // "ringing" | "active" | "scheduled" | "ended" | "missed"
    val inviteCode: String,
    val scheduledFor: String?,
    val myStatus: String,
    val participants: List<KruzCallParticipant>,
    val groupName: String? = null,
    val groupAvatarUrl: String? = null,
    val conversationId: String? = null,
)

enum class KruzCallVisualKind { DIRECT, GROUP, MULTI }

fun resolveCallVisualKind(call: KruzCallRecord): KruzCallVisualKind = when {
    !call.groupName.isNullOrBlank() ||
        (!call.conversationId.isNullOrBlank() && call.mode != "direct") -> KruzCallVisualKind.GROUP
    call.mode == "multi" ||
        (call.mode != "direct" && call.participants.size >= 3) ||
        (call.mode == "group" && call.participants.size >= 2) -> KruzCallVisualKind.MULTI
    else -> KruzCallVisualKind.DIRECT
}

fun parseMutualFriends(arr: org.json.JSONArray): List<MutualFriendItem> = buildList {
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id")
        if (id.isBlank()) continue
        add(
            MutualFriendItem(
                id = id,
                displayName = KruzSupabaseClient.optClean(o, "display_name") ?: KruzSupabaseClient.optClean(o, "handle") ?: "Friend",
                handle = KruzSupabaseClient.optClean(o, "handle") ?: "friend",
                avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                campus = KruzSupabaseClient.optClean(o, "campus") ?: "ALL",
                isSquareAvatar = KruzSupabaseClient.optClean(o, "account_tier").orEmpty().lowercase().startsWith("org_") &&
                    (KruzSupabaseClient.optClean(o, "avatar_shape") ?: "square").lowercase() == "square",
            ),
        )
    }
}

fun parseCallRecords(arr: org.json.JSONArray): List<KruzCallRecord> = buildList {
    for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = o.optString("id")
        if (id.isBlank()) continue
        val pArr = o.optJSONArray("participants")
        val pList = buildList {
            if (pArr != null) {
                for (pi in 0 until pArr.length()) {
                    val po = pArr.optJSONObject(pi) ?: continue
                    add(
                        KruzCallParticipant(
                            userId = po.optString("user_id"),
                            displayName = KruzSupabaseClient.optClean(po, "display_name") ?: KruzSupabaseClient.optClean(po, "handle") ?: "User",
                            handle = KruzSupabaseClient.optClean(po, "handle") ?: "user",
                            avatarUrl = KruzSupabaseClient.optClean(po, "avatar_url"),
                            role = KruzSupabaseClient.optClean(po, "role") ?: "participant",
                            status = KruzSupabaseClient.optClean(po, "status") ?: "invited",
                            isSquareAvatar = KruzSupabaseClient.optClean(po, "account_tier").orEmpty().lowercase().startsWith("org_") &&
                                (KruzSupabaseClient.optClean(po, "avatar_shape") ?: "square").lowercase() == "square",
                        ),
                    )
                }
            }
        }
        add(
            KruzCallRecord(
                id = id,
                hostId = o.optString("host_id"),
                callType = KruzSupabaseClient.optClean(o, "call_type") ?: "voice",
                mode = KruzSupabaseClient.optClean(o, "mode") ?: "direct",
                title = KruzSupabaseClient.optClean(o, "title") ?: "Kruz Call",
                status = KruzSupabaseClient.optClean(o, "status") ?: "ended",
                inviteCode = KruzSupabaseClient.optClean(o, "invite_code") ?: "",
                scheduledFor = KruzSupabaseClient.optClean(o, "scheduled_for"),
                myStatus = KruzSupabaseClient.optClean(o, "my_status") ?: "invited",
                participants = pList,
                groupName = KruzSupabaseClient.optClean(o, "group_name"),
                groupAvatarUrl = KruzSupabaseClient.optClean(o, "group_avatar_url"),
                conversationId = KruzSupabaseClient.optClean(o, "conversation_id"),
            ),
        )
    }
}

/**
 * WhatsApp-inspired Kruz Calls Hub:
 * Missed calls, Scheduled calls, New Voice/Video/Group Calls (mutual friends), & Join by Invite Code.
 */
@Composable
fun KruzCallsHubScreen(
    calls: List<KruzCallRecord>,
    friends: List<MutualFriendItem>,
    onRefresh: () -> Unit,
    onStartCall: (callType: String, title: String, friendIds: List<String>, scheduledForIso: String?) -> Unit,
    onJoinByCode: (String) -> Unit,
    onRejoinCall: (KruzCallRecord) -> Unit,
    onCancelCall: (KruzCallRecord) -> Unit = {},
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    currentUserId: String? = KruzSupabaseClient.currentUserId,
) {
    val p = LocalKruzPalette.current
    val layout = LocalKruzLayoutInfo.current
    var activePickerDialog by remember { mutableStateOf<android.app.Dialog?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { activePickerDialog?.dismiss() }
            activePickerDialog = null
        }
    }
    var filter by remember { mutableStateOf("All") } // All | Missed | Scheduled
    var selectedCallId by remember { mutableStateOf<String?>(null) }
    var showNewCallModal by remember { mutableStateOf(false) }
    var isScheduleMode by remember { mutableStateOf(false) }
    var showJoinCodeModal by remember { mutableStateOf(false) }
    var joinCodeDraft by remember { mutableStateOf("") }

    val ctx = LocalContext.current
    var newCallType by remember { mutableStateOf("voice") }
    var newCallTitle by remember { mutableStateOf("") }
    var selectedFriends by remember { mutableStateOf(setOf<String>()) }
    val defaultSchedCal = remember {
        java.util.Calendar.getInstance().apply {
            add(java.util.Calendar.HOUR_OF_DAY, 1)
            set(java.util.Calendar.MINUTE, (get(java.util.Calendar.MINUTE) / 15) * 15)
            set(java.util.Calendar.SECOND, 0)
        }
    }
    var schedYear by remember { mutableIntStateOf(defaultSchedCal.get(java.util.Calendar.YEAR)) }
    var schedMonth by remember { mutableIntStateOf(defaultSchedCal.get(java.util.Calendar.MONTH)) }
    var schedDay by remember { mutableIntStateOf(defaultSchedCal.get(java.util.Calendar.DAY_OF_MONTH)) }
    var schedHour by remember { mutableIntStateOf(defaultSchedCal.get(java.util.Calendar.HOUR_OF_DAY)) }
    var schedMinute by remember { mutableIntStateOf(defaultSchedCal.get(java.util.Calendar.MINUTE)) }

    val filtered = remember(calls, filter) {
        when (filter) {
            "Missed" -> calls.filter { it.myStatus == "missed" || it.status == "missed" }
            "Scheduled" -> calls.filter { it.status == "scheduled" }
            else -> calls
        }
    }

    val selectedCall = remember(filtered, calls, selectedCallId) {
        calls.find { it.id == selectedCallId } ?: filtered.firstOrNull()
    }

    val callsListPane: @Composable (Boolean) -> Unit = { isTwoPane ->
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Text("Calls", color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
                }
                Box(
                    modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable {
                        isScheduleMode = false
                        showNewCallModal = true
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.PlusBold, contentDescription = "New call", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                }
            }

            // Quick Actions Row (WhatsApp-style: New Call | Schedule | Join Link)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(
                    Triple("New Call", KruzIcons.Phone) { isScheduleMode = false; showNewCallModal = true },
                    Triple("Schedule", KruzIcons.CalendarBlank) { isScheduleMode = true; showNewCallModal = true },
                    Triple("Join Code", KruzIcons.LinkSimple) { showJoinCodeModal = true },
                ).forEach { (label, icon, action) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .clickable(onClick = action)
                            .padding(vertical = 13.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(icon, contentDescription = null, tint = p.brand, modifier = Modifier.size(20.dp))
                        Text(label, color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }

            // Filter pills
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("All", "Missed", "Scheduled").forEach { tab ->
                    val active = filter == tab
                    Text(
                        tab,
                        color = if (active) p.btnSolidInk else p.inkSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) p.btnSolidBg else p.bgCard)
                            .clickable { filter = tab }
                            .padding(horizontal = 15.dp, vertical = 7.dp),
                    )
                }
            }

            if (filtered.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            when (filter) {
                                "Missed" -> "No missed calls"
                                "Scheduled" -> "No scheduled calls"
                                else -> "No calls yet"
                            },
                            color = p.inkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        Text(
                            "Start a voice, video, or group call with mutual friends, or schedule one in advance.",
                            color = p.inkMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(filtered, key = { it.id }) { call ->
                        val isMissed = call.myStatus == "missed" || call.status == "missed"
                        val isVideo = call.callType == "video"
                        val visualKind = resolveCallVisualKind(call)
                        val isGroupCall = visualKind == KruzCallVisualKind.GROUP
                        val isMultiCall = visualKind == KruzCallVisualKind.MULTI
                        val otherNames = call.participants
                            .filter { it.userId != currentUserId }
                            .joinToString(", ") { it.displayName }
                            .ifBlank { call.title }
                        val rowTitle = call.groupName?.takeIf { it.isNotBlank() } ?: otherNames
                        val rowAvatar = call.groupAvatarUrl?.takeIf { it.isNotBlank() }
                            ?: call.participants.firstOrNull { it.userId != currentUserId }?.avatarUrl
                        val isSelectedRow = isTwoPane && selectedCall?.id == call.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (isSelectedRow) p.bgCard else p.bgSubtle)
                                .border(1.dp, if (isSelectedRow) p.brand.copy(alpha = 0.5f) else p.borderHairline, RoundedCornerShape(18.dp))
                                .clickable {
                                    if (isTwoPane) selectedCallId = call.id else onRejoinCall(call)
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KruzAvatar(
                                initials = rowTitle.take(2).uppercase().ifBlank { "KC" },
                                colorHex = 0xFF2E323B,
                                drawableRes = null,
                                avatarUrl = rowAvatar,
                                size = 44.dp,
                                isSquare = isGroupCall && !call.groupAvatarUrl.isNullOrBlank(),
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    rowTitle,
                                    color = if (isMissed) p.crimson else p.inkPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    buildString {
                                        append(if (isVideo) "Video" else "Voice")
                                        if (isGroupCall) append(" · Group (${call.participants.size})")
                                        else if (isMultiCall) append(" · Multi (${call.participants.size})")
                                        if (isMissed) append(" · Missed")
                                        else if (call.status == "scheduled") append(" · Scheduled · Code ${call.inviteCode}")
                                        else if (call.status == "active") append(" · Live · Tap to join")
                                    },
                                    color = if (isMissed) p.crimson else p.inkMuted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (call.status == "scheduled" && call.hostId == currentUserId && !isTwoPane) {
                                Text(
                                    "Cancel",
                                    color = p.crimson,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.crimson.copy(alpha = 0.12f))
                                        .clickable { onCancelCall(call) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable { onRejoinCall(call) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    if (isVideo) KruzIcons.VideoCameraFill else KruzIcons.Phone,
                                    contentDescription = "Call",
                                    tint = p.brand,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        val isTwoPane = maxWidth >= 720.dp || layout.posture == KruzPosture.BOOK
        if (isTwoPane) {
            KruzTwoPaneLayout(
                pane1Weight = 0.42f,
                minPane1Width = 300.dp,
                maxPane1Width = 420.dp,
                pane1 = { callsListPane(true) },
                pane2 = {
                    val detail = selectedCall
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(p.bgCanvas)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (detail == null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(KruzIcons.Phone, contentDescription = null, tint = p.brand, modifier = Modifier.size(32.dp))
                                Text("Select a call", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    "Pick a call on the left to inspect participants or rejoin, or start a new voice/video call.",
                                    color = p.inkMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        } else {
                            val isHost = detail.hostId == currentUserId
                            val isVideo = detail.callType == "video"
                            val otherNames = detail.participants
                                .filter { it.userId != currentUserId }
                                .joinToString(", ") { it.displayName }
                                .ifBlank { detail.title }
                            val detailTitle = detail.groupName?.takeIf { it.isNotBlank() } ?: otherNames
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 460.dp)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(22.dp))
                                    .padding(22.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Text(detailTitle, color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    "${if (isVideo) "Video" else "Voice"} · ${detail.status.replaceFirstChar { it.uppercase() }}" +
                                        if (detail.inviteCode.isNotBlank()) " · Code ${detail.inviteCode}" else "",
                                    color = p.inkMuted,
                                    fontSize = 13.sp,
                                )
                                if (detail.participants.isNotEmpty()) {
                                    Text("Participants (${detail.participants.size})", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        detail.participants.take(6).forEach { pt ->
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                KruzAvatar(pt.displayName.take(2).uppercase(), 0xFF2E323B, null, avatarUrl = pt.avatarUrl, isSquare = pt.isSquareAvatar, size = 30.dp)
                                                Text("${pt.displayName} (@${pt.handle})", color = p.inkPrimary, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                                                Text(pt.status, color = p.inkMuted, fontSize = 11.5.sp)
                                            }
                                        }
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .clip(CircleShape)
                                            .background(p.brand)
                                            .clickable { onRejoinCall(detail) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            when (detail.status) {
                                                "scheduled" -> if (isHost) "Start Now" else "Join Call"
                                                "active", "ringing" -> "Join Call"
                                                else -> "Call Again"
                                            },
                                            color = Color.White,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                    }
                                    if (detail.status == "scheduled" && isHost) {
                                        Box(
                                            modifier = Modifier
                                                .height(44.dp)
                                                .clip(CircleShape)
                                                .background(p.crimson.copy(alpha = 0.14f))
                                                .clickable { onCancelCall(detail) }
                                                .padding(horizontal = 18.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("Cancel", color = p.crimson, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
            )
        } else {
            com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
                callsListPane(false)
            }
        }

        // New Call / Schedule Call Modal (sits cleanly right above keyboard)
        if (showNewCallModal) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xAA000000)).clickable { showNewCallModal = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = if (layout.isTabletOrWide) 16.dp else 0.dp)
                        .widthIn(max = 480.dp)
                        .fillMaxWidth()
                        .kruzImeNavPadding()
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(p.sheetBg)
                        .clickable(enabled = false) {}
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        if (isScheduleMode) "Schedule a Call" else "Start a Call",
                        color = p.inkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("voice" to "Voice Call", "video" to "Video Call").forEach { (t, lbl) ->
                            val active = newCallType == t
                            Text(
                                lbl,
                                color = if (active) p.btnSolidInk else p.inkSecondary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (active) p.btnSolidBg else p.bgCard)
                                    .clickable { newCallType = t }
                                    .padding(vertical = 10.dp),
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    BasicTextField(
                        value = newCallTitle,
                        onValueChange = { if (it.length <= 50) newCallTitle = it },
                        singleLine = true,
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgSubtle)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (newCallTitle.isEmpty()) Text("Call title (optional)", color = p.inkMuted, fontSize = 14.sp)
                            inner()
                        },
                    )

                    if (isScheduleMode) {
                        val pickedCal = remember(schedYear, schedMonth, schedDay, schedHour, schedMinute) {
                            java.util.Calendar.getInstance().apply {
                                set(schedYear, schedMonth, schedDay, schedHour, schedMinute, 0)
                            }
                        }
                        val dateLabel = remember(pickedCal) {
                            java.text.SimpleDateFormat("EEE, d MMM yyyy", java.util.Locale.US).format(pickedCal.time)
                        }
                        val timeLabel = remember(pickedCal) {
                            java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(pickedCal.time)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(
                                modifier = Modifier
                                    .weight(1.25f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.bgSubtle)
                                    .clickable {
                                        runCatching { activePickerDialog?.dismiss() }
                                        val dlg = android.app.DatePickerDialog(
                                            ctx,
                                            { _, y, m, d ->
                                                schedYear = y
                                                schedMonth = m
                                                schedDay = d
                                            },
                                            schedYear,
                                            schedMonth,
                                            schedDay,
                                        ).apply {
                                            datePicker.minDate = System.currentTimeMillis() - 1000L
                                        }
                                        activePickerDialog = dlg
                                        dlg.show()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text("Date", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(dateLabel, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.bgSubtle)
                                    .clickable {
                                        runCatching { activePickerDialog?.dismiss() }
                                        val dlg = android.app.TimePickerDialog(
                                            ctx,
                                            { _, h, min ->
                                                schedHour = h
                                                schedMinute = min
                                            },
                                            schedHour,
                                            schedMinute,
                                            false,
                                        )
                                        activePickerDialog = dlg
                                        dlg.show()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text("Time", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                Text(timeLabel, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Text("Invite friends (mutual followers only)", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (friends.isEmpty()) {
                        Text(
                            "Follow each other to become friends and invite them directly, or create a call code to share.",
                            color = p.inkMuted,
                            fontSize = 12.5.sp,
                        )
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 180.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(friends, key = { it.id }) { fr ->
                                val picked = selectedFriends.contains(fr.id)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (picked) p.brand.copy(alpha = 0.14f) else p.bgSubtle)
                                        .clickable {
                                            selectedFriends = if (picked) selectedFriends - fr.id else selectedFriends + fr.id
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        KruzAvatar(fr.displayName.take(2).uppercase(), 0xFF2E323B, null, avatarUrl = fr.avatarUrl, isSquare = fr.isSquareAvatar, size = 34.dp)
                                        Column {
                                            Text(fr.displayName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Text("@${fr.handle}", color = p.inkMuted, fontSize = 12.sp)
                                        }
                                    }
                                    if (picked) Icon(KruzIcons.CheckBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(CircleShape)
                            .background(p.brand)
                            .clickable {
                                val schedIso = if (isScheduleMode) {
                                    val cal = java.util.Calendar.getInstance().apply {
                                        set(schedYear, schedMonth, schedDay, schedHour, schedMinute, 0)
                                    }
                                    java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
                                        timeZone = java.util.TimeZone.getTimeZone("UTC")
                                    }.format(cal.time)
                                } else null
                                onStartCall(newCallType, newCallTitle.trim(), selectedFriends.toList(), schedIso)
                                showNewCallModal = false
                                newCallTitle = ""
                                selectedFriends = emptySet()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (isScheduleMode) "Schedule Call" else "Start ${if (newCallType == "video") "Video" else "Voice"} Call",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                }
            }
        }

        // Join Call by Code Modal (sits cleanly above keyboard)
        if (showJoinCodeModal) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xAA000000)).clickable { showJoinCodeModal = false },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .kruzImeNavPadding()
                        .padding(horizontal = 24.dp)
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(p.sheetBg)
                        .clickable(enabled = false) {}
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Join call by code", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    BasicTextField(
                        value = joinCodeDraft,
                        onValueChange = { joinCodeDraft = it.uppercase().take(12) },
                        singleLine = true,
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgSubtle)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (joinCodeDraft.isEmpty()) Text("Enter 8-character call code", color = p.inkMuted, fontSize = 14.sp)
                            inner()
                        },
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(CircleShape)
                            .background(if (joinCodeDraft.trim().length >= 4) p.brand else p.bgCard)
                            .clickable(enabled = joinCodeDraft.trim().length >= 4) {
                                onJoinByCode(joinCodeDraft.trim())
                                joinCodeDraft = ""
                                showJoinCodeModal = false
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Join Call", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Full-Screen Kruz Active Voice / Video / Group Call Overlay with mid-call Mutual Friend invite.
 */
@Composable
fun KruzActiveCallOverlay(
    call: KruzCallRecord,
    friends: List<MutualFriendItem>,
    onInviteFriend: (friendId: String) -> Unit,
    onEndOrLeave: () -> Unit,
    onToast: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var muted by remember { mutableStateOf(false) }
    var camOn by remember { mutableStateOf(call.callType == "video") }
    var facingMode by remember { mutableStateOf("user") }
    var pendingCamEnable by remember { mutableStateOf(false) }
    var speakerOn by remember { mutableStateOf(call.callType == "video") }
    var showInviteSheet by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var rtcConnected by remember { mutableStateOf(false) }
    var rtcPeerCount by remember { mutableIntStateOf(0) }
    var hasRemoteVideo by remember { mutableStateOf(false) }
    var rtcStatusText by remember { mutableStateOf("Connecting...") }
    var speakingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var hasCamPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { res ->
        hasAudioPerm = res[Manifest.permission.RECORD_AUDIO] == true || hasAudioPerm
        hasCamPerm = res[Manifest.permission.CAMERA] == true || hasCamPerm
        if (pendingCamEnable) {
            pendingCamEnable = false
            if (hasCamPerm) camOn = true
            else onToast("Allow camera access to share video")
        }
        if (!hasAudioPerm) {
            onToast("Allow microphone access for live call audio")
        }
    }

    LaunchedEffect(call.id, call.callType) {
        val needed = buildList {
            if (!hasAudioPerm) add(Manifest.permission.RECORD_AUDIO)
            if (call.callType == "video" && !hasCamPerm) add(Manifest.permission.CAMERA)
        }
        if (needed.isNotEmpty()) {
            permLauncher.launch(needed.toTypedArray())
        }
    }

    LaunchedEffect(call.id) {
        while (true) {
            delay(1000)
            elapsedSec += 1
        }
    }
    val mm = elapsedSec / 60
    val ss = elapsedSec % 60
    val timerLabel = String.format("%02d:%02d", mm, ss)
    val showVideoStage = (camOn && hasCamPerm) || hasRemoteVideo || call.callType == "video"
    val visualKind = resolveCallVisualKind(call)
    val isGroupCall = visualKind == KruzCallVisualKind.GROUP
    val isMultiCall = visualKind == KruzCallVisualKind.MULTI
    val headerTitle = call.groupName?.takeIf { it.isNotBlank() } ?: call.title
    val layout = LocalKruzLayoutInfo.current
    val isRobolectric = remember { Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }

    // Outgoing ringback tone until a peer joins
    LaunchedEffect(call.id, call.status, rtcPeerCount, isRobolectric) {
        if (!isRobolectric && call.status == "ringing" && rtcPeerCount == 0 && call.hostId == KruzSupabaseClient.currentUserId) {
            val tg = runCatching { ToneGenerator(AudioManager.STREAM_VOICE_CALL, 55) }.getOrNull()
            try {
                while (true) {
                    runCatching { tg?.startTone(ToneGenerator.TONE_SUP_RINGTONE, 1800) }
                    delay(4000)
                }
            } finally {
                runCatching { tg?.stopTone(); tg?.release() }
            }
        }
    }
    val startedAtMs = remember(call.id) { System.currentTimeMillis() }
    val existingParticipantIds = remember(call.participants) { call.participants.map { it.userId }.toSet() }
    val invitableFriends = remember(friends, existingParticipantIds) {
        friends.filterNot { it.id in existingParticipantIds }
    }

    LaunchedEffect(call.id) {
        KruzCallCapsuleBus.events.collect { ev ->
            if (ev.callId == call.id) {
                when (ev) {
                    is KruzCallCapsuleEvent.ToggleMute -> muted = !muted
                    is KruzCallCapsuleEvent.EndCall -> onEndOrLeave()
                }
            }
        }
    }

    LaunchedEffect(call.id, muted, camOn, headerTitle) {
        if (!isRobolectric) {
            KruzLiveCapsuleHelper.startOrUpdateOngoingCall(
                context = ctx,
                callId = call.id,
                displayName = headerTitle,
                isVideo = camOn || call.callType == "video",
                isMuted = muted,
                startedAtMs = startedAtMs,
            )
        }
    }

    DisposableEffect(call.id) {
        onDispose {
            KruzLiveCapsuleHelper.stopOngoingCall(ctx, call.id)
        }
    }

    val headerCard: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF151518))
                .border(1.dp, Color(0xFF26262C), RoundedCornerShape(18.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isGroupCall) {
                KruzAvatar(
                    initials = headerTitle.take(2).uppercase().ifBlank { "GC" },
                    colorHex = 0xFF23232A,
                    drawableRes = null,
                    avatarUrl = call.groupAvatarUrl,
                    size = 40.dp,
                    isSquare = true,
                )
            } else if (isMultiCall && call.participants.size >= 2) {
                val first = call.participants[0]
                val second = call.participants[1]
                Box(modifier = Modifier.width(54.dp).height(36.dp)) {
                    KruzAvatar(
                        initials = first.displayName.take(2).uppercase(),
                        colorHex = 0xFF2E323B,
                        drawableRes = null,
                        avatarUrl = first.avatarUrl,
                        isSquare = first.isSquareAvatar,
                        size = 32.dp,
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .border(2.dp, Color(0xFF151518), if (second.isSquareAvatar) RoundedCornerShape(32.dp * 0.24f) else CircleShape),
                    ) {
                        KruzAvatar(
                            initials = second.displayName.take(2).uppercase(),
                            colorHex = 0xFF3F4450,
                            drawableRes = null,
                            avatarUrl = second.avatarUrl,
                            isSquare = second.isSquareAvatar,
                            size = 32.dp,
                        )
                    }
                }
            } else {
                val peer = call.participants.firstOrNull { it.userId != KruzSupabaseClient.currentUserId }
                    ?: call.participants.firstOrNull()
                KruzAvatar(
                    initials = (peer?.displayName ?: headerTitle).take(2).uppercase().ifBlank { "KC" },
                    colorHex = 0xFF2E323B,
                    drawableRes = null,
                    avatarUrl = peer?.avatarUrl,
                    isSquare = peer?.isSquareAvatar == true,
                    size = 40.dp,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    headerTitle,
                    color = Color.White,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${if (call.callType == "video") "Video" else "Voice"} · $timerLabel · $rtcStatusText",
                    color = if (rtcConnected) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (call.inviteCode.isNotBlank()) {
                Text(
                    call.inviteCode,
                    color = Color(0xFFD1D5DB),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF222228))
                        .border(1.dp, Color(0xFF2F2F37), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }

    val stageContent: @Composable (Modifier) -> Unit = { stageMod ->
        val participants = call.participants.ifEmpty {
            listOf(KruzCallParticipant("me", "You", "you", null, "host", "joined"))
        }
        Box(
            modifier = stageMod
                .fillMaxWidth()
                .let { mod ->
                    if (showVideoStage) {
                        mod
                            .padding(vertical = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF151518))
                            .border(1.dp, Color(0xFF26262C), RoundedCornerShape(20.dp))
                    } else mod
                },
        ) {
            // Single persistent KruzRtcBridge across Voice <-> Video so camera toggle never drops WebRTC
            if (hasAudioPerm) {
                KruzRtcBridge(
                    roomKey = "call:${call.id}",
                    mode = "call",
                    role = "caller",
                    displayName = call.participants.firstOrNull { it.userId == KruzSupabaseClient.currentUserId }?.displayName ?: "Caller",
                    muted = muted,
                    camOn = camOn && hasCamPerm,
                    speakerOn = speakerOn,
                    showVideoSurface = showVideoStage,
                    facingMode = facingMode,
                    onConnectionChange = { connected, peerCount, label ->
                        rtcConnected = connected
                        rtcPeerCount = peerCount
                        rtcStatusText = label
                    },
                    onSpeakingPeersChange = { speakingIds = it },
                    onRemoteVideoChange = { hasRemoteVideo = it },
                    modifier = if (showVideoStage) Modifier.fillMaxSize() else Modifier.size(1.dp).alpha(0.01f),
                )
            }
            if (!showVideoStage) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                    participants.chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                        ) {
                            row.forEach { pt ->
                                val isSpeaking = speakingIds.contains(pt.userId)
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(if (participants.size <= 2) 200.dp else 140.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(Color(0xFF151518))
                                        .border(
                                            width = if (isSpeaking) 1.5.dp else 1.dp,
                                            color = if (isSpeaking) Color(0xFFFF4F04) else Color(0xFF26262C),
                                            shape = RoundedCornerShape(20.dp),
                                        )
                                        .padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    KruzAvatar(
                                        initials = pt.displayName.take(2).uppercase(),
                                        colorHex = 0xFF2E323B,
                                        drawableRes = null,
                                        avatarUrl = pt.avatarUrl,
                                        isSquare = pt.isSquareAvatar,
                                        size = 58.dp,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(pt.displayName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        when {
                                            isSpeaking -> "Speaking"
                                            rtcConnected && pt.status == "joined" -> "Audio live"
                                            pt.status == "joined" -> "Connecting"
                                            pt.status == "ringing" -> "Ringing"
                                            else -> pt.status
                                        },
                                        color = if (isSpeaking) Color(0xFFFF4F04) else if (rtcConnected) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }
    }

    val controlDock: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF151518))
                .border(1.dp, Color(0xFF26262C), RoundedCornerShape(26.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape).background(if (muted) Color.White else Color(0xFF23232A)).clickable { muted = !muted },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (muted) KruzIcons.MicrophoneSlashFill else KruzIcons.MicrophoneFill,
                    contentDescription = "Mute",
                    tint = if (muted) Color.Black else Color.White,
                    modifier = Modifier.size(21.dp),
                )
            }
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape).background(if (camOn) Color.White else Color(0xFF23232A)).clickable {
                    if (!camOn && !hasCamPerm) {
                        pendingCamEnable = true
                        permLauncher.launch(arrayOf(Manifest.permission.CAMERA))
                    } else {
                        camOn = !camOn
                    }
                },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.VideoCameraFill, contentDescription = "Camera", tint = if (camOn) Color.Black else Color.White, modifier = Modifier.size(21.dp))
            }
            if (camOn && hasCamPerm) {
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF23232A)).clickable {
                        facingMode = if (facingMode == "user") "environment" else "user"
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.CameraRotateFill, contentDescription = "Flip camera", tint = Color.White, modifier = Modifier.size(21.dp))
                }
            }
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape).background(if (speakerOn) Color.White else Color(0xFF23232A)).clickable { speakerOn = !speakerOn },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.SpeakerSimpleHigh, contentDescription = "Speaker", tint = if (speakerOn) Color.Black else Color.White, modifier = Modifier.size(21.dp))
            }
            Box(
                modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF23232A)).clickable { showInviteSheet = true },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.PlusBold, contentDescription = "Add friend", tint = Color.White, modifier = Modifier.size(21.dp))
            }
            Box(
                modifier = Modifier.size(50.dp).clip(CircleShape).background(Color(0xFFFF453A)).clickable(onClick = onEndOrLeave),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.PhoneDisconnectFill, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(22.dp))
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0C0C0E))) {
        if (layout.posture == KruzPosture.TABLETOP) {
            KruzTabletopSplitLayout(
                topBackground = Color(0xFF0C0C0E),
                bottomBackground = Color(0xFF0C0C0E),
                topPane = {
                    Box(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp)) {
                        stageContent(Modifier.fillMaxSize())
                    }
                },
                bottomPane = {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        headerCard()
                        controlDock()
                    }
                },
            )
        } else {
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                headerCard()
                stageContent(Modifier.weight(1f))
                controlDock()
            }
        }

        if (showInviteSheet) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xB3000000)).clickable { showInviteSheet = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = if (layout.isTabletOrWide) 16.dp else 0.dp)
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .heightIn(max = 480.dp)
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(Color(0xFF151518))
                        .border(1.dp, Color(0xFF26262C), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .clickable(enabled = false) {}
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Add friends to call", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Call code: ${call.inviteCode}", color = Color(0xFFFF4F04), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    if (invitableFriends.isEmpty()) {
                        Text(
                            if (friends.isEmpty()) "Only mutual followers (friends) can be invited directly."
                            else "All mutual friends are already in this call.",
                            color = Color(0xFF9CA3AF),
                            fontSize = 13.sp,
                        )
                    } else {
                        invitableFriends.forEach { fr ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0xFF1F1F26))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("${fr.displayName} (@${fr.handle})", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Invite",
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF4F04))
                                        .clickable {
                                            onInviteFriend(fr.id)
                                            showInviteSheet = false
                                        }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Incoming Call Ringing Overlay — solid opaque, crisp matte Kruz UI */
@Composable
fun KruzIncomingCallOverlay(
    call: KruzCallRecord,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val host = call.participants.firstOrNull { it.role == "host" } ?: call.participants.firstOrNull()
    val nonHostParticipants = call.participants.filterNot { it.userId == KruzSupabaseClient.currentUserId }
    val visualKind = resolveCallVisualKind(call)
    val isGroup = visualKind == KruzCallVisualKind.GROUP
    val isMulti = visualKind == KruzCallVisualKind.MULTI
    val isVideo = call.callType == "video"

    val statusBadge = when {
        isGroup && isVideo -> "Incoming group video call"
        isGroup -> "Incoming group voice call"
        isMulti && isVideo -> "Incoming multi-user video call"
        isMulti -> "Incoming multi-user voice call"
        isVideo -> "Incoming video call"
        else -> "Incoming voice call"
    }

    val primaryTitle = when {
        isGroup -> call.groupName?.takeIf { it.isNotBlank() } ?: call.title
        isMulti -> {
            val names = nonHostParticipants.ifEmpty { call.participants }.take(2).map { it.displayName }
            if (names.size >= 2) "${names[0]} & ${names[1]}" else call.title
        }
        else -> host?.displayName ?: call.title
    }

    val secondaryLine = when {
        isGroup -> {
            val callerLabel = host?.displayName?.takeIf { it.isNotBlank() } ?: "Group member"
            "$callerLabel · ${call.participants.size.coerceAtLeast(2)} members"
        }
        isMulti -> "${call.participants.size.coerceAtLeast(3)} people on call"
        else -> host?.handle?.takeIf { it.isNotBlank() }?.let { "@$it" } ?: "Kruz Audio"
    }

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0C0C0E))) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Status Row
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFF151518))
                        .border(1.dp, Color(0xFF26262C), CircleShape)
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        if (isVideo) KruzIcons.VideoCameraFill else KruzIcons.Phone,
                        contentDescription = null,
                        tint = Color(0xFFFF4F04),
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        statusBadge,
                        color = Color(0xFFE5E7EB),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Center Matte Identity Card
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF151518))
                    .border(1.dp, Color(0xFF26262C), RoundedCornerShape(24.dp))
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    isGroup -> {
                        KruzAvatar(
                            initials = primaryTitle.take(2).uppercase().ifBlank { "GC" },
                            colorHex = 0xFF23232A,
                            drawableRes = null,
                            avatarUrl = call.groupAvatarUrl ?: host?.avatarUrl,
                            size = 92.dp,
                            isSquare = true,
                        )
                    }
                    isMulti -> {
                        val shown = nonHostParticipants.ifEmpty { call.participants }.take(2)
                        val first = shown.getOrNull(0)
                        val second = shown.getOrNull(1)
                        Box(modifier = Modifier.width(126.dp).height(88.dp)) {
                            KruzAvatar(
                                initials = (first?.displayName ?: "A").take(2).uppercase(),
                                colorHex = 0xFF2E323B,
                                drawableRes = null,
                                avatarUrl = first?.avatarUrl,
                                isSquare = first?.isSquareAvatar == true,
                                size = 78.dp,
                                modifier = Modifier.align(Alignment.CenterStart),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .border(3.dp, Color(0xFF151518), if (second?.isSquareAvatar == true) RoundedCornerShape(78.dp * 0.24f) else CircleShape),
                            ) {
                                KruzAvatar(
                                    initials = (second?.displayName ?: "B").take(2).uppercase(),
                                    colorHex = 0xFF3F4450,
                                    drawableRes = null,
                                    avatarUrl = second?.avatarUrl,
                                    isSquare = second?.isSquareAvatar == true,
                                    size = 78.dp,
                                )
                            }
                        }
                    }
                    else -> {
                        KruzAvatar(
                            initials = primaryTitle.take(2).uppercase().ifBlank { "KC" },
                            colorHex = 0xFF2E323B,
                            drawableRes = null,
                            avatarUrl = host?.avatarUrl,
                            isSquare = host?.isSquareAvatar == true,
                            size = 92.dp,
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    primaryTitle,
                    color = Color.White,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    secondaryLine,
                    color = Color(0xFF9CA3AF),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (call.inviteCode.isNotBlank()) {
                    Text(
                        "Code ${call.inviteCode}",
                        color = Color(0xFFD1D5DB),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF202026))
                            .border(1.dp, Color(0xFF2D2D35), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            // Bottom Solid Action Dock
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF453A))
                            .clickable(onClick = onDecline),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.PhoneDisconnectFill, contentDescription = "Decline", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Text("Decline", color = Color(0xFFD1D5DB), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF22C55E))
                            .clickable(onClick = onAccept),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (isVideo) KruzIcons.VideoCameraFill else KruzIcons.Phone,
                            contentDescription = "Accept",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Text("Accept", color = Color(0xFFD1D5DB), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
