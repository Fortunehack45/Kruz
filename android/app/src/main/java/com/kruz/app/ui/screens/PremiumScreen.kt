package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzWidthClass
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.LocalOpenInAppBrowser
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch

private data class PlanPerk(val text: String, val included: Boolean = true)

private data class PlanSpec(
    val tier: SubscriptionTier,
    val name: String,
    val subtitle: String,
    val monthlyNgn: Int?,
    val annualNgn: Int?,
    val showSeal: Boolean = true,
    val perks: List<PlanPerk>,
)

private data class DirectCheckoutPayload(
    val title: String,
    val subtitle: String,
    val amountNgn: Int,
    val kind: String,
    val billingCycle: String,
    val verificationRequestId: String? = null,
    val targetTier: SubscriptionTier? = null,
)

private data class VerificationReqItem(
    val id: String,
    val requestedTier: String,
    val orgName: String,
    val status: String,
    val billingCycle: String = "monthly",
    val paymentStatus: String = "",
    val reviewNote: String?,
)

/** Clean 3-tab Subscriptions & Verification screen (Individual | Orgs | Government).
 *  Organization badge uses Shining Kruz Orange (zero gold). Gov/SUG uses Orange-Gray gradient. */
@Composable
fun PremiumScreen(
    currentTier: SubscriptionTier,
    initialTab: String = "individual",
    availableWalletKobo: Long = 0L,
    hasWalletPin: Boolean = false,
    onNeedPin: () -> Unit = {},
    onSelectTier: (SubscriptionTier) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val openInAppBrowser = LocalOpenInAppBrowser.current
    var payingKey by remember { mutableStateOf<String?>(null) }
    var payMethod by remember { mutableStateOf("direct") }
    var walletPin by remember { mutableStateOf("") }
    var checkoutTarget by remember { mutableStateOf<DirectCheckoutPayload?>(null) }
    var tab by remember { mutableStateOf(initialTab) }
    var annual by remember { mutableStateOf(false) }
    var selectedTier by remember {
        mutableStateOf(
            when (initialTab) {
                "government" -> SubscriptionTier.GOV_SCHOOL
                "organizations" -> if (currentTier.isOrg) currentTier else SubscriptionTier.ORG_STARTER
                else -> if (currentTier.isOrg || currentTier.isGov) SubscriptionTier.PREMIUM else currentTier
            },
        )
    }

    var showApplyForm by remember { mutableStateOf(false) }
    var orgName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(if (initialTab == "government") "SUG / Student Union" else "Business / Brand") }
    var officialEmail by remember { mutableStateOf("") }
    var websiteUrl by remember { mutableStateOf("") }
    var campus by remember { mutableStateOf("ALL") }
    var proofUrl by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var myRequests by remember { mutableStateOf<List<VerificationReqItem>>(emptyList()) }

    fun refreshMyRequests() {
        if (!KruzSupabaseClient.isSignedIn) return
        scope.launch {
            val arr = KruzSupabaseClient.fetchMyVerificationRequests()
            val out = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        VerificationReqItem(
                            id = o.optString("id"),
                            requestedTier = o.optString("requested_tier"),
                            orgName = o.optString("org_name"),
                            status = o.optString("status", "pending"),
                            billingCycle = o.optString("billing_cycle", "monthly"),
                            paymentStatus = o.optString("payment_status", ""),
                            reviewNote = KruzSupabaseClient.optClean(o, "review_note"),
                        ),
                    )
                }
            }
            myRequests = out
        }
    }

    LaunchedEffect(Unit) { refreshMyRequests() }

    val individualPlans = listOf(
        PlanSpec(
            SubscriptionTier.FREE, "Free", "Essential Kruz experience",
            0, 0, showSeal = false,
            listOf(
                PlanPerk("Pulse, Squads, VibeMatch & Reels"),
                PlanPerk("Full Chat, Groups & Live Spaces"),
                PlanPerk("Trade non-cash KZ on Post Market"),
                PlanPerk("No verification badge", included = false),
            ),
        ),
        PlanSpec(
            SubscriptionTier.PREMIUM, "Premium", "For everyday creators",
            4_500, 3_780, showSeal = true,
            listOf(
                PlanPerk("Verified Kruz orange checkmark across feeds"),
                PlanPerk("Edit posts & 4,000-char threads"),
                PlanPerk("Creator Studio & Account Analytics"),
                PlanPerk("50% fewer ads & reply priority"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.PREMIUM_PRO, "Premium Pro", "Maximum reach & royalties",
            12_500, 10_500, showSeal = true,
            listOf(
                PlanPerk("Everything in Premium"),
                PlanPerk("Ad-free Pulse, Squads & Reels"),
                PlanPerk("Higher Post Market KZ royalty rate"),
                PlanPerk("Priority creator support & early features"),
            ),
        ),
    )

    val orgPlans = listOf(
        PlanSpec(
            SubscriptionTier.ORG_STARTER, "Starter Org", "Campus clubs & student startups",
            28_000, 23_500, showSeal = true,
            listOf(
                PlanPerk("Everything in Premium Pro"),
                PlanPerk("Shining Kruz orange seal + square avatar frame"),
                PlanPerk("3 affiliate badges & 2 team seats"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.ORG_GROWTH, "Growth Business", "SMEs, collectives & brands",
            75_000, 63_000, showSeal = true,
            listOf(
                PlanPerk("Everything in Starter Org + boosted reach"),
                PlanPerk("Shining Kruz orange seal + 15 affiliate badges"),
                PlanPerk("Impersonation shield & brand analytics"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.ORG_SCALE, "Scale Enterprise", "Telcos, fintechs & media networks",
            195_000, 163_800, showSeal = true,
            listOf(
                PlanPerk("Shining Kruz orange seal + 50 affiliate badges"),
                PlanPerk("Dedicated review & webhook support"),
                PlanPerk("Priority search & impersonation protection"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.ORG_CUSTOM, "Custom Enterprise", "Tailored SLA & multi-campus rollouts",
            null, null, showSeal = true,
            listOf(
                PlanPerk("Custom affiliate caps, SSO & audit logs"),
                PlanPerk("Bespoke Post Market launch campaigns"),
                PlanPerk("Direct engineering support channel"),
            ),
        ),
    )

    val govPlans = listOf(
        PlanSpec(
            SubscriptionTier.GOV_SCHOOL, "Campus & SUG Official", "Universities, SUG, faculties & student bodies",
            0, 0, showSeal = true,
            listOf(
                PlanPerk("Orange-gray official campus & SUG badge (Free)"),
                PlanPerk("Verified authority for recognized unions & schools"),
                PlanPerk("Official campus notices & affiliate badges"),
                PlanPerk("Manual admin review for authenticity"),
            ),
        ),
    )

    val plans = when (tab) {
        "government" -> govPlans
        "organizations" -> orgPlans
        else -> individualPlans
    }
    val activePlan = plans.find { it.tier == selectedTier } ?: plans.first()
    val selectedPrice = if (annual) activePlan.annualNgn else activePlan.monthlyNgn
    val isCurrent = currentTier == activePlan.tier
    val isApplicationTier = activePlan.tier.isOrg || activePlan.tier.isGov

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 1040.dp) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val gridCols = when {
        maxWidth >= 820.dp && plans.size != 4 -> 3
        maxWidth >= 560.dp -> 2
        else -> 1
    }
    Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).kruzImeNavPadding()) {
        Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text("Subscriptions & Verification", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Individual, Organization & Campus Official", color = p.inkMuted, fontSize = 12.sp)
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("individual" to "Individual", "organizations" to "Orgs", "government" to "Government").forEach { (id, label) ->
                    val active = tab == id
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clickable {
                                tab = id
                                showApplyForm = false
                                selectedTier = when (id) {
                                    "government" -> {
                                        category = "SUG / Student Union"
                                        SubscriptionTier.GOV_SCHOOL
                                    }
                                    "organizations" -> {
                                        category = "Business / Brand"
                                        if (currentTier.isOrg) currentTier else SubscriptionTier.ORG_STARTER
                                    }
                                    else -> if (currentTier.isOrg || currentTier.isGov) SubscriptionTier.PREMIUM else currentTier
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (active) p.inkPrimary else p.inkMuted, fontSize = 13.5.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        if (active) {
                            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.62f).height(2.5.dp).clip(CircleShape).background(p.brand))
                        }
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (tab != "government") {
                item {
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Billing", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Monthly",
                                color = if (!annual) p.inkPrimary else p.inkMuted,
                                fontSize = 13.sp,
                                fontWeight = if (!annual) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.clickable { annual = false },
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { annual = true },
                            ) {
                                Text("Annual", color = if (annual) p.inkPrimary else p.inkMuted, fontSize = 13.sp, fontWeight = if (annual) FontWeight.Bold else FontWeight.Medium)
                                Text("Save 16%", color = p.emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            val renderPlanCard: @Composable (PlanSpec, Modifier) -> Unit = { plan, cardMod ->
                val selected = activePlan.tier == plan.tier
                val isPlanCurrent = currentTier == plan.tier
                val price = if (annual) plan.annualNgn else plan.monthlyNgn
                val activeBorder = if (plan.tier.isGov) Color(0xFF9E8278) else p.brand

                Column(
                    modifier = cardMod
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) p.bgSubtle else Color.Transparent)
                        .border(if (selected) 1.5.dp else 1.dp, if (selected) activeBorder else p.borderHairline, RoundedCornerShape(16.dp))
                        .clickable { selectedTier = plan.tier }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(plan.name, color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                                if (plan.showSeal) VerifiedBadge(size = 15.dp, isOrg = plan.tier.isOrg, isGov = plan.tier.isGov)
                                if (isPlanCurrent) Text("· Current", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(plan.subtitle, color = p.inkMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (selected) {
                            Icon(KruzIcons.CheckCircleFill, contentDescription = "Selected", tint = activeBorder, modifier = Modifier.size(22.dp))
                        } else {
                            Box(modifier = Modifier.size(20.dp).border(1.5.dp, p.borderStrong, CircleShape))
                        }
                    }

                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            if (price == null) "Custom pricing" else "₦${String.format("%,d", price)}",
                            color = p.inkPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.5).sp,
                        )
                        if (price != null) {
                            Text(
                                if (price == 0) "/ month" else "/ mo",
                                color = p.inkMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(bottom = 2.dp),
                            )
                        }
                    }
                    if (annual && price != null && price > 0) {
                        Text(
                            "₦${String.format("%,d", price * 12)} billed yearly · Save 16%",
                            color = p.emerald,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        plan.perks.forEach { perk ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (perk.included) KruzIcons.CheckBold else KruzIcons.MinusBold,
                                    contentDescription = null,
                                    tint = if (!perk.included) p.inkMuted else activeBorder,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(perk.text, color = if (perk.included) p.inkSecondary else p.inkMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            if (gridCols > 1 && plans.size > 1) {
                val planRows = plans.chunked(gridCols)
                items(planRows.size) { rowIdx ->
                    val rowPlans = planRows[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        rowPlans.forEach { plan ->
                            renderPlanCard(plan, Modifier.weight(1f).fillMaxHeight())
                        }
                        repeat((gridCols - rowPlans.size).coerceAtLeast(0)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                items(plans.size) { idx ->
                    renderPlanCard(plans[idx], Modifier.fillMaxWidth())
                }
            }

            if (showApplyForm && isApplicationTier) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Apply for ${activePlan.name}", color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        PremiumInputField(orgName, { orgName = it }, if (tab == "government") "Official body name (e.g. UNILAG SUG)" else "Organization or brand name")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.weight(1f)) { PremiumInputField(category, { category = it }, "Category") }
                            Box(modifier = Modifier.weight(1f)) { PremiumInputField(campus, { campus = it.uppercase() }, "Campus (ALL)") }
                        }
                        PremiumInputField(officialEmail, { officialEmail = it }, "Official email (required)")
                        PremiumInputField(websiteUrl, { websiteUrl = it }, "Website or official social link")
                        PremiumInputField(proofUrl, { proofUrl = it }, "Proof URL (CAC / ID / school letter)")
                        PremiumInputField(notes, { notes = it }, "Short notes for review team")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable { showApplyForm = false },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("Cancel", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(
                                modifier = Modifier
                                    .weight(2f)
                                    .height(40.dp)
                                    .clip(CircleShape)
                                    .background(p.brand)
                                    .clickable(enabled = !submitting) {
                                        if (orgName.trim().length < 2) { onToast("Enter your organization or body name"); return@clickable }
                                        if (!officialEmail.contains("@")) { onToast("Enter a valid official email"); return@clickable }
                                        if (!KruzSupabaseClient.isSignedIn) { onToast("Sign in to submit a verification request"); return@clickable }
                                        submitting = true
                                        scope.launch {
                                            val tierStr = activePlan.tier.name.lowercase()
                                            KruzSupabaseClient.submitVerificationRequest(
                                                requestedTier = tierStr,
                                                orgName = orgName.trim(),
                                                category = category.trim().ifBlank { if (tab == "government") "SUG / School Body" else "Organization" },
                                                officialEmail = officialEmail.trim(),
                                                websiteUrl = websiteUrl.trim(),
                                                campus = campus.trim().ifBlank { "ALL" },
                                                proofUrl = proofUrl.trim(),
                                                notes = notes.trim(),
                                                billingCycle = if (annual) "annual" else "monthly",
                                            ).onSuccess {
                                                showApplyForm = false
                                                orgName = ""; officialEmail = ""; websiteUrl = ""; proofUrl = ""; notes = ""
                                                onToast("Verification request submitted for admin review")
                                                refreshMyRequests()
                                            }.onFailure { err ->
                                                onToast(err.message ?: "Could not submit request")
                                            }
                                            submitting = false
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(if (submitting) "Submitting..." else "Submit request", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (myRequests.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("My verification requests", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                        myRequests.forEach { req ->
                            val statusColor = when (req.status) {
                                "approved" -> p.emerald
                                "rejected" -> p.crimson
                                else -> p.brand
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.bgCard)
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(req.orgName, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        req.requestedTier.replace("_", " ") + (req.reviewNote?.let { " · $it" } ?: ""),
                                        color = p.inkMuted,
                                        fontSize = 11.5.sp,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (req.status == "approved" && req.requestedTier.startsWith("org_") && req.requestedTier != "org_custom" && req.paymentStatus != "paid") {
                                        Text(
                                            if (payingKey == req.id) "..." else "Pay",
                                            color = Color.White,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.brand)
                                                .clickable(enabled = payingKey == null) {
                                                    val reqTier = SubscriptionTier.entries.find { it.name.equals(req.requestedTier, ignoreCase = true) }
                                                    val isAnn = req.billingCycle == "annual"
                                                    val unitNgn = when (req.requestedTier) {
                                                        "org_starter" -> if (isAnn) 23500 else 28000
                                                        "org_growth" -> if (isAnn) 63000 else 75000
                                                        "org_scale" -> if (isAnn) 163800 else 195000
                                                        else -> 0
                                                    }
                                                    val totalNgn = if (isAnn) unitNgn * 12 else unitNgn
                                                    if (totalNgn > 0) {
                                                        checkoutTarget = DirectCheckoutPayload(
                                                            title = req.orgName,
                                                            subtitle = if (isAnn) "Annual · ₦${String.format("%,d", unitNgn)}/mo billed yearly" else "Monthly billing",
                                                            amountNgn = totalNgn,
                                                            kind = req.requestedTier,
                                                            billingCycle = if (isAnn) "annual" else "monthly",
                                                            verificationRequestId = req.id,
                                                            targetTier = reqTier,
                                                        )
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                        )
                                    }
                                    Text(
                                        if (req.paymentStatus == "paid") "PAID" else req.status.uppercase(),
                                        color = statusColor,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(statusColor.copy(alpha = 0.14f))
                                            .padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val selectedChargeTotal = if (selectedPrice != null && selectedPrice > 0) {
            if (annual) selectedPrice * 12 else selectedPrice
        } else selectedPrice

        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
        Column(
            modifier = Modifier.fillMaxWidth().background(p.bgCanvas).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isCurrent && !isApplicationTier && activePlan.tier != SubscriptionTier.FREE) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("direct" to "Transfer / USSD", "wallet" to "Wallet (₦${String.format("%,d", availableWalletKobo / 100L)})").forEach { (id, lbl) ->
                        val active = payMethod == id
                        Box(
                            modifier = Modifier.weight(1f).height(32.dp).clip(CircleShape).background(if (active) p.btnSolidBg else p.bgSubtle).clickable { payMethod = id },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(lbl, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                    if (payMethod == "wallet") {
                        BasicTextField(
                            value = walletPin,
                            onValueChange = { walletPin = it.filter(Char::isDigit).take(4) },
                            singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.width(68.dp).height(32.dp).clip(CircleShape).background(p.bgCard).border(1.dp, p.borderHairline, CircleShape).padding(horizontal = 10.dp, vertical = 7.dp),
                            decorationBox = { inner -> if (walletPin.isEmpty()) Text("PIN", color = p.inkMuted, fontSize = 11.sp); inner() },
                        )
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("Selected: ${activePlan.name}", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                    if (annual && selectedPrice != null && selectedPrice > 0) {
                        Text("₦${String.format("%,d", selectedPrice)}/mo billed yearly", color = p.emerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    when {
                        selectedChargeTotal == null -> "Custom"
                        selectedChargeTotal == 0 -> "₦0 / month"
                        annual -> "₦${String.format("%,d", selectedChargeTotal)} / yr"
                        else -> "₦${String.format("%,d", selectedChargeTotal)} / mo"
                    },
                    color = p.inkPrimary,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(if (isCurrent) p.bgCard else p.btnSolidBg)
                    .clickable(enabled = !isCurrent && payingKey == null) {
                        if (isApplicationTier) {
                            showApplyForm = true
                        } else if (activePlan.tier == SubscriptionTier.FREE) {
                            onSelectTier(SubscriptionTier.FREE)
                            onToast("Switched to Free plan")
                        } else if (payMethod == "wallet") {
                            if (!hasWalletPin) { onNeedPin(); onToast("Set your 4-digit Wallet PIN first"); return@clickable }
                            if (walletPin.length != 4) { onToast("Enter your 4-digit Wallet PIN"); return@clickable }
                            val neededKobo = (selectedChargeTotal ?: 0).toLong() * 100L
                            if (availableWalletKobo < neededKobo) {
                                onToast("Insufficient Cash Wallet balance (need ₦${String.format("%,d", selectedChargeTotal ?: 0)})")
                                return@clickable
                            }
                            payingKey = activePlan.tier.name
                            scope.launch {
                                KruzSupabaseClient.payKruzPremiumFromWallet(
                                    planId = activePlan.tier.name.lowercase(),
                                    billingCycle = if (annual) "annual" else "monthly",
                                    pin = walletPin,
                                ).onSuccess {
                                    onSelectTier(activePlan.tier)
                                    onToast("Activated ${activePlan.name} from Cash Wallet!")
                                    onClose()
                                }.onFailure { err ->
                                    onToast(err.message ?: "Wallet payment failed")
                                }
                                payingKey = null
                            }
                        } else if (selectedChargeTotal != null && selectedChargeTotal > 0) {
                            checkoutTarget = DirectCheckoutPayload(
                                title = activePlan.name,
                                subtitle = if (annual) "Annual · ₦${String.format("%,d", selectedPrice ?: 0)}/mo billed yearly" else "Monthly subscription",
                                amountNgn = selectedChargeTotal,
                                kind = activePlan.tier.name.lowercase(),
                                billingCycle = if (annual) "annual" else "monthly",
                                targetTier = activePlan.tier,
                            )
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    when {
                        payingKey != null -> "Activating..."
                        isCurrent -> "Current plan"
                        activePlan.tier == SubscriptionTier.GOV_SCHOOL -> "Apply free · Campus & SUG"
                        activePlan.tier.isOrg -> "Request ${activePlan.name}"
                        activePlan.tier == SubscriptionTier.FREE -> "Switch to Free"
                        payMethod == "wallet" && annual -> "Pay with Wallet · ₦${String.format("%,d", selectedChargeTotal!!)}/yr"
                        payMethod == "wallet" -> "Pay with Wallet · ₦${String.format("%,d", selectedChargeTotal!!)}/mo"
                        annual -> "Continue · ₦${String.format("%,d", selectedChargeTotal!!)}/yr"
                        else -> "Continue · ₦${String.format("%,d", selectedChargeTotal!!)}/mo"
                    },
                    color = if (isCurrent) p.inkMuted else p.btnSolidInk,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
    }
    }
    }

    val activeCheckout = checkoutTarget
    if (activeCheckout != null) {
        com.kruz.app.ui.components.KruzDirectCheckoutSheet(
            title = activeCheckout.title,
            subtitle = activeCheckout.subtitle,
            amountNgn = activeCheckout.amountNgn,
            kind = activeCheckout.kind,
            billingCycle = activeCheckout.billingCycle,
            verificationRequestId = activeCheckout.verificationRequestId,
            onSuccess = {
                activeCheckout.targetTier?.let { onSelectTier(it) }
                checkoutTarget = null
                onClose()
            },
            onDismiss = { checkoutTarget = null },
            onToast = onToast,
        )
    }
}

@Composable
private fun PremiumInputField(value: String, onValueChange: (String) -> Unit, placeholder: String) {
    val p = LocalKruzPalette.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
        cursorBrush = SolidColor(p.brand),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(p.bgCard)
            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp),
        decorationBox = { inner ->
            if (value.isEmpty()) Text(placeholder, color = p.inkMuted, fontSize = 13.5.sp)
            inner()
        },
    )
}
