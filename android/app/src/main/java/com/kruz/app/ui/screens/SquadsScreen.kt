package com.kruz.app.ui.screens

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
import com.kruz.app.ui.components.activeMentionQuery
import com.kruz.app.ui.components.insertMentionHandle
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.LocalKruzPalette

private fun countTree(c: SquadCommentItem): Int = 1 + c.children.sumOf { countTree(it) }

@DrawableRes
private fun squadAvatarFor(author: String, anonymousMask: Boolean): Int? = null

/** Full-bleed Reddit-style Squads feed & collapsible comment tree with KZ Post Market pill. */
@Composable
fun SquadsScreen(
    threads: List<SquadThreadItem>,
    communities: List<CommunityItem> = emptyList(),
    showSearch: Boolean,
    openPostId: String?,
    initialEditorMode: String? = null, // null | "create" | "edit"
    onOpenPost: (String?) -> Unit,
    onVote: (String, Int) -> Unit,
    onToggleJoin: (String) -> Unit,
    onAddComment: (String, String, Boolean, String?) -> Unit,
    onToggleBookmarkSquad: (String) -> Unit = {},
    onOpenPostMarket: (SquadThreadItem) -> Unit = {},
    onOpenRepostMenu: (SquadThreadItem) -> Unit = {},
    onOpenShareSheet: (SquadThreadItem) -> Unit = {},
    onUncrosspost: (SquadThreadItem) -> Unit = {},
    onCreateCommunity: (EntityFormResult) -> Unit = {},
    onUpdateCommunity: (String, EntityFormResult) -> Unit = { _, _ -> },
    onToggleJoinCommunity: (String) -> Unit = {},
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
    var selected by remember { mutableStateOf("Popular") }
    var sortBy by remember { mutableStateOf("Hot") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showCreateCommunity by remember(initialEditorMode) { mutableStateOf(initialEditorMode == "create") }
    var editingCommunity by remember(initialEditorMode) { mutableStateOf<CommunityItem?>(if (initialEditorMode == "edit") communities.firstOrNull() else null) }
    val editorOpen = showCreateCommunity || editingCommunity != null
    LaunchedEffect(editorOpen) { onEditorOpenChange(editorOpen) }
    DisposableEffect(Unit) { onDispose { onEditorOpenChange(false) } }
    var communityCampus by remember { mutableStateOf("ALL") }
    var showCommunityCampusPicker by remember { mutableStateOf(false) }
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

    if (showCreateCommunity || editingCommunity != null) {
        val editing = editingCommunity
        Box(modifier = Modifier.fillMaxSize()) {
            KruzEntityEditorScreen(
                modeTitle = if (editing != null) "Edit community" else "Create community",
                ctaLabel = if (editing != null) "Save" else "Create",
                isCommunity = true,
                isEdit = editing != null,
                initialName = editing?.name ?: "",
                initialSlug = editing?.slug ?: "",
                initialDescription = editing?.description ?: "",
                initialRules = editing?.rules ?: emptyList(),
                initialAvatarUrl = editing?.avatarUrl,
                initialBannerUrl = editing?.bannerUrl,
                initialToggleValue = editing?.isPrivate ?: false,
                initialCampus = editing?.campus ?: communityCampus,
                onPickCampusClick = { showCommunityCampusPicker = true },
                onCancel = {
                    showCreateCommunity = false
                    editingCommunity = null
                },
                onSubmit = { res ->
                    if (editing != null) {
                        onUpdateCommunity(editing.slug, res)
                        editingCommunity = null
                    } else {
                        onCreateCommunity(res)
                        selected = res.slug
                        showCreateCommunity = false
                    }
                },
            )
            if (showCommunityCampusPicker) {
                CampusPickerSheet(
                    campuses = com.kruz.app.model.KruzConfig.campusDirectory,
                    activeCampus = if (communityCampus == "ALL") "" else communityCampus,
                    onSelect = { c ->
                        communityCampus = c
                        showCommunityCampusPicker = false
                    },
                    onClose = { showCommunityCampusPicker = false },
                )
            }
        }
        return
    }

    fun squadMenuActions(post: SquadThreadItem): List<KruzMenuAction> = buildList {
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
                        KruzAvatar(activePost.communityMono, activePost.communityBg, activePost.communityAvatarRes, size = 28.dp)
                        Column {
                            Text(activePost.community, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 17.sp)
                            Text("${activePost.campus} · Squad", color = p.inkMuted, fontSize = 11.5.sp, lineHeight = 13.sp)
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
                                modifier = Modifier.weight(1f),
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
                                    KruzAvatar(activePost.author.take(2), 0xFF2C2C32, squadAvatarFor(activePost.author, false), size = 24.dp)
                                }
                                Text(
                                    "u/${activePost.author}",
                                    color = p.inkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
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
                            onHashtagClick = { onToast("#$it") },
                        )
                        val activeSqMedia = activePost.effectiveMedia
                        if (activeSqMedia.isNotEmpty()) {
                            Spacer(Modifier.height(2.dp))
                            KruzMediaGrid(media = activeSqMedia, maxHeightDp = 240.dp)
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
                                .border(1.dp, if (showSortMenu) p.borderStrong else Color.Transparent, CircleShape)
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
                            shape = RoundedCornerShape(16.dp),
                            containerColor = p.sheetBg,
                            border = BorderStroke(1.dp, p.borderStrong),
                            tonalElevation = 0.dp,
                            shadowElevation = 10.dp,
                            modifier = Modifier.widthIn(min = 172.dp),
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
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, CircleShape)
                            .clickable { showCreateCommunity = true }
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
                    Box(modifier = Modifier.fillMaxWidth().height(92.dp).background(Color(activeCommunity.accentHex).copy(alpha = 0.25f))) {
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
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                KruzAvatar(cMono, activeCommunity.accentHex, null, avatarUrl = activeCommunity.avatarUrl, size = 44.dp)
                                Column {
                                    Text(activeCommunity.name, color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                                    Text("${activeCommunity.slug} · ${activeCommunity.membersCount} members", color = p.inkMuted, fontSize = 12.sp)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (activeCommunity.isAdmin) {
                                    Text(
                                        "Edit",
                                        color = p.inkPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable { editingCommunity = activeCommunity }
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
                                .clickable { showCreateCommunity = true }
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        KruzAvatar(item.communityMono, item.communityBg, item.communityAvatarRes, size = 26.dp)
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
                    KruzMediaGrid(media = sqMedia, maxHeightDp = 224.dp)
                } else {
                    KruzRichText(text = item.body, color = p.inkSecondary, fontSize = 14.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                KruzAvatar(comment.author.take(2), 0xFF2C2C32, squadAvatarFor(comment.author, false), size = 20.dp)
            }
            Text(comment.author, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                KruzAvatar(comment.author.take(2), 0xFF2C2C32, squadAvatarFor(comment.author, false), size = 24.dp)
            }
            Text(comment.author, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    KruzRichText(text = comment.body, color = p.inkPrimary, fontSize = 14.sp, lineHeight = 20.5.sp)
                    CommentActionStrip(
                        score = score,
                        vote = vote,
                        showHide = true,
                        onVote = { dir -> onVote(comment.id, dir) },
                        onReply = { onReply(comment) },
                        onHide = { onToggleCollapse(comment.id) },
                    )
                    comment.children.forEach { child ->
                        CommentBranch(child, depth + 1, collapsedIds, commentVotes, onToggleCollapse, onVote, onReply)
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
                KruzRichText(text = comment.body, color = p.inkPrimary, fontSize = 14.sp, lineHeight = 20.5.sp)
                CommentActionStrip(
                    score = score,
                    vote = vote,
                    showHide = false,
                    onVote = { dir -> onVote(comment.id, dir) },
                    onReply = { onReply(comment) },
                    onHide = { onToggleCollapse(comment.id) },
                )
                if (hasChildren) {
                    comment.children.forEach { child ->
                        CommentBranch(child, depth + 1, collapsedIds, commentVotes, onToggleCollapse, onVote, onReply)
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
    showHide: Boolean,
    onVote: (Int) -> Unit,
    onReply: () -> Unit,
    onHide: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.clickable(onClick = onReply),
        ) {
            Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(14.5.dp))
            Text("Reply", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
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
