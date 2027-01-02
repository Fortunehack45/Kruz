package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzEntityEditorScreen
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMarketPill
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzMenuAction
import com.kruz.app.ui.components.KruzMoreMenu
import com.kruz.app.ui.components.KruzMentionSuggestions
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KruzSquadPostCard
import com.kruz.app.ui.components.KruzVoteArrow
import com.kruz.app.ui.components.KruzWidthClass
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.MediaFrame
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.activeMentionQuery
import com.kruz.app.ui.components.insertMentionHandle
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.components.squadTotalComments
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.launch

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

/**
 * 1-tap Squads vote toggle/switch for silent downvote UX:
 *  - Tapping the active arrow removes the vote (0).
 *  - Tapping the opposite arrow switches straight to that direction (-1 <-> +1) in 1 tap.
 */
fun nextSquadVote(currentVote: Int, direction: Int): Int {
    val dir = direction.coerceIn(-1, 1)
    return if (currentVote == dir) 0 else dir
}

data class SquadVoteResult(val vote: Int, val upvotes: Int, val downvotes: Int) {
    val netScore: Int get() = upvotes - downvotes
}

/**
 * Computes optimistic silent-downvote state with equal 1:1 ranking weight:
 *  - `upvotes` (displayed count) only reflects upvotes (never drops on silent downvote, never goes negative).
 *  - `downvotes` tracks real downvotes silently so `netScore = upvotes - downvotes` keeps equal 1:1 weight.
 */
fun applySilentSquadVote(
    upvotes: Int,
    downvotes: Int,
    currentVote: Int,
    direction: Int,
): SquadVoteResult {
    val next = nextSquadVote(currentVote, direction)
    val upDelta = (if (next == 1) 1 else 0) - (if (currentVote == 1) 1 else 0)
    val downDelta = (if (next == -1) 1 else 0) - (if (currentVote == -1) 1 else 0)
    return SquadVoteResult(
        vote = next,
        upvotes = (upvotes + upDelta).coerceAtLeast(0),
        downvotes = (downvotes + downDelta).coerceAtLeast(0),
    )
}

/** Full-bleed Reddit-style Squads feed & collapsible comment tree with KZ Post Market pill. */
@Composable
fun SquadsScreen(
    threads: List<SquadThreadItem>,
    communities: List<CommunityItem> = emptyList(),
    isLoading: Boolean = false,
    currentUserId: String? = null,
    currentUserHandle: String = "",
    showSearch: Boolean,
    openPostId: String?,
    initialFocusCommentId: String? = null,
    focusCommentNonce: Int = 0,
    initialSelectedCommunity: String? = null,
    openCommunitySlug: String? = null,
    onOpenCommunitySlugChange: ((String?) -> Unit)? = null,
    initialEditorMode: String? = null, // null | "create" | "edit"
    rankingSignals: com.kruz.app.core.KruzRankingSignals = com.kruz.app.core.KruzRankingSignals(),
    rankingEpoch: Int = 0,
    onOpenPost: (String?) -> Unit,
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onComposeInCommunity: (String) -> Unit = {},
    onVote: (String, Int) -> Unit,
    onToggleJoin: (String) -> Unit,
    onAddComment: (String, String, Boolean, String?, com.kruz.app.ui.components.KruzLinkPreview?, String?) -> Unit,
    onDeleteComment: (String, String, String) -> Unit = { _, _, _ -> },
    onToggleCommentLike: (String, String) -> Unit = { _, _ -> },
    onToggleCommentRepost: (String, String) -> Unit = { _, _ -> },
    onToggleCommentBookmark: (String, String) -> Unit = { _, _ -> },
    onQuoteComment: (SquadThreadItem, SquadCommentItem) -> Unit = { _, _ -> },
    onShareComment: (SquadThreadItem, SquadCommentItem) -> Unit = { _, _ -> },
    onToggleBookmarkSquad: (String) -> Unit = {},
    onDeletePost: (String) -> Unit = {},
    onOpenPostMarket: (SquadThreadItem) -> Unit = {},
    onOpenRepostMenu: (SquadThreadItem) -> Unit = {},
    onOpenShareSheet: (SquadThreadItem) -> Unit = {},
    onOpenPostAnalytics: ((String) -> Unit)? = null,
    onUncrosspost: (SquadThreadItem) -> Unit = {},
    onCreateCommunity: (EntityFormResult) -> Unit = {},
    onUpdateCommunity: (String, EntityFormResult) -> Unit = { _, _ -> },
    onToggleJoinCommunity: (String) -> Unit = {},
    onRequestCreateCommunity: () -> Unit = {},
    onRequestEditCommunity: (CommunityItem) -> Unit = {},
    onEditPost: ((SquadThreadItem) -> Unit)? = null,
    onEditorOpenChange: (Boolean) -> Unit = {},
    topContentPadding: Dp = 0.dp,
    bottomContentPadding: Dp = 0.dp,
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val feedListState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.LazyListState.Saver,
    ) {
        androidx.compose.foundation.lazy.LazyListState()
    }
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
    var localOpenCommunitySlug by remember { mutableStateOf(openCommunitySlug?.takeIf { it.isNotBlank() }) }
    val activeCommunitySlug = if (onOpenCommunitySlugChange != null) openCommunitySlug?.takeIf { it.isNotBlank() } else localOpenCommunitySlug
    val setOpenCommunitySlug: (String?) -> Unit = { next ->
        val norm = next?.trim()?.takeIf { it.isNotBlank() }?.let {
            if (it.startsWith("k/", ignoreCase = true)) it else "k/$it"
        }
        if (norm != null) selected = norm
        if (onOpenCommunitySlugChange != null) onOpenCommunitySlugChange(norm)
        else localOpenCommunitySlug = norm
    }
    BackHandler(enabled = activeCommunitySlug != null && openPostId == null) {
        setOpenCommunitySlug(null)
    }
    var sortBy by remember { mutableStateOf("Hot") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showRulesExpanded by remember(selected) { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var commentSort by remember { mutableStateOf("Best") }
    var collapsedIds by remember { mutableStateOf(setOf<String>()) }
    var commentVotes by remember { mutableStateOf(mapOf<String, Int>()) }
    var commentDraftField by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val commentDraft = commentDraftField.text
    var commentLinkPreview by remember { mutableStateOf<com.kruz.app.ui.components.KruzLinkPreview?>(null) }
    var commentFetchingPreview by remember { mutableStateOf(false) }
    var commentDismissedUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(commentDraft, commentDismissedUrls) {
        val detected = com.kruz.app.ui.components.kruzExtractFirstUrl(commentDraft)
        if (detected == null || !com.kruz.app.ui.components.kruzShouldAutoFetchPreview(detected) || detected in commentDismissedUrls) {
            if (detected == null) commentLinkPreview = null
            commentFetchingPreview = false
            return@LaunchedEffect
        }
        if (commentLinkPreview?.url == detected) return@LaunchedEffect
        kotlinx.coroutines.delay(450)
        commentFetchingPreview = true
        val fetched = com.kruz.app.data.KruzSupabaseClient.fetchLinkPreview(detected)
        commentFetchingPreview = false
        if (fetched != null) commentLinkPreview = fetched
    }
    var useMask by remember { mutableStateOf(false) }
    var commentMediaUrl by remember(openPostId) { mutableStateOf<String?>(null) }
    var commentGifEmojiTab by remember { mutableStateOf<String?>(null) }
    var replyTarget by remember(openPostId) { mutableStateOf<Pair<String, String>?>(null) }
    var hiddenIds by remember { mutableStateOf(setOf<String>()) }
    var mutedCommunities by remember { mutableStateOf(setOf<String>()) }
    var repostSheetComment by remember { mutableStateOf<SquadCommentItem?>(null) }
    var highlightedCommentId by remember { mutableStateOf<String?>(null) }

    fun squadMenuActions(post: SquadThreadItem): List<KruzMenuAction> = buildList {
        val isMine = currentUserHandle.isNotBlank() && post.author.equals(currentUserHandle, ignoreCase = true)
        if (isMine) {
            if (onEditPost != null && com.kruz.app.util.isWithinKruzEditWindow(post.createdAtIso)) {
                add(
                    KruzMenuAction("Edit post", KruzIcons.PencilSimpleLine) {
                        onEditPost(post)
                    },
                )
            }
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

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 720.dp) {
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
                                .clickable { setOpenCommunitySlug(activePost.community) }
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

            LaunchedEffect(openPostId, initialFocusCommentId, focusCommentNonce, activePost.comments) {
                val targetId = initialFocusCommentId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
                val ancestors = com.kruz.app.model.findSquadCommentAncestorIds(activePost.comments, targetId)
                if (ancestors.isNotEmpty()) {
                    collapsedIds = collapsedIds - ancestors
                }
                val topIdx = com.kruz.app.model.findTopLevelSquadCommentIndex(sortedComments, targetId)
                if (topIdx >= 0) {
                    highlightedCommentId = targetId
                    // Header OP card + Comments header occupy indices 0 and 1
                    listState.animateScrollToItem(topIdx + 2)
                    kotlinx.coroutines.delay(2600L)
                    if (highlightedCommentId == targetId) highlightedCommentId = null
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
                            val cleanDetailFlair = activePost.flair.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                            if (cleanDetailFlair != null) {
                                Text(
                                    cleanDetailFlair,
                                    color = if (isAnonFlair) p.brand else p.inkSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isAnonFlair) p.brand.copy(alpha = 0.14f) else p.bgCard)
                                        .padding(horizontal = 10.dp, vertical = 3.5.dp),
                                )
                            }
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
                        val activeSqBody = if (activePost.linkPreview != null) {
                            com.kruz.app.ui.components.kruzStripPreviewUrl(activePost.body, activePost.linkPreview)
                        } else activePost.body
                        if (activeSqBody.isNotBlank()) {
                            KruzRichText(
                                text = activeSqBody,
                                color = p.inkSecondary,
                                fontSize = 14.5.sp,
                                lineHeight = 21.5.sp,
                                onMentionClick = onOpenProfile,
                                onHashtagClick = { onSearchHashtag("#$it") },
                                onCommunityClick = { setOpenCommunitySlug(it) },
                            )
                        }
                        val activeSqMedia = activePost.effectiveMedia
                        if (activePost.linkPreview != null) {
                            com.kruz.app.ui.components.KruzLinkPreviewCard(
                                preview = activePost.linkPreview,
                                compact = false,
                            )
                        }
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
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.width(86.dp).height(34.dp).clip(CircleShape).background(voteBg),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Box(
                                        modifier = Modifier.width(26.dp).fillMaxHeight().clickable { onVote(activePost.id, 1) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KruzVoteArrow(
                                            up = true,
                                            filled = activePost.userVote == 1,
                                            tint = voteInk,
                                            size = 15.dp,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            com.kruz.app.ui.components.formatVoteScore(activePost.score),
                                            color = voteInk,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier.width(26.dp).fillMaxHeight().clickable { onVote(activePost.id, -1) },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KruzVoteArrow(
                                            up = false,
                                            filled = activePost.userVote == -1,
                                            tint = voteInk,
                                            size = 15.dp,
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.height(34.dp).clip(CircleShape).background(p.bgCard).clickable { replyTarget = null }.padding(horizontal = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(KruzIcons.ChatCircle, contentDescription = "Comments", tint = p.inkPrimary, modifier = Modifier.size(14.5.dp))
                                    Text("$totalCount", color = p.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                }
                                Row(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(CircleShape)
                                        .background(if (activePost.reposted) p.emerald.copy(alpha = 0.14f) else p.bgCard)
                                        .clickable { onOpenRepostMenu(activePost) }
                                        .padding(horizontal = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        if (activePost.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                                        contentDescription = "Repost or quote",
                                        tint = if (activePost.reposted) p.emerald else p.inkPrimary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        "${activePost.reposts}",
                                        color = if (activePost.reposted) p.emerald else p.inkPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                                KruzMarketPill(onClick = { onOpenPostMarket(activePost) }, compactSquad = true)
                            }
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(34.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable { onOpenShareSheet(activePost) },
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
                                currentUserId = currentUserId,
                                currentUserHandle = currentUserHandle,
                                collapsedIds = collapsedIds,
                                commentVotes = commentVotes,
                                onToggleCollapse = { id -> collapsedIds = if (collapsedIds.contains(id)) collapsedIds - id else collapsedIds + id },
                                onVote = { id, dir -> commentVotes = commentVotes + (id to nextSquadVote(commentVotes[id] ?: 0, dir)) },
                                onReply = { target -> replyTarget = target.id to target.author },
                                onDelete = { target ->
                                    onDeleteComment(activePost.id, target.id, target.body)
                                    if (replyTarget?.first == target.id) replyTarget = null
                                    onToast("Comment deleted")
                                },
                                onLike = { id -> onToggleCommentLike(activePost.id, id) },
                                onRepost = { id ->
                                    fun findC(list: List<SquadCommentItem>): SquadCommentItem? {
                                        for (item in list) {
                                            if (item.id == id) return item
                                            val sub = findC(item.children)
                                            if (sub != null) return sub
                                        }
                                        return null
                                    }
                                    repostSheetComment = findC(activePost.comments)
                                },
                                onBookmark = { id -> onToggleCommentBookmark(activePost.id, id) },
                                onQuote = { target -> onQuoteComment(activePost, target) },
                                onShare = { target -> onShareComment(activePost, target) },
                                onMentionClick = onOpenProfile,
                                onHashtagClick = { onSearchHashtag("#$it") },
                                onCommunityClick = { setOpenCommunitySlug(it) },
                                highlightedCommentId = highlightedCommentId,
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
                    onSelect = { handle ->
                        val next = insertMentionHandle(commentDraft, handle)
                        commentDraftField = com.kruz.app.ui.components.textFieldValueAtEnd(next)
                    },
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
                if (commentFetchingPreview && commentLinkPreview == null) {
                    Text(
                        "Loading link preview...",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                val curCommentLp = commentLinkPreview
                if (curCommentLp != null) {
                    com.kruz.app.ui.components.KruzLinkPreviewCard(
                        preview = curCommentLp,
                        compact = true,
                        onRemove = {
                            val typed = com.kruz.app.ui.components.kruzExtractFirstUrl(commentDraft)
                            commentDismissedUrls = buildSet {
                                addAll(commentDismissedUrls)
                                add(curCommentLp.url)
                                if (typed != null) add(typed)
                            }
                            commentLinkPreview = null
                        },
                    )
                }
                val sqEmojiQuery = com.kruz.app.ui.components.activeEmojiShortcodeQuery(commentDraft)
                if (sqEmojiQuery != null) {
                    com.kruz.app.ui.components.KruzEmojiShortcodeSuggestions(
                        query = sqEmojiQuery,
                        onSelect = { em ->
                            commentDraftField = com.kruz.app.ui.components.textFieldValueAtEnd(
                                com.kruz.app.ui.components.insertCustomEmojiTokenAtTail(commentDraft, em),
                            )
                        },
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                val attachedGif = commentMediaUrl
                if (!attachedGif.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .width(120.dp)
                            .height(84.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.bgCard),
                    ) {
                        KruzMediaImage(
                            resId = null,
                            url = attachedGif,
                            contentDescription = "GIF attachment",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.65f))
                                .clickable { commentMediaUrl = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = "Remove GIF", tint = Color.White, modifier = Modifier.size(12.dp))
                        }
                    }
                }
                val canSendComment = commentDraft.isNotBlank() || !commentMediaUrl.isNullOrBlank()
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
                            value = commentDraftField,
                            onValueChange = { commentDraftField = it },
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
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .border(1.dp, p.inkSecondary, RoundedCornerShape(5.dp))
                                .clickable { commentGifEmojiTab = "gif" }
                                .padding(horizontal = 4.dp, vertical = 1.dp),
                        ) {
                            Text("GIF", color = p.inkSecondary, fontSize = 9.5.sp, fontWeight = FontWeight.ExtraBold)
                        }
                        Icon(
                            KruzIcons.Smiley,
                            contentDescription = "Emoji",
                            tint = p.inkSecondary,
                            modifier = Modifier.size(17.dp).clickable { commentGifEmojiTab = "custom" },
                        )
                        Icon(
                            KruzIcons.At,
                            contentDescription = "Mention",
                            tint = p.inkSecondary,
                            modifier = Modifier.size(17.dp).clickable {
                                val cur = commentDraftField
                                val start = cur.selection.min.coerceIn(0, cur.text.length)
                                val end = cur.selection.max.coerceIn(0, cur.text.length)
                                val before = cur.text.substring(0, start)
                                val after = cur.text.substring(end)
                                val ins = if (before.isNotEmpty() && !before.last().isWhitespace()) " @" else "@"
                                commentDraftField = androidx.compose.ui.text.input.TextFieldValue(
                                    before + ins + after,
                                    androidx.compose.ui.text.TextRange(before.length + ins.length),
                                )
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
                                onAddComment(activePost.id, commentDraft.trim(), useMask, replyTarget?.first, commentLinkPreview, commentMediaUrl)
                                commentDraftField = androidx.compose.ui.text.input.TextFieldValue("")
                                commentMediaUrl = null
                                commentLinkPreview = null
                                commentDismissedUrls = emptySet()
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
        }
        commentGifEmojiTab?.let { startTab ->
            com.kruz.app.ui.components.KruzGifEmojiSheet(
                initialTab = startTab,
                allowGif = true,
                onSelectGif = { gif ->
                    commentMediaUrl = gif.url
                    commentGifEmojiTab = null
                },
                onSelectEmoji = { token ->
                    commentDraftField = with(commentDraftField) {
                        val s = selection.min.coerceIn(0, text.length)
                        val e = selection.max.coerceIn(0, text.length)
                        val next = text.substring(0, s) + token + text.substring(e)
                        androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(s + token.length))
                    }
                    commentGifEmojiTab = null
                },
                onDismiss = { commentGifEmojiTab = null },
            )
        }
        repostSheetComment?.let { targetComment ->
            RepostActionSheet(
                reposted = targetComment.reposted,
                onRepost = {
                    onToggleCommentRepost(activePost.id, targetComment.id)
                    repostSheetComment = null
                },
                onQuote = {
                    repostSheetComment = null
                    onQuoteComment(activePost, targetComment)
                },
                onDismiss = { repostSheetComment = null },
            )
        }
        }
        return
    }

    // Dedicated Full-Screen Community Page
    val viewedSlug = activeCommunitySlug
    if (!viewedSlug.isNullOrBlank()) {
        val normSlug = if (viewedSlug.startsWith("k/", ignoreCase = true)) viewedSlug else "k/$viewedSlug"
        val comm = communities.find { it.slug.equals(normSlug, ignoreCase = true) }
        val commPosts = remember(threads, normSlug) {
            threads.filter { !hiddenIds.contains(it.id) && it.community.equals(normSlug, ignoreCase = true) }
        }
        var commTab by remember(normSlug) { mutableIntStateOf(0) } // 0 = Posts, 1 = Members
        var commRulesOpen by remember(normSlug) { mutableStateOf(false) }
        var commFlairs by remember(normSlug) { mutableStateOf<List<com.kruz.app.model.CommunityFlairItem>>(emptyList()) }
        var commRequireFlair by remember(normSlug) { mutableStateOf(comm?.requirePostFlair ?: false) }
        var commFlairAdmin by remember(normSlug) { mutableStateOf(false) }
        var selectedFlairFilter by remember(normSlug) { mutableStateOf<String?>(null) }
        var showManageFlairs by remember(normSlug) { mutableStateOf(false) }
        var membersList by remember(normSlug) { mutableStateOf<List<CommunityMemberRow>>(emptyList()) }
        var membersLoading by remember(normSlug) { mutableStateOf(false) }
        var rolePickerMember by remember(normSlug) { mutableStateOf<CommunityMemberRow?>(null) }
        val commScope = rememberCoroutineScope()
        val commCtx = LocalContext.current

        LaunchedEffect(normSlug) {
            if (normSlug.isNotBlank()) {
                runCatching {
                    KruzSupabaseClient.listCommunityFlairs(normSlug).getOrNull()
                }.getOrNull()?.let { res ->
                    commFlairs = res.flairs
                    commRequireFlair = res.requirePostFlair
                    commFlairAdmin = res.isAdmin
                }
            }
        }
        val filteredCommPosts = remember(commPosts, selectedFlairFilter) {
            val f = selectedFlairFilter
            if (f.isNullOrBlank()) commPosts
            else commPosts.filter { it.flair.equals(f, ignoreCase = true) }
        }

        LaunchedEffect(normSlug, commTab, comm?.membersCount) {
            if (commTab == 1 && KruzSupabaseClient.isSignedIn) {
                membersLoading = true
                runCatching {
                    val arr = KruzSupabaseClient.listCommunityMembers(normSlug, 60)
                    val parsed = buildList {
                        for (i in 0 until arr.length()) {
                            val o = arr.optJSONObject(i) ?: continue
                            val h = KruzSupabaseClient.optClean(o, "handle") ?: continue
                            val tier = KruzSupabaseClient.optClean(o, "account_tier") ?: "free"
                            val shape = KruzSupabaseClient.optClean(o, "avatar_shape")
                                ?: KruzSupabaseClient.optClean(o, "badge_shape")
                                ?: "circle"
                            add(
                                CommunityMemberRow(
                                    userId = o.optString("user_id"),
                                    handle = h,
                                    displayName = KruzSupabaseClient.optClean(o, "display_name") ?: h,
                                    avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                                    role = (KruzSupabaseClient.optClean(o, "role") ?: "member").lowercase(),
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
        val canEditComm = comm != null && (comm.isAdmin || commFlairAdmin || (!KruzSupabaseClient.currentUserId.isNullOrBlank() && comm.creatorId == KruzSupabaseClient.currentUserId))

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 720.dp) {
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
                            .clickable { setOpenCommunitySlug(null) },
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
                    if (canEditComm && comm != null) {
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
                        val bannerUrl = comm?.bannerUrl
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(116.dp)
                                .background(Color(cAccent).copy(alpha = 0.28f)),
                        ) {
                            if (!bannerUrl.isNullOrBlank()) {
                                KruzMediaImage(
                                    resId = null,
                                    url = bannerUrl,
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
                            val commDesc = comm?.description
                            if (!commDesc.isNullOrBlank()) {
                                KruzRichText(
                                    text = commDesc,
                                    color = p.inkSecondary,
                                    fontSize = 13.5.sp,
                                    lineHeight = 19.5.sp,
                                    onMentionClick = onOpenProfile,
                                    onHashtagClick = { onSearchHashtag("#$it") },
                                    onCommunityClick = { setOpenCommunitySlug(it) },
                                )
                            }
                            val commRules = comm?.rules.orEmpty()
                            if (commRules.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { commRulesOpen = !commRulesOpen }.padding(top = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("Community rules (${commRules.size})", color = p.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                    Icon(
                                        if (commRulesOpen) KruzIcons.CaretDownBold else KruzIcons.CaretRightBold,
                                        contentDescription = null,
                                        tint = p.inkMuted,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                                if (commRulesOpen) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        commRules.forEachIndexed { idx, r ->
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
                                    Text("+ Post in $normSlug", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(p.bgCard)
                                        .border(1.dp, p.borderHairline, CircleShape)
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
                                    Icon(KruzIcons.ShareFat, contentDescription = "Share community link", tint = p.inkPrimary, modifier = Modifier.size(16.dp))
                                }
                                if (canEditComm && comm != null) {
                                    Row(
                                        modifier = Modifier
                                            .height(36.dp)
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .border(1.dp, p.borderHairline, CircleShape)
                                            .clickable { showManageFlairs = true }
                                            .padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(KruzIcons.Hash, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                                        Text("Tags", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .height(36.dp)
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .border(1.dp, p.borderHairline, CircleShape)
                                            .clickable { onRequestEditCommunity(comm) }
                                            .padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(KruzIcons.PencilSimpleLine, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(13.dp))
                                        Text("Edit", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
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
                    if (commFlairs.isNotEmpty()) {
                        item(key = "cp-flair-filter") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 14.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "All",
                                    color = if (selectedFlairFilter == null) p.btnSolidInk else p.inkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (selectedFlairFilter == null) p.btnSolidBg else p.bgSubtle)
                                        .border(1.dp, p.borderHairline, CircleShape)
                                        .clickable { selectedFlairFilter = null }
                                        .padding(horizontal = 11.dp, vertical = 4.dp),
                                )
                                commFlairs.forEach { fl ->
                                    val active = selectedFlairFilter.equals(fl.name, ignoreCase = true)
                                    com.kruz.app.ui.components.KruzFlairPill(
                                        name = fl.name,
                                        bgColorHex = if (active) fl.bgColor else null,
                                        textColorHex = if (active) fl.textColor else null,
                                        emoji = fl.emoji,
                                        modOnly = fl.modOnly,
                                        modifier = Modifier.border(
                                            1.dp,
                                            if (active) Color.Transparent else com.kruz.app.ui.components.parseHexColorOr(fl.bgColor, p.borderHairline).copy(alpha = 0.55f),
                                            CircleShape,
                                        ),
                                        onClick = { selectedFlairFilter = if (active) null else fl.name },
                                    )
                                }
                            }
                        }
                    }
                    if (filteredCommPosts.isEmpty()) {
                        item(key = "cp-posts-empty") {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    if (selectedFlairFilter != null) "No \"$selectedFlairFilter\" posts yet" else "No posts in $normSlug yet",
                                    color = p.inkPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text("Be the first to share a discussion here.", color = p.inkMuted, fontSize = 13.sp)
                            }
                        }
                    } else {
                        items(filteredCommPosts.size, key = { idx -> "cp-${filteredCommPosts[idx].id}-$idx" }) { idx ->
                            val item = filteredCommPosts[idx]
                            KruzSquadPostCard(
                                item = item,
                                communities = communities,
                                currentUserHandle = currentUserHandle,
                                showJoinButton = false,
                                canOpenCrosspostSource = item.crosspostSourceId != null && threads.any { it.id == item.crosspostSourceId },
                                menuActions = squadMenuActions(item),
                                onOpenPost = { onOpenPost(it) },
                                onOpenCommunity = { setOpenCommunitySlug(it) },
                                onClickFlair = { _, flairName -> selectedFlairFilter = if (selectedFlairFilter.equals(flairName, ignoreCase = true)) null else flairName },
                                onOpenProfile = onOpenProfile,
                                onSearchHashtag = onSearchHashtag,
                                onToggleJoin = onToggleJoin,
                                onVote = onVote,
                                onOpenRepostMenu = onOpenRepostMenu,
                                onOpenPostMarket = onOpenPostMarket,
                                onOpenShareSheet = onOpenShareSheet,
                                onOpenPostAnalytics = onOpenPostAnalytics,
                                onUncrosspost = onUncrosspost,
                            )
                        }
                    }
                } else {
                    if (membersLoading && membersList.isEmpty()) {
                        items(5, key = { "cp-mem-skel-$it" }) {
                            Box(modifier = Modifier.padding(horizontal = 14.dp)) {
                                com.kruz.app.ui.components.PersonRowSkeleton(showButton = false)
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
                        items(membersList.size, key = { idx -> val m = membersList[idx]; "mem-${m.userId.ifBlank { m.handle }}-$idx" }) { idx ->
                            val member = membersList[idx]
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
                                val canManageRole = comm?.isAdmin == true &&
                                    member.role != "owner" &&
                                    member.userId.isNotBlank() &&
                                    member.userId != KruzSupabaseClient.currentUserId
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (member.role != "member" && member.role.isNotBlank()) {
                                        Text(
                                            member.role.replaceFirstChar { it.uppercase() },
                                            color = p.brand,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.brand.copy(alpha = 0.14f))
                                                .let { m -> if (canManageRole) m.clickable { rolePickerMember = member } else m }
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }
                                    if (canManageRole) {
                                        Text(
                                            "Role",
                                            color = p.inkPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.bgCard)
                                                .border(1.dp, p.borderHairline, CircleShape)
                                                .clickable { rolePickerMember = member }
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        rolePickerMember?.let { target ->
            val roleOptions = listOf(
                Triple("admin", "Admin", "Can edit community and manage moderators"),
                Triple("mod", "Moderator", "Can edit rules and moderate content"),
                Triple("vip", "VIP", "Highlighted community member"),
                Triple("member", "Member", "Standard community member"),
                Triple("remove", "Remove from community", "Remove this user from $normSlug"),
            )
            com.kruz.app.ui.components.KruzDraggableSheet(
                allowExpand = false,
                onDismiss = { rolePickerMember = null },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Manage @${target.handle}",
                        color = p.inkPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        "Current role: ${target.role.replaceFirstChar { it.uppercase() }}",
                        color = p.inkMuted,
                        fontSize = 12.5.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    roleOptions.forEach { (key, label, sub) ->
                        val isDestructive = key == "remove"
                        val isSelected = target.role == key
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isSelected) p.brand.copy(alpha = 0.14f) else p.bgSubtle)
                                .border(1.dp, if (isSelected) p.brand else p.borderHairline, RoundedCornerShape(14.dp))
                                .clickable {
                                    rolePickerMember = null
                                    commScope.launch {
                                        val res = KruzSupabaseClient.setCommunityMemberRole(normSlug, target.userId, key)
                                        res.onSuccess {
                                            membersList = if (key == "remove") {
                                                membersList.filterNot { it.userId == target.userId }
                                            } else {
                                                membersList.map { if (it.userId == target.userId) it.copy(role = key) else it }
                                            }
                                            onToast(if (key == "remove") "Removed @${target.handle}" else "@${target.handle} is now $label")
                                        }.onFailure { err ->
                                            onToast(err.message ?: "Could not update role")
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(label, color = if (isDestructive) p.crimson else p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text(sub, color = p.inkMuted, fontSize = 11.5.sp)
                            }
                            if (isSelected) {
                                Icon(KruzIcons.CheckBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
        }
        if (showManageFlairs) {
            com.kruz.app.ui.components.KruzManageFlairsDialog(
                communitySlug = normSlug,
                initialFlairs = commFlairs,
                initialRequirePostFlair = commRequireFlair,
                onUpdated = { nextFlairs, nextReq ->
                    commFlairs = nextFlairs
                    commRequireFlair = nextReq
                    if (selectedFlairFilter != null && nextFlairs.none { it.name.equals(selectedFlairFilter, ignoreCase = true) }) {
                        selectedFlairFilter = null
                    }
                },
                onToast = onToast,
                onDismiss = { showManageFlairs = false },
            )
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
                    "Top" -> list.sortedByDescending { it.score - it.downvotes }
                    "New" -> list.sortedByDescending { if (it.timeAgo == "now") 1 else 0 }
                    "Rising" -> list.sortedByDescending { (if (it.timeAgo == "now") 10_000 else 0) + (it.commentCount + it.reposts) * 2 + (it.score - it.downvotes) / 4 }
                    else -> list.sortedByDescending { sq ->
                        if (sq.timeAgo == "now") 1_000_000.0
                        else {
                            val ageH = com.kruz.app.core.parseRelativeAgeHours(sq.timeAgo)
                            val topics = com.kruz.app.core.inferPostTopics(sq.flair, sq.community, "${sq.title} ${sq.body}")
                            val (overlap, tw) = com.kruz.app.core.computeTopicAffinityInputs(rankingSignals, topics)
                            val joinedBoost = if (sq.joined || rankingSignals.joinedSquads.contains(sq.community.lowercase())) 0.65 else 0.0
                            KruzRustEngine.rankSquadHotV16(
                                com.kruz.app.core.SquadRankInputV16(
                                    upvotes = sq.score.coerceAtLeast(0).toDouble(),
                                    downvotes = sq.downvotes.coerceAtLeast(0).toDouble(),
                                    comments = sq.commentCount.toDouble(),
                                    dwellSecs = sq.avgDwellMs / 1000.0,
                                    interestMatch = overlap * 0.5 + tw * 0.5 + joinedBoost,
                                    ageHours = ageH,
                                ),
                            )
                        }
                    }
                }
            }
    }

    val isWideSquads = LocalKruzLayoutInfo.current.isTabletOrWide
    com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 720.dp) {
    LazyColumn(
        state = feedListState,
        modifier = Modifier.fillMaxSize().background(p.bgCanvas),
        contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isWideSquads && !showSearch) {
            item(key = "squads-wide-header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 14.dp, top = 8.dp, bottom = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "Squads",
                        color = p.inkPrimary,
                        fontFamily = com.kruz.app.ui.theme.KruzFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 22.sp,
                        letterSpacing = (-0.6).sp,
                    )
                    Text(
                        "+ Create",
                        color = p.brand,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { onRequestCreateCommunity() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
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
                            .clickable { setOpenCommunitySlug(activeCommunity.slug) },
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
                                    .clickable { setOpenCommunitySlug(activeCommunity.slug) },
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

        if (isLoading && visible.isEmpty()) {
            if (boards.size <= 1) {
                item(key = "squads_chips_skel") { com.kruz.app.ui.components.SquadCommunityChipsSkeleton() }
            }
            item(key = "squads_skel_1") { com.kruz.app.ui.components.SquadThreadSkeletonCard(withMedia = true) }
            item(key = "squads_skel_2") { com.kruz.app.ui.components.SquadThreadSkeletonCard(withMedia = false) }
            item(key = "squads_skel_3") { com.kruz.app.ui.components.SquadThreadSkeletonCard(withMedia = true) }
        } else if (visible.isEmpty()) {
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

        items(visible, key = { it.id }, contentType = { "squad-post" }) { item ->
            KruzSquadPostCard(
                item = item,
                communities = communities,
                currentUserHandle = currentUserHandle,
                showJoinButton = true,
                canOpenCrosspostSource = item.crosspostSourceId != null && threads.any { it.id == item.crosspostSourceId },
                menuActions = squadMenuActions(item),
                onOpenPost = { onOpenPost(it) },
                onOpenCommunity = { setOpenCommunitySlug(it) },
                onOpenProfile = onOpenProfile,
                onSearchHashtag = onSearchHashtag,
                onToggleJoin = onToggleJoin,
                onVote = onVote,
                onOpenRepostMenu = onOpenRepostMenu,
                onOpenPostMarket = onOpenPostMarket,
                onOpenShareSheet = onOpenShareSheet,
                onOpenPostAnalytics = onOpenPostAnalytics,
                onUncrosspost = onUncrosspost,
            )
        }
    }
    }
}

@Composable
private fun CommentBranch(
    comment: SquadCommentItem,
    depth: Int,
    currentUserId: String? = null,
    currentUserHandle: String = "",
    collapsedIds: Set<String>,
    commentVotes: Map<String, Int>,
    onToggleCollapse: (String) -> Unit,
    onVote: (String, Int) -> Unit,
    onReply: (SquadCommentItem) -> Unit,
    onDelete: (SquadCommentItem) -> Unit = {},
    onLike: (String) -> Unit = {},
    onRepost: (String) -> Unit = {},
    onBookmark: (String) -> Unit = {},
    onQuote: (SquadCommentItem) -> Unit = {},
    onShare: (SquadCommentItem) -> Unit = {},
    onMentionClick: (String) -> Unit = {},
    onHashtagClick: (String) -> Unit = {},
    onCommunityClick: (String) -> Unit = {},
    highlightedCommentId: String? = null,
) {
    val p = LocalKruzPalette.current
    val isCollapsed = collapsedIds.contains(comment.id)
    val isSelfComment = (!currentUserId.isNullOrBlank() && comment.authorId == currentUserId) ||
        (!comment.anonymousMask && currentUserHandle.isNotBlank() && comment.author.equals(currentUserHandle, ignoreCase = true))
    val vote = commentVotes[comment.id] ?: comment.userVote
    val score = (comment.score + (if (vote == 1) 1 else 0) - (if (comment.userVote == 1) 1 else 0)).coerceAtLeast(0)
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

    val isHighlighted = highlightedCommentId != null && highlightedCommentId == comment.id
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isHighlighted) {
                    Modifier
                        .padding(horizontal = if (depth == 0) 8.dp else 0.dp, vertical = 2.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.brand.copy(alpha = 0.10f))
                        .border(1.dp, p.brand.copy(alpha = 0.60f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 6.dp)
                } else Modifier,
            )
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
                    val cDisplayBody = if (comment.linkPreview != null) {
                        com.kruz.app.ui.components.kruzStripPreviewUrl(comment.body, comment.linkPreview)
                    } else comment.body
                    if (cDisplayBody.isNotBlank()) {
                        KruzRichText(
                            text = cDisplayBody,
                            color = p.inkPrimary,
                            fontSize = 14.sp,
                            lineHeight = 20.5.sp,
                            onMentionClick = onMentionClick,
                            onHashtagClick = onHashtagClick,
                            onCommunityClick = onCommunityClick,
                        )
                    }
                    if (!comment.mediaUrl.isNullOrBlank()) {
                        KruzMediaImage(
                            resId = null,
                            url = comment.mediaUrl,
                            contentDescription = "Comment media",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .widthIn(max = 220.dp)
                                .heightIn(min = 110.dp, max = 180.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    }
                    if (comment.linkPreview != null) {
                        com.kruz.app.ui.components.KruzLinkPreviewCard(
                            preview = comment.linkPreview,
                            compact = true,
                        )
                    }
                    CommentActionStrip(
                        score = score,
                        vote = vote,
                        liked = comment.liked,
                        reposted = comment.reposted,
                        reposts = comment.reposts,
                        bookmarked = comment.bookmarked,
                        quotes = comment.quotes,
                        showHide = true,
                        isSelf = isSelfComment,
                        onVote = { dir -> onVote(comment.id, dir) },
                        onReply = { onReply(comment) },
                        onDelete = { onDelete(comment) },
                        onLike = { onLike(comment.id) },
                        onRepost = { onRepost(comment.id) },
                        onBookmark = { onBookmark(comment.id) },
                        onQuote = { onQuote(comment) },
                        onShare = { onShare(comment) },
                        onHide = { onToggleCollapse(comment.id) },
                    )
                    comment.children.forEach { child ->
                        CommentBranch(child, depth + 1, currentUserId, currentUserHandle, collapsedIds, commentVotes, onToggleCollapse, onVote, onReply, onDelete, onLike, onRepost, onBookmark, onQuote, onShare, onMentionClick, onHashtagClick, onCommunityClick, highlightedCommentId)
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
                val cDisplayBody = if (comment.linkPreview != null) {
                    com.kruz.app.ui.components.kruzStripPreviewUrl(comment.body, comment.linkPreview)
                } else comment.body
                if (cDisplayBody.isNotBlank()) {
                    KruzRichText(
                        text = cDisplayBody,
                        color = p.inkPrimary,
                        fontSize = 14.sp,
                        lineHeight = 20.5.sp,
                        onMentionClick = onMentionClick,
                        onHashtagClick = onHashtagClick,
                        onCommunityClick = onCommunityClick,
                    )
                }
                if (!comment.mediaUrl.isNullOrBlank()) {
                    KruzMediaImage(
                        resId = null,
                        url = comment.mediaUrl,
                        contentDescription = "Comment media",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .widthIn(max = 220.dp)
                            .heightIn(min = 110.dp, max = 180.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
                if (comment.linkPreview != null) {
                    com.kruz.app.ui.components.KruzLinkPreviewCard(
                        preview = comment.linkPreview,
                        compact = true,
                    )
                }
                CommentActionStrip(
                    score = score,
                    vote = vote,
                    liked = comment.liked,
                    reposted = comment.reposted,
                    reposts = comment.reposts,
                    bookmarked = comment.bookmarked,
                    quotes = comment.quotes,
                    showHide = false,
                    isSelf = isSelfComment,
                    onVote = { dir -> onVote(comment.id, dir) },
                    onReply = { onReply(comment) },
                    onDelete = { onDelete(comment) },
                    onLike = { onLike(comment.id) },
                    onRepost = { onRepost(comment.id) },
                    onBookmark = { onBookmark(comment.id) },
                    onQuote = { onQuote(comment) },
                    onShare = { onShare(comment) },
                    onHide = { onToggleCollapse(comment.id) },
                )
                if (hasChildren) {
                    comment.children.forEach { child ->
                        CommentBranch(child, depth + 1, currentUserId, currentUserHandle, collapsedIds, commentVotes, onToggleCollapse, onVote, onReply, onDelete, onLike, onRepost, onBookmark, onQuote, onShare, onMentionClick, onHashtagClick, onCommunityClick, highlightedCommentId)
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
    isSelf: Boolean = false,
    onVote: (Int) -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit = {},
    onLike: () -> Unit = {},
    onRepost: () -> Unit = {},
    onBookmark: () -> Unit = {},
    onQuote: () -> Unit = {},
    onShare: () -> Unit = {},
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
                contentDescription = "Repost or quote comment",
                tint = if (reposted) p.emerald else p.inkSecondary,
                modifier = Modifier.size(14.5.dp),
            )
            val repTot = reposts + quotes
            if (repTot > 0) Text("$repTot", color = if (reposted) p.emerald else p.inkSecondary, fontSize = 11.5.sp)
        }
        Icon(
            if (bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
            contentDescription = "Bookmark comment",
            tint = if (bookmarked) p.brand else p.inkSecondary,
            modifier = Modifier.size(14.dp).clickable(onClick = onBookmark),
        )
        Icon(
            KruzIcons.Export,
            contentDescription = "Share comment",
            tint = p.inkSecondary,
            modifier = Modifier.size(14.dp).clickable(onClick = onShare),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.clickable(onClick = onReply),
        ) {
            Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(14.dp))
        }
        if (isSelf) {
            Text(
                "Delete",
                color = p.crimson,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onDelete),
            )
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
