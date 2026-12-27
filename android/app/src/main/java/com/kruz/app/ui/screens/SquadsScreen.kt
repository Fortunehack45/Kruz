package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.SquadCommentItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.ui.components.CampusPickerSheet
import com.kruz.app.ui.components.EntityFormResult
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzEntityEditorScreen
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMarketPill
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzMenuAction
import com.kruz.app.ui.components.KruzMoreMenu
import com.kruz.app.ui.components.KruzMentionSuggestions
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KruzVoteArrow
import com.kruz.app.ui.components.MediaFrame
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.activeMentionQuery
import com.kruz.app.ui.components.insertMentionHandle
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette

private data class CommunityMemberRow(
    val userId: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String?,
    val role: String,
    val isVerified: Boolean,
    val isOrg: Boolean,
    val isGov: Boolean,
    val affiliatedOrg: String?,
    val affiliatedOrgAvatarUrl: String?,
)

private fun countTree(c: SquadCommentItem): Int = 1 + c.children.sumOf { countTree(it) }

@DrawableRes
private fun squadAvatarFor(author: String, anonymousMask: Boolean): Int? = null

/** Full-bleed Reddit-style Squads feed & collapsible comment tree with KZ Post Market pill. */
@Composable
fun SquadsScreen(
    threads: List<SquadThreadItem>,
    communities: List<CommunityItem> = emptyList(),
    currentUserHandle: String = "",
    showSearch: Boolean,
    openPostId: String?,
    initialSelectedCommunity: String? = null,
    initialOpenCommunityPage: String? = null,
    initialEditorMode: String? = null, // null | "create" | "edit"
    onClearInitialCommunityPage: () -> Unit = {},
    onOpenPost: (String?) -> Unit,
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onComposeInCommunity: (String) -> Unit = {},
    onVote: (String, Int) -> Unit,
    onToggleJoin: (String) -> Unit,
    onAddComment: (String, String, Boolean, String?) -> Unit,
    onToggleCommentLike: (String, String) -> Unit = { _, _ -> },
    onToggleCommentRepost: (String, String) -> Unit = { _, _ -> },
    onToggleCommentBookmark: (String, String) -> Unit = { _, _ -> },
    onQuoteComment: (SquadThreadItem, SquadCommentItem) -> Unit = { _, _ -> },
    onToggleBookmarkSquad: (String) -> Unit = {},
    onDeletePost: (String) -> Unit = {},
    onOpenPostMarket: (SquadThreadItem) -> Unit = {},
    onOpenRepostMenu: (SquadThreadItem) -> Unit = {},
    onOpenShareSheet: (SquadThreadItem) -> Unit = {},
    onUncrosspost: (SquadThreadItem) -> Unit = {},
    onCreateCommunity: (EntityFormResult) -> Unit = {},
    onUpdateCommunity: (String, EntityFormResult) -> Unit = { _, _ -> },
    onToggleJoinCommunity: (String) -> Unit = {},
    onRequestCreateCommunity: () -> Unit = {},
    onRequestEditCommunity: (CommunityItem) -> Unit = {},
    onEditorOpenChange: (Boolean) -> Unit = {},
    topContentPadding: Dp = 0.dp,
    bottomContentPadding: Dp = 0.dp,
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val boards = remember(communities, threads) {
        val slugs = buildList {
            communities.forEach { if (!contains(it.slug)) add(it.slug) }
            threads.forEach { if (!contains(it.community)) add(it.community) }
        }
        listOf("Popular") + slugs
    }
    var selected by remember { mutableStateOf(initialSelectedCommunity?.takeIf { it.isNotBlank() } ?: "Popular") }
    LaunchedEffect(initialSelectedCommunity) {
        if (!initialSelectedCommunity.isNullOrBlank()) {
            selected = initialSelectedCommunity
        }
    }
    var openCommunitySlug by remember(initialOpenCommunityPage) {
        mutableStateOf(initialOpenCommunityPage?.takeIf { it.isNotBlank() })
    }
    LaunchedEffect(initialOpenCommunityPage) {
        if (!initialOpenCommunityPage.isNullOrBlank()) {
            openCommunitySlug = initialOpenCommunityPage
            selected = initialOpenCommunityPage
            onClearInitialCommunityPage()
        }
    }
    BackHandler(enabled = openCommunitySlug != null && openPostId == null) {
        openCommunitySlug = null
    }
    var sortBy by remember { mutableStateOf("Hot") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showRulesExpanded by remember(selected) { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var commentSort by remember { mutableStateOf("Best") }
    var collapsedIds by remember { mutableStateOf(setOf<String>()) }
    var commentVotes by remember { mutableStateOf(mapOf<String, Int>()) }
    var commentDraft by remember { mutableStateOf("") }
    var useMask by remember { mutableStateOf(false) }
    var replyTarget by remember(openPostId) { mutableStateOf<Pair<String, String>?>(null) }
    var hiddenIds by remember { mutableStateOf(setOf<String>()) }
    var mutedCommunities by remember { mutableStateOf(setOf<String>()) }

    fun squadMenuActions(post: SquadThreadItem): List<KruzMenuAction> = buildList {
        val isMine = currentUserHandle.isNotBlank() && post.author.equals(currentUserHandle, ignoreCase = true)
        if (isMine) {
            add(
                KruzMenuAction("Delete post", KruzIcons.XBold, destructive = true) {
                    onDeletePost(post.id)
                    if (openPostId == post.id) onOpenPost(null)
                },
            )
        }
        if (post.crosspostedTo != null || post.crosspostSourceId != null) {
            add(
                KruzMenuAction(
                    label = if (post.crosspostedTo != null) "Uncrosspost from ${post.crosspostedTo}" else "Uncrosspost",
                    icon = KruzIcons.RepeatBold,
                    destructive = true,
                ) {
                    onUncrosspost(post)
                    if (post.crosspostSourceId != null && openPostId == post.id) onOpenPost(null)
                },
            )
        }
        add(
            KruzMenuAction(
                if (post.bookmarked) "Unsave post" else "Save post",
                if (post.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
            ) { onToggleBookmarkSquad(post.id) },
        )
        add(
            KruzMenuAction("Hide post", KruzIcons.EyeSlash) {
                hiddenIds = hiddenIds + post.id
                if (openPostId == post.id) onOpenPost(null)
                onToast("Post hidden")
            },
        )
        add(
            KruzMenuAction("Mute ${post.community}", KruzIcons.Bell) {
                mutedCommunities = mutedCommunities + post.community
                if (openPostId == post.id) onOpenPost(null)
                onToast("Muted ${post.community}")
            },
        )
        add(KruzMenuAction("Report post", KruzIcons.FlagFill, destructive = true) { onToast("Report submitted") })
    }

    val activePost = threads.find { it.id == openPostId }
    if (activePost != null) {
        val listState = rememberLazyListState()
        val scrolled by remember {
            derivedStateOf {
                listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 6
            }
        }
        LaunchedEffect(openPostId) {
            listState.scrollToItem(0)
        }

        val totalCount = activePost.commentCount + activePost.comments.sumOf { countTree(it) }
        val voteBg = when (activePost.userVote) { 1 -> p.brand; -1 -> p.downvote; else -> p.bgCard }
        val voteInk = if (activePost.userVote != 0) Color.White else p.inkPrimary
        val isAnonFlair = activePost.anonymousMask || activePost.flair.equals("Anonymous", ignoreCase = true)

        val sortedComments = when (commentSort) {
            "Top" -> activePost.comments.sortedByDescending { it.score }
            "New" -> activePost.comments.reversed()
            else -> activePost.comments.sortedByDescending { it.score + countTree(it) * 15 }
        }

        Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard).clickable { replyTarget = null; onOpenPost(null) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { openCommunitySlug = activePost.community }
                                .padding(end = 6.dp, top = 2.dp, bottom = 2.dp),
                        ) {
                            val activeCommAvatarUrl = activePost.communityAvatarUrl
                                ?: communities.find { it.slug.equals(activePost.community, ignoreCase = true) }?.avatarUrl
                            KruzAvatar(activePost.communityMono, activePost.communityBg, activePost.communityAvatarRes, avatarUrl = activeCommAvatarUrl, size = 28.dp)
                            Column {
                                Text(activePost.community, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp)
                                Text("${activePost.campus} · Squad", color = p.inkMuted, fontSize = 11.5.sp, lineHeight = 13.sp)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (activePost.joined) "Joined" else "Join",
                            color = if (activePost.joined) p.inkSecondary else p.btnSolidInk,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (activePost.joined) p.bgCard else p.btnSolidBg)
                                .clickable { onToggleJoin(activePost.id) }
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                        KruzMoreMenu(items = squadMenuActions(activePost), iconSize = 20.dp, tint = p.inkSecondary)
                    }
                }
                if (scrolled) {
                    HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                // OP Anchor — Kruz Breathe 20dp matte editorial card
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(11.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(enabled = !activePost.anonymousMask) { onOpenProfile(activePost.author) },
                            ) {
                                if (activePost.anonymousMask) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .border(1.dp, p.borderHairline, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.EyeSlash, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(13.dp))
                                    }
                                } else {
                                    KruzAvatar(
                                        initials = activePost.author.take(2),
                                        colorHex = 0xFF2C2C32,
                                        drawableRes = squadAvatarFor(activePost.author, false),
                                        avatarUrl = activePost.authorAvatarUrl,
                                        size = 24.dp,
                                        isSquare = activePost.authorIsSquare,
                                    )
                                }
                                Text(
                                    "u/${activePost.author}",
                                    color = p.inkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!activePost.anonymousMask && activePost.authorVerified) {
                                    VerifiedBadge(size = 13.dp, isOrg = activePost.authorIsSquare, isGov = activePost.authorIsGov)
                                }
                                if (!activePost.anonymousMask && !activePost.affiliatedOrg.isNullOrBlank()) {
                                    KruzAffiliateBadge(orgName = activePost.affiliatedOrg, avatarUrl = activePost.affiliatedOrgAvatarUrl, size = 13.dp)
                                }
                                Text("· ${activePost.timeAgo}", color = p.inkMuted, fontSize = 12.sp)
                            }
                            Text(
                                activePost.flair,
                                color = if (isAnonFlair) p.brand else p.inkSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (isAnonFlair) p.brand.copy(alpha = 0.14f) else p.bgCard)
                                    .padding(horizontal = 10.dp, vertical = 3.5.dp),
                            )
                        }
                        if (activePost.crosspostOriginCommunity != null) {
                            Row(
                                modifier = Modifier
                                    .clickable(enabled = activePost.crosspostSourceId != null && threads.any { it.id == activePost.crosspostSourceId }) {
                                        activePost.crosspostSourceId?.let { onOpenPost(it) }
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(KruzIcons.Repeat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                Text(
                                    "Crossposted from ${activePost.crosspostOriginCommunity} · u/${activePost.crosspostOriginAuthor ?: activePost.author}",
                                    color = p.inkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        if (activePost.crosspostedTo != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(KruzIcons.Repeat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                Text("Crossposted to ${activePost.crosspostedTo}", color = p.inkMuted, fontSize = 12.5.sp)
                                Text(
                                    "Undo",
                                    color = p.brand,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onUncrosspost(activePost) }.padding(horizontal = 2.dp),
                                )
                            }
                        }
                        Text(
                            activePost.title,
                            color = p.inkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            lineHeight = 25.sp,
                            letterSpacing = (-0.3).sp,
                        )
                        KruzRichText(
                            text = activePost.body,
                            color = p.inkSecondary,
                            fontSize = 14.5.sp,
                            lineHeight = 21.5.sp,
                            onMentionClick = onOpenProfile,
                            onHashtagClick = { onSearchHashtag("#$it") },
                            onCommunityClick = { openCommunitySlug = it },
                        )
                        val activeSqMedia = activePost.effectiveMedia
                        if (activeSqMedia.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            KruzMediaGrid(
                                media = activeSqMedia,
                                maxHeightDp = 240.dp,
                                postId = activePost.id,
                                authorName = if (activePost.anonymousMask) "Anonymous" else activePost.author,
                                authorHandle = if (activePost.anonymousMask) "" else activePost.author,
                                authorAvatarUrl = if (activePost.anonymousMask) null else activePost.authorAvatarUrl,
                                authorIsSquare = !activePost.anonymousMask && activePost.authorIsSquare,
                                authorVerified = !activePost.anonymousMask && activePost.authorVerified,
                                authorIsOrg = !activePost.anonymousMask && activePost.authorIsSquare,
                                authorIsGov = !activePost.anonymousMask && activePost.authorIsGov,
                                authorAffiliatedOrg = if (activePost.anonymousMask) null else activePost.affiliatedOrg,
                                authorAffiliatedOrgAvatarUrl = if (activePost.anonymousMask) null else activePost.affiliatedOrgAvatarUrl,
                                caption = activePost.title,
                                likes = activePost.score,
                                reposts = activePost.reposts,
                                replies = totalCount,
                                liked = activePost.userVote == 1,
                                reposted = activePost.reposted,
                                bookmarked = activePost.bookmarked,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.height(34.dp).clip(CircleShape).background(voteBg).padding(horizontal = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                KruzVoteArrow(
                                    up = true,
                                    filled = activePost.userVote == 1,
                                    tint = voteInk,
                                    size = 16.dp,
                                    modifier = Modifier.clickable { onVote(activePost.id, 1) },
                                )
                                Text("${activePost.score}", color = voteInk, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                KruzVoteArrow(
                                    up = false,
                                    filled = activePost.userVote == -1,
                                    tint = voteInk,
                                    size = 16.dp,
                                    modifier = Modifier.clickable { onVote(activePost.id, -1) },
                                )
                            }
                            Row(
                                modifier = Modifier.height(34.dp).clip(CircleShape).background(p.bgCard).clickable { replyTarget = null }.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(KruzIcons.ChatCircle, contentDescription = "Comments", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                                Text("$totalCount", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Row(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .background(if (activePost.reposted) p.emerald.copy(alpha = 0.14f) else p.bgCard)
                                    .clickable { onOpenRepostMenu(activePost) }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    if (activePost.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                                    contentDescription = "Repost or quote",
                                    tint = if (activePost.reposted) p.emerald else p.inkPrimary,
                                    modifier = Modifier.size(14.5.dp),
                                )
                                Text(
                                    "${activePost.reposts}",
                                    color = if (activePost.reposted) p.emerald else p.inkPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            KruzMarketPill(onClick = { onOpenPostMarket(activePost) }, compactSquad = true)
                            Spacer(Modifier.weight(1f))
                            Box(
                                modifier = Modifier.height(34.dp).clip(CircleShape).background(p.bgCard).clickable { onOpenShareSheet(activePost) }.padding(horizontal = 11.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.ShareFat, contentDescription = "Share", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }

                // Calm Discussion Header with Segmented Pill Sort
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("Comments", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "$totalCount",
                                color = p.inkMuted,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, CircleShape)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            listOf("Best", "Top", "New").forEach { mode ->
                                val active = commentSort == mode
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (active) p.bgCard else Color.Transparent)
                                        .clickable { commentSort = mode }
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        mode,
                                        color = if (active) p.inkPrimary else p.inkMuted,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }

                if (sortedComments.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("No comments yet. Start the thread.", color = p.inkMuted, fontSize = 14.sp)
                        }
                    }
                } else {
                    items(sortedComments.size, key = { sortedComments[it].id }) { idx ->
                        val comment = sortedComments[idx]
                        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            CommentBranch(
                                comment = comment,
                                depth = 0,
                                collapsedIds = collapsedIds,
                                commentVotes = commentVotes,
                                onToggleCollapse = { id -> collapsedIds = if (collapsedIds.contains(id)) collapsedIds - id else collapsedIds + id },
                                onVote = { id, dir -> commentVotes = commentVotes + (id to if (commentVotes[id] == dir) 0 else dir) },
                                onReply = { target -> replyTarget = target.id to target.author },
                                onLike = { id -> onToggleCommentLike(activePost.id, id) },
                                onRepost = { id -> onToggleCommentRepost(activePost.id, id) },
                                onBookmark = { id -> onToggleCommentBookmark(activePost.id, id) },
                                onQuote = { target -> onQuoteComment(activePost, target) },
                                onMentionClick = onOpenProfile,
                                onHashtagClick = { onSearchHashtag("#$it") },
                                onCommunityClick = { openCommunitySlug = it },
                            )
                            if (idx < sortedComments.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = p.borderHairline,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
            }

            val sqMentionQuery = activeMentionQuery(commentDraft)
            if (sqMentionQuery != null) {
                KruzMentionSuggestions(
                    query = sqMentionQuery,
                    onSelect = { handle -> commentDraft = insertMentionHandle(commentDraft, handle) },
                )
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bgCanvas)
                    .kruzImeNavPadding()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (useMask) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(KruzIcons.EyeSlashFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                            Text("Commenting anonymously", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "Turn off",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { useMask = false },
                        )
                    }
                }
                replyTarget?.let { (_, author) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = p.inkMuted)) { append("Replying to ") }
                                withStyle(SpanStyle(color = p.brand, fontWeight = FontWeight.SemiBold)) { append("u/$author") }
                            },
                            fontSize = 12.sp,
                        )
                        Icon(
                            KruzIcons.XBold,
                            contentDescription = "Cancel reply",
                            tint = p.inkMuted,
                            modifier = Modifier.size(13.dp).clickable { replyTarget = null },
                        )
                    }
                }
                val canSendComment = commentDraft.isNotBlank()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (useMask) p.brand.copy(alpha = 0.16f) else p.bgCard)
                            .border(if (useMask) 1.dp else 0.dp, if (useMask) p.brand.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
                            .clickable { useMask = !useMask },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (useMask) KruzIcons.EyeSlashFill else KruzIcons.EyeSlash,
                            contentDescription = "Anonymous",
                            tint = if (useMask) p.brand else p.inkSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(p.bgCard)
                            .padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicTextField(
                            value = commentDraft,
                            onValueChange = { commentDraft = it },
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (commentDraft.isEmpty()) {
                                    Text(
                                        if (useMask) "Add anonymous comment..." else "Add a comment...",
                                        color = p.inkMuted,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                inner()
                            },
                        )
                        Icon(
                            KruzIcons.At,
                            contentDescription = "Mention",
                            tint = p.inkSecondary,
                            modifier = Modifier.size(17.dp).clickable {
                                commentDraft = "$commentDraft${if (commentDraft.isNotBlank() && !commentDraft.endsWith(" ")) " " else ""}@"
                            },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (canSendComment) p.brand else p.bgCard)
                            .border(if (canSendComment) 0.dp else 1.dp, if (canSendComment) Color.Transparent else p.borderHairline, CircleShape)
                            .clickable(enabled = canSendComment) {
                                onAddComment(activePost.id, commentDraft.trim(), useMask, replyTarget?.first)
                                commentDraft = ""
                                replyTarget = null
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            KruzIcons.ArrowUpBold,
                            contentDescription = "Post comment",
                            tint = if (canSendComment) Color.White else p.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        return
    }

    // Dedicated Full-Screen Community Page
    val viewedSlug = openCommunitySlug
    if (!viewedSlug.isNullOrBlank()) {
        val normSlug = if (viewedSlug.startsWith("k/", ignoreCase = true)) viewedSlug else "k/$viewedSlug"
        val comm = communities.find { it.slug.equals(normSlug, ignoreCase = true) }
        val commPosts = remember(threads, normSlug) {
            threads.filter { !hiddenIds.contains(it.id) && it.community.equals(normSlug, ignoreCase = true) }
        }
        var commTab by remember(normSlug) { mutableIntStateOf(0) } // 0 = Posts, 1 = Members
        var commRulesOpen by remember(normSlug) { mutableStateOf(false) }
        var membersList by remember(normSlug) { mutableStateOf<List<CommunityMemberRow>>(emptyList()) }
        var membersLoading by remember(normSlug) { mutableStateOf(false) }
        val commCtx = LocalContext.current

        LaunchedEffect(normSlug, commTab, comm?.membersCount) {
            if (commTab == 1 && KruzSupabaseClient.isSignedIn) {
                membersLoading = true
                runCatching {
                    val arr = KruzSupabaseClient.listCommunityMembers(normSlug, 60)
                    val parsed = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val h = KruzSupabaseClient.optClean(o, "handle") ?: continue
                            val tier = o.optString("account_tier", "free")
                            val shape = o.optString("badge_shape", "circle")
                            add(
                                CommunityMemberRow(
                                    userId = o.optString("user_id"),
                                    handle = h,
                                    displayName = KruzSupabaseClient.optClean(o, "display_name") ?: h,
                                    avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                                    role = o.optString("role", "member"),
                                    isVerified = tier != "free" && tier.isNotBlank(),
                                    isOrg = shape == "square" || tier.startsWith("org_"),
                                    isGov = tier == "gov",
                                    affiliatedOrg = KruzSupabaseClient.optClean(o, "affiliated_org"),
                                    affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                                ),
                            )
                        }
                    }
                    membersList = parsed
                }
                membersLoading = false
            }
        }

        val cTitle = comm?.name ?: normSlug.removePrefix("k/")
        val cAccent = comm?.accentHex ?: commPosts.firstOrNull()?.communityBg ?: 0xFFFF4F04L
        val cMono = cTitle.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase()
            .ifBlank { normSlug.removePrefix("k/").take(2).uppercase() }
        val cCount = comm?.membersCount ?: membersList.size
        val cJoined = comm?.joined ?: commPosts.any { it.joined }

        Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            // Sticky top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bgCanvas)
                    .statusBarsPadding()
                    .height(54.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { openCommunitySlug = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text(normSlug, color = p.inkPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$cCount ${if (cCount == 1) "member" else "members"}", color = p.inkMuted, fontSize = 11.5.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable {
                                com.kruz.app.util.KruzShareHelper.shareLink(
                                    commCtx,
                                    "$cTitle ($normSlug) on Kruz",
                                    comm?.description.orEmpty(),
                                    com.kruz.app.util.KruzShareHelper.communityUrl(normSlug),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ShareFat, contentDescription = "Share community", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                    }
                    if (comm?.isAdmin == true) {
                        Text(
                            "Edit",
                            color = p.inkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable { onRequestEditCommunity(comm) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                    Text(
                        if (cJoined) "Joined" else "Join",
                        color = if (cJoined) p.inkSecondary else p.btnSolidInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (cJoined) p.bgCard else p.btnSolidBg)
                            .clickable {
                                if (comm != null) onToggleJoinCommunity(comm.slug)
                                else commPosts.firstOrNull()?.let { onToggleJoin(it.id) }
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = bottomContentPadding + 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "cp-header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.bgSubtle)
                            .border(0.5.dp, p.borderHairline),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(116.dp)
                                .background(Color(cAccent).copy(alpha = 0.28f)),
                        ) {
                            if (!comm?.bannerUrl.isNullOrBlank()) {
                                KruzMediaImage(
                                    resId = null,
                                    url = comm!!.bannerUrl,
                                    contentDescription = "$cTitle banner",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                KruzAvatar(cMono, cAccent, null, avatarUrl = comm?.avatarUrl, size = 54.dp)
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(cTitle, color = p.inkPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(normSlug, color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                        Text("· $cCount ${if (cCount == 1) "member" else "members"}", color = p.inkMuted, fontSize = 12.5.sp)
                                        val campusLabel = comm?.campus?.takeIf { it.isNotBlank() && !it.equals("ALL", ignoreCase = true) }
                                        if (campusLabel != null) {
                                            Text(
                                                campusLabel,
                                                color = p.brand,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(p.brand.copy(alpha = 0.14f))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (!comm?.description.isNullOrBlank()) {
                                KruzRichText(
                                    text = comm!!.description,
                                    color = p.inkSecondary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.5.sp,
                                    onMentionClick = onOpenProfile,
                                    onHashtagClick = { onSearchHashtag("#$it") },
                                    onCommunityClick = { openCommunitySlug = it },
                                )
                            }
                            if (!comm?.rules.isNullOrEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { commRulesOpen = !commRulesOpen }.padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Community rules (${comm!!.rules.size})", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Icon(
                                        if (commRulesOpen) KruzIcons.CaretDownBold else KruzIcons.CaretRightBold,
                                        contentDescription = null,
                                        tint = p.inkMuted,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                                if (commRulesOpen) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        comm.rules.forEachIndexed { idx, r ->
                                            Text("${idx + 1}. $r", color = p.inkSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(CircleShape)
                                        .background(p.brand)
                                        .clickable { onComposeInCommunity(normSlug) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("+ Post in $normSlug", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        // Tabs: Posts | Members
                        Row(
                            modifier = Modifier.fillMaxWidth().border(0.5.dp, p.borderHairline),
                        ) {
                            listOf("Posts (${commPosts.size})", "Members ($cCount)").forEachIndexed { idx, label ->
                                val active = commTab == idx
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { commTab = idx }
                                        .padding(top = 11.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(9.dp),
                                ) {
                                    Text(
                                        label,
                                        color = if (active) p.inkPrimary else p.inkMuted,
                                        fontSize = 13.5.sp,
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(44.dp)
                                            .height(2.5.dp)
                                            .background(if (active) p.brand else Color.Transparent, CircleShape),
                                    )
                                }
                            }
                        }
                    }
                }

                if (commTab == 0) {
                    if (commPosts.isEmpty()) {
                        item(key = "cp-posts-empty") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("No posts in $normSlug yet", color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                Text("Be the first to share a discussion here.", color = p.inkMuted, fontSize = 13.sp)
                            }
                        }
                    } else {
                        items(commPosts, key = { "cp-${it.id}" }) { item ->
                            val cnt = item.commentCount + item.comments.sumOf { countTree(it) }
                            val vBg = when (item.userVote) { 1 -> p.brand; -1 -> p.downvote; else -> p.bgCard }
                            val vInk = if (item.userVote != 0) Color.White else p.inkPrimary
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                    .clickable { onOpenPost(item.id) }
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable(enabled = !item.anonymousMask) { onOpenProfile(item.author) },
                                    ) {
                                        if (item.anonymousMask) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(p.bgCard)
                                                    .border(1.dp, p.borderHairline, CircleShape),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(KruzIcons.EyeSlash, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(11.dp))
                                            }
                                        } else {
                                            KruzAvatar(
                                                initials = item.author.take(2),
                                                colorHex = 0xFF2C2C32,
                                                drawableRes = squadAvatarFor(item.author, false),
                                                avatarUrl = item.authorAvatarUrl,
                                                size = 20.dp,
                                                isSquare = item.authorIsSquare,
                                            )
                                        }
                                        Text(
                                            "u/${item.author}",
                                            color = p.inkPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!item.anonymousMask && item.authorVerified) {
                                            VerifiedBadge(size = 12.dp, isOrg = item.authorIsSquare, isGov = item.authorIsGov)
                                        }
                                        if (!item.anonymousMask && !item.affiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = item.affiliatedOrg, avatarUrl = item.affiliatedOrgAvatarUrl, size = 12.dp)
                                        }
                                        Text("· ${item.timeAgo}", color = p.inkMuted, fontSize = 12.sp)
                                    }
                                    Text(
                                        item.flair,
                                        color = p.inkSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                                Text(item.title, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, lineHeight = 21.sp)
                                val sqM = item.effectiveMedia
                                if (sqM.isNotEmpty()) {
                                    KruzMediaGrid(
                                        media = sqM,
                                        maxHeightDp = 220.dp,
                                        postId = item.id,
                                        authorName = if (item.anonymousMask) "Anonymous" else item.author,
                                        authorHandle = if (item.anonymousMask) "" else item.author,
                                        authorAvatarUrl = if (item.anonymousMask) null else item.authorAvatarUrl,
                                        authorIsSquare = !item.anonymousMask && item.authorIsSquare,
                                        authorVerified = !item.anonymousMask && item.authorVerified,
                                        authorIsOrg = !item.anonymousMask && item.authorIsSquare,
                                        authorIsGov = !item.anonymousMask && item.authorIsGov,
                                        authorAffiliatedOrg = if (item.anonymousMask) null else item.affiliatedOrg,
                                        authorAffiliatedOrgAvatarUrl = if (item.anonymousMask) null else item.affiliatedOrgAvatarUrl,
                                        caption = item.title,
                                        likes = item.score,
                                        reposts = item.reposts,
                                        replies = cnt,
                                        liked = item.userVote == 1,
                                        reposted = item.reposted,
                                        bookmarked = item.bookmarked,
                                    )
                                } else {
                                    KruzRichText(
                                        text = item.body,
                                        color = p.inkSecondary,
                                        fontSize = 13.5.sp,
                                        lineHeight = 19.sp,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        onMentionClick = onOpenProfile,
                                        onHashtagClick = { onSearchHashtag("#$it") },
                                        onCommunityClick = { openCommunitySlug = it },
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Row(
                                        modifier = Modifier.height(30.dp).clip(CircleShape).background(vBg).padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        KruzVoteArrow(up = true, filled = item.userVote == 1, tint = vInk, size = 15.dp, modifier = Modifier.clickable { onVote(item.id, 1) })
                                        Text("${item.score}", color = vInk, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        KruzVoteArrow(up = false, filled = item.userVote == -1, tint = vInk, size = 15.dp, modifier = Modifier.clickable { onVote(item.id, -1) })
                                    }
                                    Row(
                                        modifier = Modifier.height(30.dp).clip(CircleShape).background(p.bgCard).clickable { onOpenPost(item.id) }.padding(horizontal = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                                        Text("$cnt", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (membersLoading && membersList.isEmpty()) {
                        item(key = "cp-members-loading") {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text("Loading members…", color = p.inkMuted, fontSize = 13.sp)
                            }
                        }
                    } else if (membersList.isEmpty()) {
                        item(key = "cp-members-empty") {
                            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                Text(
                                    if (KruzSupabaseClient.isSignedIn) "No members found yet." else "Sign in to view community members.",
                                    color = p.inkMuted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                    } else {
                        items(membersList, key = { "mem-${it.userId}" }) { member ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                    .clickable { onOpenProfile(member.handle) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                            ) {
                                KruzAvatar(
                                    initials = member.displayName.take(2),
                                    colorHex = 0xFF2E323B,
                                    drawableRes = null,
                                    avatarUrl = member.avatarUrl,
                                    size = 42.dp,
                                    isSquare = member.isOrg,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(member.displayName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (member.isVerified) VerifiedBadge(size = 13.dp, isOrg = member.isOrg, isGov = member.isGov)
                                        if (!member.affiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = member.affiliatedOrg, avatarUrl = member.affiliatedOrgAvatarUrl, size = 13.5.dp)
                                        }
                                    }
                                    Text("@${member.handle}", color = p.inkMuted, fontSize = 12.5.sp)
                                }
                                if (member.role != "member" && member.role.isNotBlank()) {
                                    Text(
                                        member.role.replaceFirstChar { it.uppercase() },
                                        color = p.brand,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.brand.copy(alpha = 0.14f))
                                            .padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        return
    }

    val visible = remember(threads, hiddenIds, mutedCommunities, selected, query, sortBy) {
        threads
            .filter {
                if (hiddenIds.contains(it.id) || mutedCommunities.contains(it.community)) return@filter false
                val boardOk = selected == "Popular" || it.community == selected
                val qOk = query.isBlank() || it.title.contains(query, ignoreCase = true) || it.community.contains(query, ignoreCase = true)
                boardOk && qOk
            }
            .let { list ->
                when (sortBy) {
                    "Top" -> list.sortedByDescending { it.score }
                    "New" -> list.sortedByDescending { if (it.timeAgo == "now") 1 else 0 }
                    "Rising" -> list.sortedByDescending { (if (it.timeAgo == "now") 10_000 else 0) + (it.commentCount + it.reposts) * 2 + it.score / 4 }
                    else -> list.sortedByDescending { sq ->
                        if (sq.timeAgo == "now") 1_000_000.0
                        else {
                            val ageH = when {
                                sq.timeAgo.endsWith("m") -> (sq.timeAgo.dropLast(1).toDoubleOrNull() ?: 20.0) / 60.0
                                sq.timeAgo.endsWith("h") -> sq.timeAgo.dropLast(1).toDoubleOrNull() ?: 3.0
                                sq.timeAgo.endsWith("d") -> (sq.timeAgo.dropLast(1).toDoubleOrNull() ?: 1.0) * 24.0
                                else -> 3.0
                            }
                            KruzRustEngine.rankSquadHotV14(sq.score.toDouble(), 0.0, sq.commentCount.toDouble(), ageH)
                        }
                    }
                }
            }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(p.bgCanvas),
        contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showSearch) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 2.dp)
                        .height(42.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .border(1.dp, p.borderHairline, CircleShape)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(KruzIcons.MagnifyingGlassBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(p.brand),
                        modifier = Modifier.weight(1f),
                        decorationBox = { inner -> if (query.isEmpty()) Text("Search communities...", color = p.inkMuted, fontSize = 14.sp); inner() },
                    )
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier.size(22.dp).clip(CircleShape).background(p.bgSubtle).clickable { query = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Clear search", tint = p.inkSecondary, modifier = Modifier.size(11.dp))
                        }
                    }
                }
            }
        }

        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item {
                    Box {
                        Row(
                            modifier = Modifier
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(p.bgCard)
                                .clickable { showSortMenu = true }
                                .padding(horizontal = 13.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(sortBy, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Icon(
                                KruzIcons.CaretDownBold,
                                contentDescription = "Sort options",
                                tint = p.inkPrimary,
                                modifier = Modifier.size(12.dp).rotate(if (showSortMenu) 180f else 0f),
                            )
                        }

                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false },
                            offset = androidx.compose.ui.unit.DpOffset(0.dp, 8.dp),
                            shape = RoundedCornerShape(16.dp),
                            containerColor = p.sheetBg,
                            border = null,
                            tonalElevation = 0.dp,
                            shadowElevation = 10.dp,
                            modifier = Modifier.widthIn(min = 176.dp),
                        ) {
                            listOf(
                                Triple("Hot", "Trending now", KruzIcons.FlameFill),
                                Triple("New", "Latest threads", KruzIcons.Clock),
                                Triple("Top", "Most upvoted", KruzIcons.TrendUpBold),
                                Triple("Rising", "Fastest activity", KruzIcons.Sparkle),
                            ).forEach { (id, desc, icon) ->
                                val active = sortBy == id
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                id,
                                                color = if (active) p.brand else p.inkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(desc, color = p.inkMuted, fontSize = 11.sp)
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            icon,
                                            contentDescription = null,
                                            tint = if (active) p.brand else p.inkSecondary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    },
                                    trailingIcon = if (active) {
                                        {
                                            Icon(
                                                KruzIcons.CheckBold,
                                                contentDescription = "Selected",
                                                tint = p.brand,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    } else null,
                                    onClick = {
                                        sortBy = id
                                        showSortMenu = false
                                    },
                                )
                            }
                        }
                    }
                }
                items(boards) { b ->
                    val active = selected == b
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(if (active) p.btnSolidBg else p.bgCard)
                            .clickable { selected = b }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (b == "Popular") "All" else b,
                            color = if (active) p.btnSolidInk else p.inkSecondary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                    }
                }
                item(key = "create_community_pill") {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { onRequestCreateCommunity() }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(KruzIcons.PlusBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(12.dp))
                        Text("Create", color = p.inkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                    }
                }
            }
        }

        // Rich Community Detail Card when viewing a real k/<slug>
        val activeCommunity = communities.find { it.slug == selected }
        if (activeCommunity != null) {
            item(key = "community-hero-${activeCommunity.slug}") {
                val cMono = activeCommunity.name.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase()
                    .ifBlank { activeCommunity.slug.removePrefix("k/").take(2).uppercase() }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(p.bgSubtle)
                        .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(92.dp)
                            .background(Color(activeCommunity.accentHex).copy(alpha = 0.25f))
                            .clickable { openCommunitySlug = activeCommunity.slug },
                    ) {
                        if (!activeCommunity.bannerUrl.isNullOrBlank()) {
                            KruzMediaImage(resId = null, url = activeCommunity.bannerUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { openCommunitySlug = activeCommunity.slug },
                            ) {
                                KruzAvatar(cMono, activeCommunity.accentHex, null, avatarUrl = activeCommunity.avatarUrl, size = 44.dp)
                                Column {
                                    Text(activeCommunity.name, color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("${activeCommunity.slug} · ${activeCommunity.membersCount} ${if (activeCommunity.membersCount == 1) "member" else "members"}", color = p.inkMuted, fontSize = 12.sp)
                                }
                            }
                            val commShareCtx = androidx.compose.ui.platform.LocalContext.current
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .clickable {
                                            com.kruz.app.util.KruzShareHelper.shareLink(
                                                commShareCtx,
                                                "${activeCommunity.name} (${activeCommunity.slug}) on Kruz",
                                                activeCommunity.description,
                                                com.kruz.app.util.KruzShareHelper.communityUrl(activeCommunity.slug),
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.ShareFat, contentDescription = "Share community", tint = p.inkPrimary, modifier = Modifier.size(14.dp))
                                }
                                if (activeCommunity.isAdmin) {
                                    Text(
                                        "Edit",
                                        color = p.inkPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable { onRequestEditCommunity(activeCommunity) }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                                Text(
                                    if (activeCommunity.joined) "Joined" else "Join",
                                    color = if (activeCommunity.joined) p.inkSecondary else p.btnSolidInk,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (activeCommunity.joined) p.bgCard else p.btnSolidBg)
                                        .clickable { onToggleJoinCommunity(activeCommunity.slug) }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                )
                            }
                        }
                        if (activeCommunity.description.isNotBlank()) {
                            Text(activeCommunity.description, color = p.inkSecondary, fontSize = 13.5.sp, lineHeight = 19.sp)
                        }
                        if (activeCommunity.rules.isNotEmpty()) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { showRulesExpanded = !showRulesExpanded }.padding(top = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Rules (${activeCommunity.rules.size})", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Icon(
                                    if (showRulesExpanded) KruzIcons.CaretDownBold else KruzIcons.CaretRightBold,
                                    contentDescription = null,
                                    tint = p.inkMuted,
                                    modifier = Modifier.size(12.dp),
                                )
                            }
                            if (showRulesExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    activeCommunity.rules.forEachIndexed { idx, r ->
                                        Text("${idx + 1}. $r", color = p.inkSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            item(key = "squads_empty") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        if (selected == "Popular") "No Squads yet" else "No posts in $selected yet",
                        color = p.inkPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        if (selected == "Popular") "Create a community for your campus, club, or topic." else "Start the first discussion in this community.",
                        color = p.inkMuted,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                    )
                    if (selected == "Popular") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Create community",
                            color = p.btnSolidInk,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.btnSolidBg)
                                .clickable { onRequestCreateCommunity() }
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        items(visible, key = { it.id }) { item ->
            val count = item.commentCount + item.comments.sumOf { countTree(it) }
            val voteBg = when (item.userVote) { 1 -> p.brand; -1 -> p.downvote; else -> p.bgCard }
            val voteInk = if (item.userVote != 0) Color.White else p.inkPrimary

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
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
                        modifier = Modifier.clickable { openCommunitySlug = item.community },
                    ) {
                        val commAvatarUrl = item.communityAvatarUrl
                            ?: communities.find { it.slug.equals(item.community, ignoreCase = true) }?.avatarUrl
                        KruzAvatar(item.communityMono, item.communityBg, item.communityAvatarRes, avatarUrl = commAvatarUrl, size = 26.dp)
                        Text("${item.community} · ${item.timeAgo}", color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        KruzMoreMenu(items = squadMenuActions(item), iconSize = 18.dp, tint = p.inkSecondary)
                    }
                }
                val cardIsAnon = item.anonymousMask || item.flair.equals("Anonymous", ignoreCase = true)
                if (!cardIsAnon) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.clickable { onOpenProfile(item.author) },
                    ) {
                        KruzAvatar(
                            initials = item.author.take(2),
                            colorHex = 0xFF2C2C32,
                            drawableRes = squadAvatarFor(item.author, false),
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
                            KruzAffiliateBadge(orgName = item.affiliatedOrg, avatarUrl = item.affiliatedOrgAvatarUrl, size = 11.5.dp)
                        }
                    }
                }
                if (item.crosspostOriginCommunity != null) {
                    Row(
                        modifier = Modifier
                            .clickable(enabled = item.crosspostSourceId != null && threads.any { it.id == item.crosspostSourceId }) {
                                item.crosspostSourceId?.let { onOpenPost(it) }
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
                Text(
                    item.flair,
                    color = if (cardIsAnon) p.brand else p.inkSecondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (cardIsAnon) p.brand.copy(alpha = 0.14f) else p.bgCard)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                )
                val sqMedia = item.effectiveMedia
                if (sqMedia.isNotEmpty()) {
                    KruzMediaGrid(
                        media = sqMedia,
                        maxHeightDp = 224.dp,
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
                } else {
                    KruzRichText(
                        text = item.body,
                        color = p.inkSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        onMentionClick = onOpenProfile,
                        onHashtagClick = { onSearchHashtag("#$it") },
                        onCommunityClick = { openCommunitySlug = it },
                        onTextClick = { onOpenPost(item.id) },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.height(32.dp).clip(CircleShape).background(voteBg).padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        KruzVoteArrow(
                            up = true,
                            filled = item.userVote == 1,
                            tint = voteInk,
                            size = 16.dp,
                            modifier = Modifier.clickable { onVote(item.id, 1) },
                        )
                        Text("${item.score}", color = voteInk, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                        KruzVoteArrow(
                            up = false,
                            filled = item.userVote == -1,
                            tint = voteInk,
                            size = 16.dp,
                            modifier = Modifier.clickable { onVote(item.id, -1) },
                        )
                    }
                    Row(
                        modifier = Modifier.height(32.dp).clip(CircleShape).background(p.bgCard).clickable { onOpenPost(item.id) }.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(KruzIcons.ChatCircle, contentDescription = "Comments", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                        Text("$count", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(CircleShape)
                            .background(if (item.reposted) p.emerald.copy(alpha = 0.14f) else p.bgCard)
                            .clickable { onOpenRepostMenu(item) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            if (item.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                            contentDescription = "Repost or quote",
                            tint = if (item.reposted) p.emerald else p.inkPrimary,
                            modifier = Modifier.size(14.5.dp),
                        )
                        Text(
                            "${item.reposts}",
                            color = if (item.reposted) p.emerald else p.inkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    KruzMarketPill(onClick = { onOpenPostMarket(item) }, compactSquad = true)
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier.height(32.dp).clip(CircleShape).background(p.bgCard).clickable { onOpenShareSheet(item) }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ShareFat, contentDescription = "Share", tint = p.inkPrimary, modifier = Modifier.size(15.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentBranch(
    comment: SquadCommentItem,
    depth: Int,
    collapsedIds: Set<String>,
    commentVotes: Map<String, Int>,
    onToggleCollapse: (String) -> Unit,
    onVote: (String, Int) -> Unit,
    onReply: (SquadCommentItem) -> Unit,
    onLike: (String) -> Unit = {},
    onRepost: (String) -> Unit = {},
    onBookmark: (String) -> Unit = {},
    onQuote: (SquadCommentItem) -> Unit = {},
    onMentionClick: (String) -> Unit = {},
    onHashtagClick: (String) -> Unit = {},
    onCommunityClick: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val isCollapsed = collapsedIds.contains(comment.id)
    val vote = commentVotes[comment.id] ?: comment.userVote
    val score = comment.score + vote - comment.userVote
    val hasChildren = comment.children.isNotEmpty()
    val drawRail = hasChildren && depth < 4

    if (isCollapsed) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (depth == 0) 14.dp else 0.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(p.bgSubtle)
                .border(1.dp, p.borderHairline, RoundedCornerShape(12.dp))
                .clickable { onToggleCollapse(comment.id) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(KruzIcons.PlusBold, contentDescription = "Expand", tint = p.brand, modifier = Modifier.size(11.dp))
            if (comment.anonymousMask) {
                Box(
                    modifier = Modifier.size(20.dp).clip(CircleShape).background(p.bgCard).border(1.dp, p.borderHairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.EyeSlash, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(11.dp))
                }
            } else {
                KruzAvatar(
                    initials = comment.author.take(2),
                    colorHex = 0xFF2C2C32,
                    drawableRes = squadAvatarFor(comment.author, false),
                    avatarUrl = comment.authorAvatarUrl,
                    size = 20.dp,
                    isSquare = comment.authorIsSquare,
                )
            }
            Text(comment.author, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!comment.anonymousMask && comment.authorVerified) {
                VerifiedBadge(size = 11.5.dp, isOrg = comment.authorIsSquare, isGov = comment.authorIsGov)
            }
            if (!comment.anonymousMask && !comment.affiliatedOrg.isNullOrBlank()) {
                KruzAffiliateBadge(orgName = comment.affiliatedOrg, avatarUrl = comment.affiliatedOrgAvatarUrl, size = 11.5.dp)
            }
            if (comment.isOp) {
                Text(
                    "OP",
                    color = p.brand,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.clip(CircleShape).background(p.brand.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 1.dp),
                )
            }
            Text("· ${comment.timeAgo}", color = p.inkMuted, fontSize = 11.5.sp)
            Spacer(Modifier.weight(1f))
            Text(
                "+${countTree(comment)}",
                color = p.inkSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(CircleShape).background(p.bgCard).padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (depth == 0) 14.dp else 0.dp,
                end = if (depth == 0) 14.dp else 0.dp,
                top = if (depth == 0) 10.dp else 10.dp,
                bottom = if (depth == 0) 8.dp else 2.dp,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onToggleCollapse(comment.id) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.clickable(enabled = !comment.anonymousMask) { onMentionClick(comment.author) },
            ) {
                if (comment.anonymousMask) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .border(1.dp, p.borderHairline, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.EyeSlash, contentDescription = null, tint = p.inkPrimary.copy(alpha = 0.9f), modifier = Modifier.size(13.dp))
                    }
                } else {
                    KruzAvatar(
                        initials = comment.author.take(2),
                        colorHex = 0xFF2C2C32,
                        drawableRes = squadAvatarFor(comment.author, false),
                        avatarUrl = comment.authorAvatarUrl,
                        size = 24.dp,
                        isSquare = comment.authorIsSquare,
                    )
                }
                Text(comment.author, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!comment.anonymousMask && comment.authorVerified) {
                    VerifiedBadge(size = 12.dp, isOrg = comment.authorIsSquare, isGov = comment.authorIsGov)
                }
                if (!comment.anonymousMask && !comment.affiliatedOrg.isNullOrBlank()) {
                    KruzAffiliateBadge(orgName = comment.affiliatedOrg, avatarUrl = comment.affiliatedOrgAvatarUrl, size = 12.dp)
                }
            }
            if (comment.isOp) {
                Text(
                    "OP",
                    color = p.brand,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.brand.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 1.5.dp),
                )
            }
            Text("· ${comment.timeAgo}", color = p.inkMuted, fontSize = 12.sp)
        }

        if (drawRail) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .fillMaxHeight()
                        .clickable { onToggleCollapse(comment.id) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .fillMaxHeight()
                            .background(
                                when {
                                    comment.isOp -> p.brand.copy(alpha = 0.42f)
                                    depth == 0 -> p.borderStrong
                                    else -> p.borderHairline
                                },
                                CircleShape,
                            ),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    KruzRichText(
                        text = comment.body,
                        color = p.inkPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.5.sp,
                        onMentionClick = onMentionClick,
                        onHashtagClick = onHashtagClick,
                        onCommunityClick = onCommunityClick,
                    )
                    CommentActionStrip(
                        score = score,
                        vote = vote,
                        liked = comment.liked,
                        reposted = comment.reposted,
                        reposts = comment.reposts,
                        bookmarked = comment.bookmarked,
                        quotes = comment.quotes,
                        showHide = true,
                        onVote = { dir -> onVote(comment.id, dir) },
                        onReply = { onReply(comment) },
                        onLike = { onLike(comment.id) },
                        onRepost = { onRepost(comment.id) },
                        onBookmark = { onBookmark(comment.id) },
                        onQuote = { onQuote(comment) },
                        onHide = { onToggleCollapse(comment.id) },
                    )
                    comment.children.forEach { child ->
                        CommentBranch(child, depth + 1, collapsedIds, commentVotes, onToggleCollapse, onVote, onReply, onLike, onRepost, onBookmark, onQuote, onMentionClick, onHashtagClick, onCommunityClick)
                    }
                }
            }
        } else {
            // Leaf comment: NO dangling vertical rail — aligned cleanly with author name
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 32.dp, top = 5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                KruzRichText(
                    text = comment.body,
                    color = p.inkPrimary,
                    fontSize = 14.sp,
                    lineHeight = 20.5.sp,
                    onMentionClick = onMentionClick,
                    onHashtagClick = onHashtagClick,
                    onCommunityClick = onCommunityClick,
                )
                CommentActionStrip(
                    score = score,
                    vote = vote,
                    liked = comment.liked,
                    reposted = comment.reposted,
                    reposts = comment.reposts,
                    bookmarked = comment.bookmarked,
                    quotes = comment.quotes,
                    showHide = false,
                    onVote = { dir -> onVote(comment.id, dir) },
                    onReply = { onReply(comment) },
                    onLike = { onLike(comment.id) },
                    onRepost = { onRepost(comment.id) },
                    onBookmark = { onBookmark(comment.id) },
                    onQuote = { onQuote(comment) },
                    onHide = { onToggleCollapse(comment.id) },
                )
                if (hasChildren) {
                    comment.children.forEach { child ->
                        CommentBranch(child, depth + 1, collapsedIds, commentVotes, onToggleCollapse, onVote, onReply, onLike, onRepost, onBookmark, onQuote, onMentionClick, onHashtagClick, onCommunityClick)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentActionStrip(
    score: Int,
    vote: Int,
    liked: Boolean = false,
    reposted: Boolean = false,
    reposts: Int = 0,
    bookmarked: Boolean = false,
    quotes: Int = 0,
    showHide: Boolean,
    onVote: (Int) -> Unit,
    onReply: () -> Unit,
    onLike: () -> Unit = {},
    onRepost: () -> Unit = {},
    onBookmark: () -> Unit = {},
    onQuote: () -> Unit = {},
    onHide: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KruzVoteArrow(
                up = true,
                filled = vote == 1,
                tint = if (vote == 1) p.brand else p.inkSecondary,
                size = 15.dp,
                modifier = Modifier.clickable { onVote(1) },
            )
            Text(
                "$score",
                color = if (vote == 1) p.brand else if (vote == -1) p.downvote else p.inkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            KruzVoteArrow(
                up = false,
                filled = vote == -1,
                tint = if (vote == -1) p.downvote else p.inkSecondary,
                size = 15.dp,
                modifier = Modifier.clickable { onVote(-1) },
            )
        }
        Icon(
            if (liked) KruzIcons.HeartFill else KruzIcons.Heart,
            contentDescription = "Like comment",
            tint = if (liked) p.brand else p.inkSecondary,
            modifier = Modifier.size(14.5.dp).clickable(onClick = onLike),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.clickable(onClick = onRepost),
        ) {
            Icon(
                if (reposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                contentDescription = "Repost comment",
                tint = if (reposted) p.emerald else p.inkSecondary,
                modifier = Modifier.size(14.5.dp),
            )
            if (reposts > 0) Text("$reposts", color = if (reposted) p.emerald else p.inkSecondary, fontSize = 11.5.sp)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.clickable(onClick = onQuote),
        ) {
            Icon(KruzIcons.PencilSimpleLine, contentDescription = "Quote comment", tint = p.inkSecondary, modifier = Modifier.size(13.5.dp))
            if (quotes > 0) Text("$quotes", color = p.inkSecondary, fontSize = 11.5.sp)
        }
        Icon(
            if (bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
            contentDescription = "Bookmark comment",
            tint = if (bookmarked) p.brand else p.inkSecondary,
            modifier = Modifier.size(14.dp).clickable(onClick = onBookmark),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.clickable(onClick = onReply),
        ) {
            Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(14.dp))
        }
        if (showHide) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.clickable(onClick = onHide),
            ) {
                Icon(KruzIcons.MinusBold, contentDescription = "Collapse", tint = p.inkMuted, modifier = Modifier.size(11.dp))
                Text("Hide", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}
