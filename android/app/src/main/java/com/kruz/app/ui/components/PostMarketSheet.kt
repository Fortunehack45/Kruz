package com.kruz.app.ui.components

import com.kruz.app.model.SubscriptionTier
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.model.PostMarketAssetItem
import com.kruz.app.ui.theme.LocalKruzPalette

private val MARKET_BUY_PRESETS = listOf(10.0, 25.0, 50.0, 100.0)
private val MARKET_SELL_PCT_PRESETS = listOf(25, 50, 75, 100)
private val MARKET_TIMEFRAMES = listOf("1H", "24H", "7D", "ALL")

private data class MarketTapeEntry(
    val id: String,
    val trader: String,
    val side: String,
    val shares: Double,
    val kzAmount: Double,
    val time: String,
)

private data class MarketHolderEntry(
    val name: String,
    val handle: String,
    val initials: String,
    val avatarRes: Int?,
    val colorHex: Long,
    val shares: Double,
    val pct: Double,
    val isCreator: Boolean = false,
    val isYou: Boolean = false,
)

private fun buildTimeframeSeries(base: List<Float>, tf: String): List<Float> {
    if (base.size < 4) return base
    return when (tf) {
        "1H" -> {
            val t = base.takeLast(5)
            listOf(t[0], t[0] * 1.02f, t[1] * 0.99f, t[2], t[3] * 1.01f, t[4])
        }
        "7D" -> buildList {
            base.forEachIndexed { i, v ->
                add(v)
                if (i < base.lastIndex) {
                    val mid = (v + base[i + 1]) / 2f + if (i % 2 == 0) -0.07f else 0.08f
                    add(mid)
                }
            }
        }
        "ALL" -> {
            val s = (base.first() * 0.62f).coerceAtLeast(0.5f)
            listOf(s, s * 1.18f, s * 1.09f) + base
        }
        else -> base
    }
}

private fun formatViewsShort(n: Int): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format("%.1fK", n / 1_000.0)
    else -> "$n"
}

private fun buildHolders(asset: PostMarketAssetItem): List<MarketHolderEntry> {
    if (asset.sharesSupply <= 0.0 && asset.ownedShares <= 0.0) return emptyList()
    val total = asset.sharesSupply.coerceAtLeast(0.01)
    val list = mutableListOf<MarketHolderEntry>()
    if (asset.ownedShares > 0.0) {
        list.add(
            MarketHolderEntry(
                name = "You",
                handle = "you",
                initials = "YU",
                avatarRes = null,
                colorHex = 0xFF2E323B,
                shares = asset.ownedShares,
                pct = ((asset.ownedShares / total) * 100.0).coerceAtMost(100.0),
                isYou = true,
            ),
        )
    }
    return list.sortedByDescending { it.shares }.take(5)
}

@Composable
fun KruzAreaLineChart(points: List<Float>, positive: Boolean, modifier: Modifier = Modifier) {
    val p = LocalKruzPalette.current
    val lineColor = if (positive) p.emerald else p.crimson
    Canvas(modifier = modifier.fillMaxWidth()) {
        if (points.size < 2) return@Canvas
        val min = points.minOrNull() ?: 0f
        val max = points.maxOrNull() ?: 1f
        val span = (max - min).coerceAtLeast(0.05f)
        val pad = 8.dp.toPx()
        val usableW = size.width - pad * 2
        val usableH = size.height - pad * 2

        val coords = points.mapIndexed { i, v ->
            Offset(
                x = pad + (i.toFloat() / (points.size - 1)) * usableW,
                y = size.height - pad - ((v - min) / span) * usableH,
            )
        }
        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            coords.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, size.height - pad)
            lineTo(coords.first().x, size.height - pad)
            close()
        }
        drawPath(areaPath, brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.18f), Color.Transparent)))
        drawPath(linePath, color = lineColor, style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(color = lineColor, radius = 3.2.dp.toPx(), center = coords.last())
    }
}

@Composable
fun KruzMarketPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactSquad: Boolean = false,
) {
    val p = LocalKruzPalette.current
    val h = if (compactSquad) 32.dp else 22.dp
    val padH = if (compactSquad) 11.dp else 7.dp
    val iconSz = if (compactSquad) 13.dp else 11.dp
    val fontSz = if (compactSquad) 12.sp else 10.5.sp
    Row(
        modifier = modifier
            .height(h)
            .clip(CircleShape)
            .background(if (compactSquad) p.bgCard else Color.Transparent)
            .border(1.dp, if (compactSquad) Color.Transparent else p.borderHairline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = padH),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compactSquad) 5.dp else 4.dp),
    ) {
        KzCoinMark(size = iconSz)
        Text("KZ", color = if (compactSquad) p.inkPrimary else p.inkSecondary, fontSize = fontSz, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp)
    }
}

/** Tight, zero-dead-space flat editorial Post Market sheet (`Overview | Activity | Chat`) powered by non-cash KZ. */
@Composable
fun PostMarketSheet(
    asset: PostMarketAssetItem,
    kzBalance: Double,
    onTradeMarket: (String, String, Double, Double, Double) -> Unit,
    onSendTraderChat: (String, String) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    var sheetTab by remember { mutableStateOf("overview") }
    var timeframe by remember { mutableStateOf("24H") }
    var tradeMode by remember { mutableStateOf("buy") }
    var buyAmountKz by remember { mutableStateOf(25.0) }
    var customInput by remember { mutableStateOf("25") }
    var sellPct by remember { mutableStateOf(50) }
    var chatDraft by remember { mutableStateOf("") }
    var watchlisted by remember(asset.id) { mutableStateOf(false) }
    var expandPreviewMedia by remember(asset.id) { mutableStateOf(false) }
    var tradeTape by remember(asset.id) { mutableStateOf(emptyList<MarketTapeEntry>()) }

    val effectiveBuyKz = buyAmountKz.coerceAtLeast(0.0)
    val sellQty = (asset.ownedShares * sellPct / 100.0)
    val quoteBundle = remember(asset.sharesSupply, effectiveBuyKz, sellQty, asset.ownedShares, asset.avgEntryKz) {
        KruzRustEngine.kzQuoteBundle(asset.sharesSupply, effectiveBuyKz, sellQty, asset.ownedShares, asset.avgEntryKz)
    }
    val spot = remember(asset.sharesSupply, asset.heatScore, asset.ageHours) {
        KruzRustEngine.kzSpotPrice(asset.sharesSupply, asset.heatScore, asset.ageHours)
    }
    val marketCapKz = spot * asset.sharesSupply
    val chartPoints = remember(asset.sparkline, timeframe) { buildTimeframeSeries(asset.sparkline, timeframe) }
    val lowPt = chartPoints.minOrNull()?.toDouble() ?: spot
    val highPt = chartPoints.maxOrNull()?.toDouble() ?: spot
    val deltaPct = remember(asset.change24hPct, chartPoints, timeframe) {
        if (timeframe == "24H") asset.change24hPct
        else {
            val first = chartPoints.firstOrNull()?.toDouble() ?: spot
            val last = chartPoints.lastOrNull()?.toDouble() ?: spot
            if (first > 0.0) ((last - first) / first) * 100.0 else asset.change24hPct
        }
    }
    val up = deltaPct >= 0.0
    val accentColor = if (up) p.emerald else p.crimson
    val buyShares = remember(asset.sharesSupply, effectiveBuyKz, asset.heatScore, asset.ageHours) {
        if (effectiveBuyKz > 0.0) KruzRustEngine.kzBuyShares(asset.sharesSupply, effectiveBuyKz, asset.heatScore, asset.ageHours, 300L) else 0.0
    }
    val sellOut = remember(asset.sharesSupply, sellQty, asset.heatScore, asset.ageHours) {
        if (sellQty > 0.0) KruzRustEngine.kzSellProceeds(asset.sharesSupply, sellQty, asset.heatScore, asset.ageHours, 300L) else 0.0
    }
    val fee = if (tradeMode == "buy") KruzRustEngine.kzFee(effectiveBuyKz, 300L) else KruzRustEngine.kzFee(sellOut / 0.97, 300L)
    val newSupplyPreview = if (tradeMode == "buy") asset.sharesSupply + buyShares else (asset.sharesSupply - sellQty).coerceAtLeast(0.0)
    val postTradeSpot = remember(newSupplyPreview, asset.heatScore, asset.ageHours) {
        KruzRustEngine.kzSpotPrice(newSupplyPreview, asset.heatScore, asset.ageHours)
    }
    val impactPct = if (spot > 0.0) ((postTradeSpot - spot) / spot) * 100.0 else 0.0
    val pnlKz = if (asset.ownedShares > 0.0) (spot - asset.avgEntryKz) * asset.ownedShares else quoteBundle.unrealizedPnl
    val holdersList = remember(asset.id, asset.sharesSupply, asset.ownedShares) { buildHolders(asset) }

    KruzDraggableSheet(
        defaultHeightFraction = 0.84f,
        maxDefaultHeightDp = 700.dp,
        expandedHeightFraction = 0.94f,
        allowExpand = true,
        sheetBg = p.sheetBg,
        topCornerRadius = 24.dp,
        onDismiss = onClose,
        headerContent = {
            // Row 1: Compact Ticker + Campus Pill | Watchlist & Close
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Post ${asset.ticker.removePrefix("$")}",
                        color = p.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        softWrap = false,
                    )
                    if (asset.authorTier != SubscriptionTier.FREE) {
                        VerifiedBadge(size = 13.5.dp, isOrg = asset.authorTier.isOrg, isGov = asset.authorTier.isGov)
                    }
                    if (!asset.affiliatedOrg.isNullOrBlank() && !asset.affiliatedOrg.equals("null", ignoreCase = true)) {
                        KruzAffiliateBadge(orgName = asset.affiliatedOrg, size = 14.dp)
                    }
                    Text(
                        asset.campus,
                        color = p.inkSecondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(if (watchlisted) p.brand.copy(alpha = 0.14f) else p.bgCard)
                            .clickable {
                                watchlisted = !watchlisted
                                onToast(if (watchlisted) "Added ${asset.ticker} to watchlist" else "Removed from watchlist")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (watchlisted) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                            contentDescription = "Watchlist",
                            tint = if (watchlisted) p.brand else p.inkSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).background(p.bgCard).clickable(onClick = onClose),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.XBold, contentDescription = "Close", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                    }
                }
            }

            // Row 2: Clean Editorial Post Preview Card with crisp Media Thumbnail + tap-to-expand
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.chatCardBg)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                KruzAvatar(
                                    asset.authorInitials,
                                    asset.authorColorHex,
                                    asset.authorAvatarRes,
                                    avatarUrl = asset.authorAvatarUrl,
                                    size = 20.dp,
                                    isSquare = asset.authorTier.isOrg,
                                )
                                Text(asset.authorName, color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("@${asset.authorHandle}", color = p.inkMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text("${formatViewsShort(asset.views)} ${if (asset.views == 1) "view" else "views"}", color = p.inkMuted, fontSize = 10.5.sp, fontWeight = FontWeight.Medium, softWrap = false)
                        }
                        Text(
                            asset.postSnippet,
                            color = p.inkPrimary,
                            fontSize = 12.5.sp,
                            lineHeight = 17.5.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if ((asset.mediaRes != null || !asset.mediaUrl.isNullOrBlank()) && !expandPreviewMedia) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                .clickable { expandPreviewMedia = true },
                        ) {
                            KruzMediaImage(
                                resId = asset.mediaRes,
                                url = asset.mediaUrl,
                                contentDescription = "Post media preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (asset.isVideo || asset.mediaCount > 1) {
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xCC0A0B0E))
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (asset.isVideo) {
                                        Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(8.dp))
                                        if (asset.videoDurationLabel.isNotBlank()) {
                                            Text(asset.videoDurationLabel, color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    } else {
                                        Text("+${asset.mediaCount - 1}", color = Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                if ((asset.mediaRes != null || !asset.mediaUrl.isNullOrBlank()) && expandPreviewMedia) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(164.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                            .clickable { expandPreviewMedia = false },
                    ) {
                        KruzMediaImage(
                            resId = asset.mediaRes,
                            url = asset.mediaUrl,
                            contentDescription = "Expanded post media",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC0A0B0E))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (asset.isVideo) {
                                Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                                Text(asset.videoDurationLabel.ifBlank { "Video" }, color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            } else {
                                Text(
                                    if (asset.mediaCount > 1) "${asset.mediaCount} photos · Tap to shrink" else "Tap to shrink",
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) {

            // 3 flat underline tabs: Overview | Activity | Chat
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                listOf(
                    "overview" to "Overview",
                    "activity" to "Activity",
                    "chat" to "Chat (${asset.traderChat.size})",
                ).forEach { (id, label) ->
                    val active = sheetTab == id
                    Column(
                        modifier = Modifier.width(IntrinsicSize.Max).clickable { sheetTab = id },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            label,
                            color = if (active) p.inkPrimary else p.inkMuted,
                            fontSize = 13.5.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(if (active) p.inkPrimary else Color.Transparent, CircleShape),
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

            when (sheetTab) {
                "overview" -> {
                    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        // Hero Price + Heat Pill
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    KzCoinMark(size = 21.dp)
                                    Text(
                                        KruzRustEngine.formatKz(spot),
                                        color = p.inkPrimary,
                                        fontSize = 28.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-0.8).sp,
                                    )
                                    Text("KZ", color = p.inkMuted, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                }
                                Row(
                                    modifier = Modifier.padding(top = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(accentColor))
                                    Text(
                                        "${if (up) "+" else ""}${String.format("%.1f%%", deltaPct)}",
                                        color = accentColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        when (timeframe) {
                                            "1H" -> "past hour"
                                            "24H" -> "today"
                                            "7D" -> "past week"
                                            else -> "all time"
                                        },
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.brand.copy(alpha = 0.14f))
                                    .border(1.dp, p.brand.copy(alpha = 0.35f), CircleShape)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(KruzIcons.FlameFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(12.dp))
                                Text("Heat ${asset.heatScore}", color = p.brand, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Compact organic area chart
                        KruzAreaLineChart(chartPoints, up, modifier = Modifier.height(92.dp))

                        // Timeframe selector + L/H range readout
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                MARKET_TIMEFRAMES.forEach { tf ->
                                    val active = timeframe == tf
                                    Text(
                                        tf,
                                        color = if (active) accentColor else p.inkMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (active) accentColor.copy(alpha = 0.14f) else Color.Transparent)
                                            .clickable { timeframe = tf }
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Text(
                                "L ${KruzRustEngine.formatKz(lowPt)} · H ${KruzRustEngine.formatKz(highPt)}",
                                color = p.inkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }

                        // Flat 4-column hairline metric strip
                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                            listOf(
                                "Volume" to KruzRustEngine.formatKz(asset.volumeKz),
                                "Mkt Cap" to KruzRustEngine.formatKz(marketCapKz),
                                "Holders" to "${asset.holders}",
                                "Floor" to "0.10",
                            ).forEachIndexed { idx, (label, value) ->
                                Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 10.dp)) {
                                    Text(label, color = p.inkMuted, fontSize = 10.5.sp)
                                    Text(value, color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 1.dp), maxLines = 1)
                                }
                                if (idx < 3) {
                                    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(p.borderHairline))
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

                        // Position row with quick Sell button
                        if (asset.ownedShares > 0.0) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        "Position · ${String.format("%.2f", asset.ownedShares)} sh",
                                        color = p.inkPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "Avg entry ${KruzRustEngine.formatKz(asset.avgEntryKz)} KZ",
                                        color = p.inkMuted,
                                        fontSize = 11.sp,
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${if (pnlKz >= 0.0) "+" else ""}${KruzRustEngine.formatKz(pnlKz)} KZ",
                                        color = if (pnlKz >= 0.0) p.emerald else p.crimson,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "Sell",
                                        color = p.inkPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .border(1.dp, p.borderHairline, CircleShape)
                                            .clickable { tradeMode = "sell" }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        }

                        // Compact Trade Panel
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column {
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                    listOf("buy" to "Buy", "sell" to "Sell").forEach { (id, label) ->
                                        val active = tradeMode == id
                                        Column(
                                            modifier = Modifier.width(IntrinsicSize.Max).clickable { tradeMode = id },
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                label,
                                                color = if (active) p.inkPrimary else p.inkMuted,
                                                fontSize = 13.5.sp,
                                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                                modifier = Modifier.padding(bottom = 7.dp),
                                            )
                                            Box(
                                                Modifier.fillMaxWidth().height(2.dp).background(if (active) p.inkPrimary else Color.Transparent, CircleShape),
                                            )
                                        }
                                    }
                                }
                                HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                            }

                            if (tradeMode == "buy") {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MARKET_BUY_PRESETS.forEach { amt ->
                                        val sel = buyAmountKz == amt
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(33.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (sel) p.btnSolidBg else Color.Transparent)
                                                .border(1.dp, if (sel) p.inkPrimary else p.borderHairline, RoundedCornerShape(8.dp))
                                                .clickable { buyAmountKz = amt; customInput = amt.toInt().toString() },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("${amt.toInt()}", color = if (sel) p.btnSolidInk else p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    val isMax = kzBalance > 0.0 && kotlin.math.abs(buyAmountKz - kzBalance) < 0.01
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(33.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isMax) p.btnSolidBg else Color.Transparent)
                                            .border(1.dp, if (isMax) p.inkPrimary else p.borderHairline, RoundedCornerShape(8.dp))
                                            .clickable {
                                                val maxAmt = (kzBalance.toInt()).toDouble()
                                                buyAmountKz = maxAmt
                                                customInput = maxAmt.toInt().toString()
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("MAX", color = if (isMax) p.btnSolidInk else p.inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }

                                // Custom KZ Input Row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(p.chatInputBg)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Amount", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        BasicTextField(
                                            value = customInput,
                                            onValueChange = { raw ->
                                                val cleaned = raw.filter { it.isDigit() || it == '.' }.take(8)
                                                customInput = cleaned
                                                buyAmountKz = cleaned.toDoubleOrNull() ?: 0.0
                                            },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            cursorBrush = SolidColor(p.brand),
                                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
                                            modifier = Modifier.width(86.dp),
                                        )
                                        Text("KZ", color = p.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MARKET_SELL_PCT_PRESETS.forEach { pct ->
                                        val sel = sellPct == pct
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(33.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (sel) p.btnSolidBg else Color.Transparent)
                                                .border(1.dp, if (sel) p.inkPrimary else p.borderHairline, RoundedCornerShape(8.dp))
                                                .clickable { sellPct = pct },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("$pct%", color = if (sel) p.btnSolidInk else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                // Matching Shares summary row (keeps Buy and Sell heights identical)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(p.chatInputBg)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Shares", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${String.format("%.2f", sellQty)} sh",
                                        color = p.inkPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }

                    // Sticky bottom order dock (keeps sheet height locked across every tab)
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.sheetBg)
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    if (tradeMode == "buy") "Est. receive ${String.format("%.2f", buyShares)} sh"
                                    else "Est. proceeds ${KruzRustEngine.formatKz(sellOut)} KZ",
                                    color = p.inkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "Impact ${if (impactPct >= 0.0) "+" else ""}${String.format("%.1f%%", impactPct)}",
                                    color = if (impactPct >= 0.0) p.emerald else p.crimson,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Fee 3% (1% creator · ${KruzRustEngine.formatKz(fee)} KZ)", color = p.inkMuted, fontSize = 11.5.sp)
                                Text("Bal: ${KruzRustEngine.formatKz(kzBalance)} KZ", color = p.inkMuted, fontSize = 11.5.sp)
                            }
                        }

                        val canDo = if (tradeMode == "buy") effectiveBuyKz > 0.0 && kzBalance >= effectiveBuyKz else sellQty > 0.0
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(if (canDo) p.btnSolidBg else p.bgCard)
                                .clickable(enabled = canDo) {
                                    if (tradeMode == "buy") {
                                        onTradeMarket(asset.id, "buy", buyShares, -effectiveBuyKz, asset.sharesSupply + buyShares)
                                        tradeTape = listOf(
                                            MarketTapeEntry("t-${System.currentTimeMillis()}", "You", "buy", buyShares, effectiveBuyKz, "now"),
                                        ) + tradeTape
                                        onToast("Bought ${String.format("%.2f", buyShares)} sh for ${KruzRustEngine.formatKz(effectiveBuyKz)} KZ")
                                    } else {
                                        onTradeMarket(asset.id, "sell", sellQty, sellOut, (asset.sharesSupply - sellQty).coerceAtLeast(0.0))
                                        tradeTape = listOf(
                                            MarketTapeEntry("t-${System.currentTimeMillis()}", "You", "sell", sellQty, sellOut, "now"),
                                        ) + tradeTape
                                        onToast("Sold ${String.format("%.2f", sellQty)} sh for ${KruzRustEngine.formatKz(sellOut)} KZ")
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (tradeMode == "buy") "Buy ${KruzRustEngine.formatKz(effectiveBuyKz)} KZ" else "Sell $sellPct%",
                                color = if (canDo) p.btnSolidInk else p.inkMuted,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Text(
                            "Non-cash Kruz Points (KZ) · No cash conversion yet",
                            color = p.inkMuted,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    }
                }

                "activity" -> {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(vertical = 10.dp),
                    ) {
                        item {
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Top 5 holders", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                    Text("62% of supply · 0.10 KZ floor", color = p.inkMuted, fontSize = 11.5.sp)
                                }
                                Box(modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(p.bgCard)) {
                                    Box(modifier = Modifier.fillMaxHeight().fillMaxWidth(0.62f).clip(CircleShape).background(p.emerald))
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }

                        items(holdersList, key = { "h-${it.handle}-${it.isYou}" }) { h ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    KruzAvatar(h.initials, h.colorHex, h.avatarRes, size = 30.dp)
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Text(h.name, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            if (h.isCreator) {
                                                Text("Creator", color = p.brand, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(p.brand.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp))
                                            }
                                            if (h.isYou) {
                                                Text("You", color = p.emerald, fontSize = 9.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).background(p.emerald.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp))
                                            }
                                        }
                                        Text("@${h.handle}", color = p.inkMuted, fontSize = 11.5.sp)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${String.format("%.2f", h.shares)} sh", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text("${String.format("%.1f%%", h.pct)}", color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }

                        item {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), thickness = 1.dp, color = p.borderHairline)
                            Text("RECENT TRADES", color = p.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
                        }

                        items(tradeTape, key = { it.id }) { t ->
                            val isBuy = t.side == "buy"
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        if (isBuy) "BUY" else "SELL",
                                        color = if (isBuy) p.emerald else p.crimson,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isBuy) p.emerald.copy(alpha = 0.14f) else p.crimson.copy(alpha = 0.14f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                    Text(t.trader, color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        "${String.format("%.2f", t.shares)} sh · ${KruzRustEngine.formatKz(t.kzAmount)} KZ",
                                        color = p.inkSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(t.time, color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                else -> {
                    Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            if (asset.traderChat.isEmpty()) {
                                item {
                                    Box(modifier = Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                                        Text("No trader comments yet. Start the conversation.", color = p.inkMuted, fontSize = 13.sp)
                                    }
                                }
                            } else {
                                items(asset.traderChat, key = { it.id }) { m ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        KruzAvatar(m.initials, m.colorHex, m.avatarRes, size = 32.dp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(m.author, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                Text(
                                                    "${String.format("%.1f", m.shares)} sh · ${if (m.pnlPct >= 0) "+" else ""}${m.pnlPct}%",
                                                    color = if (m.pnlPct >= 0) p.emerald else p.crimson,
                                                    fontSize = 10.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(m.time, color = p.inkMuted, fontSize = 11.sp)
                                            }
                                            Text(m.text, color = p.inkSecondary, fontSize = 13.5.sp, modifier = Modifier.padding(top = 2.dp))
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicTextField(
                                value = chatDraft,
                                onValueChange = { chatDraft = it },
                                cursorBrush = SolidColor(p.brand),
                                textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                                modifier = Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(18.dp)).background(p.chatInputBg).padding(horizontal = 13.dp, vertical = 10.dp),
                                decorationBox = { inner -> if (chatDraft.isEmpty()) Text("Say something to holders...", color = p.inkMuted, fontSize = 14.sp); inner() },
                            )
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (chatDraft.isNotBlank()) p.brand else p.bgCard)
                                    .clickable(enabled = chatDraft.isNotBlank()) { onSendTraderChat(asset.id, chatDraft.trim()); chatDraft = "" },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.PaperPlaneRightFill, contentDescription = "Send", tint = if (chatDraft.isNotBlank()) Color.White else p.inkMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
