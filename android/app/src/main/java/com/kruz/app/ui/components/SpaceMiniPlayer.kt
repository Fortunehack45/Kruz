package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.SpaceItem
import com.kruz.app.ui.theme.LocalKruzPalette

/** Full-Screen Live Audio Space Room with docked mini-player when minimized. */
@Composable
fun SpaceMiniPlayer(
    space: SpaceItem,
    expanded: Boolean = true,
    isHost: Boolean = false,
    onExpandedChange: (Boolean) -> Unit = {},
    onLeave: () -> Unit,
    onEndSpace: () -> Unit = onLeave,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    var handRaised by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var confirmEnd by remember { mutableStateOf(false) }

    if (expanded) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bgCanvas)
                .navigationBarsPadding(),
        ) {
            // Top Bar: minimize chevron · LIVE pill · Leave pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bgCanvas)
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
                        .background(p.brand.copy(alpha = 0.16f))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(p.brand))
                    Text("LIVE · ${space.listeners} listening", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Text(
                    if (isHost) "End" else "Leave",
                    color = p.crimson,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.crimson.copy(alpha = 0.16f))
                        .clickable { if (isHost) confirmEnd = true else onLeave() }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            if (confirmEnd) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.crimson.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("End this Space for everyone?", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Cancel", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirmEnd = false }.padding(horizontal = 8.dp, vertical = 4.dp))
                        Text("End", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(p.crimson).clickable { confirmEnd = false; onEndSpace() }.padding(horizontal = 12.dp, vertical = 4.dp))
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${space.campus} · ${space.topic}",
                            color = p.inkSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 11.dp, vertical = 4.dp),
                        )
                        Text(space.title, color = p.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, lineHeight = 28.sp)
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "STAGE · ${space.speakers.size} SPEAKERS",
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                        )
                        val cols = if (space.speakers.size == 4 || space.speakers.size == 2) 2 else 3
                        val rows = space.speakers.chunked(cols)
                        rows.forEach { rowItems ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                rowItems.forEach { s ->
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(p.bgSubtle)
                                            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                            .padding(horizontal = 8.dp, vertical = 14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Box {
                                            Box(
                                                modifier = Modifier
                                                    .border(2.5.dp, if (s.speaking) p.brand else Color.Transparent, CircleShape)
                                                    .padding(3.dp),
                                            ) {
                                                KruzAvatar(s.initials, s.colorHex, s.avatarRes, avatarUrl = s.avatarUrl, size = 56.dp, isSquare = s.isSquare)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(if (s.speaking) p.brand else p.bgCard)
                                                    .border(2.dp, p.bgSubtle, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    if (s.speaking) KruzIcons.WaveformBold else KruzIcons.MicrophoneSlashFill,
                                                    contentDescription = null,
                                                    tint = if (s.speaking) Color.White else p.inkMuted,
                                                    modifier = Modifier.size(10.dp),
                                                )
                                            }
                                        }
                                        Text(s.name, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Text(
                                            if (s.speaking) "Speaking" else s.role,
                                            color = if (s.speaking) p.brand else p.inkMuted,
                                            fontSize = 11.sp,
                                            fontWeight = if (s.speaking) FontWeight.SemiBold else FontWeight.Normal,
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

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                            space.speakers.take(3).forEach { s ->
                                Box(modifier = Modifier.border(2.dp, p.bgSubtle, CircleShape)) {
                                    KruzAvatar(s.initials, s.colorHex, s.avatarRes, size = 24.dp)
                                }
                            }
                        }
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                    append("${(space.listeners - space.speakers.size).coerceAtLeast(1)}")
                                }
                                withStyle(SpanStyle(color = p.inkSecondary)) {
                                    append(" others listening · Data Saver audio")
                                }
                            },
                            fontSize = 12.5.sp,
                        )
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "LIVE CHAT",
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                        )
                        messages.forEach { (name, text) ->
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = if (name == "You") p.brand else p.inkPrimary, fontWeight = FontWeight.Bold)) {
                                        append("$name  ")
                                    }
                                    withStyle(SpanStyle(color = p.inkSecondary)) { append(text) }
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

                item {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        listOf("🔥", "😂", "👏", "💯", "❤️").forEach { em ->
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable { onToast("Sent $em") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(em, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
            Row(
                modifier = Modifier.fillMaxWidth().background(p.bgCanvas).kruzImeNavPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .height(40.dp)
                        .clip(CircleShape)
                        .background(if (handRaised) p.btnSolidBg else p.bgCard)
                        .clickable {
                            handRaised = !handRaised
                            onToast(if (handRaised) "Hand raised — host notified" else "Hand lowered")
                        }
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        if (handRaised) KruzIcons.HandPalmFill else KruzIcons.HandPalm,
                        contentDescription = "Raise hand",
                        tint = if (handRaised) p.btnSolidInk else p.inkPrimary,
                        modifier = Modifier.size(17.dp),
                    )
                    Text(
                        if (handRaised) "Raised" else "Raise",
                        color = if (handRaised) p.btnSolidInk else p.inkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(p.brand),
                    modifier = Modifier.weight(1f).height(40.dp).clip(CircleShape).background(p.bgCard).padding(horizontal = 14.dp, vertical = 10.dp),
                    decorationBox = { inner -> if (draft.isEmpty()) Text("Say something...", color = p.inkMuted, fontSize = 14.sp); inner() },
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (draft.isNotBlank()) p.brand else p.bgCard)
                        .clickable(enabled = draft.isNotBlank()) {
                            messages = messages + ("You" to draft.trim())
                            draft = ""
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.PaperPlaneRightFill, contentDescription = "Send", tint = if (draft.isNotBlank()) Color.White else p.inkMuted, modifier = Modifier.size(17.dp))
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxWidth().background(p.bgSubtle)) {
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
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
                        "LIVE · ${space.listeners} listening · Tap to open",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            Box(
                modifier = Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onLeave),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.XBold, contentDescription = "Leave space", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
            }
        }
    }
}
