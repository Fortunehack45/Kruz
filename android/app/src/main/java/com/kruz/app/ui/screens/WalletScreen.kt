package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.KruzConfig
import com.kruz.app.model.MonetizationGateItem
import com.kruz.app.model.MonetizationStatusModel
import com.kruz.app.model.NigerianBankItem
import com.kruz.app.model.PostMarketAssetItem
import com.kruz.app.model.WalletTransactionItem
import com.kruz.app.ui.components.DepositCashSheet
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KzCoinMark
import com.kruz.app.ui.components.SendMoneySheet
import com.kruz.app.ui.components.SetWalletPinSheet
import com.kruz.app.ui.components.TransactionReceiptSheet
import com.kruz.app.ui.theme.LocalKruzPalette
import com.kruz.app.util.KruzReceiptData
import com.kruz.app.util.toReceiptData
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun formatNgn(kobo: Long): String {
    val ngn = kobo / 100.0
    return "₦${String.format("%,.2f", ngn)}"
}

private fun formatNgnShort(kobo: Long): String {
    val ngn = kobo / 100.0
    return if (kobo % 100L == 0L) "₦${String.format("%,d", kobo / 100L)}" else "₦${String.format("%,.2f", ngn)}"
}

private fun calcWithdrawalFees(amountKobo: Long): Triple<Long, Long, Long> {
    val amt = amountKobo.coerceAtLeast(0L)
    val transferFee = when {
        amt <= 500_000L -> 1_000L
        amt <= 5_000_000L -> 2_500L
        else -> 5_000L
    }
    val stampDuty = if (amt >= 1_000_000L) 5_000L else 0L
    val net = (amt - transferFee - stampDuty).coerceAtLeast(0L)
    return Triple(transferFee, stampDuty, net)
}

@Composable
private fun GateProgressRow(gate: MonetizationGateItem) {
    val p = LocalKruzPalette.current
    val pct = if (gate.target > 0L) (gate.current.toFloat() / gate.target.toFloat()).coerceIn(0f, 1f) else 1f
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (gate.met) {
                    Icon(KruzIcons.CheckCircleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(14.dp))
                } else {
                    Box(modifier = Modifier.size(13.dp).border(1.5.dp, p.borderStrong, CircleShape))
                }
                Text(gate.label, color = if (gate.met) p.inkPrimary else p.inkSecondary, fontSize = 12.5.sp, fontWeight = if (gate.met) FontWeight.Bold else FontWeight.Medium)
            }
            Text(
                if (gate.target == 1L) (if (gate.met) "Done" else "Required") else "${String.format("%,d", gate.current)} / ${String.format("%,d", gate.target)}",
                color = if (gate.met) p.emerald else p.inkMuted,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (gate.target > 1L) {
            Box(modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(p.bgCard)) {
                Box(modifier = Modifier.fillMaxWidth(pct).fillMaxHeight().clip(CircleShape).background(if (gate.met) p.emerald else p.brand))
            }
        }
    }
}

/** Dual Wallet: Real Naira Cash Wallet (Paystack Transfers) + Non-Cash Kruz Points (KZ). */
@Composable
fun WalletScreen(
    initialSection: String = "cash",
    kzBalance: Double,
    lifetimeEarnedKz: Double,
    streakCount: Int,
    claimedToday: Boolean,
    positions: List<PostMarketAssetItem>,
    transactions: List<WalletTransactionItem>,
    monetizationStatus: MonetizationStatusModel? = null,
    onRefreshMonetization: () -> Unit = {},
    onClaimDaily: (Double) -> Unit,
    onOpenPostMarket: () -> Unit,
    onOpenPremium: () -> Unit = {},
    onOpenAsset: (String) -> Unit = {},
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    var section by remember { mutableStateOf(initialSection) }
    var kzFilter by remember { mutableStateOf("all") }
    var cashFilter by remember { mutableStateOf("all") }
    var showHowEarnings by remember { mutableStateOf(false) }
    var showDepositSheet by remember { mutableStateOf(false) }
    var showSendSheet by remember { mutableStateOf(false) }
    var showPinSheet by remember { mutableStateOf(false) }
    var activeReceipt by remember { mutableStateOf<KruzReceiptData?>(null) }

    var showBankSheet by remember { mutableStateOf(false) }
    var banks by remember { mutableStateOf<List<NigerianBankItem>>(emptyList()) }
    var banksLoading by remember { mutableStateOf(false) }
    var bankQuery by remember { mutableStateOf("") }
    var selectedBank by remember { mutableStateOf<NigerianBankItem?>(null) }
    var accountNumber by remember { mutableStateOf("") }
    var resolvedName by remember { mutableStateOf("") }
    var bankBusy by remember { mutableStateOf(false) }

    var showWithdrawSheet by remember { mutableStateOf(false) }
    var withdrawNgn by remember { mutableStateOf("") }
    var withdrawBusy by remember { mutableStateOf(false) }
    var enrollBusy by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { onRefreshMonetization() }

    val ms = monetizationStatus ?: MonetizationStatusModel()
    val defaultAccount = ms.accounts.firstOrNull { it.isDefault } ?: ms.accounts.firstOrNull()
    val filteredLedger = ms.ledger.filter {
        when (cashFilter) {
            "deposits" -> it.entryType == "wallet_deposit"
            "transfers" -> it.entryType == "p2p_sent" || it.entryType == "p2p_received"
            "rewards" -> it.entryType == "content_reward"
            "tips" -> it.entryType == "creator_tip" || it.entryType == "tip_sent"
            "withdrawals" -> it.entryType.startsWith("withdrawal")
            else -> true
        }
    }

    val rewards = KruzConfig.sevenDayKzRewards
    val nextIdx = streakCount.coerceAtMost(rewards.lastIndex)
    val nextReward = rewards[nextIdx]
    val filteredKz = transactions.filter { kzFilter == "all" || it.category == kzFilter }
    val held = positions.filter { it.ownedShares > 0.0 }

    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas).navigationBarsPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                            Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                        }
                        Text("Wallet", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
                    }
                    Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable { showHowEarnings = true }, contentAlignment = Alignment.Center) {
                        Icon(KruzIcons.Info, contentDescription = "How earnings work", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(p.bgSubtle)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        listOf("cash" to "Cash (₦)", "kz" to "KZ Points").forEach { (id, lbl) ->
                            val active = section == id
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(CircleShape)
                                    .background(if (active) p.btnSolidBg else Color.Transparent)
                                    .clickable { section = id },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                if (id == "kz") {
                                    KzCoinMark(size = 14.dp)
                                    Spacer(Modifier.width(5.dp))
                                }
                                Text(lbl, color = if (active) p.btnSolidInk else p.inkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                if (section == "cash") {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(22.dp))
                                .background(p.bgSubtle)
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Icon(KruzIcons.Bank, contentDescription = null, tint = p.emerald, modifier = Modifier.size(17.dp))
                                    Text("Available Balance", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                Row(
                                    modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 9.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(11.dp))
                                    Text("Paystack NGN", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(formatNgn(ms.availableKobo), color = p.inkPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Pending: ${formatNgn(ms.pendingKobo)}", color = p.inkMuted, fontSize = 12.sp)
                                    Text("Lifetime: ${formatNgn(ms.lifetimeEarnedKobo)}", color = p.inkMuted, fontSize = 12.sp)
                                }
                            }

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier.weight(1f).height(42.dp).clip(CircleShape).background(p.btnSolidBg).clickable { showDepositSheet = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("+ Deposit", color = p.btnSolidInk, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier.weight(1f).height(42.dp).clip(CircleShape).background(p.bgCard).clickable { showSendSheet = true },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Send ₦", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(42.dp)
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .clickable {
                                            if (defaultAccount == null) {
                                                showBankSheet = true
                                                selectedBank = null; accountNumber = ""; resolvedName = ""
                                                if (banks.isEmpty()) {
                                                    banksLoading = true
                                                    scope.launch {
                                                        KruzSupabaseClient.listNigerianBanks().onSuccess { arr ->
                                                            banks = buildList {
                                                                for (i in 0 until arr.length()) {
                                                                    val o = arr.optJSONObject(i) ?: continue
                                                                    add(NigerianBankItem(o.optString("code"), o.optString("name")))
                                                                }
                                                            }
                                                        }.onFailure { onToast(it.message ?: "Could not load banks") }
                                                        banksLoading = false
                                                    }
                                                }
                                            } else {
                                                showWithdrawSheet = true
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Withdraw", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.clip(CircleShape).background(p.bgCard).clickable { showPinSheet = true }.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(KruzIcons.LockSimpleFill, contentDescription = null, tint = if (ms.hasPin) p.emerald else p.brand, modifier = Modifier.size(12.dp))
                                    Text(if (ms.hasPin) "Change PIN" else "Set Wallet PIN", color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Row(
                                    modifier = Modifier.clip(CircleShape).background(p.bgCard).clickable {
                                        showBankSheet = true
                                        selectedBank = null; accountNumber = ""; resolvedName = ""
                                        if (banks.isEmpty()) {
                                            banksLoading = true
                                            scope.launch {
                                                KruzSupabaseClient.listNigerianBanks().onSuccess { arr ->
                                                    banks = buildList {
                                                        for (i in 0 until arr.length()) {
                                                            val o = arr.optJSONObject(i) ?: continue
                                                            add(NigerianBankItem(o.optString("code"), o.optString("name")))
                                                        }
                                                    }
                                                }.onFailure { onToast(it.message ?: "Could not load banks") }
                                                banksLoading = false
                                            }
                                        }
                                    }.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(KruzIcons.Bank, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(12.dp))
                                    Text(if (defaultAccount == null) "Link Bank" else "Change Bank", color = p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }

                            if (defaultAccount != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).padding(horizontal = 12.dp, vertical = 9.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f)) {
                                        Icon(KruzIcons.CheckCircleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(14.dp))
                                        Text("${defaultAccount.bankName} · ${defaultAccount.accountName}", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("••••${defaultAccount.accountNumber.takeLast(4)}", color = p.inkMuted, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(p.bgSubtle)
                                .clickable { showHowEarnings = true }
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Bi-weekly pool estimate",
                                    color = p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        "How it works",
                                        color = p.brand,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )
                                    Icon(
                                        KruzIcons.CaretRightBold,
                                        contentDescription = null,
                                        tint = p.brand,
                                        modifier = Modifier.size(11.dp),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                Text(
                                    formatNgn(ms.estimatedCycleKobo),
                                    color = p.inkPrimary,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.6).sp,
                                )
                                Text(
                                    "Score ${ms.currentCycleQualityScore} · ${String.format("%.2f", ms.tierMultiplierBps / 10000.0)}×",
                                    color = p.inkSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(p.bgSubtle)
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Tier 1: Creator Tips", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                    Text("Receive direct Naira tips (95% yours)", color = p.inkMuted, fontSize = 12.sp)
                                }
                                if (ms.tipsEnabled) {
                                    Text("Active", color = p.emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(Color(0x1F10B981)).padding(horizontal = 9.dp, vertical = 3.dp))
                                } else {
                                    Text(
                                        if (enrollBusy == "tips") "..." else if (ms.tier1Eligible) "Activate" else "Locked",
                                        color = if (ms.tier1Eligible) Color.White else p.inkMuted,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (ms.tier1Eligible) p.brand else p.bgCard)
                                            .clickable(enabled = ms.tier1Eligible && enrollBusy == null) {
                                                enrollBusy = "tips"
                                                scope.launch {
                                                    KruzSupabaseClient.enrollCreatorProgram("tips")
                                                        .onSuccess { onToast("Creator Tips activated!"); onRefreshMonetization() }
                                                        .onFailure { onToast(it.message ?: "Complete all milestones first") }
                                                    enrollBusy = null
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            ms.tier1Gates.forEach { GateProgressRow(it) }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(p.bgSubtle)
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text("Tier 2: Content Rewards", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                    Text("Share 40% of net Premium revenue pool", color = p.inkMuted, fontSize = 12.sp)
                                }
                                if (ms.rewardsEnabled) {
                                    Text("Active", color = p.emerald, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(Color(0x1F10B981)).padding(horizontal = 9.dp, vertical = 3.dp))
                                } else {
                                    Text(
                                        if (enrollBusy == "rewards") "..." else if (ms.tier2Eligible) "Activate" else "Locked",
                                        color = if (ms.tier2Eligible) Color.White else p.inkMuted,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (ms.tier2Eligible) p.brand else p.bgCard)
                                            .clickable(enabled = ms.tier2Eligible && enrollBusy == null) {
                                                enrollBusy = "rewards"
                                                scope.launch {
                                                    KruzSupabaseClient.enrollCreatorProgram("rewards")
                                                        .onSuccess { onToast("Content Rewards activated!"); onRefreshMonetization() }
                                                        .onFailure { onToast(it.message ?: "Complete all milestones first") }
                                                    enrollBusy = null
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    )
                                }
                            }
                            ms.tier2Gates.forEach { GateProgressRow(it) }
                            if (ms.tier2Gates.any { it.key == "paid_tier" && !it.met }) {
                                Text(
                                    "Upgrade to Premium →",
                                    color = p.brand,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .border(1.dp, p.borderStrong, CircleShape)
                                        .clickable(onClick = onOpenPremium)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    if (ms.payoutRequests.isNotEmpty()) {
                        item {
                            Text("BANK WITHDRAWALS", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                            Spacer(Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ms.payoutRequests.take(5).forEach { req ->
                                    val stLabel = when (req.status) {
                                        "success" -> "Sent to bank"
                                        "processing" -> "Sending to bank"
                                        "failed" -> "Failed · Refunded"
                                        "reversed" -> "Reversed · Refunded"
                                        "rejected" -> "Rejected · Refunded"
                                        else -> "Awaiting review"
                                    }
                                    val stColor = when (req.status) {
                                        "success" -> p.emerald
                                        "failed", "reversed", "rejected" -> p.crimson
                                        else -> p.brand
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(p.bgSubtle)
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(formatNgn(req.amountKobo), color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                            Text(
                                                stLabel,
                                                color = stColor,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(stColor.copy(alpha = 0.14f))
                                                    .padding(horizontal = 9.dp, vertical = 3.dp),
                                            )
                                        }
                                        Text(
                                            "Net ${formatNgn(req.netKobo)} · Fee ${formatNgn(req.transferFeeKobo + req.stampDutyKobo)}",
                                            color = p.inkMuted,
                                            fontSize = 11.5.sp,
                                        )
                                        if (req.failureReason.isNotBlank()) {
                                            Text(req.failureReason, color = p.crimson, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("CASH ACTIVITY", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("all" to "All", "deposits" to "Deposits", "transfers" to "Transfers", "rewards" to "Rewards", "tips" to "Tips", "withdrawals" to "Withdrawals").forEach { (id, lbl) ->
                                val active = cashFilter == id
                                Text(
                                    lbl,
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.btnSolidBg else p.bgSubtle)
                                        .clickable { cashFilter = id }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    if (filteredLedger.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .padding(horizontal = 20.dp, vertical = 26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("No cash activity yet", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("Complete milestones to start earning Naira.", color = p.inkMuted, fontSize = 12.5.sp)
                            }
                        }
                    } else {
                        items(filteredLedger, key = { it.id }) { entry ->
                            val credit = entry.amountKobo >= 0L
                            val isPending = entry.status == "pending"
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .clickable { activeReceipt = entry.toReceiptData() }
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Box(
                                        modifier = Modifier.size(34.dp).clip(CircleShape).background(when { isPending -> p.brand.copy(alpha = 0.14f); credit -> Color(0x1F10B981); else -> p.bgCard }),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            when { isPending -> KruzIcons.Clock; credit -> KruzIcons.ArrowDownLeftBold; else -> KruzIcons.ArrowUpRightBold },
                                            contentDescription = null,
                                            tint = when { isPending -> p.brand; credit -> p.emerald; else -> p.inkMuted },
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    Column {
                                        Text(entry.title, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(entry.subtitle.ifBlank { if (isPending) "Pending hold" else "Settled" }, color = p.inkMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("${if (credit) "+" else "-"}${formatNgn(abs(entry.amountKobo))}", color = if (credit && !isPending) p.emerald else p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        val statusLabel = when {
                                            entry.entryType == "withdrawal_hold" -> "Held"
                                            entry.entryType == "withdrawal_refund" -> "Refunded"
                                            else -> entry.status.replaceFirstChar { it.uppercase() }
                                        }
                                        Text(statusLabel, color = if (isPending || entry.entryType == "withdrawal_hold") p.brand else if (entry.entryType == "withdrawal_refund") p.emerald else p.inkMuted, fontSize = 10.5.sp)
                                    }
                                    Icon(KruzIcons.CaretRightBold, contentDescription = "View receipt", tint = p.inkMuted, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    KzCoinMark(size = 18.dp)
                                    Text("Kruz Points", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Row(modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 9.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(11.dp))
                                    Text("Non-cash", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(KruzRustEngine.formatKz(kzBalance), color = p.inkPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.9).sp)
                                        Text("KZ", color = p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 5.dp))
                                    }
                                    Text("Lifetime ${KruzRustEngine.formatKz(lifetimeEarnedKz).substringBefore(".")} KZ · $streakCount-day streak", color = p.inkMuted, fontSize = 12.sp)
                                }
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (claimedToday) p.bgCard else p.btnSolidBg)
                                        .clickable(enabled = !claimedToday) {
                                            onClaimDaily(nextReward.toDouble())
                                            onToast("Claimed +$nextReward KZ (Day ${streakCount + 1} streak)!")
                                        }
                                        .padding(horizontal = 13.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(KruzIcons.GiftFill, contentDescription = null, tint = if (claimedToday) p.inkMuted else p.btnSolidInk, modifier = Modifier.size(14.dp))
                                    Text(if (claimedToday) "Claimed" else "Claim +$nextReward KZ", color = if (claimedToday) p.inkMuted else p.btnSolidInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rewards.forEachIndexed { idx, r ->
                                    val done = idx < streakCount
                                    val isToday = !claimedToday && idx == nextIdx
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(when { done -> Color(0x1F10B981); isToday -> p.brand.copy(alpha = 0.14f); else -> p.bgCanvas })
                                            .border(1.dp, when { done -> Color(0x6610B981); isToday -> p.brand; else -> p.borderHairline }, RoundedCornerShape(12.dp))
                                            .padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(1.dp),
                                    ) {
                                        Text("D${idx + 1}", color = p.inkMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                        Text("$r", color = when { done -> p.emerald; isToday -> p.brand; else -> p.inkPrimary }, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .clickable { section = "cash" }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                Icon(KruzIcons.Bank, contentDescription = null, tint = p.emerald, modifier = Modifier.size(18.dp))
                                Text("Creator Cash Wallet (${formatNgnShort(ms.availableKobo)})", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Text("Open →", color = p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (held.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.bgSubtle).border(1.dp, p.borderHairline, RoundedCornerShape(18.dp)).padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Active positions (${held.size})", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("Market →", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onOpenPostMarket))
                                }
                                held.forEachIndexed { i, pos ->
                                    val liveVal = KruzRustEngine.kzSpotPrice(pos.sharesSupply, pos.heatScore, pos.ageHours) * pos.ownedShares
                                    if (i > 0) HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                                    Row(
                                        modifier = Modifier.fillMaxWidth().clickable { onOpenAsset(pos.id) }.padding(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            KruzAvatar(pos.authorInitials, pos.authorColorHex, pos.authorAvatarRes, size = 30.dp)
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(pos.ticker.removePrefix("$"), color = p.brand, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clip(RoundedCornerShape(5.dp)).background(p.brand.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp))
                                                    Text("@${pos.authorHandle}", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                                Text("${String.format("%.2f", pos.ownedShares)} sh held", color = p.inkMuted, fontSize = 11.sp)
                                            }
                                        }
                                        Text("${KruzRustEngine.formatKz(liveVal)} KZ", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text("KZ ACTIVITY", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("all" to "All", "claims" to "Claims", "market" to "Market", "royalties" to "Royalties").forEach { (id, label) ->
                                val active = kzFilter == id
                                Text(
                                    label,
                                    color = if (active) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clip(CircleShape).background(if (active) p.btnSolidBg else p.bgSubtle).border(1.dp, if (active) Color.Transparent else p.borderHairline, CircleShape).clickable { kzFilter = id }.padding(horizontal = 13.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    items(filteredKz, key = { it.id }) { tx ->
                        val credit = tx.amountKz >= 0.0
                        val cleanTitle = tx.title.replace("$", "")
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(p.bgSubtle).border(1.dp, p.borderHairline, RoundedCornerShape(16.dp)).padding(horizontal = 13.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(if (credit) Color(0x1F10B981) else p.bgCard), contentAlignment = Alignment.Center) {
                                    Icon(if (credit) KruzIcons.ArrowDownLeftBold else KruzIcons.ArrowUpRightBold, contentDescription = null, tint = if (credit) p.emerald else p.inkMuted, modifier = Modifier.size(16.dp))
                                }
                                Column {
                                    Text(cleanTitle, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(tx.subtitle, color = p.inkMuted, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${if (credit) "+" else "-"}${KruzRustEngine.formatKz(abs(tx.amountKz))} KZ", color = if (credit) p.emerald else p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                Text(tx.timeAgo, color = p.inkMuted, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }

        if (showBankSheet) {
            val filteredBanks = banks.filter { bankQuery.isBlank() || it.name.contains(bankQuery.trim(), ignoreCase = true) }
            KruzDraggableSheet(defaultHeightFraction = null, onDismiss = { showBankSheet = false }) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Link Nigerian Bank Account", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                        Box(modifier = Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable { showBankSheet = false }, contentAlignment = Alignment.Center) {
                            Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                        }
                    }
                    if (selectedBank == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().height(42.dp).clip(CircleShape).background(p.bgCard).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                            BasicTextField(
                                value = bankQuery,
                                onValueChange = { bankQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                                cursorBrush = SolidColor(p.brand),
                                modifier = Modifier.weight(1f),
                                decorationBox = { inner -> if (bankQuery.isEmpty()) Text("Search banks...", color = p.inkMuted, fontSize = 13.5.sp); inner() },
                            )
                        }
                        LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (banksLoading) {
                                item { Text("Loading Nigerian banks...", color = p.inkMuted, fontSize = 13.sp, modifier = Modifier.padding(16.dp)) }
                            } else {
                                items(filteredBanks, key = { it.code }) { b ->
                                    Text(
                                        b.name,
                                        color = p.inkPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).clickable { selectedBank = b; resolvedName = "" }.padding(horizontal = 14.dp, vertical = 12.dp),
                                    )
                                }
                            }
                        }
                    } else {
                        val b = selectedBank!!
                        Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgSubtle).padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(b.name, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                            Text("Change", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { selectedBank = null; resolvedName = "" })
                        }
                        BasicTextField(
                            value = accountNumber,
                            onValueChange = { accountNumber = it.filter(Char::isDigit).take(10); resolvedName = "" },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).border(1.dp, p.borderHairline, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
                            decorationBox = { inner -> if (accountNumber.isEmpty()) Text("10-digit NUBAN account number", color = p.inkMuted, fontSize = 14.sp); inner() },
                        )
                        if (resolvedName.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1F10B981)).padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(KruzIcons.CheckCircleFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(16.dp))
                                Text(resolvedName, color = p.emerald, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(CircleShape)
                                .background(p.btnSolidBg)
                                .clickable(enabled = !bankBusy && accountNumber.length == 10) {
                                    bankBusy = true
                                    scope.launch {
                                        if (resolvedName.isBlank()) {
                                            KruzSupabaseClient.resolveBankAccount(accountNumber, b.code)
                                                .onSuccess { resolvedName = it }
                                                .onFailure { onToast(it.message ?: "Could not verify account") }
                                        } else {
                                            KruzSupabaseClient.saveBankAccount(b.code, b.name, accountNumber)
                                                .onSuccess {
                                                    showBankSheet = false
                                                    onToast("Linked ${b.name} ($resolvedName)")
                                                    onRefreshMonetization()
                                                }
                                                .onFailure { onToast(it.message ?: "Could not save bank account") }
                                        }
                                        bankBusy = false
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(if (bankBusy) "Working..." else if (resolvedName.isBlank()) "Verify Account Name" else "Save Bank Account", color = p.btnSolidInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        if (showWithdrawSheet && defaultAccount != null) {
            val wKobo = ((withdrawNgn.toDoubleOrNull() ?: 0.0) * 100.0).toLong()
            val (tFee, sDuty, netKobo) = calcWithdrawalFees(wKobo)
            KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = { showWithdrawSheet = false }) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Withdraw to Bank", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                        Box(modifier = Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable { showWithdrawSheet = false }, contentAlignment = Alignment.Center) {
                            Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text("${defaultAccount.bankName} · ${defaultAccount.accountName} (••••${defaultAccount.accountNumber.takeLast(4)})", color = p.inkMuted, fontSize = 12.5.sp)
                    BasicTextField(
                        value = withdrawNgn,
                        onValueChange = { withdrawNgn = it.filter { c -> c.isDigit() || c == '.' } },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bgCard).border(1.dp, p.borderHairline, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
                        decorationBox = { inner -> if (withdrawNgn.isEmpty()) Text("Amount in ₦ (min ${formatNgnShort(ms.minWithdrawalKobo)})", color = p.inkMuted, fontSize = 14.sp); inner() },
                    )
                    if (wKobo > 0L) {
                        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgSubtle).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Paystack transfer fee", color = p.inkMuted, fontSize = 12.5.sp)
                                Text(formatNgn(tFee), color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Stamp duty (≥ ₦10,000)", color = p.inkMuted, fontSize = 12.5.sp)
                                Text(formatNgn(sDuty), color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("You receive", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(formatNgn(netKobo), color = p.emerald, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                    val canSubmit = !withdrawBusy && wKobo >= ms.minWithdrawalKobo && wKobo <= ms.availableKobo
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(if (canSubmit) p.btnSolidBg else p.bgCard)
                            .clickable(enabled = canSubmit) {
                                withdrawBusy = true
                                scope.launch {
                                    KruzSupabaseClient.submitWithdrawal(defaultAccount.id, wKobo)
                                        .onSuccess { res ->
                                            showWithdrawSheet = false
                                            withdrawNgn = ""
                                            val st = res.optJSONObject("request")?.optString("status").orEmpty()
                                            onToast(
                                                if (st == "processing") "Withdrawal sent to your bank. Track status in Cash Activity."
                                                else "Withdrawal queued for review before bank payout.",
                                            )
                                            onRefreshMonetization()
                                        }
                                        .onFailure { onToast(it.message ?: "Withdrawal failed") }
                                    withdrawBusy = false
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (withdrawBusy) "Submitting..." else "Confirm Withdrawal", color = if (canSubmit) p.btnSolidInk else p.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        if (showDepositSheet) {
            DepositCashSheet(
                virtualAccount = ms.virtualAccount,
                onVirtualAccountCreated = onRefreshMonetization,
                onViewReceipt = { rec ->
                    showDepositSheet = false
                    activeReceipt = rec
                },
                onDismiss = { showDepositSheet = false },
                onToast = onToast,
            )
        }
        if (showSendSheet) {
            SendMoneySheet(
                availableKobo = ms.availableKobo,
                hasPin = ms.hasPin,
                onNeedPin = { showSendSheet = false; showPinSheet = true },
                onSuccess = onRefreshMonetization,
                onViewReceipt = { rec ->
                    showSendSheet = false
                    activeReceipt = rec
                },
                onDismiss = { showSendSheet = false },
                onToast = onToast,
            )
        }
        if (activeReceipt != null) {
            TransactionReceiptSheet(
                receipt = activeReceipt!!,
                onDismiss = { activeReceipt = null },
                onToast = onToast,
            )
        }
        if (showPinSheet) {
            SetWalletPinSheet(
                hasPin = ms.hasPin,
                onSuccess = onRefreshMonetization,
                onDismiss = { showPinSheet = false },
                onToast = onToast,
            )
        }
        if (showHowEarnings) {
            KruzDraggableSheet(defaultHeightFraction = null, allowExpand = false, onDismiss = { showHowEarnings = false }) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("How Kruz Earnings Work", color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                        Box(modifier = Modifier.size(30.dp).clip(CircleShape).background(p.bgCard).clickable { showHowEarnings = false }, contentAlignment = Alignment.Center) {
                            Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                        }
                    }
                    Text("Kruz strictly separates real Naira earnings from non-cash KZ points. Payouts come from real Paystack revenue.", color = p.inkSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgSubtle).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("1. Creator Tips (Tier 1)", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("Fans tip ₦200 to ₦500,000 via Paystack. You keep 95% after a 5% platform fee. Funds clear after a 7-day hold.", color = p.inkSecondary, fontSize = 12.5.sp)
                    }
                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgSubtle).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("2. Content Rewards Pool (Tier 2)", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("Every 14 days, 40% of net Premium revenue enters the Creator Pool. Your share scales with Quality Score, multiplied by 1.0x (Premium) or 1.25x (Premium Pro / Org), capped at 15% per creator.", color = p.inkSecondary, fontSize = 12.5.sp)
                    }
                    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.bgSubtle).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("3. Bank Withdrawals", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("Minimum ${formatNgnShort(ms.minWithdrawalKobo)}. Paystack transfer fee: ₦10 (up to ₦5,000), ₦25 (₦5,001 to ₦50,000), ₦50 (above ₦50,000). NTA stamp duty: ₦50 on transfers of ₦10,000+. Failed transfers refund automatically.", color = p.inkSecondary, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}
