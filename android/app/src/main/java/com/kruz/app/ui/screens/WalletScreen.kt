package com.kruz.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.model.KruzConfig
import com.kruz.app.model.PostMarketAssetItem
import com.kruz.app.model.WalletTransactionItem
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KzCoinMark
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlin.math.abs

/** Airy non-cash Kruz Points (KZ) Wallet with full Light & Dark mode fidelity and zero `$` prefixes. */
@Composable
fun WalletScreen(
    kzBalance: Double,
    lifetimeEarnedKz: Double,
    streakCount: Int,
    claimedToday: Boolean,
    positions: List<PostMarketAssetItem>,
    transactions: List<WalletTransactionItem>,
    onClaimDaily: (Double) -> Unit,
    onOpenPostMarket: () -> Unit,
    onOpenAsset: (String) -> Unit = {},
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    var filter by remember { mutableStateOf("all") }
    val rewards = KruzConfig.sevenDayKzRewards
    val nextIdx = streakCount.coerceAtMost(rewards.lastIndex)
    val nextReward = rewards[nextIdx]
    val filtered = transactions.filter { filter == "all" || it.category == filter }
    val held = positions.filter { it.ownedShares > 0.0 }

    Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas).navigationBarsPadding()) {
        Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                }
                Text("KZ Wallet", color = p.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.4).sp)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Airy Hero Balance Card (100% theme-aware!)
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
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(11.dp))
                            Text("Non-cash", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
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
                                    .background(
                                        when {
                                            done -> Color(0x1F10B981)
                                            isToday -> p.brand.copy(alpha = 0.14f)
                                            else -> p.bgCanvas
                                        },
                                    )
                                    .border(
                                        1.dp,
                                        when {
                                            done -> Color(0x6610B981)
                                            isToday -> p.brand
                                            else -> p.borderHairline
                                        },
                                        RoundedCornerShape(12.dp),
                                    )
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp),
                            ) {
                                Text("D${idx + 1}", color = p.inkMuted, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    "$r",
                                    color = when {
                                        done -> p.emerald
                                        isToday -> p.brand
                                        else -> p.inkPrimary
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }
                }
            }

            // Slim 1-line Cash Payouts Notice
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                        .clickable { onToast("Real-money conversion launches in a future phase") }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Icon(KruzIcons.Coins, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(18.dp))
                        Text("Cash payouts & conversion", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "Coming soon",
                        color = p.inkSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }

            // Clean Active Positions Card (ZERO `$` signs)
            if (held.isNotEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                            .padding(14.dp),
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
                                            Text(
                                                pos.ticker.removePrefix("$"),
                                                color = p.brand,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(5.dp))
                                                    .background(p.brand.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp),
                                            )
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

            // Activity Filter Pills
            item {
                Text(
                    "ACTIVITY",
                    color = p.inkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "All", "claims" to "Claims", "market" to "Market", "royalties" to "Royalties").forEach { (id, label) ->
                        val active = filter == id
                        Text(
                            label,
                            color = if (active) p.btnSolidInk else p.inkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) p.btnSolidBg else p.bgSubtle)
                                .border(1.dp, if (active) Color.Transparent else p.borderHairline, CircleShape)
                                .clickable { filter = id }
                                .padding(horizontal = 13.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Clean Ledger Card Rows
            items(filtered, key = { it.id }) { tx ->
                val credit = tx.amountKz >= 0.0
                val cleanTitle = tx.title.replace("$", "")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                        .padding(horizontal = 13.dp, vertical = 12.dp),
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
