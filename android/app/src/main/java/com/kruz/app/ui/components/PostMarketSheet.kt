package com.kruz.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.PostMarketAssetItem
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.theme.LocalKruzPalette
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private const val MARKET_BUY_BASE_KZ = 1.0
private const val MARKET_CURVE_SLOPE = 0.04
private const val MARKET_TOTAL_FEE = 0.03
private const val MARKET_CREATOR_FEE = 0.01
private const val MARKET_WATCHLIST_PREFS = "kruz_market_watchlist"

private fun curveSpotPrice(supply: Double): Double =
    MARKET_BUY_BASE_KZ + MARKET_CURVE_SLOPE * supply.coerceAtLeast(0.0)

private fun curveBuyShares(supply: Double, grossKz: Double): Double {
    val s = supply.coerceAtLeast(0.0)
    val net = (grossKz.coerceAtLeast(0.0)) * (1.0 - MARKET_TOTAL_FEE)
    if (net <= 0.0) return 0.0
    val b = MARKET_BUY_BASE_KZ + MARKET_CURVE_SLOPE * s
    return ((-b + kotlin.math.sqrt(b * b + 0.08 * net)) / MARKET_CURVE_SLOPE).coerceAtLeast(0.0)
}

private fun curveSellGross(supply: Double, shares: Double): Double {
    val s = supply.coerceAtLeast(0.0)
    val d = shares.coerceIn(0.0, s)
    val nextS = (s - d).coerceAtLeast(0.0)
    return if (d > 0.0) d * (MARKET_BUY_BASE_KZ + MARKET_CURVE_SLOPE * nextS) + 0.02 * d * d else 0.0
}

private val MARKET_BUY_PRESETS = listOf(1.0, 5.0, 10.0, 25.0)
private val MARKET_SELL_PCT_PRESETS = listOf(25, 50, 75, 100)
private val MARKET_TIMEFRAMES = listOf("1H", "24H", "7D", "ALL")

private data class MarketTapeEntry(
    val id: String,
    val traderName: String,
    val traderHandle: String,
    val traderAvatarUrl: String?,
    val traderIsOrg: Boolean,
    val traderVerified: Boolean,
    val traderIsGov: Boolean,
    val side: String,
    val shares: Double,
    val kzAmount: Double,
    val time: String,
)

private data class MarketHolderEntry(
    val userId: String,
    val name: String,
    val handle: String,
    val avatarUrl: String?,
    val isSquare: Boolean,
    val verified: Boolean,
    val isOrg: Boolean,
    val isGov: Boolean,
    val affiliatedOrg: String?,
    val affiliatedOrgAvatarUrl: String?,
    val shares: Double,
    val pct: Double,
    val isCreator: Boolean = false,
    val isYou: Boolean = false,
)

private data class MarketPricePoint(val timeMs: Long, val price: Float)

private fun parseIsoMs(iso: String?): Long {
    if (iso.isNullOrBlank()) return 0L
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )
    for (pat in patterns) {
        val ms = runCatching {
            SimpleDateFormat(pat, Locale.US).apply {
                if (pat.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
            }.parse(iso)?.time
        }.getOrNull()
        if (ms != null) return ms
    }
    return 0L
}

private fun formatTradeAge(iso: String?): String {
    val ms = parseIsoMs(iso)
    if (ms <= 0L) return "now"
    val diffSec = ((System.currentTimeMillis() - ms) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "now"
        diffSec < 3600L -> "${diffSec / 60L}m"
        diffSec < 86_400L -> "${diffSec / 3600L}h"
        else -> "${diffSec / 86_400L}d"
    }
}

private fun formatViewsShort(n: Int): String = when {
    n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format(Locale.US, "%.1fK", n / 1_000.0)
    else -> "$n"
}

private fun parseTierName(raw: String?): SubscriptionTier =
    when ((raw ?: "free").lowercase()) {
        "gov", "gov_school" -> SubscriptionTier.GOV_SCHOOL
        "org_starter" -> SubscriptionTier.ORG_STARTER
        "org_growth" -> SubscriptionTier.ORG_GROWTH
        "org_scale", "org_enterprise" -> SubscriptionTier.ORG_SCALE
        "org_custom" -> SubscriptionTier.ORG_CUSTOM
        "premium_pro" -> SubscriptionTier.PREMIUM_PRO
        "premium", "basic" -> SubscriptionTier.PREMIUM
        else -> SubscriptionTier.FREE
    }

@Composable
fun KruzAreaLineChart(
    points: List<Float>,
    positive: Boolean,
    modifier: Modifier = Modifier,
    scrubIndex: Int? = null,
    onScrub: ((Int?) -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    val lineColor = if (positive) p.emerald else p.crimson
    val baselineColor = p.inkMuted.copy(alpha = 0.22f)
    val safePoints = if (points.size >= 2) points else listOf(points.firstOrNull() ?: 1f, points.firstOrNull() ?: 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .let { m ->
                if (onScrub == null) m
                else m.pointerInput(safePoints) {
                    detectHorizontalDragGestures(
                        onDragEnd = { onScrub(null) },
                        onDragCancel = { onScrub(null) },
                        onHorizontalDrag = { change, _ ->
                            val frac = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                            onScrub((frac * (safePoints.size - 1)).toInt().coerceIn(0, safePoints.lastIndex))
                        },
                    )
                }
            },
    ) {
        val min = safePoints.minOrNull() ?: 0f
        val max = safePoints.maxOrNull() ?: 1f
        val span = (max - min)
        val isFlat = span < 0.001f
        val padH = 18.dp.toPx()
        val padV = 14.dp.toPx()
        val usableW = (size.width - padH * 2).coerceAtLeast(1f)
        val usableH = (size.height - padV * 2).coerceAtLeast(1f)

        val coords = safePoints.mapIndexed { i, v ->
            val yNorm = if (isFlat) 0.5f else (v - min) / span
            Offset(
                x = padH + (i.toFloat() / (safePoints.size - 1)) * usableW,
                y = size.height - padV - yNorm * usableH,
            )
        }

        // Subtle dashed reference baseline at opening value
        val baseY = coords.first().y
        drawLine(
            color = baselineColor,
            start = Offset(padH, baseY),
            end = Offset(size.width - padH, baseY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f),
        )

        // Smooth cubic Bézier curve
        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 0 until coords.lastIndex) {
                val c0 = coords[i]
                val c1 = coords[i + 1]
                val cx = (c0.x + c1.x) / 2f
                cubicTo(cx, c0.y, cx, c1.y, c1.x, c1.y)
            }
        }
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, size.height)
            lineTo(coords.first().x, size.height)
            close()
        }
        drawPath(
            areaPath,
            brush = Brush.verticalGradient(
                listOf(lineColor.copy(alpha = if (isFlat) 0.08f else 0.22f), Color.Transparent),
            ),
        )
        drawPath(
            linePath,
            color = lineColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val activeIdx = scrubIndex?.coerceIn(0, coords.lastIndex)
        val dotCenter = if (activeIdx != null) coords[activeIdx] else coords.last()
        if (activeIdx != null) {
            drawLine(
                color = p.inkMuted.copy(alpha = 0.35f),
                start = Offset(dotCenter.x, padV * 0.5f),
                end = Offset(dotCenter.x, size.height - padV * 0.4f),
                strokeWidth = 1.dp.toPx(),
            )
        }
        drawCircle(color = lineColor.copy(alpha = 0.24f), radius = 8.dp.toPx(), center = dotCenter)
        drawCircle(color = lineColor, radius = 3.8.dp.toPx(), center = dotCenter)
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
    val padH = if (compactSquad) 8.dp else 7.dp
    val iconSz = if (compactSquad) 12.dp else 11.dp
    val fontSz = if (compactSquad) 11.5.sp else 10.5.sp
    Row(
        modifier = modifier
            .height(h)
            .clip(CircleShape)
            .background(if (compactSquad) p.bgCard else Color.Transparent)
            .border(1.dp, if (compactSquad) Color.Transparent else p.borderHairline, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = padH),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compactSquad) 3.5.dp else 4.dp),
    ) {
        KzCoinMark(size = iconSz)
        Text(
            "KZ",
            color = if (compactSquad) p.inkPrimary else p.inkSecondary,
            fontSize = fontSz,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Minimalist borderless Kruz Post Market sheet backed strictly by live Supabase holders & trades. */
@Composable
fun PostMarketSheet(
    asset: PostMarketAssetItem,
    kzBalance: Double,
    pulsePost: com.kruz.app.model.PulsePostItem? = null,
    squadPost: com.kruz.app.model.SquadThreadItem? = null,
    reelItem: com.kruz.app.model.ReelCardItem? = null,
    communities: List<com.kruz.app.model.CommunityItem> = emptyList(),
    currentUserHandle: String = "",
    onOpenPost: (postId: String, kind: String?) -> Unit = { _, _ -> },
    onTradeMarket: (String, String, Double, Double, Double) -> Unit,
    onSendTraderChat: (String, String) -> Unit,
    onClose: () -> Unit,
    onToast: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val watchlistPrefs = remember { ctx.getSharedPreferences(MARKET_WATCHLIST_PREFS, android.content.Context.MODE_PRIVATE) }
    var sheetTab by remember { mutableStateOf("overview") }
    var timeframe by remember { mutableStateOf("24H") }
    var tradeMode by remember { mutableStateOf("buy") }
    var buyAmountKz by remember { mutableStateOf(25.0) }
    var customInput by remember { mutableStateOf("25") }
    var sellPct by remember { mutableStateOf(50) }
    var chatDraft by remember { mutableStateOf("") }
    var watchlisted by remember(asset.id) { mutableStateOf(watchlistPrefs.getBoolean(asset.id, false)) }
    var cooldownUntilMs by remember { mutableLongStateOf(0L) }
    var cooldownSec by remember { mutableIntStateOf(0) }
    var expandPreviewMedia by remember(asset.id) { mutableStateOf(false) }
    var scrubIdx by remember { mutableStateOf<Int?>(null) }
    val marketScope = rememberCoroutineScope()
    val overviewScroll = rememberScrollState()

    LaunchedEffect(cooldownUntilMs) {
        while (cooldownUntilMs > System.currentTimeMillis()) {
            cooldownSec = (((cooldownUntilMs - System.currentTimeMillis()) + 999L) / 1000L).toInt().coerceAtLeast(0)
            kotlinx.coroutines.delay(250)
        }
        cooldownSec = 0
    }

    val rawPostId = remember(asset.id) { asset.id.removePrefix("pm-") }
    val isRealPost = remember(rawPostId) { Regex("^[0-9a-fA-F-]{36}$").matches(rawPostId) }

    var activityLoading by remember(asset.id) { mutableStateOf(isRealPost && KruzSupabaseClient.isSignedIn) }
    var refreshNonce by remember(asset.id) { mutableIntStateOf(0) }
    var liveTicker by remember(asset.id) { mutableStateOf(asset.ticker) }
    var liveSupply by remember(asset.id) { mutableDoubleStateOf(asset.sharesSupply) }
    var liveVolume by remember(asset.id) { mutableDoubleStateOf(asset.volumeKz) }
    var liveCreatorRoyalties by remember(asset.id) { mutableDoubleStateOf(0.0) }
    var liveProtocolFees by remember(asset.id) { mutableDoubleStateOf(0.0) }
    var liveHoldersCount by remember(asset.id) { mutableIntStateOf(asset.holders) }
    var liveHeat by remember(asset.id) { mutableIntStateOf(asset.heatScore) }
    var liveFloor by remember(asset.id) { mutableDoubleStateOf(asset.priceFloorKz) }
    var liveTopPct by remember(asset.id) { mutableDoubleStateOf(0.0) }
    var liveHolders by remember(asset.id) { mutableStateOf(emptyList<MarketHolderEntry>()) }
    var liveTrades by remember(asset.id) { mutableStateOf(emptyList<MarketTapeEntry>()) }
    var liveHistory by remember(asset.id) { mutableStateOf(emptyList<MarketPricePoint>()) }

    LaunchedEffect(rawPostId, refreshNonce) {
        if (!isRealPost || !KruzSupabaseClient.isSignedIn) {
            activityLoading = false
            return@LaunchedEffect
        }
        activityLoading = liveHolders.isEmpty() && liveTrades.isEmpty()
        KruzSupabaseClient.getPostMarketActivity(rawPostId).onSuccess { res ->
            if (res.optBoolean("has_market", false)) {
                KruzSupabaseClient.optClean(res, "ticker")?.let { liveTicker = it }
                liveSupply = res.optDouble("shares_supply", liveSupply)
                liveVolume = res.optDouble("volume_kz", liveVolume)
                liveCreatorRoyalties = res.optDouble("creator_royalties_kz", 0.0)
                liveProtocolFees = res.optDouble("protocol_fees_kz", 0.0)
                liveHoldersCount = res.optInt("holders_count", liveHoldersCount)
                liveHeat = res.optInt("heat_score", liveHeat)
                liveFloor = res.optDouble("price_floor_kz", liveFloor)
                liveTopPct = res.optDouble("top_holders_pct", 0.0)
            }
            val hArr = res.optJSONArray("holders")
            liveHolders = buildList {
                if (hArr != null) {
                    for (i in 0 until hArr.length()) {
                        val h = hArr.optJSONObject(i) ?: continue
                        val tier = parseTierName(KruzSupabaseClient.optClean(h, "account_tier"))
                        val shape = KruzSupabaseClient.optClean(h, "avatar_shape") ?: "circle"
                        add(
                            MarketHolderEntry(
                                userId = h.optString("user_id"),
                                name = KruzSupabaseClient.optClean(h, "name") ?: "User",
                                handle = KruzSupabaseClient.optClean(h, "handle") ?: "user",
                                avatarUrl = KruzSupabaseClient.optClean(h, "avatar_url"),
                                isSquare = tier.isOrg && shape == "square",
                                verified = tier != SubscriptionTier.FREE,
                                isOrg = tier.isOrg,
                                isGov = tier.isGov,
                                affiliatedOrg = KruzSupabaseClient.optClean(h, "affiliated_org"),
                                affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(h, "affiliated_org_avatar_url"),
                                shares = h.optDouble("shares", 0.0),
                                pct = h.optDouble("pct", 0.0),
                                isCreator = h.optBoolean("is_creator", false),
                                isYou = h.optBoolean("is_you", false),
                            ),
                        )
                    }
                }
            }
            val tArr = res.optJSONArray("recent_trades")
            liveTrades = buildList {
                if (tArr != null) {
                    for (i in 0 until tArr.length()) {
                        val t = tArr.optJSONObject(i) ?: continue
                        val tier = parseTierName(KruzSupabaseClient.optClean(t, "trader_tier"))
                        val shape = KruzSupabaseClient.optClean(t, "trader_shape") ?: "circle"
                        add(
                            MarketTapeEntry(
                                id = t.optString("id"),
                                traderName = KruzSupabaseClient.optClean(t, "trader_name") ?: "User",
                                traderHandle = KruzSupabaseClient.optClean(t, "trader_handle") ?: "user",
                                traderAvatarUrl = KruzSupabaseClient.optClean(t, "trader_avatar_url"),
                                traderIsOrg = tier.isOrg && shape == "square",
                                traderVerified = tier != SubscriptionTier.FREE,
                                traderIsGov = tier.isGov,
                                side = t.optString("side", "buy"),
                                shares = t.optDouble("shares", 0.0),
                                kzAmount = t.optDouble("kz_amount", 0.0),
                                time = formatTradeAge(KruzSupabaseClient.optClean(t, "created_at")),
                            ),
                        )
                    }
                }
            }
            val pArr = res.optJSONArray("price_history")
            liveHistory = buildList {
                if (pArr != null) {
                    for (i in 0 until pArr.length()) {
                        val pt = pArr.optJSONObject(i) ?: continue
                        val pr = pt.optDouble("p", 0.0).toFloat()
                        if (pr > 0f) add(MarketPricePoint(parseIsoMs(KruzSupabaseClient.optClean(pt, "t")), pr))
                    }
                }
            }
        }
        activityLoading = false
    }

    val effectiveBuyKz = buyAmountKz.coerceIn(0.0, 500.0)
    val sellQty = (asset.ownedShares * sellPct / 100.0)
    val spot = remember(liveSupply) { curveSpotPrice(liveSupply) }
    val marketCapKz = spot * liveSupply

    // Strictly real price series filtered by timeframe — flat at spot when no trades exist
    val chartPoints = remember(liveHistory, timeframe, spot) {
        val now = System.currentTimeMillis()
        val windowMs = when (timeframe) {
            "1H" -> 3_600_000L
            "24H" -> 86_400_000L
            "7D" -> 7L * 86_400_000L
            else -> Long.MAX_VALUE
        }
        val filtered = liveHistory.filter { windowMs == Long.MAX_VALUE || (it.timeMs > 0L && now - it.timeMs <= windowMs) }
        when {
            filtered.size >= 2 -> filtered.map { it.price }
            filtered.size == 1 -> listOf(MARKET_BUY_BASE_KZ.toFloat(), filtered.first().price)
            else -> listOf(spot.toFloat(), spot.toFloat())
        }
    }
    val displayPrice = scrubIdx?.let { chartPoints.getOrNull(it)?.toDouble() } ?: spot
    val lowPt = chartPoints.minOrNull()?.toDouble() ?: spot
    val highPt = chartPoints.maxOrNull()?.toDouble() ?: spot
    val deltaPct = remember(chartPoints, timeframe) {
        val first = if (timeframe == "ALL") MARKET_BUY_BASE_KZ else (chartPoints.firstOrNull()?.toDouble() ?: MARKET_BUY_BASE_KZ)
        val last = chartPoints.lastOrNull()?.toDouble() ?: spot
        if (first > 0.0 && kotlin.math.abs(last - first) > 0.0001) ((last - first) / first) * 100.0 else 0.0
    }
    val up = deltaPct >= 0.0
    val accentColor = if (up) p.emerald else p.crimson

    val buyShares = remember(liveSupply, effectiveBuyKz) {
        if (effectiveBuyKz > 0.0) curveBuyShares(liveSupply, effectiveBuyKz) else 0.0
    }
    val sellGross = remember(liveSupply, sellQty) {
        if (sellQty > 0.0) curveSellGross(liveSupply, sellQty) else 0.0
    }
    val fee = if (tradeMode == "buy") effectiveBuyKz * MARKET_TOTAL_FEE else sellGross * MARKET_TOTAL_FEE
    val creatorFeeEst = if (tradeMode == "buy") effectiveBuyKz * MARKET_CREATOR_FEE else sellGross * MARKET_CREATOR_FEE
    val protocolFeeEst = (fee - creatorFeeEst).coerceAtLeast(0.0)
    val sellOut = (sellGross - fee).coerceAtLeast(0.0)
    val newSupplyPreview = if (tradeMode == "buy") liveSupply + buyShares else (liveSupply - sellQty).coerceAtLeast(0.0)
    val postTradeSpot = remember(newSupplyPreview) { curveSpotPrice(newSupplyPreview) }
    val impactPct = if (spot > 0.0) ((postTradeSpot - spot) / spot) * 100.0 else 0.0
    val pnlKz = if (asset.ownedShares > 0.0) (spot - asset.avgEntryKz) * asset.ownedShares else 0.0

    BackHandler(onBack = onClose)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .kruzImeNavPadding(),
            ) {
                // Sticky full-screen top bar with Back button + Post Market + campus pill | Watchlist
                Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable(onClick = onClose),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                            }
                            KzCoinMark(size = 18.dp)
                            Text(
                                "Post Market",
                                color = p.inkPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.4).sp,
                            )
                            if (asset.campus.isNotBlank()) {
                                Text(
                                    asset.campus,
                                    color = p.inkSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .padding(horizontal = 8.dp, vertical = 2.5.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (watchlisted) p.brand.copy(alpha = 0.14f) else p.bgCard)
                                .clickable {
                                    watchlisted = !watchlisted
                                    watchlistPrefs.edit().putBoolean(asset.id, watchlisted).apply()
                                    onToast(if (watchlisted) "Watching ${asset.authorName.ifBlank { "@${asset.authorHandle}" }}" else "Removed ${asset.authorName.ifBlank { "@${asset.authorHandle}" }} from watchlist")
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
                    }
                    HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
                }

                Spacer(Modifier.height(10.dp))

                // Real Post Card matching Home / Squads / Reels — tap anywhere to open the post
                val previewMedia = remember(asset) {
                    when {
                        asset.mediaItems.isNotEmpty() -> asset.mediaItems
                        asset.mediaRes != null || !asset.mediaUrl.isNullOrBlank() || !asset.thumbnailUrl.isNullOrBlank() -> listOf(
                            com.kruz.app.model.PostMediaItem(
                                resId = asset.mediaRes,
                                url = asset.mediaUrl ?: asset.thumbnailUrl,
                                thumbnailUrl = asset.thumbnailUrl,
                                isVideo = asset.isVideo,
                                durationLabel = asset.videoDurationLabel,
                            ),
                        )
                        else -> emptyList()
                    }
                }
                val resolvedKind = when {
                    pulsePost != null -> "pulse"
                    squadPost != null -> "squad"
                    reelItem != null -> "reel"
                    else -> asset.postKind.ifBlank { "pulse" }
                }
                val openTargetPost: () -> Unit = {
                    if (rawPostId.isNotBlank()) onOpenPost(rawPostId, resolvedKind)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.bgCard.copy(alpha = 0.46f))
                        .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                        .clickable(onClick = openTargetPost),
                ) {
                    when {
                        pulsePost != null -> {
                            KruzPulsePostCard(
                                post = pulsePost,
                                currentUserHandle = currentUserHandle,
                                onOpenPost = { pid -> onOpenPost(pid, "pulse") },
                                onOpenQuotedPost = { q ->
                                    onOpenPost(q.parentPostId?.takeIf { it.isNotBlank() } ?: q.id, "pulse")
                                },
                                onOpenProfile = { openTargetPost() },
                                onSearchHashtag = { openTargetPost() },
                                onOpenCommunity = { openTargetPost() },
                                onToggleLike = { openTargetPost() },
                                onOpenRepostMenu = { openTargetPost() },
                                onToggleBookmark = { openTargetPost() },
                                onOpenPostMarket = { /* already in Post Market */ },
                                onOpenShareSheet = { openTargetPost() },
                                onVotePoll = { _, _ -> openTargetPost() },
                                horizontalPadding = 12.dp,
                            )
                        }
                        squadPost != null -> {
                            KruzSquadPostCard(
                                item = squadPost,
                                communities = communities,
                                currentUserHandle = currentUserHandle,
                                showJoinButton = false,
                                onOpenPost = { pid -> onOpenPost(pid, "squad") },
                                onOpenCommunity = { openTargetPost() },
                                onOpenProfile = { openTargetPost() },
                                onSearchHashtag = { openTargetPost() },
                                onToggleJoin = { openTargetPost() },
                                onVote = { _, _ -> openTargetPost() },
                                onOpenRepostMenu = { openTargetPost() },
                                onOpenPostMarket = { /* already in Post Market */ },
                                onOpenShareSheet = { openTargetPost() },
                                horizontalPadding = 12.dp,
                            )
                        }
                        reelItem != null -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(84.dp)
                                        .height(124.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.Black),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    KruzMediaImage(
                                        resId = reelItem.posterRes,
                                        url = reelItem.posterUrl ?: reelItem.videoUrl,
                                        contentDescription = reelItem.caption.ifBlank { "Reel" },
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xB8000000)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            KruzIcons.PlayFill,
                                            contentDescription = "Open Reel",
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    Text(
                                        "REEL",
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(6.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(0xB8000000))
                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        KruzAvatar(
                                            initials = reelItem.creatorInitials,
                                            colorHex = reelItem.creatorColor,
                                            drawableRes = reelItem.creatorAvatarRes,
                                            avatarUrl = reelItem.creatorAvatarUrl,
                                            size = 24.dp,
                                            isSquare = reelItem.creatorIsOrg,
                                        )
                                        Text(
                                            "@${reelItem.creatorHandle}",
                                            color = p.inkPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (reelItem.creatorVerified || reelItem.creatorIsOrg || reelItem.creatorIsGov) {
                                            VerifiedBadge(size = 12.dp, isOrg = reelItem.creatorIsOrg, isGov = reelItem.creatorIsGov)
                                        }
                                        if (!reelItem.affiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = reelItem.affiliatedOrg, avatarUrl = reelItem.affiliatedOrgAvatarUrl, size = 12.dp)
                                        }
                                    }
                                    if (reelItem.caption.isNotBlank()) {
                                        Text(
                                            reelItem.caption,
                                            color = p.inkPrimary,
                                            fontSize = 13.5.sp,
                                            lineHeight = 18.sp,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "${formatViewsShort(reelItem.likes)} likes",
                                            color = p.inkMuted,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            "Open Reel ›",
                                            color = p.brand,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                        else -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = 13.dp,
                                            end = 13.dp,
                                            top = 12.dp,
                                            bottom = if (previewMedia.isNotEmpty()) 10.dp else 12.dp,
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        KruzAvatar(
                                            initials = asset.authorInitials,
                                            colorHex = asset.authorColorHex,
                                            drawableRes = asset.authorAvatarRes,
                                            avatarUrl = asset.authorAvatarUrl,
                                            size = 34.dp,
                                            isSquare = asset.authorTier.isOrg && asset.authorIsSquare,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text(
                                                    asset.authorName,
                                                    color = p.inkPrimary,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                if (asset.authorTier != SubscriptionTier.FREE) {
                                                    VerifiedBadge(
                                                        size = 13.dp,
                                                        isOrg = asset.authorTier.isOrg,
                                                        isGov = asset.authorTier.isGov,
                                                    )
                                                }
                                                if (!asset.affiliatedOrg.isNullOrBlank() && !asset.affiliatedOrg.equals("null", ignoreCase = true)) {
                                                    KruzAffiliateBadge(
                                                        orgName = asset.affiliatedOrg,
                                                        avatarUrl = asset.affiliatedOrgAvatarUrl,
                                                        size = 13.dp,
                                                    )
                                                }
                                            }
                                            Text(
                                                buildString {
                                                    append("@${asset.authorHandle}")
                                                    if (asset.views > 0) append(" · ${formatViewsShort(asset.views)} ${if (asset.views == 1) "view" else "views"}")
                                                },
                                                color = p.inkMuted,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (resolvedKind == "squad" || resolvedKind == "reel") {
                                            Text(
                                                if (resolvedKind == "squad") "SQUAD" else "REEL",
                                                color = p.brand,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(p.brand.copy(alpha = 0.14f))
                                                    .padding(horizontal = 7.dp, vertical = 2.5.dp),
                                            )
                                        }
                                        Text(
                                            "View ›",
                                            color = p.brand,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    if (asset.postSnippet.isNotBlank() && asset.postSnippet != "Media post") {
                                        Text(
                                            asset.postSnippet,
                                            color = p.inkPrimary,
                                            fontSize = 13.5.sp,
                                            lineHeight = 19.sp,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (previewMedia.isNotEmpty()) {
                                    KruzMediaGrid(
                                        media = previewMedia,
                                        maxHeightDp = 190.dp,
                                        flush = true,
                                        postId = rawPostId,
                                        authorName = asset.authorName,
                                        authorHandle = asset.authorHandle,
                                        authorAvatarUrl = asset.authorAvatarUrl,
                                        authorIsSquare = asset.authorTier.isOrg && asset.authorIsSquare,
                                        authorVerified = asset.authorTier != SubscriptionTier.FREE,
                                        authorIsOrg = asset.authorTier.isOrg,
                                        authorIsGov = asset.authorTier.isGov,
                                        authorAffiliatedOrg = asset.affiliatedOrg,
                                        authorAffiliatedOrgAvatarUrl = asset.affiliatedOrgAvatarUrl,
                                        caption = asset.postSnippet,
                                        onItemClick = { openTargetPost() },
                                    )
                                }
                            }
                        }
                    }
                }
        // Minimal borderless segmented tab strip: Overview | Activity | Chat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(p.bgSubtle)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(
                "overview" to "Overview",
                "activity" to if (liveHoldersCount > 0) "Activity ($liveHoldersCount)" else "Activity",
                "chat" to if (asset.traderChat.isNotEmpty()) "Chat (${asset.traderChat.size})" else "Chat",
            ).forEach { (id, label) ->
                val active = sheetTab == id
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (active) p.bgCard else Color.Transparent)
                        .clickable { sheetTab = id },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (active) p.inkPrimary else p.inkMuted,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }

        when (sheetTab) {
            "overview" -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(overviewScroll),
                    ) {
                        // Hero Price + Minimal Heat Pill
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        KruzRustEngine.formatKz(displayPrice),
                                        color = p.inkPrimary,
                                        fontSize = 32.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = (-1.0).sp,
                                    )
                                    Text(
                                        "KZ",
                                        color = p.inkMuted,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(bottom = 5.dp),
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(Modifier.size(6.dp).clip(CircleShape).background(accentColor))
                                    Text(
                                        "${if (up) "+" else ""}${String.format(Locale.US, "%.1f%%", deltaPct)}",
                                        color = accentColor,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        when {
                                            scrubIdx != null -> "selected point"
                                            timeframe == "1H" -> "past hour"
                                            timeframe == "24H" -> "today"
                                            timeframe == "7D" -> "past week"
                                            else -> "all time"
                                        },
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            if (liveHeat > 0) {
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.brand.copy(alpha = 0.14f))
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(KruzIcons.FlameFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(12.dp))
                                    Text("Heat $liveHeat", color = p.brand, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // Sleek scrubbable Cubic Bézier Area Chart
                        KruzAreaLineChart(
                            points = chartPoints,
                            positive = up,
                            scrubIndex = scrubIdx,
                            onScrub = { scrubIdx = it },
                            modifier = Modifier.height(116.dp),
                        )

                        // Borderless timeframe switcher + L/H readout
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MARKET_TIMEFRAMES.forEach { tf ->
                                    val active = timeframe == tf
                                    Text(
                                        tf,
                                        color = if (active) accentColor else p.inkMuted,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) accentColor.copy(alpha = 0.14f) else Color.Transparent)
                                            .clickable { timeframe = tf; scrubIdx = null }
                                            .padding(horizontal = 10.dp, vertical = 4.dp),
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

                        // Borderless 4-column metric strip (zero grid boxes, zero vertical lines!)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            listOf(
                                "VOLUME" to KruzRustEngine.formatKz(liveVolume),
                                "MKT CAP" to KruzRustEngine.formatKz(marketCapKz),
                                "HOLDERS" to "$liveHoldersCount",
                                "FLOOR" to String.format(Locale.US, "%.2f", liveFloor),
                            ).forEach { (label, value) ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(label, color = p.inkMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                                    Text(value, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }

                        // Position pill if user owns shares
                        if (asset.ownedShares > 0.0) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp)
                                    .padding(bottom = 12.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.bgCard.copy(alpha = 0.55f))
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        "Your position · ${String.format(Locale.US, "%.2f", asset.ownedShares)} sh",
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
                                Text(
                                    "${if (pnlKz >= 0.0) "+" else ""}${KruzRustEngine.formatKz(pnlKz)} KZ",
                                    color = if (pnlKz >= 0.0) p.emerald else p.crimson,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }

                        // Borderless Clean Trade Panel
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.bgSubtle)
                                    .padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                listOf("buy" to "Buy", "sell" to "Sell").forEach { (id, label) ->
                                    val active = tradeMode == id
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (active) p.btnSolidBg else Color.Transparent)
                                            .clickable { tradeMode = id },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            label,
                                            color = if (active) p.btnSolidInk else p.inkSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }

                            if (tradeMode == "buy") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MARKET_BUY_PRESETS.forEach { amt ->
                                        val sel = buyAmountKz == amt
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (sel) p.brand.copy(alpha = 0.16f) else p.bgCard.copy(alpha = 0.65f))
                                                .clickable { buyAmountKz = amt; customInput = amt.toInt().toString() },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                "${amt.toInt()}",
                                                color = if (sel) p.brand else p.inkPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                    val maxAmt = kotlin.math.floor(kzBalance * 100.0) / 100.0
                                    val isMax = maxAmt > 0.0 && kotlin.math.abs(buyAmountKz - maxAmt) < 0.005
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (isMax) p.brand.copy(alpha = 0.16f) else p.bgCard.copy(alpha = 0.65f))
                                            .clickable {
                                                buyAmountKz = maxAmt
                                                customInput = String.format(Locale.US, "%.2f", maxAmt).trimEnd('0').trimEnd('.')
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("MAX", color = if (isMax) p.brand else p.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(p.bgCard.copy(alpha = 0.65f))
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Amount", color = p.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End),
                                            modifier = Modifier
                                                .width(92.dp)
                                                .onFocusChanged { state ->
                                                    if (state.isFocused) {
                                                        marketScope.launch {
                                                            kotlinx.coroutines.delay(180)
                                                            overviewScroll.animateScrollTo(overviewScroll.maxValue)
                                                        }
                                                    }
                                                },
                                        )
                                        Text("KZ", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MARKET_SELL_PCT_PRESETS.forEach { pct ->
                                        val sel = sellPct == pct
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(36.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(if (sel) p.brand.copy(alpha = 0.16f) else p.bgCard.copy(alpha = 0.65f))
                                                .clickable { sellPct = pct },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text("$pct%", color = if (sel) p.brand else p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(p.bgCard.copy(alpha = 0.65f))
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Shares", color = p.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${String.format(Locale.US, "%.2f", sellQty)} sh",
                                        color = p.inkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    // Clean borderless sticky bottom order dock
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
                                    if (tradeMode == "buy") "Est. receive ${String.format(Locale.US, "%.2f", buyShares)} sh"
                                    else "Est. proceeds ${KruzRustEngine.formatKz(sellOut)} KZ",
                                    color = p.inkPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    "Impact ${if (impactPct >= 0.0) "+" else ""}${String.format(Locale.US, "%.1f%%", impactPct)}",
                                    color = if (impactPct >= 0.0) p.emerald else p.crimson,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Fee 3% (${KruzRustEngine.formatKz(creatorFeeEst)} creator · ${KruzRustEngine.formatKz(protocolFeeEst)} platform)", color = p.inkMuted, fontSize = 11.5.sp)
                                Text("Bal: ${KruzRustEngine.formatKz(kzBalance)} KZ", color = p.inkMuted, fontSize = 11.5.sp)
                            }
                            if (liveCreatorRoyalties > 0.0) {
                                Text(
                                    "Creator earned ${KruzRustEngine.formatKz(liveCreatorRoyalties)} KZ · Platform ${KruzRustEngine.formatKz(liveProtocolFees)} KZ",
                                    color = p.inkMuted,
                                    fontSize = 11.sp,
                                )
                            }
                        }

                        val canDo = cooldownSec == 0 && if (tradeMode == "buy") effectiveBuyKz >= 0.10 && kzBalance >= effectiveBuyKz else sellQty > 0.0
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(CircleShape)
                                .background(if (canDo) p.btnSolidBg else p.bgCard)
                                .clickable(enabled = canDo) {
                                    if (tradeMode == "buy") {
                                        onTradeMarket(asset.id, "buy", buyShares, -effectiveBuyKz, liveSupply + buyShares)
                                        onToast("Bought ${String.format(Locale.US, "%.2f", buyShares)} sh of ${asset.authorName.ifBlank { "@${asset.authorHandle}" }} for ${KruzRustEngine.formatKz(effectiveBuyKz)} KZ")
                                    } else {
                                        onTradeMarket(asset.id, "sell", sellQty, sellOut, (liveSupply - sellQty).coerceAtLeast(0.0))
                                        onToast("Sold ${String.format(Locale.US, "%.2f", sellQty)} sh of ${asset.authorName.ifBlank { "@${asset.authorHandle}" }} for ${KruzRustEngine.formatKz(sellOut)} KZ")
                                    }
                                    cooldownUntilMs = System.currentTimeMillis() + 2000L
                                    refreshNonce += 1
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                when {
                                    cooldownSec > 0 -> "Wait ${cooldownSec}s…"
                                    tradeMode == "buy" -> "Buy ${asset.authorName.ifBlank { "@${asset.authorHandle}" }} · ${KruzRustEngine.formatKz(effectiveBuyKz)} KZ"
                                    else -> "Sell $sellPct%"
                                },
                                color = if (canDo) p.btnSolidInk else p.inkMuted,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        Text(
                            "Non-cash Kruz Points (KZ)",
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
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (activityLoading) {
                        items(4, key = { "mh-skel-$it" }) { PersonRowSkeleton(showButton = false) }
                    } else if (liveHolders.isEmpty()) {
                        item(key = "no-holders") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.bgCard.copy(alpha = 0.45f))
                                    .padding(horizontal = 20.dp, vertical = 22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text("No holders yet", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text("Be the first to back this post.", color = p.inkMuted, fontSize = 12.5.sp)
                            }
                        }
                    } else {
                        item(key = "holders-hdr") {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        if (liveHolders.size == 1) "Top holder" else "Top ${liveHolders.size} holders",
                                        color = p.inkPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "${String.format(Locale.US, "%.1f%%", liveTopPct)} of supply",
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                                Box(modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(p.bgCard)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth((liveTopPct / 100.0).toFloat().coerceIn(0f, 1f))
                                            .clip(CircleShape)
                                            .background(p.emerald),
                                    )
                                }
                            }
                        }

                        items(liveHolders, key = { "h-${it.userId}-${it.handle}" }) { h ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.bgCard.copy(alpha = 0.45f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
                                    KruzAvatar(
                                        initials = h.name.take(2).uppercase(),
                                        colorHex = 0xFF2E323B,
                                        drawableRes = null,
                                        avatarUrl = h.avatarUrl,
                                        size = 34.dp,
                                        isSquare = h.isSquare,
                                    )
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(h.name, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            if (h.verified) VerifiedBadge(size = 12.dp, isOrg = h.isOrg, isGov = h.isGov)
                                            if (!h.affiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = h.affiliatedOrg, avatarUrl = h.affiliatedOrgAvatarUrl, size = 12.dp)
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
                                    Text("${String.format(Locale.US, "%.2f", h.shares)} sh", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Text("${String.format(Locale.US, "%.1f%%", h.pct)}", color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    item(key = "trades-hdr") {
                        Text(
                            "RECENT TRADES",
                            color = p.inkMuted,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }

                    if (!activityLoading && liveTrades.isEmpty()) {
                        item(key = "no-trades") {
                            Text(
                                "No trades yet.",
                                color = p.inkMuted,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }
                    } else {
                        items(liveTrades, key = { it.id }) { t ->
                            val isBuy = t.side == "buy"
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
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
                                    Text(t.traderName, color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        "${String.format(Locale.US, "%.2f", t.shares)} sh · ${KruzRustEngine.formatKz(t.kzAmount)} KZ",
                                        color = p.inkSecondary,
                                        fontSize = 12.sp,
                                    )
                                    Text(t.time, color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (asset.traderChat.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.bgCard.copy(alpha = 0.45f))
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("No trader messages yet", color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    Text("Share your take on this post.", color = p.inkMuted, fontSize = 12.5.sp)
                                }
                            }
                        } else {
                            items(asset.traderChat, key = { it.id }) { m ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(p.bgCard.copy(alpha = 0.45f))
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    KruzAvatar(m.initials, m.colorHex, m.avatarRes, avatarUrl = m.avatarUrl, isSquare = m.isSquareAvatar, size = 30.dp)
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(m.author, color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                            Text("@${m.handle} · ${m.time}", color = p.inkMuted, fontSize = 11.sp)
                                        }
                                        Text(m.text, color = p.inkPrimary, fontSize = 13.sp, lineHeight = 18.sp)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.bgCanvas)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BasicTextField(
                            value = chatDraft,
                            onValueChange = { chatDraft = it },
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 13.5.sp),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(p.bgCard.copy(alpha = 0.72f))
                                .padding(horizontal = 16.dp)
                                .wrapContentHeight(Alignment.CenterVertically),
                            decorationBox = { inner ->
                                if (chatDraft.isEmpty()) Text("Message traders...", color = p.inkMuted, fontSize = 13.5.sp)
                                inner()
                            },
                        )
                        val canSend = chatDraft.isNotBlank()
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (canSend) p.brand else p.bgCard)
                                .clickable(enabled = canSend) {
                                    onSendTraderChat(asset.id, chatDraft.trim())
                                    chatDraft = ""
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.PaperPlaneRightFill, contentDescription = "Send", tint = if (canSend) Color.White else p.inkMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
            }
        }
    }
}
