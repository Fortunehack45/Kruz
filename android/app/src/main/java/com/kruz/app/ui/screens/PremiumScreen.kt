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
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.theme.LocalKruzPalette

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

/** Clean X-style Subscriptions page with Free tier card, flat underline tabs & single sticky bottom CTA. */
@Composable
fun PremiumScreen(
    currentTier: SubscriptionTier,
    initialTab: String = "individual",
    onSelectTier: (SubscriptionTier) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    var tab by remember { mutableStateOf(initialTab) }
    var annual by remember { mutableStateOf(false) }
    var selectedTier by remember {
        mutableStateOf(
            if (initialTab == "organizations") {
                if (currentTier.isOrg || currentTier.isGov) currentTier else SubscriptionTier.ORG_STARTER
            } else {
                if (currentTier.isOrg || currentTier.isGov) SubscriptionTier.PREMIUM else currentTier
            },
        )
    }
    var orgName by remember { mutableStateOf("") }

    val individualPlans = listOf(
        PlanSpec(
            SubscriptionTier.FREE, "Free", "Essential Kruz experience",
            0, 0, showSeal = false,
            listOf(
                PlanPerk("Pulse, Squads, VibeMatch & Reels"),
                PlanPerk("Full Discord-style Chat & Live Spaces"),
                PlanPerk("Trade non-cash KZ on Post Market"),
                PlanPerk("No verification badge", included = false),
            ),
        ),
        PlanSpec(
            SubscriptionTier.PREMIUM, "Premium", "For everyday creators",
            4_500, 3_780, showSeal = true,
            listOf(
                PlanPerk("Verified checkmark on profile & feeds"),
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
                PlanPerk("5% Post Market KZ royalty rate"),
                PlanPerk("Priority creator support & early features"),
            ),
        ),
    )

    val orgPlans = listOf(
        PlanSpec(
            SubscriptionTier.GOV_SCHOOL, "Campus & SUG Official", "Universities, SUG & recognized faculties",
            0, 0, showSeal = true,
            listOf(
                PlanPerk("Official graphite-silver campus seal (Free)"),
                PlanPerk("Verified student union & faculty authority"),
                PlanPerk("Campus announcements & affiliate badges"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.ORG_STARTER, "Starter Org", "Campus clubs & student startups",
            28_000, 23_500, showSeal = true,
            listOf(
                PlanPerk("Everything in Premium Pro"),
                PlanPerk("Gold seal + square organization avatar"),
                PlanPerk("3 affiliate badges & 2 team seats"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.ORG_GROWTH, "Growth Business", "SMEs, collectives & brands",
            75_000, 63_000, showSeal = true,
            listOf(
                PlanPerk("Everything in Starter Org + boosted reach"),
                PlanPerk("15 affiliate badges & 8 admin seats"),
                PlanPerk("Impersonation shield & brand analytics"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.ORG_SCALE, "Scale Enterprise", "Universities, telcos & media",
            195_000, 163_800, showSeal = true,
            listOf(
                PlanPerk("Everything in Growth Business"),
                PlanPerk("50 affiliate badges & API webhooks"),
                PlanPerk("Dedicated account engineer"),
            ),
        ),
        PlanSpec(
            SubscriptionTier.ORG_CUSTOM, "Custom Enterprise", "Tailored SLA & campus rollouts",
            null, null, showSeal = true,
            listOf(
                PlanPerk("Custom affiliate caps, SSO & audit logs"),
                PlanPerk("Bespoke Post Market launch campaigns"),
                PlanPerk("Direct engineering support channel"),
            ),
        ),
    )

    val plans = if (tab == "individual") individualPlans else orgPlans
    val activePlan = plans.find { it.tier == selectedTier } ?: plans.first()
    val selectedPrice = if (annual) activePlan.annualNgn else activePlan.monthlyNgn
    val isCurrent = currentTier == activePlan.tier

    Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).navigationBarsPadding()) {
        // Clean header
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
                    Text("Subscriptions", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Choose a plan for your Kruz account", color = p.inkMuted, fontSize = 12.sp)
                }
            }
            // Flat underline tabs
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("individual" to "Individual", "organizations" to "Organizations").forEach { (id, label) ->
                    val active = tab == id
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clickable {
                                tab = id
                                selectedTier = if (id == "organizations") {
                                    if (currentTier.isOrg || currentTier.isGov) currentTier else SubscriptionTier.ORG_STARTER
                                } else {
                                    if (currentTier.isOrg || currentTier.isGov) SubscriptionTier.PREMIUM else currentTier
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, color = if (active) p.inkPrimary else p.inkMuted, fontSize = 14.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        if (active) {
                            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(0.56f).height(2.5.dp).clip(CircleShape).background(p.inkPrimary))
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

            items(plans.size) { idx ->
                val plan = plans[idx]
                val selected = activePlan.tier == plan.tier
                val isPlanCurrent = currentTier == plan.tier
                val price = if (annual) plan.annualNgn else plan.monthlyNgn
                val activeBorder = when {
                    plan.tier.isOrg -> Color(0xFFF59E0B)
                    plan.tier.isGov -> Color(0xFF8C92A1)
                    else -> p.brand
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (selected) p.bgSubtle else Color.Transparent)
                        .border(if (selected) 1.5.dp else 1.dp, if (selected) activeBorder else p.borderHairline, RoundedCornerShape(16.dp))
                        .clickable { selectedTier = plan.tier }
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(plan.name, color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                                if (plan.showSeal) VerifiedBadge(size = 15.dp, isOrg = plan.tier.isOrg, isGov = plan.tier.isGov)
                                if (isPlanCurrent) Text("· Current", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text(plan.subtitle, color = p.inkMuted, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (selected) {
                            Icon(
                                KruzIcons.CheckCircleFill,
                                contentDescription = "Selected",
                                tint = activeBorder,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            Box(
                                modifier = Modifier.size(20.dp).border(1.5.dp, p.borderStrong, CircleShape),
                            )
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

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        plan.perks.forEach { perk ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    if (perk.included) KruzIcons.CheckBold else KruzIcons.MinusBold,
                                    contentDescription = null,
                                    tint = when {
                                        !perk.included -> p.inkMuted
                                        plan.tier.isOrg -> Color(0xFFF59E0B)
                                        plan.tier.isGov -> Color(0xFF8C92A1)
                                        else -> p.brand
                                    },
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(perk.text, color = if (perk.included) p.inkSecondary else p.inkMuted, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            if (activePlan.tier == SubscriptionTier.ORG_CUSTOM) {
                item {
                    BasicTextField(
                        value = orgName,
                        onValueChange = { orgName = it },
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        decorationBox = { inner -> if (orgName.isEmpty()) Text("Organization or brand name", color = p.inkMuted, fontSize = 14.sp); inner() },
                    )
                }
            }
        }

        // Single sticky bottom CTA bar
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
        Column(
            modifier = Modifier.fillMaxWidth().background(p.bgCanvas).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Selected: ${activePlan.name}", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                Text(
                    when {
                        selectedPrice == null -> "Custom"
                        selectedPrice == 0 -> "₦0 / month"
                        else -> "₦${String.format("%,d", selectedPrice)} / mo"
                    },
                    color = p.inkPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(if (isCurrent) p.bgCard else p.btnSolidBg)
                    .clickable(enabled = !isCurrent) {
                        onSelectTier(activePlan.tier)
                        onToast(
                            when (activePlan.tier) {
                                SubscriptionTier.ORG_CUSTOM -> "Quote requested for ${orgName.trim().ifBlank { "your organization" }}"
                                SubscriptionTier.GOV_SCHOOL -> "Campus & SUG verification requested"
                                SubscriptionTier.FREE -> "Switched to Free plan"
                                else -> "Activated ${activePlan.name}"
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    when {
                        isCurrent -> "Current plan"
                        activePlan.tier == SubscriptionTier.ORG_CUSTOM -> "Request custom quote"
                        activePlan.tier == SubscriptionTier.GOV_SCHOOL -> "Apply free · Campus & SUG"
                        activePlan.tier == SubscriptionTier.FREE -> "Switch to Free"
                        else -> "Subscribe · ₦${String.format("%,d", selectedPrice!!)}/mo"
                    },
                    color = if (isCurrent) p.inkMuted else p.btnSolidInk,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
