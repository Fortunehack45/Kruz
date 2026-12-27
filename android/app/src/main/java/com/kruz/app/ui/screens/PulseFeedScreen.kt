package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.R
import com.kruz.app.core.ForYouRankInput
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.PulseReplyItem
import com.kruz.app.model.QuotedPostSnapshot
import com.kruz.app.model.SpaceItem
import com.kruz.app.model.StoryUserGroup
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMarketPill
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzPullToRefreshOverlay
import com.kruz.app.ui.components.KruzMenuAction
import com.kruz.app.ui.components.KruzMoreMenu
import com.kruz.app.ui.components.KruzMentionSuggestions
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KruzStoriesRail
import com.kruz.app.ui.components.MediaFrame
import com.kruz.app.ui.components.VerifiedAccountSheet
import com.kruz.app.ui.components.activeMentionQuery
import com.kruz.app.ui.components.insertMentionHandle
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.theme.LocalKruzPalette
import java.text.NumberFormat
import java.util.Locale

private fun fmtCount(n: Int): String = if (n >= 1000) {
    val v = n / 1000.0
    val s = String.format(Locale.US, "%.1f", v)
    if (s.endsWith(".0")) "${v.toInt()}K" else "${s}K"
} else "$n"

private fun countReplies(list: List<PulseReplyItem>): Int =
    list.sumOf { 1 + countReplies(it.replies) }

private fun findReplyChain(list: List<PulseReplyItem>, targetId: String): List<PulseReplyItem>? {
    for (r in list) {
        if (r.id == targetId) return listOf(r)
        if (r.replies.isNotEmpty()) {
            val sub = findReplyChain(r.replies, targetId)
            if (sub != null) return listOf(r) + sub
        }
    }
    return null
}

/** Kruz Breathe Pulse Feed + Full Working X-Style Thread Engine (1:1 Phosphor icons). */
@Composable
fun PulseFeedScreen(
    campus: String,
    posts: List<PulsePostItem>,
    isLoading: Boolean = false,
    stories: List<StoryUserGroup> = emptyList(),
    selfStory: StoryUserGroup? = null,
    spaces: List<SpaceItem> = emptyList(),
    currentUserHandle: String = "",
    openPostId: String?,
    expandSpacesNonce: Int = 0,
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    userInitials: String = "K",
    onOpenPost: (String?) -> Unit,
    onOpenStory: (Int) -> Unit = {},
    onOpenStoryComposer: () -> Unit = {},
    onJoinSpace: (SpaceItem) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    onOpenPostMarket: (PulsePostItem) -> Unit = {},
    onOpenRepostMenu: (PulsePostItem) -> Unit = {},
    onQuotePost: (PulsePostItem) -> Unit = {},
    onDeletePost: (String) -> Unit = {},
    pinnedPostId: String? = null,
    onTogglePinPost: (String) -> Unit = {},
    onSharePost: (PulsePostItem) -> Unit = {},
    onOpenShareSheet: (PulsePostItem) -> Unit = onSharePost,
    onToggleLike: (String) -> Unit,
    onToggleRepost: (String) -> Unit,
    onToggleBookmark: (String) -> Unit,
    onToggleReplyLike: (String, String) -> Unit = { _, _ -> },
    onToggleReplyRepost: (String, String) -> Unit = { _, _ -> },
    onToggleReplyBookmark: (String, String) -> Unit = { _, _ -> },
    onQuoteReply: (PulsePostItem, PulseReplyItem) -> Unit = { _, _ -> },
    onVotePoll: (String, String) -> Unit,
    onAddReply: (String, String, String?, String?) -> Unit,
    topContentPadding: Dp = 0.dp,
    bottomContentPadding: Dp = 0.dp,
    initialScrollIndex: Int = 0,
    previewPtr: Boolean = false,
    onOpenPremium: () -> Unit = {},
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    var subTab by remember { mutableIntStateOf(0) }
    var showSpaces by remember { mutableStateOf(false) }
    var replyDraft by remember { mutableStateOf("") }
    var replyImageUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val replyPhotoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) replyImageUri = uri }
    var replyTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var focusedReplyId by remember(openPostId) { mutableStateOf<String?>(null) }
    var replySort by remember { mutableStateOf("Top") }
    var following by remember { mutableStateOf(setOf<String>()) }
    var hiddenPostIds by remember { mutableStateOf(setOf<String>()) }
    var mutedHandles by remember { mutableStateOf(setOf<String>()) }
    var hiddenReplyIds by remember { mutableStateOf(setOf<String>()) }
    var replyPermMap by remember { mutableStateOf(mapOf<String, String>()) }
    var showVerifiedSheet by remember { mutableStateOf(false) }

    fun postMenuActions(post: PulsePostItem): List<KruzMenuAction> {
        val isSelf = currentUserHandle.isNotBlank() && post.handle == currentUserHandle
        if (isSelf) {
            val isPinned = pinnedPostId == post.id
            val curPerm = replyPermMap[post.id] ?: "Everyone"
            return listOf(
                KruzMenuAction(if (isPinned) "Unpin from profile" else "Pin to profile", KruzIcons.MapPin) {
                    onTogglePinPost(post.id)
                    onToast(if (isPinned) "Unpinned from profile" else "Pinned to profile")
                },
                KruzMenuAction("Change who can reply", KruzIcons.Globe) {
                    val next = when (curPerm) {
                        "Everyone" -> "Campus only"
                        "Campus only" -> "Followers"
                        else -> "Everyone"
                    }
                    replyPermMap = replyPermMap + (post.id to next)
                    onToast("Who can reply: $next")
                },
                KruzMenuAction("Delete post", KruzIcons.XBold, destructive = true) {
                    onDeletePost(post.id)
                    if (openPostId == post.id) onOpenPost(null)
                    onToast("Post deleted")
                },
            )
        }
        val isFollowed = following.contains(post.handle)
        return listOf(
            KruzMenuAction(if (isFollowed) "Unfollow @${post.handle}" else "Follow @${post.handle}", if (isFollowed) KruzIcons.CheckBold else KruzIcons.User) {
                following = if (isFollowed) following - post.handle else following + post.handle
                onToast(if (isFollowed) "Unfollowed @${post.handle}" else "Following @${post.handle}")
            },
            KruzMenuAction("Not interested", KruzIcons.EyeSlash) {
                hiddenPostIds = hiddenPostIds + post.id
                if (openPostId == post.id) onOpenPost(null)
                onToast("Showing less like this")
            },
            KruzMenuAction("Mute @${post.handle}", KruzIcons.SpeakerSimpleHigh) {
                mutedHandles = mutedHandles + post.handle
                if (openPostId == post.id) onOpenPost(null)
                onToast("Muted @${post.handle}")
            },
            KruzMenuAction("Report post", KruzIcons.FlagFill, destructive = true) { onToast("Report submitted") },
        )
    }

    fun replyMenuActions(replyId: String, handle: String): List<KruzMenuAction> = listOf(
        KruzMenuAction("Hide reply", KruzIcons.EyeSlash) {
            hiddenReplyIds = hiddenReplyIds + replyId
            onToast("Reply hidden")
        },
        KruzMenuAction("Mute @$handle", KruzIcons.User) {
            mutedHandles = mutedHandles + handle
            onToast("Muted @$handle")
        },
        KruzMenuAction("Report reply", KruzIcons.FlagFill, destructive = true) { onToast("Report submitted") },
    )

    LaunchedEffect(expandSpacesNonce) {
        if (expandSpacesNonce > 0) showSpaces = true
    }

    val activePost = posts.find { it.id == openPostId }
    if (activePost != null) {
        val threadListState = rememberLazyListState()
        val threadScrolled by remember {
            derivedStateOf {
                threadListState.firstVisibleItemIndex > 0 || threadListState.firstVisibleItemScrollOffset > 6
            }
        }
        LaunchedEffect(openPostId, focusedReplyId) {
            threadListState.scrollToItem(0)
        }

        val chain = focusedReplyId?.let { findReplyChain(activePost.replies, it) } ?: emptyList()
        val focalReply = chain.lastOrNull()
        val ancestorReplies = if (chain.size > 1) chain.dropLast(1) else emptyList()

        val focalName = focalReply?.authorName ?: activePost.authorName
        val focalHandle = focalReply?.handle ?: activePost.handle
        val focalInitials = focalReply?.initials ?: activePost.initials
        val focalAccent = focalReply?.accentHex ?: activePost.accentHex
        val focalAvatar = focalReply?.avatarRes ?: activePost.avatarRes
        val focalAvatarUrl = if (focalReply == null) activePost.avatarUrl else null
        val focalSquare = focalReply?.isSquareAvatar ?: activePost.isSquareAvatar
        val focalVerified = focalReply?.verified ?: activePost.verified
        val focalIsGov = if (focalReply == null) activePost.isGov else false
        val focalBody = focalReply?.body ?: activePost.body
        val focalImage = focalReply?.imageRes ?: activePost.imageRes
        val focalTime = focalReply?.timeAgo ?: activePost.timestampFull
        val focalLikes = focalReply?.likes ?: activePost.likes
        val focalLiked = focalReply?.liked ?: activePost.liked
        val focalReposts = focalReply?.reposts ?: activePost.reposts
        val focalReposted = focalReply?.reposted ?: activePost.reposted
        val focalBookmarked = focalReply?.bookmarked ?: activePost.bookmarked
        val focalViews = focalReply?.views ?: activePost.views
        val focalRepliesRaw = focalReply?.replies ?: activePost.replies

        val sortedReplies = when (replySort) {
            "Recent" -> focalRepliesRaw.reversed()
            "Likes" -> focalRepliesRaw.sortedByDescending { it.likes }
            else -> focalRepliesRaw.sortedByDescending { it.likes + it.replies.size * 12 }
        }
        val visibleRootReplies = sortedReplies.filter { !hiddenReplyIds.contains(it.id) && !mutedHandles.contains(it.handle) }
        val isFollowing = following.contains(focalHandle)

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            Column(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
                Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(p.bgCard)
                                    .clickable {
                                        if (focusedReplyId != null) {
                                            focusedReplyId = if (chain.size > 1) chain[chain.size - 2].id else null
                                            replyTarget = null
                                        } else {
                                            onOpenPost(null)
                                            replyTarget = null
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                            }
                            Text(
                                if (focalReply != null) "Reply" else if (activePost.replies.isNotEmpty()) "Thread" else "Post",
                                color = p.inkPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                letterSpacing = (-0.3).sp,
                            )
                            if (focalReply == null) {
                                Text(
                                    activePost.campus,
                                    color = p.inkMuted,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(p.bgSubtle)
                                        .padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }
                        KruzMoreMenu(
                            items = if (focalReply != null) replyMenuActions(focalReply.id, focalHandle) else postMenuActions(activePost),
                            iconSize = 21.dp,
                            tint = p.inkSecondary,
                        )
                    }
                    if (threadScrolled) {
                        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline)
                    }
                }

            LazyColumn(
                state = threadListState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                // Ancestor chain with continuous vertical connecting rails when drilled into a reply
                if (focalReply != null) {
                    item {
                        AncestorRow(
                            name = activePost.authorName,
                            handle = activePost.handle,
                            initials = activePost.initials,
                            accentHex = activePost.accentHex,
                            avatarRes = activePost.avatarRes,
                            isSquare = activePost.isSquareAvatar,
                            verified = activePost.verified,
                            timeAgo = activePost.timeAgo,
                            body = activePost.body,
                            imageRes = activePost.imageRes,
                            likes = activePost.likes,
                            liked = activePost.liked,
                            reposts = activePost.reposts,
                            reposted = activePost.reposted,
                            replyCount = countReplies(activePost.replies),
                            onClick = { focusedReplyId = null },
                            onLike = { onToggleLike(activePost.id) },
                            onRepost = { onToggleRepost(activePost.id) },
                            onReply = { replyTarget = null },
                        )
                    }
                    items(ancestorReplies, key = { "anc-${it.id}" }) { anc ->
                        AncestorRow(
                            name = anc.authorName,
                            handle = anc.handle,
                            initials = anc.initials,
                            accentHex = anc.accentHex,
                            avatarRes = anc.avatarRes,
                            isSquare = anc.isSquareAvatar,
                            verified = anc.verified,
                            timeAgo = anc.timeAgo,
                            body = anc.body,
                            imageRes = anc.imageRes,
                            likes = anc.likes,
                            liked = anc.liked,
                            reposts = anc.reposts,
                            reposted = anc.reposted,
                            replyCount = countReplies(anc.replies),
                            onClick = { focusedReplyId = anc.id },
                            onLike = { onToggleReplyLike(activePost.id, anc.id) },
                            onRepost = { onToggleReplyRepost(activePost.id, anc.id) },
                            onReply = { replyTarget = anc.id to anc.handle },
                        )
                    }
                }

                // Focal Post — Kruz Breathe 20dp matte editorial card
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(
                                modifier = Modifier.weight(1f).clickable { onOpenProfile(focalHandle) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                            ) {
                                val focalIsSelf = currentUserHandle.isNotBlank() && focalHandle.equals(currentUserHandle, ignoreCase = true)
                                KruzAvatar(
                                    initials = focalInitials,
                                    colorHex = focalAccent,
                                    drawableRes = focalAvatar,
                                    avatarUrl = focalAvatarUrl,
                                    isSelfAvatar = focalIsSelf,
                                    size = 44.dp,
                                    isSquare = focalSquare,
                                )
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(focalName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (focalVerified || focalIsGov) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { showVerifiedSheet = true }
                                                    .padding(1.dp),
                                            ) {
                                                VerifiedBadge(size = 14.5.dp, isOrg = focalSquare, isGov = focalIsGov)
                                            }
                                        }
                                        val focalOrg = focalReply?.affiliatedOrg ?: activePost.affiliatedOrg
                                        val focalOrgAvatar = focalReply?.affiliatedOrgAvatarUrl ?: activePost.affiliatedOrgAvatarUrl
                                        if (!focalOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(
                                                orgName = focalOrg,
                                                avatarUrl = focalOrgAvatar,
                                                size = 15.dp,
                                                onClick = { showVerifiedSheet = true },
                                            )
                                        }
                                    }
                                    Text(
                                        "@$focalHandle · ${activePost.campus}",
                                        color = p.inkMuted,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (currentUserHandle.isBlank() || focalHandle != currentUserHandle) {
                                Text(
                                    if (isFollowing) "Following" else "Follow",
                                    color = if (isFollowing) p.inkPrimary else p.btnSolidInk,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isFollowing) p.bgCard else p.btnSolidBg)
                                        .clickable { following = if (isFollowing) following - focalHandle else following + focalHandle }
                                        .padding(horizontal = 15.dp, vertical = 6.dp),
                                )
                            }
                        }

                        if (focalReply != null) {
                            val parentHandle = ancestorReplies.lastOrNull()?.handle ?: activePost.handle
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = p.inkMuted)) { append("Replying to ") }
                                    withStyle(SpanStyle(color = p.brand, fontWeight = FontWeight.SemiBold)) { append("@$parentHandle") }
                                },
                                fontSize = 12.5.sp,
                            )
                        }

                        KruzRichText(
                            text = focalBody,
                            color = p.inkPrimary,
                            fontSize = 17.sp,
                            lineHeight = 25.sp,
                            onMentionClick = { onOpenProfile(it) },
                            onHashtagClick = { onSearchHashtag("#$it") },
                            onCommunityClick = onOpenCommunity,
                        )
                        val focalMedia = focalReply?.let { r ->
                            if (r.mediaItems.isNotEmpty()) r.mediaItems else r.imageRes?.let { listOf(com.kruz.app.model.PostMediaItem(it)) } ?: emptyList()
                        } ?: activePost.effectiveMedia
                        if (focalMedia.isNotEmpty()) {
                            KruzMediaGrid(
                                media = focalMedia,
                                maxHeightDp = 260.dp,
                                postId = activePost.id,
                                authorName = focalName,
                                authorHandle = focalHandle,
                                authorAvatarUrl = focalReply?.avatarUrl ?: activePost.avatarUrl,
                                authorIsSquare = focalReply?.isSquareAvatar ?: activePost.isSquareAvatar,
                                authorVerified = focalReply?.verified ?: activePost.verified,
                                authorIsOrg = focalReply?.isSquareAvatar ?: activePost.isSquareAvatar,
                                authorIsGov = focalReply?.isGov ?: activePost.isGov,
                                authorAffiliatedOrg = focalReply?.affiliatedOrg ?: activePost.affiliatedOrg,
                                authorAffiliatedOrgAvatarUrl = focalReply?.affiliatedOrgAvatarUrl ?: activePost.affiliatedOrgAvatarUrl,
                                caption = focalBody,
                                likes = focalLikes,
                                reposts = focalReposts,
                                replies = countReplies(focalRepliesRaw),
                                liked = focalLiked,
                                reposted = focalReposted,
                                bookmarked = focalBookmarked,
                            )
                        } else if (focalReply == null && activePost.poll != null) {
                            PollCard(activePost.poll) { optId -> onVotePoll(activePost.id, optId) }
                        }
                        if (focalReply == null && activePost.quotedPost != null) {
                            EmbeddedQuoteCard(activePost.quotedPost) { qid ->
                                if (posts.any { it.id == qid }) onOpenPost(qid)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(focalTime, color = p.inkMuted, fontSize = 12.5.sp)
                            Text(
                                buildAnnotatedString {
                                    withStyle(SpanStyle(color = p.inkSecondary, fontWeight = FontWeight.Bold)) { append(fmtCount(focalViews)) }
                                    withStyle(SpanStyle(color = p.inkMuted)) { append(if (focalViews == 1) " view" else " views") }
                                },
                                fontSize = 12.5.sp,
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            listOf(
                                fmtCount(focalLikes) to "Likes",
                                fmtCount(focalReposts) to "Reposts",
                                if (focalReply == null) "${activePost.quotes}" to "Quotes" else null,
                                "${if (focalReply == null) activePost.bookmarks + (if (focalBookmarked) 1 else 0) else if (focalBookmarked) 1 else 0}" to "Saved",
                            ).filterNotNull().forEach { (num, label) ->
                                Text(
                                    buildAnnotatedString {
                                        withStyle(SpanStyle(color = p.inkPrimary, fontWeight = FontWeight.Bold)) { append(num) }
                                        append(" ")
                                        withStyle(SpanStyle(color = p.inkMuted)) { append(label) }
                                    },
                                    fontSize = 13.sp,
                                )
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = p.borderHairline)

                        // Kruz action order matches feed 100%: Reply -> Like -> Repost | KZ · Bookmark · Share
                        Row(
                            Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    KruzIcons.ChatCircle,
                                    contentDescription = "Reply",
                                    tint = p.inkSecondary,
                                    modifier = Modifier.size(20.dp).clickable {
                                        replyTarget = focalReply?.let { it.id to it.handle }
                                    },
                                )
                                Icon(
                                    if (focalLiked) KruzIcons.HeartFill else KruzIcons.Heart,
                                    contentDescription = "Like",
                                    tint = if (focalLiked) p.brand else p.inkSecondary,
                                    modifier = Modifier.size(20.dp).clickable {
                                        if (focalReply != null) onToggleReplyLike(activePost.id, focalReply.id)
                                        else onToggleLike(activePost.id)
                                    },
                                )
                                Icon(
                                    if (focalReposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                                    contentDescription = "Repost",
                                    tint = if (focalReposted) p.emerald else p.inkSecondary,
                                    modifier = Modifier.size(20.dp).clickable {
                                        if (focalReply != null) onToggleReplyRepost(activePost.id, focalReply.id)
                                        else onOpenRepostMenu(activePost)
                                    },
                                )
                                if (focalReply != null) {
                                    Icon(
                                        KruzIcons.PencilSimpleLine,
                                        contentDescription = "Quote comment",
                                        tint = p.inkSecondary,
                                        modifier = Modifier.size(19.dp).clickable {
                                            onQuoteReply(activePost, focalReply)
                                        },
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (focalReply == null) {
                                    KruzMarketPill(onClick = { onOpenPostMarket(activePost) })
                                }
                                Icon(
                                    if (focalBookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                                    contentDescription = "Bookmark",
                                    tint = if (focalBookmarked) p.brand else p.inkSecondary,
                                    modifier = Modifier.size(19.dp).clickable {
                                        if (focalReply != null) onToggleReplyBookmark(activePost.id, focalReply.id)
                                        else onToggleBookmark(activePost.id)
                                    },
                                )
                                Icon(
                                    KruzIcons.Export,
                                    contentDescription = "Share",
                                    tint = p.inkSecondary,
                                    modifier = Modifier.size(19.dp).clickable { onOpenShareSheet(activePost) },
                                )
                            }
                        }
                    }
                }

                // Calm Replies Section Header with Segmented Pill Sort
                if (sortedReplies.isNotEmpty()) {
                    item {
                        val tc = countReplies(focalRepliesRaw)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                Text("Replies", color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                                Text(
                                    "$tc",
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
                                listOf("Top", "Recent", "Likes").forEach { mode ->
                                    val active = replySort == mode
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) p.bgCard else Color.Transparent)
                                            .clickable { replySort = mode }
                                            .padding(horizontal = 11.dp, vertical = 5.dp),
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
                }

                if (visibleRootReplies.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                            Text("No replies yet. Start the conversation.", color = p.inkMuted, fontSize = 14.sp)
                        }
                    }
                } else {
                    items(visibleRootReplies, key = { it.id }) { reply ->
                        val rIdx = visibleRootReplies.indexOfFirst { it.id == reply.id }
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                            ReplyRow(
                                reply = reply,
                                rootAuthorHandle = activePost.handle,
                                connectDown = reply.replies.isNotEmpty(),
                                onFocus = { focusedReplyId = it.id; replyTarget = null },
                                onReply = { replyTarget = it.id to it.handle },
                                onLike = { onToggleReplyLike(activePost.id, it.id) },
                                onRepost = { onToggleReplyRepost(activePost.id, it.id) },
                                onQuote = { onQuoteReply(activePost, it) },
                                onBookmark = { onToggleReplyBookmark(activePost.id, it.id) },
                                onOpenProfile = onOpenProfile,
                                onSearchHashtag = onSearchHashtag,
                                onOpenCommunity = onOpenCommunity,
                                menuActions = replyMenuActions(reply.id, reply.handle),
                            )
                            reply.replies.forEachIndexed { idx, child ->
                                val hasMore = child.replies.isNotEmpty()
                                ReplyRow(
                                    reply = child,
                                    rootAuthorHandle = activePost.handle,
                                    connectDown = idx < reply.replies.lastIndex,
                                    onFocus = { focusedReplyId = it.id; replyTarget = null },
                                    onReply = { replyTarget = it.id to it.handle },
                                    onLike = { onToggleReplyLike(activePost.id, it.id) },
                                    onRepost = { onToggleReplyRepost(activePost.id, it.id) },
                                    onQuote = { onQuoteReply(activePost, it) },
                                    onBookmark = { onToggleReplyBookmark(activePost.id, it.id) },
                                    onOpenProfile = onOpenProfile,
                                    onSearchHashtag = onSearchHashtag,
                                    onOpenCommunity = onOpenCommunity,
                                    menuActions = replyMenuActions(child.id, child.handle),
                                )
                                if (hasMore) {
                                    Text(
                                        "View ${countReplies(child.replies)} more replies",
                                        color = p.brand,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .padding(start = 50.dp, bottom = 4.dp)
                                            .clickable { focusedReplyId = child.id; replyTarget = null },
                                    )
                                }
                            }
                        }
                        if (rIdx < visibleRootReplies.lastIndex) {
                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = p.borderHairline,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }
                }
            }

            // Upgraded X-style Unified Bottom Reply Composer + Live @mention autocomplete
            val replyMentionQuery = activeMentionQuery(replyDraft)
            if (replyMentionQuery != null) {
                KruzMentionSuggestions(
                    query = replyMentionQuery,
                    onSelect = { handle -> replyDraft = insertMentionHandle(replyDraft, handle) },
                )
            }
            HorizontalDivider(thickness = 1.dp, color = p.borderHairline)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bgCanvas)
                    .kruzImeNavPadding()
                    .padding(horizontal = 14.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (replyTarget != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 44.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = p.inkMuted)) { append("Replying to ") }
                                withStyle(SpanStyle(color = p.brand, fontWeight = FontWeight.SemiBold)) {
                                    append("@${replyTarget!!.second}")
                                }
                            },
                            fontSize = 12.sp,
                        )
                        Icon(
                            KruzIcons.XBold,
                            contentDescription = "Reset target",
                            tint = p.inkMuted,
                            modifier = Modifier.size(13.dp).clickable { replyTarget = null },
                        )
                    }
                }
                if (replyImageUri != null) {
                    Box(modifier = Modifier.padding(start = 44.dp)) {
                        KruzMediaImage(
                            resId = null,
                            url = replyImageUri.toString(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.height(54.dp).width(92.dp).clip(RoundedCornerShape(10.dp)),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Color(0xC2000000))
                                .clickable { replyImageUri = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(KruzIcons.XBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                        }
                    }
                }
                val canSend = replyDraft.isNotBlank() || replyImageUri != null
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    KruzAvatar(currentUserHandle.take(2).uppercase().ifBlank { "K" }, 0xFF2E323B, userAvatarRes, isSelfAvatar = true, size = 34.dp)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.bgCard)
                            .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        BasicTextField(
                            value = replyDraft,
                            onValueChange = { replyDraft = it },
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(p.brand),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (replyDraft.isEmpty()) {
                                    Text(
                                        "Reply to @${replyTarget?.second ?: focalHandle}",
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
                                replyDraft = "$replyDraft${if (replyDraft.isNotBlank() && !replyDraft.endsWith(" ")) " " else ""}@"
                            },
                        )
                        Icon(
                            if (replyImageUri != null) KruzIcons.ImageFill else KruzIcons.Image,
                            contentDescription = "Attach photo",
                            tint = if (replyImageUri != null) p.brand else p.inkSecondary,
                            modifier = Modifier.size(18.dp).clickable {
                                if (replyImageUri != null) {
                                    replyImageUri = null
                                } else {
                                    replyPhotoPicker.launch(
                                        androidx.activity.result.PickVisualMediaRequest(
                                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                                        ),
                                    )
                                }
                            },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(if (canSend) p.brand else p.bgCard)
                            .border(if (canSend) 0.dp else 1.dp, if (canSend) Color.Transparent else p.borderHairline, CircleShape)
                            .clickable(enabled = canSend) {
                                onAddReply(activePost.id, replyDraft.trim(), replyTarget?.first ?: focalReply?.id, replyImageUri?.toString())
                                replyDraft = ""
                                replyImageUri = null
                                replyTarget = null
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            KruzIcons.ArrowUpBold,
                            contentDescription = "Send reply",
                            tint = if (canSend) Color.White else p.inkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            }
            if (showVerifiedSheet) {
                VerifiedAccountSheet(
                    accountName = focalName,
                    handle = focalHandle,
                    tier = if (focalSquare) SubscriptionTier.ORG_STARTER else SubscriptionTier.PREMIUM_PRO,
                    isSelf = currentUserHandle.isNotBlank() && focalHandle == currentUserHandle,
                    affiliatedOrg = if (focalReply == null) activePost.affiliatedOrg else null,
                    onOpenPremium = onOpenPremium,
                    onDismiss = { showVerifiedSheet = false },
                )
            }
        }
        return
    }

    val filtered = remember(posts, hiddenPostIds, mutedHandles, subTab, campus) {
        val base = posts.filter {
            if (hiddenPostIds.contains(it.id) || mutedHandles.contains(it.handle)) return@filter false
            when (subTab) {
                1 -> it.category == "campus" || it.campus == campus
                2 -> it.category == "following" || it.verified
                else -> true
            }
        }
        if (subTab != 0) base
        else {
            val fresh = base.filter { it.timeAgo == "now" }
            val rest = base.filterNot { it.timeAgo == "now" }
            val scores = KruzRustEngine.rankForYouBatch(
                rest.map { post ->
                    val authorReplies = post.replies.count { it.handle == post.handle }.toDouble()
                    val ageH = when {
                        post.timeAgo.endsWith("m") -> (post.timeAgo.dropLast(1).toDoubleOrNull() ?: 15.0) / 60.0
                        post.timeAgo.endsWith("h") -> post.timeAgo.dropLast(1).toDoubleOrNull() ?: 2.0
                        post.timeAgo.endsWith("d") -> (post.timeAgo.dropLast(1).toDoubleOrNull() ?: 1.0) * 24.0
                        else -> 2.0
                    }
                    ForYouRankInput(
                        likes = post.likes.toDouble(),
                        replies = post.replies.size.toDouble(),
                        authorReplies = authorReplies,
                        reposts = post.reposts.toDouble(),
                        quotes = post.quotes.toDouble(),
                        bookmarks = post.bookmarks.toDouble(),
                        views = post.views.toDouble(),
                        ageHours = ageH,
                        affinity = if (post.campus == campus) 1.25 else 1.0,
                    )
                },
            )
            fresh + KruzRustEngine.applyAuthorDiversity(rest, scores) { it.handle }
        }
    }
    val tabs = listOf("For You", campus, "Following")

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollIndex)
    KruzPullToRefreshOverlay(
        topOffsetDp = topContentPadding + 148.dp,
        previewActive = previewPtr,
        onRefresh = { onToast("Pulse refreshed") },
        modifier = Modifier.fillMaxSize().background(p.bgCanvas),
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(p.bgCanvas),
        contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding + 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Single calm pill filter row + collapsible ● Live (3)
        item(key = "filter-row", contentType = "filters") {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(tabs.size) { index ->
                    val active = subTab == index
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(if (active) p.btnSolidBg else p.bgCard)
                            .clickable { subTab = index }
                            .padding(horizontal = 15.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            tabs[index],
                            color = if (active) p.btnSolidInk else p.inkSecondary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                    }
                }
                item {
                    Row(
                        modifier = Modifier
                            .height(34.dp)
                            .clip(CircleShape)
                            .background(if (showSpaces) p.brand.copy(alpha = 0.16f) else p.bgCard)
                            .clickable { showSpaces = !showSpaces }
                            .padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(p.brand))
                        Text(
                            "Live (${spaces.size})",
                            color = if (showSpaces) p.brand else p.inkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        item(key = "stories-rail", contentType = "stories") {
            KruzStoriesRail(
                stories = stories,
                selfStory = selfStory,
                userAvatarRes = userAvatarRes,
                userAvatarUrl = userAvatarUrl,
                userInitials = userInitials,
                onOpenStory = onOpenStory,
                onOpenComposer = onOpenStoryComposer,
            )
        }

        if (showSpaces && spaces.isNotEmpty()) {
            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(spaces, key = { it.id }) { sp ->
                        Column(
                            modifier = Modifier
                                .width(210.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                .clickable { onJoinSpace(sp) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(p.brand))
                                Text("${sp.campus} · ${sp.listeners} live", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                            }
                            Text(sp.title, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                                Box(modifier = Modifier.border(1.5.dp, p.bgSubtle, CircleShape)) {
                                    KruzAvatar(sp.avatarOneInitials, sp.avatarOneColor, sp.avatarOneRes, size = 22.dp)
                                }
                                Box(modifier = Modifier.border(1.5.dp, p.bgSubtle, CircleShape)) {
                                    KruzAvatar(sp.avatarTwoInitials, sp.avatarTwoColor, sp.avatarTwoRes, size = 22.dp)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isLoading && filtered.isEmpty()) {
            item(key = "pulse-skel-1") { com.kruz.app.ui.components.PulsePostSkeletonCard(withMedia = true) }
            item(key = "pulse-skel-2") { com.kruz.app.ui.components.PulsePostSkeletonCard(withMedia = false) }
            item(key = "pulse-skel-3") { com.kruz.app.ui.components.PulsePostSkeletonCard(withMedia = true) }
        } else if (filtered.isEmpty()) {
            item(key = "pulse-empty") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp, vertical = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Your feed is ready",
                        color = p.inkPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    Text(
                        "Follow people or share your first post to get things moving.",
                        color = p.inkMuted,
                        fontSize = 13.5.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        items(filtered, key = { it.id }, contentType = { "post" }) { post ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                    .clickable { onOpenPost(post.id) }
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Box(modifier = Modifier.clickable { onOpenProfile(post.handle) }) {
                        KruzAvatar(
                            initials = post.initials,
                            colorHex = post.accentHex,
                            drawableRes = if (currentUserHandle.isNotBlank() && post.handle == currentUserHandle) userAvatarRes else post.avatarRes,
                            avatarUrl = post.avatarUrl,
                            isSelfAvatar = currentUserHandle.isNotBlank() && post.handle == currentUserHandle,
                            size = 38.dp,
                            isSquare = post.isSquareAvatar,
                        )
                    }
                    Column(modifier = Modifier.weight(1f).clickable { onOpenProfile(post.handle) }) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(post.authorName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1)
                            if (post.verified) VerifiedBadge(size = 13.5.dp, isOrg = post.isSquareAvatar, isGov = post.isGov)
                            if (!post.affiliatedOrg.isNullOrBlank()) {
                                KruzAffiliateBadge(orgName = post.affiliatedOrg, avatarUrl = post.affiliatedOrgAvatarUrl, size = 14.dp)
                            }
                        }
                        Text("@${post.handle} · ${post.timeAgo}", color = p.inkMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    KruzMoreMenu(items = postMenuActions(post), iconSize = 19.dp)
                }

                KruzRichText(
                    text = post.body,
                    color = p.inkPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    onMentionClick = { onOpenProfile(it) },
                    onHashtagClick = { onSearchHashtag("#$it") },
                    onCommunityClick = onOpenCommunity,
                    onTextClick = { onOpenPost(post.id) },
                )

                val media = post.effectiveMedia
                if (media.isNotEmpty()) {
                    KruzMediaGrid(
                        media = media,
                        maxHeightDp = 236.dp,
                        authorName = post.authorName,
                        postId = post.id,
                        authorHandle = post.handle,
                        authorAvatarUrl = post.avatarUrl,
                        authorIsSquare = post.isSquareAvatar,
                        authorVerified = post.verified,
                        authorIsOrg = post.isSquareAvatar,
                        authorIsGov = post.isGov,
                        authorAffiliatedOrg = post.affiliatedOrg,
                        authorAffiliatedOrgAvatarUrl = post.affiliatedOrgAvatarUrl,
                        caption = post.body,
                        likes = post.likes,
                        reposts = post.reposts,
                        replies = countReplies(post.replies),
                        liked = post.liked,
                        reposted = post.reposted,
                        bookmarked = post.bookmarked,
                    )
                } else if (post.poll != null) {
                    PollCard(post.poll) { optId -> onVotePoll(post.id, optId) }
                }
                if (post.quotedPost != null) {
                    EmbeddedQuoteCard(post.quotedPost) { qid ->
                        if (posts.any { it.id == qid }) onOpenPost(qid)
                    }
                }

                val selfParts = post.replies.count { it.handle == post.handle }
                if (selfParts > 0) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.width(2.dp).height(14.dp).clip(CircleShape).background(p.brand))
                        Text(
                            "Show this thread · ${selfParts + 1} posts",
                            color = p.brand,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Exact Phosphor 4-action footer: ChatCircle, Heart, Repeat | BookmarkSimple, Export
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(modifier = Modifier.clickable { onOpenPost(post.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(KruzIcons.ChatCircle, contentDescription = "Reply", tint = p.inkSecondary, modifier = Modifier.size(18.dp))
                            val rc = countReplies(post.replies)
                            if (rc > 0) Text("$rc", color = p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                        Row(modifier = Modifier.clickable { onToggleLike(post.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(if (post.liked) KruzIcons.HeartFill else KruzIcons.Heart, contentDescription = "Like", tint = if (post.liked) p.brand else p.inkSecondary, modifier = Modifier.size(18.dp))
                            Text(fmtCount(post.likes), color = if (post.liked) p.brand else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                        Row(modifier = Modifier.clickable { onOpenRepostMenu(post) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(if (post.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat, contentDescription = "Repost", tint = if (post.reposted) p.emerald else p.inkSecondary, modifier = Modifier.size(18.dp))
                            Text(fmtCount(post.reposts), color = if (post.reposted) p.emerald else p.inkSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        KruzMarketPill(onClick = { onOpenPostMarket(post) })
                        Icon(
                            if (post.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                            contentDescription = "Bookmark",
                            tint = if (post.bookmarked) p.brand else p.inkSecondary,
                            modifier = Modifier.size(17.dp).clickable { onToggleBookmark(post.id) },
                        )
                        Icon(KruzIcons.Export, contentDescription = "Share", tint = p.inkSecondary, modifier = Modifier.size(17.dp).clickable { onOpenShareSheet(post) })
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun PollCard(
    poll: com.kruz.app.model.PollData,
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
private fun AncestorRow(
    name: String,
    handle: String,
    initials: String,
    accentHex: Long,
    @DrawableRes avatarRes: Int?,
    isSquare: Boolean,
    verified: Boolean,
    timeAgo: String,
    body: String,
    @DrawableRes imageRes: Int?,
    likes: Int,
    liked: Boolean,
    reposts: Int,
    reposted: Boolean,
    replyCount: Int,
    onClick: () -> Unit,
    onLike: () -> Unit,
    onRepost: () -> Unit,
    onReply: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.width(40.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KruzAvatar(initials, accentHex, avatarRes, size = 38.dp, isSquare = isSquare)
            Box(
                modifier = Modifier
                    .padding(top = 6.dp, bottom = 4.dp)
                    .width(2.dp)
                    .weight(1f)
                    .background(p.borderStrong, CircleShape),
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                if (verified) VerifiedBadge(size = 13.dp)
                Text("@$handle · $timeAgo", color = p.inkMuted, fontSize = 12.5.sp)
            }
            KruzRichText(text = body, color = p.inkPrimary, fontSize = 15.sp, lineHeight = 21.sp)
            if (imageRes != null) {
                MediaFrame(imageRes)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Row(modifier = Modifier.clickable(onClick = onReply), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(15.dp))
                    if (replyCount > 0) Text("$replyCount", color = p.inkSecondary, fontSize = 12.sp)
                }
                Row(modifier = Modifier.clickable(onClick = onLike), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (liked) KruzIcons.HeartFill else KruzIcons.Heart, contentDescription = null, tint = if (liked) p.brand else p.inkSecondary, modifier = Modifier.size(15.dp))
                    if (likes > 0) Text(fmtCount(likes), color = if (liked) p.brand else p.inkSecondary, fontSize = 12.sp)
                }
                Row(modifier = Modifier.clickable(onClick = onRepost), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(if (reposted) KruzIcons.RepeatBold else KruzIcons.Repeat, contentDescription = null, tint = if (reposted) p.emerald else p.inkSecondary, modifier = Modifier.size(15.dp))
                    if (reposts > 0) Text(fmtCount(reposts), color = if (reposted) p.emerald else p.inkSecondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ReplyRow(
    reply: PulseReplyItem,
    rootAuthorHandle: String,
    connectDown: Boolean,
    onFocus: (PulseReplyItem) -> Unit,
    onReply: (PulseReplyItem) -> Unit,
    onLike: (PulseReplyItem) -> Unit,
    onRepost: (PulseReplyItem) -> Unit,
    onQuote: ((PulseReplyItem) -> Unit)? = null,
    onBookmark: (PulseReplyItem) -> Unit,
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    menuActions: List<KruzMenuAction> = emptyList(),
) {
    val p = LocalKruzPalette.current
    val isRootAuthor = reply.handle == rootAuthorHandle
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable { onFocus(reply) },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.width(38.dp).fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KruzAvatar(reply.initials, reply.accentHex, reply.avatarRes, avatarUrl = reply.avatarUrl, size = 36.dp, isSquare = reply.isSquareAvatar)
            if (connectDown) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp, bottom = 4.dp)
                        .width(2.dp)
                        .weight(1f)
                        .background(p.borderStrong, CircleShape),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f).padding(bottom = if (connectDown) 14.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                    Text(reply.authorName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    if (reply.verified) VerifiedBadge(size = 13.dp, isOrg = reply.isSquareAvatar, isGov = reply.isGov)
                    if (!reply.affiliatedOrg.isNullOrBlank()) {
                        KruzAffiliateBadge(orgName = reply.affiliatedOrg, avatarUrl = reply.affiliatedOrgAvatarUrl, size = 13.dp)
                    }
                    if (isRootAuthor) {
                        Text(
                            "Author",
                            color = p.brand,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.brand.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 1.5.dp),
                        )
                    }
                    Text("@${reply.handle} · ${reply.timeAgo}", color = p.inkMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                KruzMoreMenu(items = menuActions, iconSize = 18.dp)
            }
            KruzRichText(
                text = reply.body,
                color = p.inkPrimary,
                fontSize = 14.5.sp,
                lineHeight = 20.5.sp,
                onMentionClick = onOpenProfile,
                onHashtagClick = { onSearchHashtag("#$it") },
                onCommunityClick = onOpenCommunity,
            )
            val replyMedia = if (reply.mediaItems.isNotEmpty()) reply.mediaItems else reply.imageRes?.let { listOf(com.kruz.app.model.PostMediaItem(it)) } ?: emptyList()
            if (replyMedia.isNotEmpty()) {
                KruzMediaGrid(media = replyMedia, maxHeightDp = 180.dp)
            }
            // De-cluttered Kruz action row: Reply -> Like -> Repost -> Quote | Bookmark
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(modifier = Modifier.clickable { onReply(reply) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(KruzIcons.ChatCircle, contentDescription = "Reply", tint = p.inkSecondary, modifier = Modifier.size(16.dp))
                        val rc = countReplies(reply.replies)
                        if (rc > 0) Text("$rc", color = p.inkSecondary, fontSize = 12.sp)
                    }
                    Row(modifier = Modifier.clickable { onLike(reply) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(if (reply.liked) KruzIcons.HeartFill else KruzIcons.Heart, contentDescription = "Like", tint = if (reply.liked) p.brand else p.inkSecondary, modifier = Modifier.size(16.dp))
                        if (reply.likes > 0) Text(fmtCount(reply.likes), color = if (reply.liked) p.brand else p.inkSecondary, fontSize = 12.sp)
                    }
                    Row(modifier = Modifier.clickable { onRepost(reply) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(if (reply.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat, contentDescription = "Repost", tint = if (reply.reposted) p.emerald else p.inkSecondary, modifier = Modifier.size(16.dp))
                        if (reply.reposts > 0) Text("${reply.reposts}", color = if (reply.reposted) p.emerald else p.inkSecondary, fontSize = 12.sp)
                    }
                    if (onQuote != null) {
                        Row(modifier = Modifier.clickable { onQuote(reply) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(KruzIcons.PencilSimpleLine, contentDescription = "Quote comment", tint = p.inkSecondary, modifier = Modifier.size(15.dp))
                            if (reply.quotes > 0) Text("${reply.quotes}", color = p.inkSecondary, fontSize = 12.sp)
                        }
                    }
                }
                Icon(
                    if (reply.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                    contentDescription = "Bookmark",
                    tint = if (reply.bookmarked) p.brand else p.inkSecondary,
                    modifier = Modifier.size(15.5.dp).clickable { onBookmark(reply) },
                )
            }
        }
    }
}

@Composable
fun EmbeddedQuoteCard(
    quote: QuotedPostSnapshot,
    onClick: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgCanvas)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .clickable { onClick(quote.parentPostId?.takeIf { it.isNotBlank() } ?: quote.id) }
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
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
        Text(quote.body, color = p.inkSecondary, fontSize = 13.5.sp, lineHeight = 19.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
        val qMedia = if (quote.mediaItems.isNotEmpty()) quote.mediaItems else quote.imageRes?.let { listOf(com.kruz.app.model.PostMediaItem(it)) } ?: emptyList()
        if (qMedia.isNotEmpty()) {
            KruzMediaGrid(media = qMedia, maxHeightDp = 152.dp)
        }
    }
}

@Composable
fun RepostActionSheet(
    reposted: Boolean,
    onRepost: () -> Unit,
    onQuote: () -> Unit,
    panelModifier: Modifier = Modifier,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.60f,
        sheetBg = p.sheetBg,
        topCornerRadius = 22.dp,
        panelModifier = panelModifier,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onRepost() }.padding(horizontal = 20.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(
                    if (reposted) KruzIcons.RepeatBold else KruzIcons.Repeat,
                    contentDescription = null,
                    tint = if (reposted) p.emerald else p.inkPrimary,
                    modifier = Modifier.size(21.dp),
                )
                Text(
                    if (reposted) "Undo repost" else "Repost",
                    color = if (reposted) p.emerald else p.inkPrimary,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onQuote() }.padding(horizontal = 20.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Icon(KruzIcons.PencilSimpleLine, contentDescription = null, tint = p.inkPrimary, modifier = Modifier.size(21.dp))
                Text("Quote", color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
