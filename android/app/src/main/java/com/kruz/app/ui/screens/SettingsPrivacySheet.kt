package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.AiAgentSwitchItem
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzSwitch
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch

private data class SettingsCategory(
    val id: String,
    val icon: ImageVector,
    val title: String,
    val subtitle: String,
)

private val AI_HUMAN_LABELS = mapOf(
    "allow_post_media" to "Post media",
    "allow_account_profiles" to "Account profiles",
    "allow_bio_websites" to "Bio websites",
    "allow_account_mentions" to "Account mentions",
    "allow_user_location" to "Campus location",
)

/** Full-Screen X-Style Settings & Privacy Page (no floating sheet). */
@Composable
fun SettingsPrivacySheet(
    campus: String,
    userName: String = "Kruz User",
    userHandle: String = "",
    userDept: String = "",
    userLevel: String = "",
    @DrawableRes userAvatarRes: Int? = null,
    themeMode: KruzThemeMode,
    dataSaver: Boolean,
    isSquareAvatar: Boolean,
    isOrgAccount: Boolean = false,
    bookmarkedCount: Int,
    aiSwitches: List<AiAgentSwitchItem>,
    onChangeTheme: (KruzThemeMode) -> Unit,
    onToggleDataSaver: (Boolean) -> Unit,
    onChangeAvatarShape: (Boolean) -> Unit,
    onToggleAiSwitch: (String) -> Unit,
    onLogout: () -> Unit = {},
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    var section by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var notifMentions by remember { mutableStateOf(true) }
    var notifVibe by remember { mutableStateOf(true) }
    var notifSpaces by remember { mutableStateOf(true) }
    var notifCampus by remember { mutableStateOf(false) }

    BackHandler(enabled = section != null) { section = null }

    val aiEnabled = aiSwitches.count { it.enabled }
    val showOrgAffiliates = isOrgAccount || isSquareAvatar
    val categories = buildList {
        add(SettingsCategory("account", KruzIcons.User, "Your account", "See account details, campus & avatar style"))
        if (showOrgAffiliates) {
            add(SettingsCategory("affiliates", KruzIcons.UsersThreeFill, "Organization affiliates", "Invite accounts to affiliate with your organization"))
        }
        add(SettingsCategory("privacy", KruzIcons.LockSimpleFill, "Privacy & AI permissions", "Manage what AI agents can access · $aiEnabled/${aiSwitches.size} ON"))
        add(SettingsCategory("notifications", KruzIcons.Bell, "Notifications", "Select the alerts you receive on Kruz"))
        add(SettingsCategory("display", KruzIcons.PaintBrush, "Display & data saver", "${themeMode.label} theme · Data Saver ${if (dataSaver) "ON" else "OFF"}"))
        add(SettingsCategory("about", KruzIcons.Info, "Additional resources", "About Kruz · Version 1.0 · Campus terms"))
    }

    val filtered = categories.filter {
        query.isBlank() || it.title.contains(query, ignoreCase = true) || it.subtitle.contains(query, ignoreCase = true)
    }

    val headerTitle = when (section) {
        "account" -> "Your account"
        "affiliates" -> "Organization affiliates"
        "privacy" -> "Privacy & AI permissions"
        "notifications" -> "Notifications"
        "display" -> "Display & data saver"
        "about" -> "Additional resources"
        else -> "Settings"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable { if (section != null) section = null else onClose() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text(headerTitle, color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                    if (userHandle.isNotBlank()) Text("@$userHandle", color = p.inkMuted, fontSize = 12.5.sp)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
        }

        when (section) {
            null -> {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .height(40.dp)
                                .clip(CircleShape)
                                .background(p.bgSubtle)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(p.brand),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner -> if (query.isEmpty()) Text("Search settings", color = p.inkMuted, fontSize = 14.sp); inner() },
                            )
                        }
                    }

                    items(filtered, key = { it.id }) { cat ->
                        Column(
                            modifier = Modifier.fillMaxWidth().clickable { section = cat.id },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                Icon(cat.icon, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(22.dp))
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(cat.title, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                    Text(cat.subtitle, color = p.inkMuted, fontSize = 13.sp, lineHeight = 18.sp)
                                }
                                Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }

                    item(key = "logout-row") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onLogout)
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                "Log out",
                                color = p.crimson,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            "account" -> {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KruzAvatar(
                            initials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" },
                            colorHex = 0xFF2E323B,
                            drawableRes = userAvatarRes,
                            size = 52.dp,
                            isSquare = isSquareAvatar,
                            isSelfAvatar = true,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(userName.ifBlank { "Kruz User" }, color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                VerifiedBadge(size = 14.dp)
                            }
                            Text(if (userHandle.isNotBlank()) "@$userHandle · $campus" else campus, color = p.inkMuted, fontSize = 13.sp)
                            Text(
                                listOfNotNull(
                                    listOf(userDept, userLevel).filter { it.isNotBlank() }.joinToString(" ").ifBlank { null },
                                    "$bookmarkedCount saved",
                                ).joinToString(" · "),
                                color = p.inkSecondary,
                                fontSize = 12.5.sp,
                            )
                        }
                    }
                    if (isOrgAccount) {
                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                Text("Avatar shape", color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                Text("Square frame is exclusive to verified organizations", color = p.inkMuted, fontSize = 13.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(false to "Circle", true to "Square").forEach { (sq, label) ->
                                    val active = isSquareAvatar == sq
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else p.bgCard)
                                            .clickable { onChangeAvatarShape(sq) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (active) Icon(KruzIcons.CheckBold, contentDescription = null, tint = p.btnSolidInk, modifier = Modifier.size(12.dp))
                                        Text(label, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                }
            }

            "privacy" -> {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    item {
                        Text(
                            "Zero data leaves your account for connected AI agents unless you explicitly turn a permission ON.",
                            color = p.inkSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                        )
                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                    }
                    items(aiSwitches, key = { it.key }) { sw ->
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(AI_HUMAN_LABELS[sw.key] ?: sw.label, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                                    Text(sw.description, color = p.inkMuted, fontSize = 13.sp)
                                    Text(sw.key, color = p.inkMuted.copy(alpha = 0.7f), fontSize = 11.sp)
                                }
                                KruzSwitch(checked = sw.enabled, onCheckedChange = { onToggleAiSwitch(sw.key) })
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }
                }
            }

            "notifications" -> {
                Column(modifier = Modifier.weight(1f)) {
                    SettingsToggleItem("Mentions & replies", "Alerts when someone replies or mentions you", notifMentions) { notifMentions = it }
                    SettingsToggleItem("VibeMatch alerts", "New matches and friend requests from calls", notifVibe) { notifVibe = it }
                    SettingsToggleItem("Live Spaces", "When people you follow start hosting audio", notifSpaces) { notifSpaces = it }
                    SettingsToggleItem("Campus highlights", "Trending Squad threads from your campus", notifCampus) { notifCampus = it }
                }
            }

            "affiliates" -> {
                val scope = rememberCoroutineScope()
                var inviteHandle by remember { mutableStateOf("") }
                var inviteBusy by remember { mutableStateOf(false) }
                var statusMsg by remember { mutableStateOf<String?>(null) }
                var affiliates by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }

                suspend fun refreshAffiliates() {
                    KruzSupabaseClient.listOrgAffiliates().onSuccess { arr ->
                        affiliates = buildList {
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val h = KruzSupabaseClient.optClean(obj, "handle") ?: ""
                                val n = KruzSupabaseClient.optClean(obj, "display_name") ?: h
                                val st = KruzSupabaseClient.optClean(obj, "status") ?: "pending"
                                if (h.isNotBlank()) add(Triple(h, n, st))
                            }
                        }
                    }
                }

                LaunchedEffect(Unit) { refreshAffiliates() }

                LazyColumn(
                    modifier = Modifier.weight(1f).kruzImeNavPadding(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Invite an account", color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                            Text(
                                "Invited accounts receive a notification to accept and display your organization's official affiliate badge.",
                                color = p.inkMuted,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .clip(CircleShape)
                                        .background(p.bgSubtle)
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("@", color = p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(4.dp))
                                    BasicTextField(
                                        value = inviteHandle,
                                        onValueChange = { inviteHandle = it.replace(" ", "").removePrefix("@") },
                                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                                        cursorBrush = SolidColor(p.brand),
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                        decorationBox = { inner ->
                                            if (inviteHandle.isEmpty()) Text("username", color = p.inkMuted, fontSize = 14.sp)
                                            inner()
                                        },
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(CircleShape)
                                        .background(if (inviteHandle.isNotBlank() && !inviteBusy) p.brand else p.bgCard)
                                        .clickable(enabled = inviteHandle.isNotBlank() && !inviteBusy) {
                                            val target = inviteHandle.trim()
                                            inviteBusy = true
                                            statusMsg = null
                                            scope.launch {
                                                KruzSupabaseClient.inviteOrgAffiliate(target)
                                                    .onSuccess {
                                                        inviteHandle = ""
                                                        statusMsg = "Invitation sent to @$target"
                                                        refreshAffiliates()
                                                    }
                                                    .onFailure { err ->
                                                        statusMsg = err.message ?: "Could not send invite"
                                                    }
                                                inviteBusy = false
                                            }
                                        }
                                        .padding(horizontal = 18.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        if (inviteBusy) "Sending..." else "Invite",
                                        color = if (inviteHandle.isNotBlank() && !inviteBusy) androidx.compose.ui.graphics.Color.White else p.inkMuted,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                            if (!statusMsg.isNullOrBlank()) {
                                Text(statusMsg!!, color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    item { HorizontalDivider(thickness = 1.dp, color = p.borderHairline) }

                    item {
                        Text(
                            "Affiliated & invited accounts (${affiliates.size})",
                            color = p.inkPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    if (affiliates.isEmpty()) {
                        item {
                            Text(
                                "No affiliates yet. Invite members above by their @username.",
                                color = p.inkMuted,
                                fontSize = 13.sp,
                            )
                        }
                    } else {
                        items(affiliates, key = { it.first }) { (handle, name, status) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(name, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        "@$handle · ${if (status == "accepted") "Affiliated" else "Invite pending"}",
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                                Text(
                                    "Remove",
                                    color = p.crimson,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .clickable {
                                            scope.launch {
                                                KruzSupabaseClient.removeOrgAffiliate(handle).onSuccess {
                                                    statusMsg = "Removed @$handle"
                                                    refreshAffiliates()
                                                }
                                            }
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }

            "display" -> {
                Column(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Appearance", color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Text("Choose your preferred background contrast", color = p.inkMuted, fontSize = 13.sp)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            KruzThemeMode.entries.forEach { mode ->
                                val active = themeMode == mode
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgCard)
                                        .clickable { onChangeTheme(mode) },
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        if (mode == KruzThemeMode.LIGHT) KruzIcons.Sun else KruzIcons.Moon,
                                        contentDescription = null,
                                        tint = if (active) p.btnSolidInk else p.inkSecondary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(mode.label, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                    SettingsToggleItem("Data Saver Mode", "Drops Reels to 360p & defaults VibeMatch to Voice", dataSaver, onToggleDataSaver)
                }
            }

            else -> {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("Kruz Social", color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                            Text("Version 1.0.0", color = p.inkMuted, fontSize = 13.sp)
                        }
                        Text(
                            "1.0.0",
                            color = p.inkPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                    Text(
                        "Fast campus feeds, Squad threads, Reels, VibeMatch, and Discord-style chat designed for Nigerian students.",
                        color = p.inkSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleItem(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val p = LocalKruzPalette.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = p.inkMuted, fontSize = 13.sp)
            }
            KruzSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
    }
}
