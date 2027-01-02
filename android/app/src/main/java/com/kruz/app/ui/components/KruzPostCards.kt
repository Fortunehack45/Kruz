package com.kruz.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.kruz.app.data.KruzSupabaseClient
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.PollData
import com.kruz.app.model.PostMediaItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.PulseReplyItem
import com.kruz.app.model.QuotedPostSnapshot
import com.kruz.app.model.SquadCommentItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.ui.theme.LocalKruzPalette
import java.text.NumberFormat
import java.util.Locale

/** Crash-safe compact counter formatter: floors <=0 to "0", clean K / M / B boundaries, zero overflow. */
fun fmtCardCount(n: Int): String {
    if (n <= 0) return "0"
    val v = n.toDouble()
    return when {
        n < 1_000 -> n.toString()
        n < 999_950 -> {
            val k = v / 1_000.0
            if (k >= 100.0) "${kotlin.math.floor(k + 0.5).toInt()}K"
            else {
                val s = String.format(Locale.US, "%.1f", k)
                if (s.endsWith(".0")) "${s.dropLast(2)}K" else "${s}K"
            }
        }
        n < 999_950_000 -> {
            val m = v / 1_000_000.0
            if (m >= 100.0) "${kotlin.math.floor(m + 0.5).toInt()}M"
            else {
                val s = String.format(Locale.US, "%.1f", m)
                if (s.endsWith(".0")) "${s.dropLast(2)}M" else "${s}M"
            }
        }
        else -> {
            val b = v / 1_000_000_000.0
            val s = String.format(Locale.US, "%.1f", b)
            if (s.endsWith(".0")) "${s.dropLast(2)}B" else "${s}B"
        }
    }
}

/** Reddit-style compact score formatter: never displays negatives (visual floor at 0), lowercase k, uppercase M, no trailing .0. */
internal fun formatVoteScore(score: Int): String {
    val n = score.coerceAtLeast(0)
    return when {
        n < 1_000 -> n.toString()
        n < 100_000 -> {
            val tenths = (n / 100)
            val whole = tenths / 10
            val frac = tenths % 10
            if (frac == 0) "${whole}k" else "${whole}.${frac}k"
        }
        n < 1_000_000 -> "${n / 1_000}k"
        else -> {
            val tenths = (n / 100_000)
            val whole = tenths / 10
            val frac = tenths % 10
            if (frac == 0) "${whole}M" else "${whole}.${frac}M"
        }
    }
}

fun pulseReplyTreeCount(list: List<PulseReplyItem>): Int =
    list.sumOf { 1 + pulseReplyTreeCount(it.replies) }

fun squadCommentTreeCount(c: SquadCommentItem): Int =
    1 + c.children.sumOf { squadCommentTreeCount(it) }

fun squadTotalComments(item: SquadThreadItem): Int =
    item.commentCount + item.comments.sumOf { squadCommentTreeCount(it) }

@Composable
fun KruzPollCard(
    poll: PollData,
    onVote: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val maxVotes = poll.options.maxOfOrNull { it.votes } ?: 0
    val voted = poll.userVotedId != null
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        poll.options.forEach { opt ->
            val pct = if (poll.totalVotes > 0) (opt.votes * 100) / poll.totalVotes else 0
            val isChoice = poll.userVotedId == opt.id
            val isWinner = voted && opt.votes == maxVotes
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.bgCard)
                    .clickable { onVote(opt.id) },
            ) {
                if (voted) {
                    val animFrac by animateFloatAsState(
                        targetValue = (pct / 100f).coerceIn(0f, 1f),
                        animationSpec = tween(240),
                        label = "pollBar",
                    )
                    val barColor = when {
                        isChoice -> p.brand.copy(alpha = if (p.isDark) 0.28f else 0.20f)
                        isWinner -> p.inkPrimary.copy(alpha = 0.09f)
                        else -> p.inkPrimary.copy(alpha = 0.05f)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animFrac)
                            .background(barColor),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            opt.label,
                            color = p.inkPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = if (!voted || isWinner) FontWeight.SemiBold else FontWeight.Medium,
                        )
                        if (isChoice) Icon(KruzIcons.CheckCircleFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(15.dp))
                    }
                    if (voted) {
                        Text("$pct%", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text(
            "${NumberFormat.getNumberInstance(Locale.US).format(poll.totalVotes)} votes · ${poll.endsIn}",
            color = p.inkMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
fun EmbeddedQuoteCard(
    quote: QuotedPostSnapshot,
    currentUserId: String? = null,
    activeSpaceId: String? = null,
    compactMedia: Boolean = false,
    onJoinSpace: (com.kruz.app.model.SpaceItem) -> Unit = {},
    onStartScheduledSpace: (com.kruz.app.model.SpaceItem) -> Unit = {},
    onToggleSpaceReminder: (com.kruz.app.model.SpaceItem) -> Unit = {},
    onOpenHost: (String) -> Unit = {},
    onClick: (QuotedPostSnapshot) -> Unit,
) {
    val p = LocalKruzPalette.current
    if (quote.isDeleted) {
        KruzInlinePostTombstone(reason = PostTombstoneReason.fromServer(quote.deletedReason))
        return
    }
    if (quote.authorSuspended) {
        KruzInlinePostTombstone(reason = PostTombstoneReason.AUTHOR_SUSPENDED)
        return
    }
    val qMedia = if (quote.mediaItems.isNotEmpty()) quote.mediaItems else quote.imageRes?.let { listOf(PostMediaItem(it)) } ?: emptyList()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgCanvas)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .clickable { onClick(quote) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (qMedia.isNotEmpty()) 10.dp else 11.dp,
                    bottom = if (qMedia.isNotEmpty()) 8.dp else 12.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(if (qMedia.isNotEmpty()) 5.dp else 6.dp),
        ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            KruzAvatar(
                initials = quote.initials,
                colorHex = quote.accentHex,
                drawableRes = quote.avatarRes,
                avatarUrl = quote.avatarUrl,
                size = 18.dp,
                isSquare = quote.isSquareAvatar,
            )
            Text(quote.authorName, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (quote.verified) VerifiedBadge(size = 12.dp, isOrg = quote.isSquareAvatar, isGov = quote.isGov)
            if (!quote.affiliatedOrg.isNullOrBlank()) {
                KruzAffiliateBadge(orgName = quote.affiliatedOrg, avatarUrl = quote.affiliatedOrgAvatarUrl, size = 12.5.dp)
            }
            if (quote.isComment) {
                Text(
                    "Comment",
                    color = p.brand,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.brand.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            Text(
                "@${quote.handle}${if (quote.timeAgo.isNotBlank()) " · ${quote.timeAgo}" else ""}",
                color = p.inkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (quote.body.isNotBlank() && !(compactMedia && qMedia.isNotEmpty())) {
            Text(quote.body, color = p.inkSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = if (qMedia.isNotEmpty()) 3 else 4, overflow = TextOverflow.Ellipsis)
        }
        if (compactMedia && qMedia.isNotEmpty()) {
            // X-style compact quote media row when outer post already has media (left square thumbnail + +N badge + text)
            val firstMedia = qMedia[0]
            val extra = (qMedia.size - 1).coerceAtLeast(0)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(p.bgSubtle)
                        .border(0.5.dp, p.borderHairline, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    KruzMediaImage(
                        resId = firstMedia.resId,
                        url = firstMedia.thumbnailUrl ?: firstMedia.url,
                        contentDescription = firstMedia.altText.ifBlank { "Quoted media" },
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        maxDecodeDim = 256,
                        modifier = Modifier.fillMaxSize(),
                    )
                    if (extra > 0) {
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color(0x88000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+$extra", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    } else if (firstMedia.isVideo) {
                        Box(
                            modifier = Modifier.size(26.dp).clip(CircleShape).background(Color(0xAA000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                        }
                    }
                }
                Text(
                    quote.body.ifBlank { if (qMedia.size > 1) "${qMedia.size} attachments" else if (firstMedia.isVideo) "Video" else "Photo" },
                    color = p.inkSecondary,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (quote.space != null) {
            KruzEmbeddedSpaceCard(
                space = quote.space,
                currentUserId = currentUserId,
                activeSpaceId = activeSpaceId,
                onJoin = onJoinSpace,
                onStartScheduled = onStartScheduledSpace,
                onToggleReminder = onToggleSpaceReminder,
                onOpenHost = onOpenHost,
            )
        }
        }
        if (qMedia.isNotEmpty() && !compactMedia) {
            KruzMediaGrid(
                media = qMedia,
                maxHeightDp = 180.dp,
                flush = true,
                postId = quote.id,
                authorName = quote.authorName,
                authorHandle = quote.handle,
                authorAvatarUrl = quote.avatarUrl,
                authorIsSquare = quote.isSquareAvatar,
                authorVerified = quote.verified,
                authorIsOrg = quote.isSquareAvatar,
                authorIsGov = quote.isGov,
                authorAffiliatedOrg = quote.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = quote.affiliatedOrgAvatarUrl,
                caption = quote.body,
            )
        }
    }
}

/** Canonical Kruz Pulse post card used identically across Home, Profile, Bookmarks, and Search. */
@Composable
fun KruzPulsePostCard(
    post: PulsePostItem,
    currentUserHandle: String = "",
    @DrawableRes selfAvatarRes: Int? = null,
    isPinned: Boolean = false,
    repostBannerText: String? = null,
    menuActions: List<KruzMenuAction> = emptyList(),
    onOpenPost: (String) -> Unit,
    onOpenQuotedPost: (QuotedPostSnapshot) -> Unit = { q -> onOpenPost(q.parentPostId?.takeIf { it.isNotBlank() } ?: q.id) },
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    onToggleLike: (String) -> Unit = {},
    onOpenRepostMenu: (PulsePostItem) -> Unit = {},
    onToggleBookmark: (String) -> Unit = {},
    onOpenPostMarket: (PulsePostItem) -> Unit = {},
    onOpenShareSheet: (PulsePostItem) -> Unit = {},
    onVotePoll: (String, String) -> Unit = { _, _ -> },
    onOpenPostAnalytics: ((String) -> Unit)? = null,
    onEditPost: ((PulsePostItem) -> Unit)? = null,
    onOpenEditHistory: ((PulsePostItem) -> Unit)? = null,
    currentUserId: String? = null,
    activeSpaceId: String? = null,
    onJoinSpace: (com.kruz.app.model.SpaceItem) -> Unit = {},
    onStartScheduledSpace: (com.kruz.app.model.SpaceItem) -> Unit = {},
    onToggleSpaceReminder: (com.kruz.app.model.SpaceItem) -> Unit = {},
    viewCountOverride: Int? = null,
    horizontalPadding: androidx.compose.ui.unit.Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val isSelfPost = currentUserHandle.isNotBlank() && post.handle.equals(currentUserHandle, ignoreCase = true)
    fun openAuthorProfile(targetPostId: String, handle: String) {
        if (handle.isNotBlank() && (currentUserHandle.isBlank() || !handle.equals(currentUserHandle, ignoreCase = true))) {
            scope.launch { KruzSupabaseClient.recordPostAnalyticsEvent(targetPostId, "profile_visit") }
        }
        onOpenProfile(handle)
    }

    @Composable
    fun PulsePartBody(part: PulsePostItem) {
        val partRepostTotal = part.reposts + part.quotes
        val partReplyTotal = pulseReplyTreeCount(part.replies)
        val partDisplayBody = if (part.linkPreview != null && part.quotedPost == null) {
            kruzStripPreviewUrl(part.body, part.linkPreview)
        } else part.body
        if (partDisplayBody.isNotBlank()) {
            var expanded by remember(part.id) { mutableStateOf(false) }
            val isLongBody = partDisplayBody.length > 260 || partDisplayBody.count { it == '\n' } >= 5
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                KruzRichText(
                    text = partDisplayBody,
                    color = p.inkPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    maxLines = if (isLongBody && !expanded) 5 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis,
                    onMentionClick = { onOpenProfile(it) },
                    onHashtagClick = { onSearchHashtag("#$it") },
                    onCommunityClick = onOpenCommunity,
                    onTextClick = { onOpenPost(part.id) },
                )
                if (isLongBody) {
                    Text(
                        text = if (expanded) "Show less" else "Read more",
                        color = p.brand,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { expanded = !expanded }
                            .padding(vertical = 2.dp),
                    )
                }
            }
        }

        val media = part.effectiveMedia
        if (media.isNotEmpty()) {
            KruzMediaGrid(
                media = media,
                maxHeightDp = 420.dp,
                authorName = part.authorName,
                postId = part.id,
                authorHandle = part.handle,
                authorAvatarUrl = part.avatarUrl,
                authorIsSquare = part.isSquareAvatar,
                authorVerified = part.verified,
                authorIsOrg = part.isSquareAvatar,
                authorIsGov = part.isGov,
                authorAffiliatedOrg = part.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = part.affiliatedOrgAvatarUrl,
                caption = part.body,
                likes = part.likes,
                reposts = partRepostTotal,
                replies = partReplyTotal,
                liked = part.liked,
                reposted = part.reposted,
                bookmarked = part.bookmarked,
            )
        } else if (part.poll != null) {
            KruzPollCard(part.poll) { optId -> onVotePoll(part.id, optId) }
        }

        if (part.space != null) {
            KruzEmbeddedSpaceCard(
                space = part.space,
                currentUserId = currentUserId,
                activeSpaceId = activeSpaceId,
                onJoin = onJoinSpace,
                onStartScheduled = onStartScheduledSpace,
                onToggleReminder = onToggleSpaceReminder,
                onOpenHost = onOpenProfile,
            )
        }

        if (part.linkPreview != null && part.quotedPost == null) {
            KruzLinkPreviewCard(
                preview = part.linkPreview,
                compact = true,
            )
        }

        if (part.quotedPost != null) {
            EmbeddedQuoteCard(
                quote = part.quotedPost,
                currentUserId = currentUserId,
                activeSpaceId = activeSpaceId,
                compactMedia = media.isNotEmpty(),
                onJoinSpace = onJoinSpace,
                onStartScheduledSpace = onStartScheduledSpace,
                onToggleSpaceReminder = onToggleSpaceReminder,
                onOpenHost = onOpenProfile,
            ) { q -> onOpenQuotedPost(q) }
        }
    }

    @Composable
    fun PulsePartActions(part: PulsePostItem) {
        val partRepostTotal = part.reposts + part.quotes
        val partReplyTotal = pulseReplyTreeCount(part.replies)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(modifier = Modifier.clickable { onOpenPost(part.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(KruzIcons.ChatCircle, contentDescription = "Reply", tint = p.inkSecondary, modifier = Modifier.size(18.dp))
                    if (partReplyTotal > 0) Text(fmtCardCount(partReplyTotal), color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
                Row(modifier = Modifier.clickable { onToggleLike(part.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (part.liked) KruzIcons.HeartFill else KruzIcons.Heart, contentDescription = "Like", tint = if (part.liked) p.brand else p.inkSecondary, modifier = Modifier.size(18.dp))
                    Text(fmtCardCount(part.likes), color = if (part.liked) p.brand else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
                Row(modifier = Modifier.clickable { onOpenRepostMenu(part) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (part.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat, contentDescription = "Repost or quote", tint = if (part.reposted) p.emerald else p.inkSecondary, modifier = Modifier.size(18.dp))
                    Text(fmtCardCount(partRepostTotal), color = if (part.reposted) p.emerald else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
                val displayViews = if (part.id == post.id && viewCountOverride != null) viewCountOverride else part.views
                val canOpenPartAnalytics = isSelfPost && onOpenPostAnalytics != null
                Row(
                    modifier = if (canOpenPartAnalytics) {
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { onOpenPostAnalytics?.invoke(part.id) }.padding(horizontal = 2.dp, vertical = 2.dp)
                    } else {
                        Modifier
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                ) {
                    Icon(KruzIcons.ViewsBars, contentDescription = if (canOpenPartAnalytics) "View post analytics ($displayViews views)" else "$displayViews views", tint = p.inkSecondary, modifier = Modifier.size(15.5.dp))
                    Text(fmtCardCount(displayViews), color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                KruzMarketPill(onClick = { onOpenPostMarket(part) })
                Icon(
                    if (part.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                    contentDescription = "Bookmark",
                    tint = if (part.bookmarked) p.brand else p.inkSecondary,
                    modifier = Modifier.size(17.dp).clickable { onToggleBookmark(part.id) },
                )
                Icon(KruzIcons.Export, contentDescription = "Share", tint = p.inkSecondary, modifier = Modifier.size(17.dp).clickable { onOpenShareSheet(part) })
            }
        }
    }

    val hasThread = post.threadChildren.isNotEmpty()
    val inlineParts = if (hasThread) listOf(post) + post.threadChildren.take(1) else emptyList()
    val hasMoreParts = post.threadChildren.size >= 2
    val railColor = p.borderStrong

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .clip(RoundedCornerShape(20.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
            .clickable { onOpenPost(post.id) }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(if (hasThread) 0.dp else 11.dp),
    ) {
        if (isPinned) {
            Row(
                modifier = if (hasThread) Modifier.padding(bottom = 10.dp) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.PushPinFill, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(12.dp))
                Text("Pinned", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
        } else if (!repostBannerText.isNullOrBlank()) {
            Row(
                modifier = if (hasThread) Modifier.padding(bottom = 10.dp) else Modifier,
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.RepeatBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(12.dp))
                Text(repostBannerText, color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            }
        }

        if (!hasThread) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Box(modifier = Modifier.clickable { openAuthorProfile(post.id, post.handle) }) {
                    KruzAvatar(
                        initials = post.initials,
                        colorHex = post.accentHex,
                        drawableRes = if (isSelfPost && selfAvatarRes != null) selfAvatarRes else post.avatarRes,
                        avatarUrl = post.avatarUrl,
                        isSelfAvatar = isSelfPost,
                        size = 38.dp,
                        isSquare = post.isSquareAvatar,
                    )
                }
                Column(modifier = Modifier.weight(1f).clickable { openAuthorProfile(post.id, post.handle) }) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(post.authorName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (post.verified) VerifiedBadge(size = 13.5.dp, isOrg = post.isSquareAvatar, isGov = post.isGov)
                        if (!post.affiliatedOrg.isNullOrBlank()) {
                            KruzAffiliateBadge(
                                orgName = post.affiliatedOrg,
                                avatarUrl = post.affiliatedOrgAvatarUrl,
                                size = 14.dp,
                                onClick = { onOpenProfile(post.affiliatedOrg.removePrefix("@")) },
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("@${post.handle} · ${post.timeAgo}", color = p.inkMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (!post.editedAt.isNullOrBlank() || post.editCount > 0) {
                            Text(
                                "· Edited",
                                color = p.inkMuted,
                                fontSize = 11.5.sp,
                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                                modifier = Modifier.clickable(enabled = onOpenEditHistory != null) { onOpenEditHistory?.invoke(post) },
                            )
                        }
                    }
                }
                if (menuActions.isNotEmpty()) {
                    KruzMoreMenu(items = menuActions, iconSize = 19.dp)
                }
            }

            PulsePartBody(post)
            PulsePartActions(post)
        } else {
            // Connected X-style thread view (drawBehind vertical rail — zero IntrinsicSize crash risk)
            inlineParts.forEachIndexed { idx, part ->
                val drawRailDown = idx < inlineParts.lastIndex || hasMoreParts
                val partIsSelf = currentUserHandle.isNotBlank() && part.handle.equals(currentUserHandle, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            if (drawRailDown) {
                                val railX = 19.dp.toPx()
                                val startY = 43.dp.toPx()
                                if (size.height > startY) {
                                    drawLine(
                                        color = railColor,
                                        start = Offset(railX, startY),
                                        end = Offset(railX, size.height),
                                        strokeWidth = 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                            }
                        }
                        .clickable { onOpenPost(part.id) }
                        .padding(bottom = if (drawRailDown) 14.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(modifier = Modifier.width(38.dp).clickable { openAuthorProfile(part.id, part.handle) }) {
                        KruzAvatar(
                            initials = part.initials,
                            colorHex = part.accentHex,
                            drawableRes = if (partIsSelf && selfAvatarRes != null) selfAvatarRes else part.avatarRes,
                            avatarUrl = part.avatarUrl,
                            isSelfAvatar = partIsSelf,
                            size = 38.dp,
                            isSquare = part.isSquareAvatar,
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).clickable { openAuthorProfile(part.id, part.handle) }) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(part.authorName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (part.verified) VerifiedBadge(size = 13.5.dp, isOrg = part.isSquareAvatar, isGov = part.isGov)
                                    if (!part.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(
                                            orgName = part.affiliatedOrg,
                                            avatarUrl = part.affiliatedOrgAvatarUrl,
                                            size = 14.dp,
                                            onClick = { onOpenProfile(part.affiliatedOrg.removePrefix("@")) },
                                        )
                                    }
                                }
                                Text("@${part.handle} · ${part.timeAgo}", color = p.inkMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (idx == 0 && menuActions.isNotEmpty()) {
                                KruzMoreMenu(items = menuActions, iconSize = 19.dp)
                            }
                        }
                        PulsePartBody(part)
                        PulsePartActions(part)
                    }
                }
            }

            if (hasMoreParts) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clickable { onOpenPost(post.id) },
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.Center) {
                        KruzAvatar(
                            initials = post.initials,
                            colorHex = post.accentHex,
                            drawableRes = if (isSelfPost && selfAvatarRes != null) selfAvatarRes else post.avatarRes,
                            avatarUrl = post.avatarUrl,
                            isSelfAvatar = isSelfPost,
                            size = 22.dp,
                            isSquare = post.isSquareAvatar,
                        )
                    }
                    Text(
                        "Show this thread",
                        color = p.brand,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

/** Canonical Kruz Squad post card used identically across Squads feed, Community page, Profile, Bookmarks, and Search. */
@Composable
fun KruzSquadPostCard(
    item: SquadThreadItem,
    communities: List<CommunityItem> = emptyList(),
    currentUserHandle: String = "",
    showJoinButton: Boolean = true,
    canOpenCrosspostSource: Boolean = false,
    menuActions: List<KruzMenuAction> = emptyList(),
    onOpenPost: (String) -> Unit,
    onOpenCommunity: (String) -> Unit = {},
    onClickFlair: ((String, String) -> Unit)? = null,
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onToggleJoin: (String) -> Unit = {},
    onVote: (String, Int) -> Unit = { _, _ -> },
    onOpenRepostMenu: (SquadThreadItem) -> Unit = {},
    onOpenPostMarket: (SquadThreadItem) -> Unit = {},
    onOpenShareSheet: (SquadThreadItem) -> Unit = {},
    onOpenPostAnalytics: ((String) -> Unit)? = null,
    onEditPost: ((SquadThreadItem) -> Unit)? = null,
    onOpenEditHistory: ((SquadThreadItem) -> Unit)? = null,
    onUncrosspost: (SquadThreadItem) -> Unit = {},
    horizontalPadding: androidx.compose.ui.unit.Dp = 14.dp,
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val scope = rememberCoroutineScope()
    val count = squadTotalComments(item)
    val voteBg = when (item.userVote) { 1 -> p.brand; -1 -> p.downvote; else -> p.bgCard }
    val voteInk = if (item.userVote != 0) Color.White else p.inkPrimary
    val cardIsAnon = item.anonymousMask || item.flair.equals("Anonymous", ignoreCase = true)
    val isSelfSquad = currentUserHandle.isNotBlank() && item.author.equals(currentUserHandle, ignoreCase = true)
    val commAvatarUrl = item.communityAvatarUrl
        ?: communities.find { it.slug.equals(item.community, ignoreCase = true) }?.avatarUrl

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .clip(RoundedCornerShape(20.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
            .clickable { onOpenPost(item.id) }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).clickable { onOpenCommunity(item.community) },
            ) {
                KruzAvatar(item.communityMono, item.communityBg, item.communityAvatarRes, avatarUrl = commAvatarUrl, size = 26.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f, fill = false)) {
                    Text("${item.community} · ${item.timeAgo}", color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!item.editedAt.isNullOrBlank() || item.editCount > 0) {
                        Text(
                            "· Edited",
                            color = p.inkMuted,
                            fontSize = 11.5.sp,
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                            modifier = Modifier.clickable(enabled = onOpenEditHistory != null) { onOpenEditHistory?.invoke(item) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (showJoinButton) {
                    Text(
                        if (item.joined) "Joined" else "Join",
                        color = if (item.joined) p.inkMuted else p.inkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { onToggleJoin(item.id) }
                            .padding(horizontal = 13.dp, vertical = 5.dp),
                    )
                }
                if (menuActions.isNotEmpty()) {
                    KruzMoreMenu(items = menuActions, iconSize = 18.dp, tint = p.inkSecondary)
                }
            }
        }
        if (!cardIsAnon) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.clickable {
                    if (!isSelfSquad && item.author.isNotBlank()) {
                        scope.launch { KruzSupabaseClient.recordPostAnalyticsEvent(item.id, "profile_visit") }
                    }
                    onOpenProfile(item.author)
                },
            ) {
                KruzAvatar(
                    initials = item.author.take(2),
                    colorHex = 0xFF2C2C32,
                    drawableRes = null,
                    avatarUrl = item.authorAvatarUrl,
                    size = 18.dp,
                    isSquare = item.authorIsSquare,
                )
                Text(
                    "u/${item.author}",
                    color = p.inkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.authorVerified) {
                    VerifiedBadge(size = 11.5.dp, isOrg = item.authorIsSquare, isGov = item.authorIsGov)
                }
                if (!item.affiliatedOrg.isNullOrBlank()) {
                    KruzAffiliateBadge(
                        orgName = item.affiliatedOrg,
                        avatarUrl = item.affiliatedOrgAvatarUrl,
                        size = 11.5.dp,
                        onClick = { onOpenProfile(item.affiliatedOrg.removePrefix("@")) },
                    )
                }
            }
        }
        if (item.crosspostOriginCommunity != null) {
            Row(
                modifier = Modifier.clickable(enabled = canOpenCrosspostSource && item.crosspostSourceId != null) {
                    item.crosspostSourceId?.let(onOpenPost)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(KruzIcons.Repeat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                Text(
                    "Crossposted from ${item.crosspostOriginCommunity} · u/${item.crosspostOriginAuthor ?: item.author}",
                    color = p.inkMuted,
                    fontSize = 12.sp,
                )
            }
        }
        if (item.crosspostedTo != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(KruzIcons.Repeat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                Text("Crossposted to ${item.crosspostedTo}", color = p.inkMuted, fontSize = 12.5.sp)
                Text(
                    "Undo",
                    color = p.brand,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { onUncrosspost(item) }.padding(horizontal = 2.dp),
                )
            }
        }
        Text(item.title, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 16.5.sp, lineHeight = 22.sp)
        val cleanFlair = item.flair.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
        if (cleanFlair != null) {
            val flairBg = if (!item.flairColor.isNullOrBlank()) {
                parseHexColorOr(item.flairColor, if (cardIsAnon) p.brand.copy(alpha = 0.14f) else p.bgCard)
            } else {
                if (cardIsAnon) p.brand.copy(alpha = 0.14f) else p.bgCard
            }
            val flairFg = if (!item.flairColor.isNullOrBlank()) {
                parseHexColorOr(item.flairTextColor, Color.White)
            } else {
                if (cardIsAnon) p.brand else p.inkSecondary
            }
            Text(
                cleanFlair,
                color = flairFg,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(flairBg)
                    .clickable(enabled = onClickFlair != null) { onClickFlair?.invoke(item.community, cleanFlair) }
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
        val sqMedia = item.effectiveMedia
        if (sqMedia.isNotEmpty()) {
            KruzMediaGrid(
                media = sqMedia,
                maxHeightDp = 420.dp,
                postId = item.id,
                authorName = if (cardIsAnon) "Anonymous" else item.author,
                authorHandle = if (cardIsAnon) "" else item.author,
                authorAvatarUrl = if (cardIsAnon) null else item.authorAvatarUrl,
                authorIsSquare = !cardIsAnon && item.authorIsSquare,
                authorVerified = !cardIsAnon && item.authorVerified,
                authorIsOrg = !cardIsAnon && item.authorIsSquare,
                authorIsGov = !cardIsAnon && item.authorIsGov,
                authorAffiliatedOrg = if (cardIsAnon) null else item.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = if (cardIsAnon) null else item.affiliatedOrgAvatarUrl,
                caption = item.title,
                likes = item.score,
                reposts = item.reposts,
                replies = count,
                liked = item.userVote == 1,
                reposted = item.reposted,
                bookmarked = item.bookmarked,
            )
        } else if (item.body.isNotBlank() || item.linkPreview != null) {
            val sqDisplayBody = if (item.linkPreview != null) kruzStripPreviewUrl(item.body, item.linkPreview) else item.body
            var expanded by remember(item.id) { mutableStateOf(false) }
            val isLongBody = sqDisplayBody.length > 140 || sqDisplayBody.count { it == '\n' } >= 3
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (sqDisplayBody.isNotBlank()) {
                    KruzRichText(
                        text = sqDisplayBody,
                        color = p.inkSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        maxLines = if (isLongBody && !expanded) 3 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                        onMentionClick = onOpenProfile,
                        onHashtagClick = { onSearchHashtag("#$it") },
                        onCommunityClick = onOpenCommunity,
                        onTextClick = { onOpenPost(item.id) },
                    )
                }
                if (item.linkPreview != null) {
                    KruzLinkPreviewCard(
                        preview = item.linkPreview,
                        compact = true,
                    )
                }
                if (isLongBody && sqDisplayBody.isNotBlank()) {
                    Text(
                        text = if (expanded) "Show less" else "Read more",
                        color = p.brand,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clickable { expanded = !expanded }
                            .padding(vertical = 2.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.widthIn(min = 78.dp).height(32.dp).clip(CircleShape).background(voteBg).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Box(
                        modifier = Modifier.width(24.dp).fillMaxHeight().clickable { onVote(item.id, 1) },
                        contentAlignment = Alignment.Center,
                    ) {
                        KruzVoteArrow(
                            up = true,
                            filled = item.userVote == 1,
                            tint = voteInk,
                            size = 15.dp,
                        )
                    }
                    Box(
                        modifier = Modifier.widthIn(min = 20.dp).padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            formatVoteScore(item.score),
                            color = voteInk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false,
                            style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                    Box(
                        modifier = Modifier.width(24.dp).fillMaxHeight().clickable { onVote(item.id, -1) },
                        contentAlignment = Alignment.Center,
                    ) {
                        KruzVoteArrow(
                            up = false,
                            filled = item.userVote == -1,
                            tint = voteInk,
                            size = 15.dp,
                        )
                    }
                }
                Row(
                    modifier = Modifier.height(32.dp).clip(CircleShape).background(p.bgCard).clickable { onOpenPost(item.id) }.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                ) {
                    Icon(KruzIcons.ChatCircle, contentDescription = "Comments", tint = p.inkPrimary, modifier = Modifier.size(14.5.dp))
                    Text(fmtCardCount(count), color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                }
                Row(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(CircleShape)
                        .background(if (item.reposted) p.emerald.copy(alpha = 0.14f) else p.bgCard)
                        .clickable { onOpenRepostMenu(item) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                ) {
                    Icon(
                        if (item.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                        contentDescription = "Repost or quote",
                        tint = if (item.reposted) p.emerald else p.inkPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        fmtCardCount(item.reposts),
                        color = if (item.reposted) p.emerald else p.inkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
                    )
                }
                KruzMarketPill(onClick = { onOpenPostMarket(item) }, compactSquad = true)
                if (isSelfSquad && onOpenPostAnalytics != null) {
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { onOpenPostAnalytics(item.id) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.5.dp),
                    ) {
                        Icon(KruzIcons.ViewsBars, contentDescription = "Post analytics", tint = p.inkSecondary, modifier = Modifier.size(13.5.dp))
                        Text(fmtCardCount(item.views), color = p.inkSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"))
                    }
                }
            }
            Box(
                modifier = Modifier
                    .width(34.dp)
                    .height(32.dp)
                    .clip(CircleShape)
                    .background(p.bgCard)
                    .clickable { onOpenShareSheet(item) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(KruzIcons.ShareFat, contentDescription = "Share", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
            }
        }
    }
}

/** Matte Kruz card for a reposted comment/reply across Home feed and Profile Reposts tab. */
@Composable
fun KruzRepostedCommentCard(
    item: com.kruz.app.model.RepostedCommentItem,
    isSelfReposter: Boolean = false,
    onOpenTarget: (com.kruz.app.model.RepostedCommentItem) -> Unit,
    onOpenProfile: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val p = LocalKruzPalette.current
    val kindLabel = when (item.parentPostKind.lowercase()) {
        "reel" -> "Reel comment"
        "squad" -> "Squad comment"
        else -> "reply"
    }
    val parentLabel = when (item.parentPostKind.lowercase()) {
        "reel" -> "reel"
        "squad" -> "Squad post"
        else -> "post"
    }
    val initials = item.authorName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
            .clickable { onOpenTarget(item) }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(KruzIcons.RepeatBold, contentDescription = null, tint = p.emerald, modifier = Modifier.size(13.5.dp))
            Text(
                if (isSelfReposter) "You reposted a $kindLabel" else "${item.reposterName.ifBlank { "@${item.reposterHandle}" }} reposted a $kindLabel",
                color = p.emerald,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            modifier = Modifier.clickable { if (item.handle.isNotBlank()) onOpenProfile(item.handle) },
        ) {
            KruzAvatar(
                initials = initials,
                colorHex = if (item.isOrg) 0xFF1F2430 else 0xFF2E323B,
                avatarUrl = item.avatarUrl,
                size = 34.dp,
                isSquare = item.isSquareAvatar,
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        item.authorName.ifBlank { "@${item.handle}" },
                        color = p.inkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.verified) VerifiedBadge(size = 13.dp, isOrg = item.isOrg, isGov = item.isGov)
                    if (!item.affiliatedOrg.isNullOrBlank()) {
                        KruzAffiliateBadge(orgName = item.affiliatedOrg, avatarUrl = item.affiliatedOrgAvatarUrl, size = 13.dp)
                    }
                }
                Text(
                    "@${item.handle}${if (item.timeAgo.isNotBlank()) " · ${item.timeAgo}" else ""}",
                    color = p.inkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (item.body.isNotBlank()) {
            Text(
                item.body,
                color = p.inkPrimary,
                fontSize = 14.5.sp,
                lineHeight = 20.5.sp,
            )
        }
        if (!item.mediaUrl.isNullOrBlank()) {
            KruzMediaGrid(
                media = listOf(PostMediaItem(url = item.mediaUrl)),
                maxHeightDp = 160.dp,
                postId = item.id,
                authorName = item.authorName,
                authorHandle = item.handle,
                authorAvatarUrl = item.avatarUrl,
                authorIsSquare = item.isSquareAvatar,
                authorVerified = item.verified,
                authorIsOrg = item.isOrg,
                authorIsGov = item.isGov,
                authorAffiliatedOrg = item.affiliatedOrg,
                authorAffiliatedOrgAvatarUrl = item.affiliatedOrgAvatarUrl,
                caption = item.body,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(p.bgCanvas)
                .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    buildString {
                        append("View $kindLabel on ")
                        if (item.parentPostAuthorHandle.isNotBlank()) append("@${item.parentPostAuthorHandle}'s ")
                        append(parentLabel)
                    },
                    color = p.brand,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.parentPostSnippet.isNotBlank()) {
                    Text(
                        item.parentPostSnippet,
                        color = p.inkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
        }
    }
}
