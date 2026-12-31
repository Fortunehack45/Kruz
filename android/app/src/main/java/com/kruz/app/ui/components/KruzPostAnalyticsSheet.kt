package com.kruz.app.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.PostAnalyticsModel
import com.kruz.app.ui.theme.LocalKruzPalette
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * X-style owner-only "Post activity" / Post Analytics sheet in matte Kruz style.
 * Enforced server-side by `fetch_post_analytics` (author_id == auth.uid()).
 */
@Composable
fun KruzPostAnalyticsSheet(
    postId: String,
    onClose: () -> Unit,
    onOpenPost: ((String) -> Unit)? = null,
) {
    val p = LocalKruzPalette.current
    var loading by remember(postId) { mutableStateOf(true) }
    var errorMsg by remember(postId) { mutableStateOf<String?>(null) }
    var data by remember(postId) { mutableStateOf<PostAnalyticsModel?>(null) }
    var infoPopup by remember { mutableStateOf<Pair<String, String>?>(null) }
    var reloadTick by remember(postId) { mutableIntStateOf(0) }

    BackHandler(onBack = onClose)

    LaunchedEffect(postId, reloadTick) {
        loading = true
        errorMsg = null
        val res = KruzSupabaseClient.fetchPostAnalytics(postId)
        res.onSuccess { data = it }
            .onFailure {
                errorMsg = com.kruz.app.util.KruzErrorFormatter.friendly(
                    it,
                    "Could not load post analytics right now.",
                )
            }
        loading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // Top bar matching X's "<- Post activity"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                Text(
                    "Post activity",
                    color = p.inkPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)

            when {
                loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = p.brand, strokeWidth = 2.5.dp)
                    }
                }
                errorMsg != null || data == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(KruzIcons.ViewsBars, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(36.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            errorMsg ?: "Post analytics are only available for your own posts.",
                            color = p.inkSecondary,
                            fontSize = 14.5.sp,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Retry",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.brand)
                                    .clickable { reloadTick++ }
                                    .padding(horizontal = 20.dp, vertical = 9.dp),
                            )
                            Text(
                                "Close",
                                color = p.btnSolidInk,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.btnSolidBg)
                                    .clickable(onClick = onClose)
                                    .padding(horizontal = 20.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
                else -> {
                    val m = data!!
                    val dateLabel = formatPostAnalyticsDate(m.publishedAt)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        // Preview Card matching the post's respective page UI (Pulse / Squad / Reel)
                        when (m.kind.lowercase()) {
                            "reel" -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(230.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0xFF141418))
                                        .clickable(enabled = onOpenPost != null) {
                                            onOpenPost?.invoke(m.postId)
                                            onClose()
                                        },
                                ) {
                                    if (!m.mediaUrl.isNullOrBlank()) {
                                        KruzMediaImage(
                                            resId = null,
                                            url = m.mediaUrl,
                                            contentDescription = "Reel cover",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                                    listOf(Color(0x40000000), Color(0x14000000), Color(0xD9000000)),
                                                ),
                                            ),
                                    )
                                    Text(
                                        "REEL",
                                        color = Color.White,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(12.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xB30C0C0E))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                    Column(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            KruzAvatar(
                                                initials = m.authorName.take(2).uppercase(),
                                                colorHex = 0xFF2E323B,
                                                avatarUrl = m.authorAvatarUrl,
                                                size = 28.dp,
                                                isSquare = m.authorIsSquare,
                                            )
                                            Text(m.authorName, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (m.authorVerified) VerifiedBadge(size = 12.5.dp, isOrg = m.authorIsSquare, isGov = m.authorIsGov)
                                            Text("@${m.authorHandle}", color = Color(0xCCFFFFFF), fontSize = 11.5.sp, maxLines = 1)
                                        }
                                        if (m.body.isNotBlank()) {
                                            Text(m.body, color = Color(0xF2FFFFFF), fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(Color(0x990C0C0E))
                                                .padding(horizontal = 9.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.5.dp))
                                            Text(m.soundTitle ?: "Original audio", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                                        }
                                    }
                                }
                            }
                            "squad" -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                        .clickable(enabled = onOpenPost != null) {
                                            onOpenPost?.invoke(m.postId)
                                            onClose()
                                        }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        KruzAvatar(
                                            initials = (m.communitySlug ?: "KG").removePrefix("k/").take(2).uppercase().ifBlank { "KG" },
                                            colorHex = 0xFF2C2C32,
                                            avatarUrl = m.communityIconUrl,
                                            size = 24.dp,
                                        )
                                        Text(
                                            "${m.communitySlug ?: "k/general"}${if (dateLabel.isNotBlank()) " · $dateLabel" else ""}",
                                            color = p.inkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!m.anonymousMask) {
                                            KruzAvatar(
                                                initials = m.authorName.take(2).uppercase(),
                                                colorHex = 0xFF2E323B,
                                                avatarUrl = m.authorAvatarUrl,
                                                size = 18.dp,
                                                isSquare = m.authorIsSquare,
                                            )
                                        }
                                        Text(
                                            "u/${if (m.anonymousMask) "Anonymous" else m.authorHandle}",
                                            color = p.inkSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (!m.anonymousMask && m.authorVerified) {
                                            VerifiedBadge(size = 12.dp, isOrg = m.authorIsSquare, isGov = m.authorIsGov)
                                        }
                                        if (!m.flair.isNullOrBlank()) {
                                            val bg = parseHexColorOr(m.flairColor, p.bgCard)
                                            val fg = parseHexColorOr(m.flairTextColor, p.inkSecondary)
                                            Text(
                                                m.flair,
                                                color = fg,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(bg)
                                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    if (!m.title.isNullOrBlank()) {
                                        Text(m.title, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (m.body.isNotBlank()) {
                                        Text(m.body, color = p.inkSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (!m.mediaUrl.isNullOrBlank()) {
                                        KruzMediaImage(
                                            resId = null,
                                            url = m.mediaUrl,
                                            contentDescription = "Post media",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(150.dp)
                                                .clip(RoundedCornerShape(12.dp)),
                                        )
                                    }
                                }
                            }
                            else -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                        .clickable(enabled = onOpenPost != null) {
                                            onOpenPost?.invoke(m.postId)
                                            onClose()
                                        }
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        KruzAvatar(
                                            initials = m.authorName.take(2).uppercase(),
                                            colorHex = 0xFF2E323B,
                                            avatarUrl = m.authorAvatarUrl,
                                            size = 38.dp,
                                            isSquare = m.authorIsSquare,
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(m.authorName, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (m.authorVerified) VerifiedBadge(size = 13.5.dp, isOrg = m.authorIsSquare, isGov = m.authorIsGov)
                                                if (!m.authorAffiliatedOrg.isNullOrBlank()) KruzAffiliateBadge(orgName = m.authorAffiliatedOrg, avatarUrl = m.authorAffiliatedOrgAvatarUrl, size = 13.5.dp)
                                            }
                                            Text(
                                                "@${m.authorHandle}${if (dateLabel.isNotBlank()) " · $dateLabel" else ""}",
                                                color = p.inkMuted,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (m.body.isNotBlank()) {
                                        Text(m.body, color = p.inkPrimary, fontSize = 14.5.sp, lineHeight = 20.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (!m.mediaUrl.isNullOrBlank()) {
                                        KruzMediaImage(
                                            resId = null,
                                            url = m.mediaUrl,
                                            contentDescription = "Post media",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(150.dp)
                                                .clip(RoundedCornerShape(14.dp)),
                                        )
                                    }
                                }
                            }
                        }

                        // Bordered Engagement Strip (Heart/Vote, Reposts, Replies, Bookmarks)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .padding(vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            EngagementCounterPill(
                                icon = if (m.kind == "squad") KruzIcons.ArrowUpBold else KruzIcons.Heart,
                                value = if (m.kind == "squad") m.score else m.likes,
                                label = if (m.kind == "squad") "Score" else "Likes",
                            )
                            EngagementCounterPill(
                                icon = KruzIcons.Repeat,
                                value = m.reposts + m.quotes,
                                label = "Reposts",
                            )
                            EngagementCounterPill(
                                icon = KruzIcons.ChatCircle,
                                value = m.replies,
                                label = "Replies",
                            )
                            EngagementCounterPill(
                                icon = KruzIcons.BookmarkSimple,
                                value = m.bookmarks,
                                label = "Saves",
                            )
                        }

                        // Hero Impressions Row
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.clickable {
                                    infoPopup = "Impressions" to "Unique people on Kruz (excluding you) who viewed this post."
                                },
                            ) {
                                Text("Impressions", color = p.inkSecondary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                AnalyticsInfoBadge()
                            }
                            Text(
                                String.format(Locale.US, "%,d", m.impressions),
                                color = p.inkPrimary,
                                fontSize = 34.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.8).sp,
                            )
                        }

                        // 2-Column Metric Grid matching X Post activity
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                PostMetricCell(
                                    label = "Engagements",
                                    value = String.format(Locale.US, "%,d", m.engagements),
                                    modifier = Modifier.weight(1f),
                                    onInfo = { infoPopup = "Engagements" to "Total times people interacted with this post: likes/votes, replies, reposts, quotes, bookmarks, detail expands, profile visits, link clicks, and new follows." },
                                )
                                PostMetricCell(
                                    label = "Detail expands",
                                    value = String.format(Locale.US, "%,d", m.detailExpands),
                                    modifier = Modifier.weight(1f),
                                    onInfo = { infoPopup = "Detail expands" to "Times unique viewers tapped into this post to view the full thread or replies." },
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                PostMetricCell(
                                    label = "Profile visits",
                                    value = String.format(Locale.US, "%,d", m.profileVisits),
                                    modifier = Modifier.weight(1f),
                                    onInfo = { infoPopup = "Profile visits" to "Times unique viewers opened your profile directly from this post." },
                                )
                                PostMetricCell(
                                    label = "Engagement rate",
                                    value = String.format(Locale.US, "%.1f%%", m.engagementRate),
                                    modifier = Modifier.weight(1f),
                                    onInfo = { infoPopup = "Engagement rate" to "Total engagements divided by unique impressions." },
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                                PostMetricCell(
                                    label = "New followers",
                                    value = String.format(Locale.US, "%,d", m.newFollowers),
                                    modifier = Modifier.weight(1f),
                                    onInfo = { infoPopup = "New followers" to "Accounts that followed you directly after viewing this post." },
                                )
                                PostMetricCell(
                                    label = "Link clicks",
                                    value = String.format(Locale.US, "%,d", m.linkClicks),
                                    modifier = Modifier.weight(1f),
                                    onInfo = { infoPopup = "Link clicks" to "Unique viewers who tapped a link in this post." },
                                )
                            }
                            if (m.kind == "reel") {
                                Row(modifier = Modifier.fillMaxWidth()) {
                                    PostMetricCell(
                                        label = "Avg. watch time",
                                        value = String.format(Locale.US, "%.1fs", m.avgDwellSec),
                                        modifier = Modifier.weight(1f),
                                        onInfo = { infoPopup = "Avg. watch time" to "Average seconds viewers stayed on this Reel." },
                                    )
                                    PostMetricCell(
                                        label = "Completions",
                                        value = String.format(Locale.US, "%,d", m.watchCompletions),
                                        modifier = Modifier.weight(1f),
                                        onInfo = { infoPopup = "Completions" to "Number of times viewers watched this Reel to the end." },
                                    )
                                }
                            }
                        }

                        // 7-day reach bar mini-chart
                        if (m.series.isNotEmpty()) {
                            val rawMax = m.series.maxOfOrNull { it.second } ?: 0
                            val hasViews = rawMax > 0
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Last 7 days impressions", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    if (hasViews) {
                                        Text(
                                            "Peak ${String.format(Locale.US, "%,d", rawMax)}",
                                            color = p.brand,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                if (!hasViews) {
                                    Text(
                                        "No impressions logged in the last 7 days",
                                        color = p.inkMuted,
                                        fontSize = 12.5.sp,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                } else {
                                    val maxV = rawMax.coerceAtLeast(1)
                                    Canvas(modifier = Modifier.fillMaxWidth().height(92.dp)) {
                                        val slot = size.width / m.series.size
                                        val barW = (slot * 0.56f).coerceAtLeast(8f)
                                        m.series.forEachIndexed { i, pair ->
                                            val h = if (pair.second <= 0) 3f else (pair.second.toFloat() / maxV) * (size.height - 8f)
                                            val x = i * slot + (slot - barW) / 2f
                                            drawRoundRect(
                                                color = if (pair.second > 0 && pair.second == maxV) p.brand else p.inkMuted.copy(alpha = if (pair.second > 0) 0.55f else 0.22f),
                                                topLeft = Offset(x, size.height - h),
                                                size = Size(barW, h),
                                                cornerRadius = CornerRadius(barW / 3f, barW / 3f),
                                            )
                                        }
                                    }
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(m.series.first().first, color = p.inkMuted, fontSize = 11.sp)
                                    Text(m.series.last().first, color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }

                        Text(
                            "Only you can see analytics for your posts. Views exclude your own visits.",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                        )
                    }
                }
            }
        }
    }

    infoPopup?.let { (title, msg) ->
        AlertDialog(
            onDismissRequest = { infoPopup = null },
            containerColor = p.bgSubtle,
            title = { Text(title, color = p.inkPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) },
            text = { Text(msg, color = p.inkSecondary, fontSize = 14.sp, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = { infoPopup = null }) {
                    Text("Got it", color = p.brand, fontWeight = FontWeight.Bold)
                }
            },
        )
    }
}

@Composable
private fun EngagementCounterPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: Int,
    label: String,
) {
    val p = LocalKruzPalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(icon, contentDescription = label, tint = p.inkSecondary, modifier = Modifier.size(18.dp))
        Text(
            if (value >= 10_000) fmtCardCount(value) else String.format(Locale.US, "%,d", value),
            color = p.inkPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun PostMetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onInfo: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.clickable(onClick = onInfo),
        ) {
            Text(label, color = p.inkSecondary, fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
            AnalyticsInfoBadge()
        }
        Text(
            value,
            color = p.inkPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-0.5).sp,
            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun AnalyticsInfoBadge() {
    val p = LocalKruzPalette.current
    Box(
        modifier = Modifier
            .size(14.dp)
            .border(1.dp, p.inkMuted, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("i", color = p.inkMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
    }
}

fun parseHexColorOr(hex: String?, fallback: Color): Color {
    val clean = hex?.trim().orEmpty()
    if (!Regex("^#[0-9A-Fa-f]{6}$").matches(clean)) return fallback
    return runCatching { Color(android.graphics.Color.parseColor(clean)) }.getOrDefault(fallback)
}

private fun formatPostAnalyticsDate(iso: String): String {
    if (iso.isBlank()) return ""
    return runCatching {
        val clean = iso.replace(Regex("\\.\\d+"), "").replace("+00:00", "Z")
        val inFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val d = inFmt.parse(clean) ?: return@runCatching ""
        SimpleDateFormat("MMM d", Locale.US).format(d)
    }.getOrDefault("")
}
