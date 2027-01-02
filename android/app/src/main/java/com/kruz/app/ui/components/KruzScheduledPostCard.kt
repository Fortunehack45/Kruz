package com.kruz.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.DraftThreadItemPayload
import com.kruz.app.model.PostMediaItem
import com.kruz.app.model.ScheduledPostItem
import com.kruz.app.ui.theme.LocalKruzPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private fun parseScheduledIsoDate(iso: String?): Date? {
    if (iso.isNullOrBlank()) return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
    )
    for (pat in patterns) {
        val parsed = runCatching {
            SimpleDateFormat(pat, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(iso)
        }.getOrNull()
        if (parsed != null) return parsed
    }
    return null
}

fun formatScheduledLocalReadable(iso: String?): String {
    val d = parseScheduledIsoDate(iso) ?: return iso?.take(16)?.replace('T', ' ').orEmpty().ifBlank { "Scheduled" }
    return SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(d)
}

fun formatScheduledCountdown(iso: String?): String {
    val d = parseScheduledIsoDate(iso) ?: return ""
    val diffMin = ((d.time - System.currentTimeMillis()) / 60_000.0).roundToInt()
    return when {
        diffMin <= 0 -> "due soon"
        diffMin < 60 -> "in ${diffMin}m"
        diffMin < 24 * 60 -> "in ${(diffMin / 60.0).roundToInt()}h"
        else -> "in ${(diffMin / (24.0 * 60.0)).roundToInt()}d"
    }
}

/**
 * Shared connected vertical-rail thread preview used on both Draft and Scheduled multi-part cards.
 * Shows first 2 parts (or all 3 if length <= 3), with "Show N more" expand toggle when length > 3.
 */
@Composable
fun KruzThreadPreviewRail(
    items: List<DraftThreadItemPayload>,
    authorName: String,
    authorHandle: String,
    authorAvatarUrl: String?,
    authorIsSquare: Boolean = false,
    authorVerified: Boolean = false,
    authorIsOrg: Boolean = false,
    authorIsGov: Boolean = false,
    authorAffiliatedOrg: String? = null,
    authorAffiliatedOrgAvatarUrl: String? = null,
    statusLabel: String = "Scheduled",
    pollJson: org.json.JSONObject? = null,
    linkPreview: KruzLinkPreview? = null,
    showActionRow: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    var expanded by remember { mutableStateOf(false) }
    val safeItems = if (items.isNotEmpty()) items else listOf(DraftThreadItemPayload(body = "", mediaUrls = emptyList()))
    val visibleCount = if (expanded || safeItems.size <= 3) safeItems.size else 2
    val visible = safeItems.take(visibleCount)
    val hiddenCount = (safeItems.size - visible.size).coerceAtLeast(0)
    val cleanHandle = authorHandle.trim().removePrefix("@").ifBlank { "you" }
    val cleanName = authorName.trim().ifBlank { cleanHandle }
    val initials = remember(cleanName) {
        cleanName.split(Regex("\\s+")).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").take(2).ifBlank { "K" }
    }
    val videoExt = remember { Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE) }

    Column(modifier = modifier.fillMaxWidth()) {
        visible.forEachIndexed { idx, part ->
            val hasLineBelow = idx < visible.lastIndex || hiddenCount > 0
            val partText = if (idx == 0 && linkPreview != null) kruzStripPreviewUrl(part.body, linkPreview) else part.body
            val partMedia = part.mediaUrls.map { u -> PostMediaItem(url = u, isVideo = videoExt.containsMatchIn(u)) }

            val avatarSize = if (idx == 0) 38.dp else 30.dp
            val railColor = p.borderStrong
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        if (hasLineBelow) {
                            val railX = 19.dp.toPx()
                            val startY = (avatarSize + 4.dp).toPx()
                            val endY = size.height - 4.dp.toPx()
                            if (endY > startY) {
                                drawLine(
                                    color = railColor,
                                    start = Offset(railX, startY),
                                    end = Offset(railX, endY),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier.width(38.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    KruzAvatar(
                        initials = initials,
                        colorHex = 0xFF2E323B,
                        avatarUrl = authorAvatarUrl,
                        isSquare = authorIsSquare,
                        isSelfAvatar = true,
                        size = avatarSize,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = if (hasLineBelow) 12.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            cleanName,
                            color = p.inkPrimary,
                            fontSize = if (idx == 0) 14.5.sp else 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (authorVerified || authorIsOrg || authorIsGov) {
                            VerifiedBadge(size = if (idx == 0) 13.dp else 11.5.dp, isOrg = authorIsOrg, isGov = authorIsGov)
                        }
                        if (!authorAffiliatedOrg.isNullOrBlank()) {
                            KruzAffiliateBadge(orgName = authorAffiliatedOrg, avatarUrl = authorAffiliatedOrgAvatarUrl, size = if (idx == 0) 13.5.dp else 12.dp)
                        }
                        Text(
                            "@$cleanHandle · ${if (idx == 0) statusLabel else "${idx + 1}/${safeItems.size}"}",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (partText.isNotBlank()) {
                        KruzRichText(
                            text = partText,
                            color = p.inkPrimary,
                            fontSize = 14.25.sp,
                            lineHeight = 20.sp,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (partMedia.isNotEmpty()) {
                        KruzMediaGrid(media = partMedia, maxHeightDp = if (idx == 0) 210.dp else 155.dp)
                    }
                    if (idx == 0) {
                        pollJson?.optJSONArray("options")?.let { opts ->
                            if (opts.length() >= 2) {
                                Column(
                                    modifier = Modifier.padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    for (i in 0 until minOf(opts.length(), 4)) {
                                        val rawOpt = opts.opt(i)
                                        val lbl = when (rawOpt) {
                                            is org.json.JSONObject -> rawOpt.optString("label", "Option ${i + 1}")
                                            is String -> rawOpt
                                            else -> "Option ${i + 1}"
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(34.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(p.bgCard)
                                                .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                                .padding(horizontal = 12.dp),
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            Text(lbl, color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    Text("Poll starts when published", color = p.inkMuted, fontSize = 11.sp)
                                }
                            }
                        }
                        linkPreview?.let { lp ->
                            KruzLinkPreviewCard(preview = lp, compact = true)
                        }
                        if (showActionRow && safeItems.size == 1) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 6.dp).alpha(0.42f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                                Icon(KruzIcons.Heart, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                                Icon(KruzIcons.Repeat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                                KzCoinMark(size = 14.dp)
                                Icon(KruzIcons.BookmarkSimple, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                                Icon(KruzIcons.Export, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
        if (hiddenCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.Center) {
                    Text("•••", color = p.inkMuted, fontSize = 11.sp)
                }
                Text(
                    "Show $hiddenCount more ${if (hiddenCount == 1) "post" else "posts"}",
                    color = p.brand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        } else if (expanded && safeItems.size > 3) {
            Text(
                "Show less",
                color = p.inkMuted,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(start = 48.dp, top = 6.dp)
                    .clickable { expanded = false },
            )
        }
    }
}

/**
 * Shared native-style preview card for scheduled Pulse, Squad, and Reel posts.
 * Used identically inside Creator Studio and Compose Drafts & Scheduled Manager.
 */
@Composable
fun KruzScheduledPostCard(
    item: ScheduledPostItem,
    authorName: String,
    authorHandle: String,
    authorAvatarUrl: String?,
    authorIsSquare: Boolean = false,
    authorVerified: Boolean = false,
    authorIsOrg: Boolean = false,
    authorIsGov: Boolean = false,
    authorAffiliatedOrg: String? = null,
    authorAffiliatedOrgAvatarUrl: String? = null,
    communities: List<CommunityItem> = emptyList(),
    onEdit: () -> Unit,
    onReschedule: () -> Unit,
    onPublishNow: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val kindNorm = item.kind.lowercase()
    val kindLabel = when (kindNorm) {
        "squad" -> "Squad"
        "reel" -> "Reel"
        else -> "Post"
    }
    val readableWhen = remember(item.scheduledFor) { formatScheduledLocalReadable(item.scheduledFor) }
    val countdown = remember(item.scheduledFor) { formatScheduledCountdown(item.scheduledFor) }
    val cleanHandle = authorHandle.trim().removePrefix("@").ifBlank { "you" }
    val cleanName = authorName.trim().ifBlank { cleanHandle }
    val initials = remember(cleanName) {
        cleanName.split(Regex("\\s+")).mapNotNull { it.firstOrNull()?.uppercaseChar() }.joinToString("").take(2).ifBlank { "K" }
    }
    val resolvedMedia = remember(item.mediaItems, item.mediaUrls) { item.resolvedMediaItems }
    val displayBody = remember(item.body, item.linkPreview) {
        if (item.linkPreview != null) kruzStripPreviewUrl(item.body, item.linkPreview) else item.body
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp)),
    ) {
        // Schedule Metadata Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(p.bgCard)
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(KruzIcons.Clock, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.5.dp))
                Text(
                    readableWhen,
                    color = p.inkPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (countdown.isNotBlank()) {
                    Text(
                        "· $countdown",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Text(
                kindLabel,
                color = p.inkSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(p.bgCanvas)
                    .border(1.dp, p.borderHairline, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 2.dp),
            )
        }
        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

        // Native Feed-Style Preview Body
        Box(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
            when (kindNorm) {
                "squad" -> {
                    val slug = item.communitySlug?.takeIf { it.isNotBlank() } ?: "k/general"
                    val comm = communities.firstOrNull { it.slug.equals(slug, ignoreCase = true) }
                    val commBg = Color(comm?.accentHex ?: 0xFF2C2C32)
                    val commMono = slug.removePrefix("k/").removePrefix("K/").take(2).uppercase().ifBlank { "k/" }
                    val isAnon = item.anonymousMask || item.flair.equals("Anonymous", ignoreCase = true)

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (!comm?.avatarUrl.isNullOrBlank()) {
                                KruzMediaImage(
                                    resId = null,
                                    url = comm?.avatarUrl,
                                    contentDescription = slug,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(28.dp).clip(CircleShape).background(commBg),
                                )
                            } else {
                                Box(
                                    modifier = Modifier.size(28.dp).clip(CircleShape).background(commBg),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(commMono, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(slug, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        if (isAnon) "Anonymous" else "u/$cleanHandle",
                                        color = p.inkMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                    )
                                    if (!isAnon && (authorVerified || authorIsOrg || authorIsGov)) {
                                        VerifiedBadge(size = 11.5.dp, isOrg = authorIsOrg, isGov = authorIsGov)
                                    }
                                    if (!isAnon && !authorAffiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = authorAffiliatedOrg, avatarUrl = authorAffiliatedOrgAvatarUrl, size = 12.dp)
                                    }
                                    Text("· Scheduled", color = p.inkMuted, fontSize = 11.5.sp)
                                }
                            }
                            if (!item.flair.isNullOrBlank()) {
                                KruzFlairPill(name = item.flair, bgColorHex = null, textColorHex = null)
                            }
                        }

                        if (!item.title.isNullOrBlank()) {
                            Text(
                                item.title,
                                color = p.inkPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                lineHeight = 20.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (displayBody.isNotBlank()) {
                            KruzRichText(
                                text = displayBody,
                                color = p.inkSecondary,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (resolvedMedia.isNotEmpty()) {
                            KruzMediaGrid(media = resolvedMedia, maxHeightDp = 210.dp)
                        }
                        item.linkPreview?.let { lp ->
                            KruzLinkPreviewCard(preview = lp, compact = true)
                        }
                        // Subtle non-interactive Squad engagement preview
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp).alpha(0.45f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(KruzIcons.ArrowUpBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(12.dp))
                                Text("0", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                Text("0", color = p.inkMuted, fontSize = 12.sp)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(KruzIcons.Repeat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                Text("0", color = p.inkMuted, fontSize = 12.sp)
                            }
                            Spacer(Modifier.weight(1f))
                            Icon(KruzIcons.ShareFat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                        }
                    }
                }

                "reel" -> {
                    val mediaItem = resolvedMedia.firstOrNull()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(136.dp)
                                .aspectRatio(9f / 16f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF0C0D12))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp)),
                        ) {
                            if (mediaItem?.url != null) {
                                KruzMediaImage(
                                    resId = mediaItem.resId,
                                    url = mediaItem.url,
                                    contentDescription = item.body.ifBlank { "Scheduled reel" },
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color(0x33000000), Color.Transparent, Color(0xD9000000)),
                                        ),
                                    ),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x88000000)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 6.dp, bottom = 52.dp)
                                    .alpha(0.75f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Icon(KruzIcons.HeartFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Icon(KruzIcons.ChatCircleDotsFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Icon(KruzIcons.ShareFatFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                            }
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(start = 8.dp, end = 24.dp, bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    KruzAvatar(
                                        initials = initials,
                                        colorHex = 0xFF2E323B,
                                        avatarUrl = authorAvatarUrl,
                                        isSquare = authorIsSquare,
                                        isSelfAvatar = true,
                                        size = 18.dp,
                                    )
                                    Text(
                                        "@$cleanHandle",
                                        color = Color.White,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (authorVerified || authorIsOrg || authorIsGov) {
                                        VerifiedBadge(size = 10.dp, isOrg = authorIsOrg, isGov = authorIsGov)
                                    }
                                    if (!authorAffiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = authorAffiliatedOrg, avatarUrl = authorAffiliatedOrgAvatarUrl, size = 10.dp)
                                    }
                                }
                                if (item.body.isNotBlank()) {
                                    Text(
                                        item.body,
                                        color = Color.White.copy(alpha = 0.92f),
                                        fontSize = 10.5.sp,
                                        lineHeight = 13.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(10.dp))
                                    Text(
                                        item.soundTitle?.takeIf { it.isNotBlank() } ?: "Original audio",
                                        color = Color.White.copy(alpha = 0.8f),
                                        fontSize = 9.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f).padding(top = 2.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(cleanName, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if (authorVerified || authorIsOrg || authorIsGov) {
                                    VerifiedBadge(size = 12.5.dp, isOrg = authorIsOrg, isGov = authorIsGov)
                                }
                                if (!authorAffiliatedOrg.isNullOrBlank()) {
                                    KruzAffiliateBadge(orgName = authorAffiliatedOrg, avatarUrl = authorAffiliatedOrgAvatarUrl, size = 13.dp)
                                }
                            }
                            Text("Reel preview", color = p.inkMuted, fontSize = 12.sp)
                            Text(
                                item.body.ifBlank { "No caption added yet" },
                                color = if (item.body.isNotBlank()) p.inkPrimary else p.inkMuted,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Icon(KruzIcons.MusicNotesFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                                Text(
                                    item.soundTitle?.takeIf { it.isNotBlank() } ?: "Original audio",
                                    color = p.inkSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                else -> {
                    val railItems = if (item.threadItems.isNotEmpty()) {
                        item.threadItems
                    } else {
                        listOf(DraftThreadItemPayload(body = item.body, mediaUrls = resolvedMedia.mapNotNull { it.url }))
                    }
                    KruzThreadPreviewRail(
                        items = railItems,
                        authorName = cleanName,
                        authorHandle = cleanHandle,
                        authorAvatarUrl = authorAvatarUrl,
                        authorIsSquare = authorIsSquare,
                        authorVerified = authorVerified,
                        authorIsOrg = authorIsOrg,
                        authorIsGov = authorIsGov,
                        authorAffiliatedOrg = authorAffiliatedOrg,
                        authorAffiliatedOrgAvatarUrl = authorAffiliatedOrgAvatarUrl,
                        statusLabel = "Scheduled",
                        pollJson = item.pollJson,
                        linkPreview = item.linkPreview,
                        showActionRow = true,
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

        // Bottom Action Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(p.btnSolidBg)
                    .clickable(onClick = onEdit)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.PencilSimpleLine, contentDescription = null, tint = p.btnSolidInk, modifier = Modifier.size(13.dp))
                Text("Edit", color = p.btnSolidInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .border(1.dp, p.borderHairline, CircleShape)
                    .clickable(onClick = onReschedule)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(13.dp))
                Text("Reschedule", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(p.emerald.copy(alpha = 0.14f))
                    .clickable(onClick = onPublishNow)
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.PaperPlaneRightFill, contentDescription = null, tint = p.emerald, modifier = Modifier.size(12.dp))
                Text("Publish", color = p.emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.XBold, contentDescription = "Delete", tint = p.crimson, modifier = Modifier.size(13.dp))
            }
        }
    }
}
