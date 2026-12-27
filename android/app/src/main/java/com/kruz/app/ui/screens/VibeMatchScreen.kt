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
import kotlinx.coroutines.launch
import org.json.JSONObject
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzSwitch
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.delay
import java.util.Locale

private val VIBE_BG = Color(0xFF0B0C0F)
private val VIBE_BRAND = Color(0xFFFF4F04)
private val VIBE_TOPICS = listOf("Any", "Late Night", "Music", "Tech", "Study", "Banter")
private val VIBE_REGIONS = listOf("All Regions", "Lagos", "Abuja", "UNILAG", "OAU", "UI", "Port Harcourt")

private fun formatCallTimer(sec: Int): String =
    String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)

/**
 * Full-bleed editorial VibeMatch v26 (ZERO Liquid Glass / RenderEffect, ZERO radar rings,
 * ZERO glowing orange shield box, ZERO AI sparkle icons).
 */
@Composable
fun VibeMatchScreen(
    campus: String,
    peers: List<VibePeerItem> = emptyList(),
    initialPhase: String = "lobby", // "lobby" | "matching" | "connected"
    initialMode: String = "video",  // "video" | "voice"
    onAddFriend: (VibePeerItem) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var phase by remember { mutableStateOf(initialPhase) }
    var voiceOnly by remember { mutableStateOf(initialMode == "voice") }
    var peerIdx by remember { mutableIntStateOf(0) }
    var privacyVeil by remember { mutableStateOf(false) }
    var frontCamera by remember { mutableStateOf(true) }
    var splitScreen by remember { mutableStateOf(false) }
    var micMuted by remember { mutableStateOf(false) }
    var camOff by remember { mutableStateOf(false) }
    var chatOpen by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var whispers by remember { mutableStateOf(listOf<Pair<Boolean, String>>()) }
    var addedIds by remember { mutableStateOf(setOf<String>()) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedTopic by remember { mutableStateOf("Any") }
    var filterRegion by remember { mutableStateOf("All Regions") }
    var verifiedOnly by remember { mutableStateOf(true) }
    var callSeconds by remember(phase, peerIdx) { mutableIntStateOf(if (initialPhase == "connected") 84 else 0) }

    val peer = if (peers.isEmpty()) null else peers[peerIdx % peers.size]
    val alreadyAdded = peer != null && addedIds.contains(peer.id)
    val hasCustomFilter = filterRegion != "All Regions" || !verifiedOnly

    LaunchedEffect(phase, peerIdx) {
        if (phase == "matching") {
            delay(550)
            phase = "connected"
        }
    }

    LaunchedEffect(phase, peerIdx) {
        if (phase == "connected" && peer != null) {
            while (true) {
                delay(1000)
                callSeconds += 1
            }
        }
    }

    fun startMatch(nextPeer: Boolean = false) {
        if (nextPeer && peers.isNotEmpty()) {
            peerIdx = (peerIdx + 1) % peers.size
            whispers = emptyList()
            chatOpen = false
        }
        phase = "matching"
        if (!Build.FINGERPRINT.equals("robolectric", ignoreCase = true) && KruzSupabaseClient.isSignedIn) {
            scope.launch {
                runCatching {
                    KruzSupabaseClient.rpc(
                        "join_vibe_queue",
                        JSONObject()
                            .put("p_mode", if (voiceOnly) "voice" else "video")
                            .put("p_campus", if (filterRegion == "All Regions") campus else filterRegion)
                            .put("p_topic", selectedTopic),
                    )
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(VIBE_BG)) {
        when (phase) {
            "lobby" -> {
                // Background: full-bleed viewfinder (Video) or calm matte stage (Voice)
                if (!voiceOnly) {
                    val selfBmp = com.kruz.app.ui.components.LocalUserAvatarBitmap.current
                    if (selfBmp != null) {
                        Image(
                            bitmap = selfBmp,
                            contentDescription = "Your camera preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { scaleX = if (frontCamera) 1f else -1f },
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(VIBE_BG)
                                .padding(bottom = 140.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp)
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(Color(0xFF141418))
                                    .padding(vertical = 36.dp, horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF1E1E24)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        KruzIcons.VideoCameraFill,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                                Text(
                                    "Camera ready",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.4).sp,
                                )
                                Text(
                                    "Instant 1-on-1 live video. Tap Start when you're ready.",
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 19.sp,
                                )
                            }
                        }
                    }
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
                            Box(
                                modifier = Modifier
                                    .size(104.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, Color.White.copy(alpha = 0.14f), CircleShape)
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
                        .padding(horizontal = 16.dp, vertical = 12.dp),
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
                        .padding(bottom = 18.dp),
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
                                .clickable { phase = "lobby" }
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
                                    .clickable { phase = "lobby" }
                                    .padding(horizontal = 26.dp, vertical = 10.dp),
                            ) {
                                Text("Back to lobby", color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                Box(modifier = Modifier.fillMaxSize().background(VIBE_BG)) {
                    if (voiceOnly) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(96.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, Color(0xFF22C55E), CircleShape)
                                            .padding(4.dp),
                                    ) {
                                        KruzAvatar("K", 0xFF2E323B, null, isSelfAvatar = true, size = 88.dp)
                                    }
                                    Text("You", color = Color(0xFFD1D5DB), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(96.dp)
                                            .clip(CircleShape)
                                            .border(2.dp, VIBE_BRAND, CircleShape)
                                            .padding(4.dp),
                                    ) {
                                        KruzAvatar(peer.initials, peer.accentHex, peer.avatarRes, size = 88.dp)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(peer.name, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        if (peer.verified) VerifiedBadge(size = 11.5.dp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(22.dp))
                            Text("${peer.campus} · ${peer.course} ${peer.level}", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                            Text(
                                formatCallTimer(callSeconds),
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    } else if (splitScreen) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            com.kruz.app.ui.components.KruzMediaImage(
                                resId = peer.posterRes,
                                url = peer.posterUrl,
                                contentDescription = peer.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().weight(1f),
                            )
                            Box(Modifier.fillMaxWidth().height(2.dp).background(Color.Black))
                            Box(modifier = Modifier.fillMaxWidth().weight(1f).background(Color(0xFF151821)))
                        }
                    } else {
                        com.kruz.app.ui.components.KruzMediaImage(
                            resId = peer.posterRes,
                            url = peer.posterUrl,
                            contentDescription = peer.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .align(Alignment.TopCenter)
                                .background(Brush.verticalGradient(listOf(Color(0xB8000000), Color.Transparent))),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .align(Alignment.BottomCenter)
                                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))),
                        )
                    }

                    // Top identity bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            KruzAvatar(peer.initials, peer.accentHex, peer.avatarRes, size = 36.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(peer.name, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                                    if (peer.verified) VerifiedBadge(size = 13.dp)
                                    if (!peer.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = peer.affiliatedOrg, size = 14.dp)
                                    }
                                }
                                Text(
                                    "${peer.campus} · ${peer.course} ${peer.level} · ${formatCallTimer(callSeconds)}",
                                    color = Color.White.copy(alpha = 0.82f),
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (alreadyAdded) "Added" else "+ Add",
                                color = if (alreadyAdded) Color.White else VIBE_BG,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (alreadyAdded) Color(0xCC151821) else Color.White)
                                    .clickable {
                                        if (!alreadyAdded) {
                                            addedIds = addedIds + peer.id
                                            onAddFriend(peer)
                                        }
                                    }
                                    .padding(horizontal = 13.dp, vertical = 7.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x9912141A))
                                    .clickable { phase = "lobby" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.FlagFill, contentDescription = "Report", tint = Color.White, modifier = Modifier.size(15.dp))
                            }
                        }
                    }

                    // Tappable Self PiP (toggles PiP <-> Split Screen)
                    if (!voiceOnly && !splitScreen && !camOff) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .statusBarsPadding()
                                .padding(top = 68.dp, end = 14.dp)
                                .size(width = 84.dp, height = 116.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.5.dp, Color.White.copy(alpha = 0.82f), RoundedCornerShape(16.dp))
                                .clickable { splitScreen = !splitScreen },
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF151821)))
                        }
                    }

                    // Bottom Prompt + Ephemeral Chat + Control Dock
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .kruzImeNavPadding()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (whispers.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
                                    .clickable { whispers = whispers + (true to peer.icebreaker) }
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
                                        whispers = whispers + (true to draft.trim())
                                        draft = ""
                                    },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                    .clickable { phase = "lobby"; whispers = emptyList() },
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
                        KruzSwitch(checked = verifiedOnly, onCheckedChange = { verifiedOnly = it })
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
