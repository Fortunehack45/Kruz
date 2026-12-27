package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.SpaceItem
import com.kruz.app.ui.theme.LocalKruzPalette
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val SPACE_TOPICS = listOf(
    "General",
    "Campus",
    "Tech",
    "Music",
    "Sports",
    "Crypto & KZ",
    "Night Talk",
    "Study",
)

private val SPACE_MINUTES = listOf(0, 15, 30, 45)

private fun parseIsoToDate(iso: String?): Date? {
    if (iso.isNullOrBlank()) return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )
    for (pat in patterns) {
        val parsed = runCatching {
            SimpleDateFormat(pat, Locale.US).apply {
                if (pat.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
            }.parse(iso)
        }.getOrNull()
        if (parsed != null) return parsed
    }
    return null
}

private fun formatScheduleDisplay(iso: String?): String {
    val d = parseIsoToDate(iso) ?: return "Scheduled"
    return SimpleDateFormat("EEE, d MMM · h:mm a", Locale.getDefault()).format(d)
}

private fun formatSpaceDuration(startIso: String?, endIso: String?): String? {
    val s = parseIsoToDate(startIso)?.time ?: return null
    val e = parseIsoToDate(endIso)?.time ?: return null
    val mins = ((e - s) / 60_000L).coerceAtLeast(1L)
    return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
}

/** X-style bottom sheet allowing users to start a Live Space immediately or schedule one up to 14 days ahead. */
@Composable
fun KruzCreateSpaceSheet(
    campus: String,
    onCreate: (title: String, topic: String, scheduledForIso: String?, recordSpace: Boolean, postBody: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var title by remember { mutableStateOf("") }
    var selectedTopic by remember { mutableStateOf("General") }
    var postBody by remember { mutableStateOf("") }
    var recordSpace by remember { mutableStateOf(false) }
    var isScheduled by remember { mutableStateOf(false) }

    val dateOptions = remember {
        buildList {
            val fmt = SimpleDateFormat("EEE, d MMM", Locale.getDefault())
            for (offset in 0..13) {
                val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) }
                val label = when (offset) {
                    0 -> "Today"
                    1 -> "Tomorrow"
                    else -> fmt.format(cal.time)
                }
                add(label to cal.timeInMillis)
            }
        }
    }
    val defaultHour = remember {
        val h = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1) }.get(Calendar.HOUR_OF_DAY)
        val h12 = h % 12
        if (h12 == 0) 12 else h12
    }
    val defaultAmPm = remember {
        val h = Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1) }.get(Calendar.HOUR_OF_DAY)
        if (h >= 12) "PM" else "AM"
    }
    var dateIdx by remember { mutableIntStateOf(0) }
    var hour12 by remember { mutableIntStateOf(defaultHour) }
    var minIdx by remember { mutableIntStateOf(0) }
    var amPm by remember { mutableStateOf(defaultAmPm) }

    val canSubmit = title.trim().length >= 2

    fun buildScheduledIso(): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = dateOptions[dateIdx].second
            val h24 = when {
                amPm == "AM" && hour12 == 12 -> 0
                amPm == "PM" && hour12 != 12 -> hour12 + 12
                else -> hour12
            }
            set(Calendar.HOUR_OF_DAY, h24)
            set(Calendar.MINUTE, SPACE_MINUTES[minIdx])
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val minFuture = System.currentTimeMillis() + 2 * 60_000L
        if (cal.timeInMillis < minFuture) {
            cal.timeInMillis = System.currentTimeMillis() + 30 * 60_000L
        }
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(cal.time)
    }

    KruzDraggableSheet(
        onDismiss = onDismiss,
        defaultHeightFraction = 0.86f,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .kruzImeNavPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Cancel",
                    color = p.inkSecondary,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable(onClick = onDismiss),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(KruzIcons.Broadcast, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                    Text("Kruz Space", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    campus,
                    color = p.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Start now vs Schedule segmented toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgCard)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(false to "Start now", true to "Schedule").forEach { (sched, label) ->
                        val active = isScheduled == sched
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) p.btnSolidBg else Color.Transparent)
                                .clickable { isScheduled = sched },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                color = if (active) p.btnSolidInk else p.inkSecondary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Title input
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("What do you want to talk about?", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Text("${title.length}/120", color = p.inkMuted, fontSize = 11.5.sp)
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = { if (it.length <= 120) title = it },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        decorationBox = { inner ->
                            if (title.isEmpty()) {
                                Text("Name your Space...", color = p.inkMuted, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                            inner()
                        },
                    )
                }

                // Topic pills
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Topic", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SPACE_TOPICS.forEach { topic ->
                            val active = selectedTopic == topic
                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .background(if (active) p.brand else p.bgCard)
                                    .clickable { selectedTopic = topic }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    topic,
                                    color = if (active) Color.White else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                // Real Schedule picker
                if (isScheduled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                            Text("Date & Time", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            dateOptions.forEachIndexed { idx, (label, _) ->
                                val active = idx == dateIdx
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { dateIdx = idx }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(label, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SpaceStepper("Hour", hour12.toString(), Modifier.weight(1f),
                                onMinus = { hour12 = if (hour12 <= 1) 12 else hour12 - 1 },
                                onPlus = { hour12 = if (hour12 >= 12) 1 else hour12 + 1 },
                            )
                            SpaceStepper("Min", SPACE_MINUTES[minIdx].toString().padStart(2, '0'), Modifier.weight(1f),
                                onMinus = { minIdx = if (minIdx <= 0) SPACE_MINUTES.lastIndex else minIdx - 1 },
                                onPlus = { minIdx = (minIdx + 1) % SPACE_MINUTES.size },
                            )
                            Box(
                                modifier = Modifier
                                    .width(72.dp)
                                    .height(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.bgCanvas)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                                    .clickable { amPm = if (amPm == "AM") "PM" else "AM" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(amPm, color = p.brand, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }

                // Post commentary note
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Feed post caption (optional)", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    BasicTextField(
                        value = postBody,
                        onValueChange = { if (it.length <= 240) postBody = it },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp, lineHeight = 20.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        decorationBox = { inner ->
                            if (postBody.isEmpty()) {
                                Text("Invite your crowd on Pulse...", color = p.inkMuted, fontSize = 14.5.sp)
                            }
                            inner()
                        },
                    )
                }

                // Record Space toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Record Space", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("Keep replay details on the post card after it ends", color = p.inkMuted, fontSize = 12.sp)
                    }
                    KruzSwitch(checked = recordSpace, onCheckedChange = { recordSpace = it })
                }
            }

            HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(if (canSubmit) p.brand else p.bgCard)
                    .clickable(enabled = canSubmit) {
                        val schedIso = if (isScheduled) buildScheduledIso() else null
                        onCreate(title.trim(), selectedTopic, schedIso, recordSpace, postBody.trim().ifBlank { null })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (isScheduled) "Schedule Space" else "Start your Space",
                    color = if (canSubmit) Color.White else p.inkMuted,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
    }
}

@Composable
private fun SpaceStepper(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(p.bgCanvas)
            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("−", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onMinus).padding(horizontal = 4.dp))
            Text(value, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            Text("+", color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onPlus).padding(horizontal = 4.dp))
        }
    }
}

/** X-style embedded Space card rendered directly inside Pulse Post Cards showing Live, Scheduled, or Ended state. */
@Composable
fun KruzEmbeddedSpaceCard(
    space: SpaceItem,
    currentUserId: String? = null,
    activeSpaceId: String? = null,
    onJoin: (SpaceItem) -> Unit = {},
    onStartScheduled: (SpaceItem) -> Unit = {},
    onToggleReminder: (SpaceItem) -> Unit = {},
    onOpenHost: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val isHost = !currentUserId.isNullOrBlank() && space.hostId == currentUserId
    val isActiveHere = activeSpaceId == space.id
    val state = space.status.lowercase()

    val cardBrush = when (state) {
        "live" -> Brush.linearGradient(listOf(Color(0xFF3E1608), Color(0xFF191215)))
        "scheduled" -> Brush.linearGradient(listOf(Color(0xFF181F3D), Color(0xFF11131D)))
        else -> null
    }
    val onCardInk = if (cardBrush != null) Color.White else p.inkPrimary
    val onCardMuted = if (cardBrush != null) Color(0xFFD0D4DC) else p.inkMuted

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .then(
                if (cardBrush != null) Modifier.background(cardBrush)
                else Modifier.background(p.bgCard),
            )
            .border(
                1.dp,
                when (state) {
                    "live" -> p.brand.copy(alpha = 0.42f)
                    "scheduled" -> Color(0xFF5D76FF).copy(alpha = 0.35f)
                    else -> p.borderHairline
                },
                RoundedCornerShape(18.dp),
            )
            .clickable(enabled = state == "live") { onJoin(space) }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Status row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        when (state) {
                            "live" -> p.brand
                            "scheduled" -> Color(0xFF4F6BFF).copy(alpha = 0.25f)
                            else -> p.bgSubtle
                        },
                    )
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                when (state) {
                    "live" -> {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
                        Text("LIVE", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                    }
                    "scheduled" -> {
                        Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = Color(0xFF9EB0FF), modifier = Modifier.size(11.dp))
                        Text("SCHEDULED", color = Color(0xFFB5C4FF), fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                    }
                    else -> {
                        Icon(KruzIcons.Broadcast, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(11.dp))
                        Text("ENDED", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.5.sp)
                    }
                }
            }
            Text(
                if (state == "live") "${space.listeners} listening"
                else if (state == "scheduled") "${space.remindersCount} interested"
                else "${space.peakListeners.coerceAtLeast(space.listeners)} tuned in",
                color = onCardMuted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // Title
        Text(
            space.title,
            color = onCardInk,
            fontSize = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            lineHeight = 21.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        // Host metadata line
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = space.hostHandle.isNotBlank()) { onOpenHost(space.hostHandle) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            KruzAvatar(
                initials = space.avatarOneInitials.ifBlank { space.hostName.take(2).uppercase().ifBlank { "H" } },
                colorHex = space.avatarOneColor,
                drawableRes = space.avatarOneRes,
                avatarUrl = space.hostAvatarUrl,
                size = 20.dp,
                isSquare = space.hostIsSquare,
            )
            Text(
                space.hostName.ifBlank { "Host" },
                color = onCardInk,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (space.hostVerified) {
                VerifiedBadge(size = 11.dp, isOrg = space.hostIsSquare, isGov = space.hostIsGov)
            }
            if (!space.hostAffiliatedOrg.isNullOrBlank()) {
                KruzAffiliateBadge(orgName = space.hostAffiliatedOrg, avatarUrl = space.hostAffiliatedOrgAvatarUrl, size = 11.dp)
            }
            Text(
                "Host",
                color = onCardMuted,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (cardBrush != null) Color.White.copy(alpha = 0.14f) else p.bgSubtle)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
            )
            Text(
                "· ${space.topic}",
                color = onCardMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        // Bottom state detail + CTA
        when (state) {
            "live" -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(if (isActiveHere) Color.White.copy(alpha = 0.18f) else Color.White)
                        .clickable { onJoin(space) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (isActiveHere) "Open Space" else "Join live",
                        color = if (isActiveHere) Color.White else Color.Black,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            "scheduled" -> {
                Text(
                    formatScheduleDisplay(space.scheduledForIso),
                    color = Color(0xFFB5C4FF),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isHost -> p.brand
                                space.reminded -> Color.White.copy(alpha = 0.16f)
                                else -> Color.White
                            },
                        )
                        .clickable {
                            if (isHost) onStartScheduled(space) else onToggleReminder(space)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        when {
                            isHost -> "Start Space now"
                            space.reminded -> "Reminder set"
                            else -> "Set reminder"
                        },
                        color = when {
                            isHost || space.reminded -> Color.White
                            else -> Color.Black
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            else -> {
                val dur = space.durationSec?.takeIf { it > 0 }?.let { s ->
                    if (s >= 60) "${s / 60}m ${s % 60}s" else "${s}s"
                } ?: formatSpaceDuration(space.startedAtIso, space.endedAtIso)
                val replayUrl = space.audioUrl?.takeIf { it.isNotBlank() }
                var isPlayingReplay by remember(replayUrl) { mutableStateOf(false) }
                var replayProgress by remember(replayUrl) { mutableFloatStateOf(0f) }
                val playerRef = remember(replayUrl) { mutableStateOf<android.media.MediaPlayer?>(null) }

                DisposableEffect(replayUrl) {
                    onDispose {
                        playerRef.value?.let { mp ->
                            runCatching {
                                if (mp.isPlaying) mp.stop()
                                mp.release()
                            }
                        }
                        playerRef.value = null
                    }
                }

                LaunchedEffect(isPlayingReplay, replayUrl) {
                    while (isPlayingReplay) {
                        val mp = playerRef.value
                        if (mp != null) {
                            runCatching {
                                val d = mp.duration.coerceAtLeast(1)
                                replayProgress = (mp.currentPosition.toFloat() / d.toFloat()).coerceIn(0f, 1f)
                            }
                        }
                        kotlinx.coroutines.delay(250)
                    }
                }

                Text(
                    buildString {
                        append("Space ended")
                        if (dur != null) append(" · $dur")
                        if (replayUrl != null) append(" · Replay ready")
                    },
                    color = p.inkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )

                if (replayUrl != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable {
                                val existing = playerRef.value
                                if (isPlayingReplay && existing != null) {
                                    runCatching { existing.pause() }
                                    isPlayingReplay = false
                                } else if (existing != null) {
                                    runCatching { existing.start() }
                                    isPlayingReplay = true
                                } else {
                                    val mp = android.media.MediaPlayer()
                                    playerRef.value = mp
                                    runCatching {
                                        mp.setDataSource(replayUrl)
                                        mp.setOnPreparedListener { ready ->
                                            ready.start()
                                            isPlayingReplay = true
                                        }
                                        mp.setOnCompletionListener {
                                            isPlayingReplay = false
                                            replayProgress = 0f
                                        }
                                        mp.setOnErrorListener { _, _, _ ->
                                            isPlayingReplay = false
                                            true
                                        }
                                        mp.prepareAsync()
                                    }.onFailure { isPlayingReplay = false }
                                }
                            }
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            if (isPlayingReplay) KruzIcons.PauseFill else KruzIcons.PlayFill,
                            contentDescription = if (isPlayingReplay) "Pause replay" else "Play replay",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(replayProgress.coerceIn(0f, 1f))
                                    .clip(CircleShape)
                                    .background(p.brand),
                            )
                        }
                        Text(
                            if (isPlayingReplay) "Playing" else "Play replay",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
