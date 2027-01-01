package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.ui.theme.LocalKruzPalette

data class KruzAccountAppealState(
    val id: String = "",
    val appealType: String = "suspended",
    val message: String = "",
    val status: String = "pending",
    val reviewerNote: String = "",
    val createdAt: String = "",
)

data class KruzAccountModerationState(
    val accountStatus: String = "active", // active | restricted | suspended
    val isBanned: Boolean = false,
    val banReason: String = "",
    val restrictionReason: String = "",
    val restrictedUntil: String? = null,
    val restrictedFeatures: List<String> = emptyList(),
    val suspendedAt: String? = null,
    val latestAppeal: KruzAccountAppealState? = null,
) {
    val isSuspended: Boolean get() = isBanned || accountStatus.equals("suspended", ignoreCase = true)
    val isRestricted: Boolean get() = !isSuspended && accountStatus.equals("restricted", ignoreCase = true)
}

@Composable
fun KruzRulesSheet(onDismiss: () -> Unit) {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA000000))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(p.sheetBg)
                .clickable(enabled = false) {}
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Kruz Rules", color = p.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "Kruz suspends or temporarily restricts accounts that violate community safety rules, including impersonation, scams, harassment, spam, or repeated policy violations.",
                color = p.inkSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(p.btnSolidBg)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text("Got it", color = p.btnSolidInk, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun KruzSuspendedProfileBody(
    handle: String,
    displayName: String = "",
    bannerUrl: String? = null,
    isSquareAvatar: Boolean = false,
    onLearnMore: () -> Unit,
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val cleanHandle = handle.removePrefix("@")
    val outerShape = if (isSquareAvatar) RoundedCornerShape(80.dp * 0.24f + 4.dp) else CircleShape
    val innerShape = if (isSquareAvatar) RoundedCornerShape(80.dp * 0.24f) else CircleShape

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
    Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).verticalScroll(rememberScrollState())) {
        Box(modifier = Modifier.fillMaxWidth().height(152.dp).background(p.bgSubtle)) {
            if (!bannerUrl.isNullOrBlank()) {
                KruzMediaImage(
                    resId = null,
                    url = bannerUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
            }
            Box(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.46f))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        // Unbounded container guarantees 88x88 cutout frame is NEVER squished into an oval
        Box(modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp)) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                    .offset(y = (-40).dp)
                    .size(88.dp)
                    .background(p.bgCanvas, outerShape)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(innerShape)
                        .background(p.bgCard),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.UserFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(36.dp))
                }
            }
        }
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (displayName.isNotBlank()) {
                Text(displayName, color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
            }
            Text("@$cleanHandle", color = if (displayName.isNotBlank()) p.inkMuted else p.inkPrimary, fontSize = if (displayName.isNotBlank()) 13.5.sp else 18.sp, fontWeight = if (displayName.isNotBlank()) FontWeight.Normal else FontWeight.ExtraBold)
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 44.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Account suspended", color = p.inkPrimary, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp)
            Text(
                "Kruz suspends accounts that violate the Kruz Rules.",
                color = p.inkMuted,
                fontSize = 14.5.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Learn more",
                color = p.inkPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderStrong, CircleShape)
                    .clickable(onClick = onLearnMore)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            )
        }
    }
    }
    }
}

@Composable
fun KruzRestrictedProfileGate(
    handle: String,
    displayName: String = "",
    bannerUrl: String? = null,
    isSquareAvatar: Boolean = false,
    onReveal: () -> Unit,
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val cleanHandle = handle.removePrefix("@")
    val outerShape = if (isSquareAvatar) RoundedCornerShape(80.dp * 0.24f + 4.dp) else CircleShape
    val innerShape = if (isSquareAvatar) RoundedCornerShape(80.dp * 0.24f) else CircleShape

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
    Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).verticalScroll(rememberScrollState())) {
        Box(modifier = Modifier.fillMaxWidth().height(152.dp).background(p.bgSubtle)) {
            if (!bannerUrl.isNullOrBlank()) {
                KruzMediaImage(
                    resId = null,
                    url = bannerUrl,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
            }
            Box(
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.46f))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Box(modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp)) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                    .offset(y = (-40).dp)
                    .size(88.dp)
                    .background(p.bgCanvas, outerShape)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(innerShape)
                        .background(p.bgCard),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.UserFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(36.dp))
                }
            }
        }
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (displayName.isNotBlank()) {
                Text(displayName, color = p.inkPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
            }
            Text("@$cleanHandle", color = if (displayName.isNotBlank()) p.inkMuted else p.inkPrimary, fontSize = if (displayName.isNotBlank()) 13.5.sp else 18.sp, fontWeight = if (displayName.isNotBlank()) FontWeight.Normal else FontWeight.ExtraBold)
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(p.brand.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(25.dp))
            }
            Text(
                "Caution: This account is temporarily restricted",
                color = p.inkPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                letterSpacing = (-0.4).sp,
            )
            Text(
                "You're seeing this warning because there has been some unusual activity from this account. Do you still want to view it?",
                color = p.inkMuted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Yes, view profile",
                color = p.btnSolidInk,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(p.btnSolidBg)
                    .clickable(onClick = onReveal)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
            )
            Text(
                "Go back",
                color = p.inkMuted,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
    }
    }
}

@Composable
fun KruzRestrictedOwnerBanner(
    moderation: KruzAccountModerationState,
    onAppeal: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val feats = if (moderation.restrictedFeatures.isEmpty()) "posting" else moderation.restrictedFeatures.joinToString(", ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                "Account temporarily restricted${moderation.restrictedUntil?.take(10)?.let { " · Until $it" } ?: ""}",
                color = p.inkPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Limited: $feats.${if (moderation.restrictionReason.isNotBlank()) " ${moderation.restrictionReason}" else ""}",
                color = p.inkMuted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
        Text(
            "Appeal",
            color = p.inkPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clip(CircleShape)
                .background(p.bgCard)
                .clickable(onClick = onAppeal)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun KruzAccountAppealSheet(
    moderation: KruzAccountModerationState,
    onSubmitAppeal: (String, (Boolean, String?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val existing = moderation.latestAppeal
    val hasOpen = existing != null && (existing.status == "pending" || existing.status == "under_review")

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0xAA000000)).clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .kruzImeNavPadding()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(p.sheetBg)
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Appeal account action", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            if (hasOpen && existing != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgSubtle).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        if (existing.status == "under_review") "Under review" else "Appeal submitted",
                        color = p.brand,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(existing.message, color = p.inkSecondary, fontSize = 13.sp)
                }
            } else {
                Text("If you believe this was a mistake, explain why your account should be restored.", color = p.inkSecondary, fontSize = 13.5.sp)
                BasicTextField(
                    value = msg,
                    onValueChange = { if (it.length <= 1500) { msg = it; err = null } },
                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(p.brand),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 110.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderStrong, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    decorationBox = { inner ->
                        if (msg.isEmpty()) Text("Write your appeal (at least 10 characters)...", color = p.inkMuted, fontSize = 14.sp)
                        inner()
                    },
                )
                if (!err.isNullOrBlank()) Text(err!!, color = p.crimson, fontSize = 12.5.sp)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(CircleShape)
                        .background(if (msg.trim().length >= 10) p.brand else p.bgCard)
                        .clickable(enabled = !busy && msg.trim().length >= 10) {
                            busy = true
                            onSubmitAppeal(msg.trim()) { ok, error ->
                                busy = false
                                if (ok) onDismiss() else err = error ?: "Could not submit your appeal right now."
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (busy) "Submitting..." else "Submit appeal", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun KruzSuspendedAccountGate(
    handle: String,
    moderation: KruzAccountModerationState,
    onSubmitAppeal: (String, (Boolean, String?) -> Unit) -> Unit,
    onSwitchAccount: () -> Unit,
    onSignOut: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var showForm by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    val existing = moderation.latestAppeal

    Box(
        modifier = Modifier.fillMaxSize().background(p.bgCanvas).statusBarsPadding().kruzImeNavPadding().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(24.dp))
                .background(p.bgSubtle)
                .border(1.dp, p.borderHairline, RoundedCornerShape(24.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KruzLogoMark(size = 38.dp)
                Column {
                    Text("Your account is suspended", color = p.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "@${handle.removePrefix("@")}${moderation.suspendedAt?.take(10)?.let { " · Since $it" } ?: ""}",
                        color = p.inkMuted,
                        fontSize = 13.sp,
                    )
                }
            }
            Text(
                moderation.banReason.ifBlank { "Your account was suspended for violating the Kruz Rules. While suspended, you cannot post, message, or appear in feeds." },
                color = p.inkSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
            if (existing != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgCanvas).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        when (existing.status) {
                            "under_review" -> "Appeal under review"
                            "approved" -> "Appeal approved"
                            "rejected" -> "Appeal rejected"
                            else -> "Appeal pending review"
                        },
                        color = if (existing.status == "rejected") p.crimson else p.brand,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (existing.reviewerNote.isNotBlank()) Text(existing.reviewerNote, color = p.inkSecondary, fontSize = 12.5.sp)
                }
            }
            if (existing == null || existing.status == "rejected") {
                if (showForm) {
                    BasicTextField(
                        value = msg,
                        onValueChange = { if (it.length <= 1500) { msg = it; err = null } },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.bgCanvas)
                            .border(1.dp, p.borderStrong, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        decorationBox = { inner ->
                            if (msg.isEmpty()) Text("Tell us why this suspension should be reviewed...", color = p.inkMuted, fontSize = 13.5.sp)
                            inner()
                        },
                    )
                    if (!err.isNullOrBlank()) Text(err!!, color = p.crimson, fontSize = 12.5.sp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(if (msg.trim().length >= 10) p.brand else p.bgCard)
                            .clickable(enabled = !busy && msg.trim().length >= 10) {
                                busy = true
                                onSubmitAppeal(msg.trim()) { ok, error ->
                                    busy = false
                                    if (ok) { showForm = false; msg = "" } else err = error ?: "Could not submit your appeal right now."
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (busy) "Submitting..." else "Submit appeal", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(p.brand)
                            .clickable { showForm = true },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Submit an appeal", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier.weight(1f).height(42.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onSwitchAccount),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Switch account", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier.weight(1f).height(42.dp).clip(CircleShape).border(1.dp, p.borderStrong, CircleShape).clickable(onClick = onSignOut),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Log out", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
