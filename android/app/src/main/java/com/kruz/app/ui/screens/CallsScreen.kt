package com.kruz.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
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
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzRtcBridge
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
)

data class KruzCallParticipant(
    val userId: String,
    val displayName: String,
    val handle: String,
    val avatarUrl: String?,
    val role: String,
    val status: String,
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
)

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
    onBack: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    var filter by remember { mutableStateOf("All") } // All | Missed | Scheduled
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

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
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
                        val otherNames = call.participants
                            .filter { it.userId != KruzSupabaseClient.currentUserId }
                            .joinToString(", ") { it.displayName }
                            .ifBlank { call.title }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .clickable { onRejoinCall(call) }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KruzAvatar(
                                initials = otherNames.take(2).uppercase().ifBlank { "KC" },
                                colorHex = 0xFF2E323B,
                                drawableRes = null,
                                avatarUrl = call.participants.firstOrNull { it.userId != KruzSupabaseClient.currentUserId }?.avatarUrl,
                                size = 44.dp,
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    otherNames,
                                    color = if (isMissed) p.crimson else p.inkPrimary,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    buildString {
                                        append(if (isVideo) "Video" else "Voice")
                                        if (call.mode == "group") append(" · Group (${call.participants.size})")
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

        // New Call / Schedule Call Modal (sits cleanly right above keyboard)
        if (showNewCallModal) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xAA000000)).clickable { showNewCallModal = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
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
                                        android.app.DatePickerDialog(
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
                                        }.show()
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
                                        android.app.TimePickerDialog(
                                            ctx,
                                            { _, h, min ->
                                                schedHour = h
                                                schedMinute = min
                                            },
                                            schedHour,
                                            schedMinute,
                                            false,
                                        ).show()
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
                                        KruzAvatar(fr.displayName.take(2).uppercase(), 0xFF2E323B, null, avatarUrl = fr.avatarUrl, size = 34.dp)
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
                        .fillMaxWidth()
                        .kruzImeNavPadding()
                        .padding(horizontal = 24.dp)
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
    var speakerOn by remember { mutableStateOf(call.callType == "video") }
    var showInviteSheet by remember { mutableStateOf(false) }
    var elapsedSec by remember { mutableIntStateOf(0) }
    var rtcConnected by remember { mutableStateOf(false) }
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

    LaunchedEffect(camOn) {
        if (camOn && !hasCamPerm) {
            permLauncher.launch(arrayOf(Manifest.permission.CAMERA))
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
    val showVideoStage = camOn && hasCamPerm

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0C0C0E))) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top Header
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(call.title, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${if (call.callType == "video") "Video" else "Voice"} · $timerLabel · $rtcStatusText · Code ${call.inviteCode}",
                    color = if (rtcConnected) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                    fontSize = 13.sp,
                )
            }

            // Center Stage: live WebRTC video grid when camera is on, or native avatar tiles with audio bridge
            if (showVideoStage) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(vertical = 18.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF151519)),
                ) {
                    if (hasAudioPerm) {
                        KruzRtcBridge(
                            roomKey = "call:${call.id}",
                            mode = "call",
                            role = "caller",
                            displayName = call.participants.firstOrNull { it.userId == KruzSupabaseClient.currentUserId }?.displayName ?: "Caller",
                            muted = muted,
                            camOn = camOn,
                            speakerOn = speakerOn,
                            showVideoSurface = true,
                            onConnectionChange = { connected, _, label ->
                                rtcConnected = connected
                                rtcStatusText = label
                            },
                            onSpeakingPeersChange = { speakingIds = it },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            } else {
                // Hidden 1dp WebRTC audio bridge keeps real-time voice audio alive with native tiles
                if (hasAudioPerm) {
                    KruzRtcBridge(
                        roomKey = "call:${call.id}",
                        mode = "call",
                        role = "caller",
                        displayName = call.participants.firstOrNull { it.userId == KruzSupabaseClient.currentUserId }?.displayName ?: "Caller",
                        muted = muted,
                        camOn = false,
                        speakerOn = speakerOn,
                        showVideoSurface = false,
                        onConnectionChange = { connected, _, label ->
                            rtcConnected = connected
                            rtcStatusText = label
                        },
                        onSpeakingPeersChange = { speakingIds = it },
                        modifier = Modifier.size(1.dp).alpha(0.01f),
                    )
                }
                val participants = call.participants.ifEmpty {
                    listOf(KruzCallParticipant("me", "You", "you", null, "host", "joined"))
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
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
                                        .height(if (participants.size <= 2) 220.dp else 156.dp)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(Color(0xFF151519))
                                        .border(
                                            width = if (isSpeaking) 2.dp else 0.dp,
                                            color = if (isSpeaking) Color(0xFFFF5A36) else Color.Transparent,
                                            shape = RoundedCornerShape(22.dp),
                                        )
                                        .padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    KruzAvatar(
                                        initials = pt.displayName.take(2).uppercase(),
                                        colorHex = 0xFF2E323B,
                                        drawableRes = null,
                                        avatarUrl = pt.avatarUrl,
                                        size = 64.dp,
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Text(pt.displayName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    Text(
                                        when {
                                            isSpeaking -> "Speaking..."
                                            rtcConnected && pt.status == "joined" -> "Audio live"
                                            pt.status == "joined" -> "Connecting audio..."
                                            pt.status == "ringing" -> "Ringing..."
                                            else -> pt.status
                                        },
                                        color = if (isSpeaking) Color(0xFFFF5A36) else if (rtcConnected) Color(0xFF22C55E) else Color(0xFF9CA3AF),
                                        fontSize = 11.5.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Control Dock
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF17171C))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(if (muted) Color.White else Color(0xFF26262E)).clickable { muted = !muted },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.Broadcast, contentDescription = "Mute", tint = if (muted) Color.Black else Color.White, modifier = Modifier.size(21.dp))
                }
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(if (camOn) Color.White else Color(0xFF26262E)).clickable { camOn = !camOn },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.VideoCameraFill, contentDescription = "Camera", tint = if (camOn) Color.Black else Color.White, modifier = Modifier.size(21.dp))
                }
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(if (speakerOn) Color.White else Color(0xFF26262E)).clickable { speakerOn = !speakerOn },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.SpeakerSimpleHigh, contentDescription = "Speaker", tint = if (speakerOn) Color.Black else Color.White, modifier = Modifier.size(21.dp))
                }
                Box(
                    modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF26262E)).clickable { showInviteSheet = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.PlusBold, contentDescription = "Add friend", tint = Color.White, modifier = Modifier.size(21.dp))
                }
                Box(
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(Color(0xFFFF453A)).clickable(onClick = onEndOrLeave),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.XBold, contentDescription = "End call", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }

        if (showInviteSheet) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xB3000000)).clickable { showInviteSheet = false },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                        .background(Color(0xFF151519))
                        .clickable(enabled = false) {}
                        .navigationBarsPadding()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Add friends to call", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Call code: ${call.inviteCode}", color = Color(0xFFFF5A36), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    if (friends.isEmpty()) {
                        Text("Only mutual followers (friends) can be invited directly.", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                    } else {
                        friends.forEach { fr ->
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
                                        .background(Color(0xFFFF5A36))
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

/** Incoming Call Ringing Overlay */
@Composable
fun KruzIncomingCallOverlay(
    call: KruzCallRecord,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    val host = call.participants.firstOrNull { it.role == "host" } ?: call.participants.firstOrNull()
    Box(modifier = Modifier.fillMaxSize().background(Color(0xF50C0C0E))) {
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 48.dp)) {
                KruzAvatar(
                    initials = (host?.displayName ?: call.title).take(2).uppercase(),
                    colorHex = 0xFF2E323B,
                    drawableRes = null,
                    avatarUrl = host?.avatarUrl,
                    size = 92.dp,
                )
                Spacer(Modifier.height(10.dp))
                Text(host?.displayName ?: call.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Incoming ${if (call.callType == "video") "video" else "voice"} call on Kruz",
                    color = Color(0xFF9CA3AF),
                    fontSize = 14.sp,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFFF453A)).clickable(onClick = onDecline),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Decline", tint = Color.White, modifier = Modifier.size(26.dp))
                    }
                    Text("Decline", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(Color(0xFF22C55E)).clickable(onClick = onAccept),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (call.callType == "video") KruzIcons.VideoCameraFill else KruzIcons.Phone,
                            contentDescription = "Accept",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Text("Accept", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                }
            }
        }
    }
}
