package com.kruz.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.AiAgentSwitchItem
import com.kruz.app.model.NotificationPrefs
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzSwitch
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.KruzThemeMode
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.update.KruzAppUpdater
import kotlinx.coroutines.launch
import java.util.Locale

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

private fun fmtTierLabel(tier: SubscriptionTier): String = when (tier) {
    SubscriptionTier.FREE -> "Standard (Free)"
    SubscriptionTier.PREMIUM -> "Premium"
    SubscriptionTier.PREMIUM_PRO -> "Premium Pro"
    SubscriptionTier.GOV_SCHOOL -> "Official School / Gov"
    SubscriptionTier.ORG_STARTER -> "Organization Starter"
    SubscriptionTier.ORG_GROWTH -> "Organization Growth"
    SubscriptionTier.ORG_SCALE -> "Organization Scale"
    SubscriptionTier.ORG_CUSTOM -> "Organization Custom"
}

/** Full-Screen X-Style Settings & Privacy Page with full Account info & live Notification Preferences. */
@Composable
fun SettingsPrivacySheet(
    campus: String,
    userName: String = "Kruz User",
    userHandle: String = "",
    userEmail: String = "",
    userId: String = "",
    userBio: String = "",
    userDept: String = "",
    userLevel: String = "",
    userLocation: String = "",
    userWebsite: String = "",
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    joinedDate: String = "",
    verifiedSince: String = "",
    subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    affiliatedOrg: String? = null,
    affiliatedOrgAvatarUrl: String? = null,
    followersCount: Int = 0,
    followingCount: Int = 0,
    karmaCount: Int = 0,
    kzBalance: Double = 0.0,
    initialSection: String? = null,
    themeMode: KruzThemeMode,
    dataSaver: Boolean,
    isSquareAvatar: Boolean,
    isOrgAccount: Boolean = false,
    bookmarkedCount: Int,
    aiSwitches: List<AiAgentSwitchItem>,
    notifPrefs: NotificationPrefs = NotificationPrefs(),
    osNotificationsEnabled: Boolean = true,
    onRequestOsNotifications: () -> Unit = {},
    onUpdateNotifPrefs: (NotificationPrefs) -> Unit = {},
    onSendTestNotification: () -> Unit = {},
    onEditProfile: () -> Unit = {},
    onOpenPremium: () -> Unit = {},
    onSwitchAccount: () -> Unit = {},
    onSendPasswordReset: () -> Unit = {},
    onChangeTheme: (KruzThemeMode) -> Unit,
    onToggleDataSaver: (Boolean) -> Unit,
    onChangeAvatarShape: (Boolean) -> Unit,
    onToggleAiSwitch: (String) -> Unit,
    isCheckingUpdates: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null,
    onLogout: () -> Unit = {},
    onToast: (String) -> Unit = {},
    onClose: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = LocalContext.current
    var section by remember(initialSection) { mutableStateOf(initialSection) }
    var query by remember { mutableStateOf("") }

    BackHandler(enabled = section != null) { section = null }

    val aiEnabled = aiSwitches.count { it.enabled }
    val showOrgAffiliates = isOrgAccount
    val isVerified = subscriptionTier != SubscriptionTier.FREE
    val notifSummary = if (!osNotificationsEnabled) {
        "Device alerts turned off · Tap to enable"
    } else if (!notifPrefs.pushEnabled) {
        "Push alerts paused"
    } else {
        "Manage alerts, push & notification types"
    }
    val accountSummary = listOfNotNull(
        userEmail.takeIf { it.isNotBlank() },
        userHandle.takeIf { it.isNotBlank() }?.let { "@$it" },
    ).joinToString(" · ").ifBlank { "Email, username, campus & account details" }

    val categories = buildList {
        add(SettingsCategory("account", KruzIcons.User, "Your account", accountSummary))
        if (showOrgAffiliates) {
            add(SettingsCategory("affiliates", KruzIcons.UsersThreeFill, "Organization affiliates", "Invite accounts to affiliate with your organization"))
        }
        add(SettingsCategory("dm_privacy", KruzIcons.ChatCircle, "Direct messages", "Choose who can message you & manage requests"))
        add(SettingsCategory("privacy", KruzIcons.LockSimpleFill, "Privacy & AI permissions", "Manage what AI agents can access · $aiEnabled/${aiSwitches.size} ON"))
        add(SettingsCategory("devices", KruzIcons.ShieldCheckFill, "Devices & active sessions", "See logged-in devices & remotely sign out"))
        add(SettingsCategory("notifications", KruzIcons.Bell, "Notifications", notifSummary))
        add(SettingsCategory("display", KruzIcons.PaintBrush, "Display & data saver", "${themeMode.label} theme · Data Saver ${if (dataSaver) "ON" else "OFF"}"))
        add(SettingsCategory("about", KruzIcons.Info, "Additional resources", "About Kruz · Version ${KruzAppUpdater.currentVersionName} · Campus terms"))
    }

    val filtered = categories.filter {
        query.isBlank() || it.title.contains(query, ignoreCase = true) || it.subtitle.contains(query, ignoreCase = true)
    }

    val headerTitle = when (section) {
        "account" -> "Your account"
        "affiliates" -> "Organization affiliates"
        "dm_privacy" -> "Direct messages"
        "privacy" -> "Privacy & AI permissions"
        "devices" -> "Devices & active sessions"
        "notifications" -> "Notifications"
        "display" -> "Display & data saver"
        "about" -> "Additional resources"
        else -> "Settings"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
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
                                    Text(cat.subtitle, color = p.inkMuted, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                LazyColumn(modifier = Modifier.weight(1f)) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KruzAvatar(
                                    initials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).ifBlank { "K" },
                                    colorHex = 0xFF2E323B,
                                    drawableRes = userAvatarRes,
                                    avatarUrl = userAvatarUrl,
                                    size = 56.dp,
                                    isSquare = isSquareAvatar,
                                    isSelfAvatar = true,
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(
                                            userName.ifBlank { "Kruz User" },
                                            color = p.inkPrimary,
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (isVerified) {
                                            VerifiedBadge(size = 15.dp, isOrg = subscriptionTier.isOrg, isGov = subscriptionTier.isGov)
                                        }
                                        if (!affiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = affiliatedOrg, avatarUrl = affiliatedOrgAvatarUrl, size = 14.dp)
                                        }
                                    }
                                    if (userHandle.isNotBlank()) {
                                        Text("@$userHandle", color = p.inkMuted, fontSize = 13.5.sp)
                                    }
                                    if (userEmail.isNotBlank()) {
                                        Text(userEmail, color = p.inkSecondary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                AccountStatCell("Followers", "$followersCount")
                                AccountStatCell("Following", "$followingCount")
                                AccountStatCell("Karma", "$karmaCount")
                                AccountStatCell("Saved", "$bookmarkedCount")
                                AccountStatCell("KZ", String.format(Locale.US, "%.0f", kzBalance))
                            }
                        }
                    }

                    item {
                        SectionHeading("Account information")
                        AccountDetailRow("Display name", userName.ifBlank { "Not set" })
                        AccountDetailRow("Username", if (userHandle.isNotBlank()) "@$userHandle" else "Not set")
                        AccountDetailRow("Email", userEmail.ifBlank { "Not linked" })
                        AccountDetailRow("Campus / School", campus.ifBlank { "Not set" })
                        AccountDetailRow(
                            "Department & level",
                            listOf(userDept, userLevel).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Not set" },
                        )
                        AccountDetailRow("Bio", userBio.ifBlank { "No bio added yet" })
                        AccountDetailRow("Location", userLocation.ifBlank { "Not set" })
                        AccountDetailRow("Website", userWebsite.ifBlank { "Not set" })
                        AccountDetailRow(
                            "Account tier & verification",
                            buildString {
                                append(fmtTierLabel(subscriptionTier))
                                if (isVerified && verifiedSince.isNotBlank()) append(" · Verified since $verifiedSince")
                            },
                            onClick = onOpenPremium,
                            showArrow = true,
                        )
                        if (!affiliatedOrg.isNullOrBlank()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("Affiliated organization", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            KruzAffiliateBadge(orgName = affiliatedOrg, avatarUrl = affiliatedOrgAvatarUrl, size = 15.dp)
                                            Text(affiliatedOrg, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                            }
                        }
                        if (joinedDate.isNotBlank()) {
                            AccountDetailRow("Joined", joinedDate)
                        }
                        if (userId.isNotBlank()) {
                            AccountDetailRow(
                                "Account ID",
                                userId,
                                subtitle = "Tap to copy",
                                onClick = {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Kruz Account ID", userId))
                                    onToast("Account ID copied")
                                },
                            )
                        }
                    }

                    if (isOrgAccount) {
                        item {
                            SectionHeading("Appearance")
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
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }

                    item {
                        SectionHeading("Account actions")
                        AccountActionRow("Edit profile", "Update name, photo, banner, bio & campus", onEditProfile)
                        AccountActionRow("Switch or add account", "Manage up to 10 signed-in Kruz accounts", onSwitchAccount)
                        AccountActionRow(
                            "Reset password via email",
                            if (userEmail.isNotBlank()) "Send reset link to $userEmail" else "No email linked to this account",
                            onClick = { if (userEmail.isNotBlank()) onSendPasswordReset() else onToast("No email linked") },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onLogout)
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Text("Log out", color = p.crimson, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }

            "dm_privacy" -> {
                val scope = rememberCoroutineScope()
                var dmSettings by remember { mutableStateOf(KruzSupabaseClient.DmPrivacySettings()) }
                var dmLoaded by remember { mutableStateOf(false) }
                var dmSaving by remember { mutableStateOf(false) }

                LaunchedEffect(Unit) {
                    KruzSupabaseClient.getDmPrivacySettings().onSuccess { dmSettings = it }
                    dmLoaded = true
                }

                fun persistDm(next: KruzSupabaseClient.DmPrivacySettings) {
                    val prev = dmSettings
                    dmSettings = next
                    dmSaving = true
                    scope.launch {
                        KruzSupabaseClient.updateDmPrivacySettings(next)
                            .onFailure { err ->
                                dmSettings = prev
                                onToast(com.kruz.app.util.KruzErrorFormatter.friendly(err, "Could not update message privacy."))
                            }
                        dmSaving = false
                    }
                }

                val policyOptions = listOf(
                    Triple("everyone", "Everyone", "Anyone on Kruz can message you (non-mutuals can go to Requests)"),
                    Triple("verified", "Verified users", "Only verified accounts and people you follow"),
                    Triple("campus", "Same campus", "Only people from your campus and people you follow"),
                    Triple("following", "People you follow", "Only accounts you follow can start a new chat"),
                    Triple("mutuals", "Mutual followers", "Only people who follow you back"),
                    Triple("subscribers", "Subscribers & following", "Active paid subscribers and people you follow"),
                    Triple("nobody", "No one", "Pause all new message requests (existing chats stay open)"),
                )
                val groupOptions = listOf(
                    "everyone" to "Everyone",
                    "following" to "Following",
                    "mutuals" to "Mutuals",
                    "nobody" to "No one",
                )

                LazyColumn(modifier = Modifier.weight(1f)) {
                    item {
                        SectionHeading("Who can message you")
                        if (!dmLoaded) {
                            Text(
                                "Loading your message privacy settings...",
                                color = p.inkMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                    items(policyOptions, key = { it.first }) { (id, label, desc) ->
                        val active = dmSettings.dmPolicy == id
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !dmSaving) { persistDm(dmSettings.copy(dmPolicy = id)) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(label, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    Text(desc, color = p.inkMuted, fontSize = 12.5.sp, lineHeight = 17.sp)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .border(2.dp, if (active) p.brand else p.borderHairline, CircleShape)
                                        .padding(4.dp),
                                ) {
                                    if (active) {
                                        Box(modifier = Modifier.fillMaxSize().clip(CircleShape).background(p.brand))
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }
                    }
                    item {
                        SectionHeading("Spam & request filters")
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Minimum account age", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                            Text("Block new throwaway accounts from messaging you unless you follow them", color = p.inkMuted, fontSize = 12.5.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(0 to "Any age", 7 to "7+ days", 30 to "30+ days").forEach { (days, lbl) ->
                                    val sel = dmSettings.minAccountAgeDays == days
                                    Text(
                                        lbl,
                                        color = if (sel) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (sel) p.btnSolidBg else p.bgCard)
                                            .clickable { persistDm(dmSettings.copy(minAccountAgeDays = days)) }
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        SettingsToggleItem(
                            "Filter non-mutuals to Requests",
                            "Review first messages from people you don't follow before they enter your inbox",
                            dmSettings.routeNonMutualsToRequests,
                        ) { persistDm(dmSettings.copy(routeNonMutualsToRequests = it)) }
                        SettingsToggleItem(
                            "Allow media in requests",
                            "Let pending senders attach photos, videos, or voice notes before you accept",
                            dmSettings.allowMediaInRequests,
                        ) { persistDm(dmSettings.copy(allowMediaInRequests = it)) }
                        SettingsToggleItem(
                            "Read receipts in requests",
                            "Keep pending messages marked unseen until you accept them when turned off",
                            dmSettings.readReceiptsInRequests,
                        ) { persistDm(dmSettings.copy(readReceiptsInRequests = it)) }
                        SectionHeading("Who can add you to groups")
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            groupOptions.forEach { (id, lbl) ->
                                val sel = dmSettings.allowGroupInvites == id
                                Text(
                                    lbl,
                                    color = if (sel) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (sel) p.btnSolidBg else p.bgCard)
                                        .clickable { persistDm(dmSettings.copy(allowGroupInvites = id)) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                        Text(
                            "Existing conversations remain open unless you block the account. Instant wallet transfers still deliver receipts.",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                        Spacer(Modifier.height(24.dp))
                    }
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
                LazyColumn(modifier = Modifier.weight(1f)) {
                    if (!osNotificationsEnabled) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.brand.copy(alpha = 0.12f))
                                    .border(1.dp, p.brand.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                    .clickable(onClick = onRequestOsNotifications)
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("Device notifications are off", color = p.brand, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                Text("Tap to allow Kruz to deliver push alerts for replies, messages, follows, and calls.", color = p.inkSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
                            }
                        }
                    }
                    item {
                        SettingsToggleItem(
                            "Push notifications",
                            "Show alerts in your device notification shade",
                            notifPrefs.pushEnabled,
                        ) { checked ->
                            if (checked && !osNotificationsEnabled) onRequestOsNotifications()
                            onUpdateNotifPrefs(notifPrefs.copy(pushEnabled = checked))
                        }
                        SectionHeading("Alert types")
                        SettingsToggleItem(
                            "Mentions & replies",
                            "When someone mentions you, replies, or comments",
                            notifPrefs.mentionsReplies,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(mentionsReplies = it)) }
                        SettingsToggleItem(
                            "Likes, reposts & quotes",
                            "Reactions and quotes on your posts or comments",
                            notifPrefs.likesReposts,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(likesReposts = it)) }
                        SettingsToggleItem(
                            "New followers",
                            "When someone starts following your account",
                            notifPrefs.newFollowers,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(newFollowers = it)) }
                        SettingsToggleItem(
                            "Contacts joined Kruz",
                            "Get notified using your saved contact name when friends join",
                            notifPrefs.contactJoined,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(contactJoined = it)) }
                        SettingsToggleItem(
                            "Profile visits",
                            "When someone views your profile",
                            notifPrefs.profileVisits,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(profileVisits = it)) }
                        SettingsToggleItem(
                            "Direct & group messages",
                            "New messages, reactions, pinned messages & group joins",
                            notifPrefs.directMessages,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(directMessages = it)) }
                        SettingsToggleItem(
                            "VibeMatch & calls",
                            "Incoming calls, scheduled calls & matches",
                            notifPrefs.vibeCalls,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(vibeCalls = it)) }
                        SettingsToggleItem(
                            "Live Spaces & live streams",
                            "When people you follow go live",
                            notifPrefs.liveSpaces,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(liveSpaces = it)) }
                        SettingsToggleItem(
                            "Posts from accounts you follow",
                            "Alerts when accounts you subscribe to publish new posts",
                            notifPrefs.posts,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(posts = it)) }
                        SettingsToggleItem(
                            "Suggested posts",
                            "Trending posts and reels tailored to your campus",
                            notifPrefs.suggestedPosts,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(suggestedPosts = it)) }
                        SettingsToggleItem(
                            "Community posts",
                            "New posts in Squads and communities you joined",
                            notifPrefs.communityPosts,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(communityPosts = it)) }
                        SettingsToggleItem(
                            "Campus highlights",
                            "Campus highlights and community joins",
                            notifPrefs.campusHighlights,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(campusHighlights = it)) }
                        SettingsToggleItem(
                            "Wallet, tips & subscriptions",
                            "Money received, creator tips, subs & post investments",
                            notifPrefs.walletMonetization,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(walletMonetization = it)) }
                        SettingsToggleItem(
                            "Verification & affiliate alerts",
                            "Account status, verification & organization badges",
                            notifPrefs.accountAlerts,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(accountAlerts = it)) }
                        SettingsToggleItem(
                            "Draft reminders",
                            "Reminders for saved drafts you scheduled to finish later",
                            notifPrefs.draftReminders,
                        ) { onUpdateNotifPrefs(notifPrefs.copy(draftReminders = it)) }

                        SectionHeading("Contacts & Discovery")
                        val contactsCtx = androidx.compose.ui.platform.LocalContext.current
                        var contactsSyncEnabled by remember {
                            mutableStateOf(com.kruz.app.data.KruzContactsManager.isContactsSyncEnabled(contactsCtx))
                        }
                        var contactsStatus by remember { mutableStateOf("Sync contacts to find friends on Kruz") }
                        var contactsBusy by remember { mutableStateOf(false) }
                        val contactsScope = rememberCoroutineScope()
                        val contactsPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                            androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
                        ) { granted ->
                            if (granted) {
                                contactsBusy = true
                                contactsScope.launch {
                                    val entries = com.kruz.app.data.KruzContactsManager.readDeviceContacts(contactsCtx)
                                    val res = com.kruz.app.data.KruzSupabaseClient.syncUserContacts(entries)
                                    if (res.isSuccess) com.kruz.app.data.KruzContactsManager.markSyncedNow(contactsCtx)
                                    contactsBusy = false
                                    contactsStatus = res.fold(
                                        onSuccess = { m -> "Synced ${entries.size} contacts · ${m.size} friends on Kruz" },
                                        onFailure = { e -> e.message ?: "Could not sync contacts right now." },
                                    )
                                }
                            } else {
                                contactsStatus = "Contacts permission was not granted."
                            }
                        }
                        SettingsToggleItem(
                            "Sync contacts",
                            "Automatically sync phonebook contacts so friends can find you",
                            contactsSyncEnabled,
                        ) { next ->
                            contactsSyncEnabled = next
                            com.kruz.app.data.KruzContactsManager.setContactsSyncEnabled(contactsCtx, next)
                            if (next) {
                                if (com.kruz.app.data.KruzContactsManager.hasContactsPermission(contactsCtx)) {
                                    contactsBusy = true
                                    contactsScope.launch {
                                        val entries = com.kruz.app.data.KruzContactsManager.readDeviceContacts(contactsCtx)
                                        val res = com.kruz.app.data.KruzSupabaseClient.syncUserContacts(entries)
                                        if (res.isSuccess) com.kruz.app.data.KruzContactsManager.markSyncedNow(contactsCtx)
                                        contactsBusy = false
                                        contactsStatus = res.fold(
                                            onSuccess = { m -> "Synced ${entries.size} contacts · ${m.size} friends on Kruz" },
                                            onFailure = { e -> e.message ?: "Could not sync contacts right now." },
                                        )
                                    }
                                } else {
                                    contactsPermLauncher.launch(android.Manifest.permission.READ_CONTACTS)
                                }
                            } else {
                                contactsStatus = "Automatic contacts sync turned off."
                            }
                        }
                        AccountActionRow(
                            if (contactsBusy) "Syncing contacts..." else "Sync contacts now",
                            contactsStatus,
                            onClick = {
                                if (contactsBusy) return@AccountActionRow
                                if (com.kruz.app.data.KruzContactsManager.hasContactsPermission(contactsCtx)) {
                                    contactsBusy = true
                                    contactsScope.launch {
                                        val entries = com.kruz.app.data.KruzContactsManager.readDeviceContacts(contactsCtx)
                                        val res = com.kruz.app.data.KruzSupabaseClient.syncUserContacts(entries)
                                        contactsBusy = false
                                        contactsStatus = res.fold(
                                            onSuccess = { m -> "Synced ${entries.size} contacts · ${m.size} friends on Kruz" },
                                            onFailure = { e -> e.message ?: "Could not sync contacts right now." },
                                        )
                                    }
                                } else {
                                    contactsPermLauncher.launch(android.Manifest.permission.READ_CONTACTS)
                                }
                            },
                        )
                        AccountActionRow(
                            "Delete synced contacts",
                            "Remove hashed contact data stored on Kruz",
                            onClick = {
                                if (contactsBusy) return@AccountActionRow
                                contactsBusy = true
                                contactsScope.launch {
                                    val res = com.kruz.app.data.KruzSupabaseClient.deleteSyncedContacts()
                                    contactsBusy = false
                                    contactsStatus = res.fold(
                                        onSuccess = { "Synced contacts deleted." },
                                        onFailure = { e -> e.message ?: "Could not delete synced contacts." },
                                    )
                                }
                            },
                        )

                        SectionHeading("Diagnostics")
                        AccountActionRow(
                            "Send test notification",
                            "Verify alerts appear immediately on this device",
                            onClick = {
                                if (!osNotificationsEnabled) {
                                    onRequestOsNotifications()
                                } else {
                                    onSendTestNotification()
                                }
                            },
                        )
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }

            "affiliates" -> {
                val scope = rememberCoroutineScope()
                var inviteHandle by remember { mutableStateOf("") }
                var inviteBusy by remember { mutableStateOf(false) }
                var statusMsg by remember { mutableStateOf<String?>(null) }
                var affiliates by remember { mutableStateOf<List<com.kruz.app.model.KruzOrgAffiliateItem>>(emptyList()) }

                suspend fun refreshAffiliates() {
                    KruzSupabaseClient.listOrgAffiliates().onSuccess { arr ->
                        affiliates = buildList {
                            for (i in 0 until arr.length()) {
                                val obj = arr.optJSONObject(i) ?: continue
                                val h = KruzSupabaseClient.optClean(obj, "handle") ?: ""
                                val n = KruzSupabaseClient.optClean(obj, "display_name") ?: h
                                val st = KruzSupabaseClient.optClean(obj, "status") ?: "pending"
                                val av = KruzSupabaseClient.optClean(obj, "avatar_url")
                                val tier = KruzSupabaseClient.optClean(obj, "account_tier").orEmpty()
                                val sq = KruzSupabaseClient.optClean(obj, "avatar_shape") == "square" || tier.startsWith("org_")
                                val gov = tier == "gov_school"
                                if (h.isNotBlank()) {
                                    add(
                                        com.kruz.app.model.KruzOrgAffiliateItem(
                                            handle = h,
                                            displayName = n,
                                            status = st,
                                            avatarUrl = av,
                                            isSquare = sq,
                                            verified = tier.isNotBlank() && tier != "free",
                                            isGov = gov,
                                        ),
                                    )
                                }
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
                                "Only Premium or higher accounts not already affiliated with another organization can be invited. Users can hold one affiliation at a time.",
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
                                        color = if (inviteHandle.isNotBlank() && !inviteBusy) Color.White else p.inkMuted,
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
                        items(affiliates, key = { it.handle }) { aff ->
                            val isAffiliated = aff.status.equals("accepted", ignoreCase = true) || aff.status.equals("verified", ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                KruzAvatar(
                                    initials = aff.displayName.take(2).uppercase().ifBlank { "K" },
                                    colorHex = 0xFF2E323B,
                                    avatarUrl = aff.avatarUrl,
                                    size = 38.dp,
                                    isSquare = aff.isSquare,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(aff.displayName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        if (aff.verified) VerifiedBadge(size = 13.dp, isOrg = aff.isSquare, isGov = aff.isGov)
                                    }
                                    Text(
                                        "@${aff.handle} · ${if (isAffiliated) "Affiliated" else "Invite pending"}",
                                        color = if (isAffiliated) p.emerald else p.inkMuted,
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
                                                KruzSupabaseClient.removeOrgAffiliate(aff.handle).onSuccess {
                                                    statusMsg = "Removed @${aff.handle}"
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

            "devices" -> {
                val scope = rememberCoroutineScope()
                var loadingSessions by remember { mutableStateOf(true) }
                var sessions by remember { mutableStateOf<List<com.kruz.app.model.KruzDeviceSessionItem>>(emptyList()) }
                var busyId by remember { mutableStateOf<String?>(null) }

                suspend fun refreshSessions() {
                    loadingSessions = true
                    KruzSupabaseClient.listMyDeviceSessions(ctx)
                        .onSuccess { sessions = it }
                        .onFailure { onToast(it.message ?: "Could not load sessions") }
                    loadingSessions = false
                }

                LaunchedEffect(Unit) { refreshSessions() }

                val currentSess = sessions.firstOrNull { it.isCurrent && it.status == "active" }
                val otherActive = sessions.filter { !it.isCurrent && it.status == "active" }
                val recentRevoked = sessions.filter { it.status == "revoked" }

                LazyColumn(
                    modifier = Modifier.weight(1f).kruzImeNavPadding(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (loadingSessions && sessions.isEmpty()) {
                        item {
                            Text("Loading active devices...", color = p.inkMuted, fontSize = 13.5.sp)
                        }
                    }
                    if (currentSess != null) {
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("THIS DEVICE", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.emerald.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(currentSess.deviceName, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "This device",
                                            color = p.emerald,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clip(CircleShape).background(p.emerald.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
                                        )
                                    }
                                    val sub = listOf("${currentSess.osName} ${currentSess.osVersion}".trim(), currentSess.appOrBrowser, currentSess.locationLabel, currentSess.ipAddress).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotBlank()) Text(sub, color = p.inkSecondary, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                    if (otherActive.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("OTHER ACTIVE DEVICES (${otherActive.size})", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                                Text(
                                    "Log out all others",
                                    color = p.crimson,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable {
                                        scope.launch {
                                            KruzSupabaseClient.revokeAllOtherDeviceSessions(ctx)
                                                .onSuccess {
                                                    onToast("Signed out all other devices")
                                                    refreshSessions()
                                                }
                                                .onFailure { onToast(it.message ?: "Failed to sign out devices") }
                                        }
                                    },
                                )
                            }
                        }
                        items(otherActive, key = { it.id }) { s ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(s.deviceName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    val sub = listOf("${s.osName} ${s.osVersion}".trim(), s.appOrBrowser, s.locationLabel, s.ipAddress).filter { it.isNotBlank() }.joinToString(" · ")
                                    if (sub.isNotBlank()) Text(sub, color = p.inkSecondary, fontSize = 12.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!s.verifiedByUser) {
                                        Text(
                                            "Yes, it was me",
                                            color = p.inkPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.bgCard)
                                                .clickable(enabled = busyId != s.id) {
                                                    busyId = s.id
                                                    scope.launch {
                                                        KruzSupabaseClient.confirmLoginSession(s.id).onSuccess { refreshSessions() }
                                                        busyId = null
                                                    }
                                                }
                                                .padding(horizontal = 12.dp, vertical = 6.dp),
                                        )
                                    } else {
                                        Text("Verified", color = p.emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
                                    }
                                    Text(
                                        "Log out",
                                        color = p.crimson,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.crimson.copy(alpha = 0.14f))
                                            .clickable(enabled = busyId != s.id) {
                                                busyId = s.id
                                                scope.launch {
                                                    KruzSupabaseClient.revokeDeviceSession(s.id).onSuccess {
                                                        onToast("Signed out ${s.deviceName}")
                                                        refreshSessions()
                                                    }
                                                    busyId = null
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.crimson.copy(alpha = 0.12f))
                                .clickable {
                                    scope.launch {
                                        KruzSupabaseClient.revokeAllOtherDeviceSessions(ctx)
                                        onLogout()
                                    }
                                }
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Log out all devices (including this one)", color = p.crimson, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (recentRevoked.isNotEmpty()) {
                        item {
                            Text("RECENTLY SIGNED OUT", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
                        }
                        items(recentRevoked.take(8), key = { "rev-${it.id}" }) { s ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(s.deviceName, color = p.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                Text("Signed out", color = p.inkMuted, fontSize = 12.sp)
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
                            Text("Version ${KruzAppUpdater.currentVersionName} · ${KruzAppUpdater.distributionLabel}", color = p.inkMuted, fontSize = 13.sp)
                        }
                        Text(
                            KruzAppUpdater.currentVersionName,
                            color = p.inkPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                    if (KruzAppUpdater.isSupported && onCheckForUpdates != null) {
                        AccountActionRow(
                            title = if (isCheckingUpdates) "Checking for updates..." else "Check for updates",
                            subtitle = "Download the latest Kruz APK directly",
                            onClick = { if (!isCheckingUpdates) onCheckForUpdates() },
                        )
                    }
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
private fun SectionHeading(label: String) {
    val p = LocalKruzPalette.current
    Text(
        label.uppercase(Locale.US),
        color = p.inkMuted,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
private fun AccountStatCell(label: String, value: String) {
    val p = LocalKruzPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
        Text(label, color = p.inkMuted, fontSize = 11.sp)
    }
}

@Composable
private fun AccountDetailRow(
    label: String,
    value: String,
    subtitle: String? = null,
    showArrow: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(value, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, color = p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (showArrow) {
                Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
            }
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
    }
}

@Composable
private fun AccountActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = p.inkMuted, fontSize = 12.5.sp)
            }
            Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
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
