package com.kruz.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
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
import com.kruz.app.model.findThreadRootForPost
import com.kruz.app.ui.components.EmbeddedQuoteCard
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzDraggableSheet
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzMarketPill
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.KruzMediaImage
import com.kruz.app.ui.components.KruzPollCard
import com.kruz.app.ui.components.KruzPulsePostCard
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
import com.kruz.app.ui.components.textFieldValueAtEnd
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.theme.LocalKruzPalette
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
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
    initialFocusedReplyId: String? = null,
    focusCommentNonce: Int = 0,
    expandSpacesNonce: Int = 0,
    repostedComments: List<com.kruz.app.model.RepostedCommentItem> = emptyList(),
    rankingSignals: com.kruz.app.core.KruzRankingSignals = com.kruz.app.core.KruzRankingSignals(),
    rankingEpoch: Int = 0,
    onRefreshFeed: () -> Unit = {},
    onOpenRepostedComment: (com.kruz.app.model.RepostedCommentItem) -> Unit = {},
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    userInitials: String = "K",
    onOpenPost: (String?) -> Unit,
    onOpenQuotedPost: (QuotedPostSnapshot) -> Unit = { q -> onOpenPost(q.parentPostId?.takeIf { it.isNotBlank() } ?: q.id) },
    onOpenStory: (Int) -> Unit = {},
    onOpenStoryComposer: () -> Unit = {},
    onJoinSpace: (SpaceItem) -> Unit = {},
    onOpenCreateSpace: () -> Unit = {},
    onStartScheduledSpace: (SpaceItem) -> Unit = {},
    onToggleSpaceReminder: (SpaceItem) -> Unit = {},
    currentUserId: String? = null,
    activeSpaceId: String? = null,
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    onOpenPostMarket: (PulsePostItem) -> Unit = {},
    onOpenRepostMenu: (PulsePostItem) -> Unit = {},
    onQuotePost: (PulsePostItem) -> Unit = {},
    onEditPost: ((PulsePostItem) -> Unit)? = null,
    onDeletePost: (String) -> Unit = {},
    pinnedPostId: String? = null,
    onTogglePinPost: (String) -> Unit = {},
    onOpenPostAnalytics: ((String) -> Unit)? = null,
    onSharePost: (PulsePostItem) -> Unit = {},
    onOpenShareSheet: (PulsePostItem) -> Unit = onSharePost,
    onToggleLike: (String) -> Unit,
    onToggleRepost: (String) -> Unit,
    onToggleBookmark: (String) -> Unit,
    onToggleReplyLike: (String, String) -> Unit = { _, _ -> },
    onToggleReplyRepost: (String, String) -> Unit = { _, _ -> },
    onToggleReplyBookmark: (String, String) -> Unit = { _, _ -> },
    onQuoteReply: (PulsePostItem, PulseReplyItem) -> Unit = { _, _ -> },
    onShareReply: (PulsePostItem, PulseReplyItem) -> Unit = { _, _ -> },
    onVotePoll: (String, String) -> Unit,
    onAddReply: (String, String, String?, String?, com.kruz.app.ui.components.KruzLinkPreview?, Boolean) -> Unit,
    onDeleteReply: (String, String, String) -> Unit = { _, _, _ -> },
    onAppendToThread: (rootPostId: String, lastPostId: String, nextPosition: Int, body: String) -> Unit = { _, _, _, _ -> },
    topContentPadding: Dp = 0.dp,
    bottomContentPadding: Dp = 0.dp,
    initialScrollIndex: Int = 0,
    previewPtr: Boolean = false,
    liveViewCounts: Map<String, Int> = emptyMap(),
    marketVolumesByPostId: Map<String, Double> = emptyMap(),
    onOpenPremium: () -> Unit = {},
    onToast: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val feedListState = androidx.compose.runtime.saveable.rememberSaveable(
        saver = androidx.compose.foundation.lazy.LazyListState.Saver,
    ) {
        androidx.compose.foundation.lazy.LazyListState(firstVisibleItemIndex = initialScrollIndex)
    }
    var subTab by remember { mutableIntStateOf(0) }
    var showSpaces by remember { mutableStateOf(false) }
    var replyDraftField by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    val replyDraft = replyDraftField.text
    var replyAnon by remember { mutableStateOf(false) }
    var replyLinkPreview by remember { mutableStateOf<com.kruz.app.ui.components.KruzLinkPreview?>(null) }
    var replyFetchingPreview by remember { mutableStateOf(false) }
    var replyDismissedUrls by remember { mutableStateOf<Set<String>>(emptySet()) }
    LaunchedEffect(replyDraft, replyDismissedUrls) {
        val detected = com.kruz.app.ui.components.kruzExtractFirstUrl(replyDraft)
        if (detected == null || !com.kruz.app.ui.components.kruzShouldAutoFetchPreview(detected) || detected in replyDismissedUrls) {
            if (detected == null) replyLinkPreview = null
            replyFetchingPreview = false
            return@LaunchedEffect
        }
        if (replyLinkPreview?.url == detected) return@LaunchedEffect
        kotlinx.coroutines.delay(450)
        replyFetchingPreview = true
        val fetched = com.kruz.app.data.KruzSupabaseClient.fetchLinkPreview(detected)
        replyFetchingPreview = false
        if (fetched != null) replyLinkPreview = fetched
    }
    var replyImageUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var replyGifEmojiTab by remember { mutableStateOf<String?>(null) }
    val replyPhotoPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri -> if (uri != null) replyImageUri = uri }
    var replyTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var focusedReplyId by remember(openPostId) { mutableStateOf<String?>(initialFocusedReplyId) }
    var expandedAncestorsForId by remember(openPostId) { mutableStateOf<String?>(null) }
    var expandedReplyIds by remember(openPostId, focusedReplyId) { mutableStateOf(setOf<String>()) }
    var highlightedReplyId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(openPostId, initialFocusedReplyId, focusCommentNonce) {
        if (!openPostId.isNullOrBlank() && !initialFocusedReplyId.isNullOrBlank()) {
            focusedReplyId = initialFocusedReplyId
            highlightedReplyId = initialFocusedReplyId
            kotlinx.coroutines.delay(2600L)
            if (highlightedReplyId == initialFocusedReplyId) highlightedReplyId = null
        }
    }
    var replySort by remember { mutableStateOf("Top") }
    val globalFollowed by com.kruz.app.data.KruzFastCache.followingHandlesFlow.collectAsState()
    val followScope = rememberCoroutineScope()
    var following by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(Unit) {
        if (globalFollowed.isEmpty() && com.kruz.app.data.KruzSupabaseClient.isSignedIn) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.kruz.app.data.KruzSupabaseClient.fetchMyFollowingHandles() }
            }
        }
    }
    fun normHandle(h: String): String = h.trim().removePrefix("@").lowercase()
    fun isHandleFollowed(h: String): Boolean {
        val key = normHandle(h)
        if (key.isEmpty()) return false
        return globalFollowed.contains(key) ||
            following.contains(key) ||
            com.kruz.app.data.KruzFastCache.isFollowing(key) ||
            (com.kruz.app.data.KruzFastCache.getRelationship(key)?.optBoolean("following", false) == true)
    }
    fun toggleFollowHandle(h: String) {
        val clean = h.trim().removePrefix("@")
        val key = clean.lowercase()
        if (key.isEmpty()) return
        val wasFollowing = isHandleFollowed(key)
        val nextFollowing = !wasFollowing
        following = if (nextFollowing) following + key else following - key
        com.kruz.app.data.KruzFastCache.setFollowState(key, nextFollowing)
        onToast(if (nextFollowing) "Following @$clean" else "Unfollowed @$clean")
        followScope.launch {
            val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.kruz.app.data.KruzSupabaseClient.toggleFollow(clean)
            }
            res.onSuccess { obj ->
                val srvFol = obj.optBoolean("following", nextFollowing)
                following = if (srvFol) following + key else following - key
                com.kruz.app.data.KruzFastCache.setFollowState(
                    handle = key,
                    following = srvFol,
                    followersCount = if (obj.has("followers_count")) obj.optInt("followers_count", -1) else null,
                )
            }.onFailure {
                following = if (wasFollowing) following + key else following - key
                com.kruz.app.data.KruzFastCache.setFollowState(key, wasFollowing)
                onToast("Couldn't update follow right now")
            }
        }
    }
    var hiddenPostIds by remember { mutableStateOf(setOf<String>()) }
    var mutedHandles by remember { mutableStateOf(setOf<String>()) }
    var hiddenReplyIds by remember { mutableStateOf(setOf<String>()) }
    var replyPermMap by remember { mutableStateOf(mapOf<String, String>()) }
    var showVerifiedSheet by remember { mutableStateOf(false) }
    var repostSheetReply by remember { mutableStateOf<PulseReplyItem?>(null) }

    fun postMenuActions(post: PulsePostItem): List<KruzMenuAction> {
        val isSelf = currentUserHandle.isNotBlank() && normHandle(post.handle) == normHandle(currentUserHandle)
        if (isSelf) {
            val isPinned = pinnedPostId == post.id
            val curPerm = replyPermMap[post.id] ?: "Everyone"
            return buildList {
                if (onEditPost != null && com.kruz.app.util.isWithinKruzEditWindow(post.createdAtIso.ifBlank { post.timestampFull })) {
                    add(
                        KruzMenuAction("Edit post", KruzIcons.PencilSimpleLine) {
                            onEditPost(post)
                        },
                    )
                }
                add(
                    KruzMenuAction(if (isPinned) "Unpin from profile" else "Pin to profile", if (isPinned) KruzIcons.PushPinFill else KruzIcons.PushPin) {
                        onTogglePinPost(post.id)
                        onToast(if (isPinned) "Unpinned from profile" else "Pinned to profile")
                    },
                )
                add(
                    KruzMenuAction("Change who can reply", KruzIcons.Globe) {
                        val next = when (curPerm) {
                            "Everyone" -> "Campus only"
                            "Campus only" -> "Followers"
                            else -> "Everyone"
                        }
                        replyPermMap = replyPermMap + (post.id to next)
                        onToast("Who can reply: $next")
                    },
                )
                add(
                    KruzMenuAction("Delete post", KruzIcons.XBold, destructive = true) {
                        onDeletePost(post.id)
                        if (openPostId == post.id) onOpenPost(null)
                        onToast("Post deleted")
                    },
                )
            }
        }
        val isFollowed = isHandleFollowed(post.handle)
        return listOf(
            KruzMenuAction(if (isFollowed) "Unfollow @${post.handle}" else "Follow @${post.handle}", if (isFollowed) KruzIcons.CheckBold else KruzIcons.User) {
                toggleFollowHandle(post.handle)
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

    fun replyMenuActions(
        reply: PulseReplyItem,
        postId: String,
        parentReplyId: String? = null,
    ): List<KruzMenuAction> {
        val isSelf = (!currentUserId.isNullOrBlank() && reply.authorId == currentUserId) ||
            (!reply.anonymousMask && currentUserHandle.isNotBlank() && normHandle(reply.handle) == normHandle(currentUserHandle))
        return buildList {
            if (isSelf) {
                add(
                    KruzMenuAction("Delete reply", KruzIcons.XBold, destructive = true) {
                        onDeleteReply(postId, reply.id, reply.body)
                        if (focusedReplyId == reply.id) focusedReplyId = parentReplyId
                        if (replyTarget?.first == reply.id) replyTarget = null
                        onToast("Reply deleted")
                    },
                )
            }
            add(
                KruzMenuAction("Hide reply", KruzIcons.EyeSlash) {
                    hiddenReplyIds = hiddenReplyIds + reply.id
                    onToast("Reply hidden")
                },
            )
            if (!isSelf) {
                if (!reply.anonymousMask) {
                    add(
                        KruzMenuAction("Mute @${reply.handle}", KruzIcons.User) {
                            mutedHandles = mutedHandles + reply.handle
                            onToast("Muted @${reply.handle}")
                        },
                    )
                }
                add(KruzMenuAction("Report reply", KruzIcons.FlagFill, destructive = true) { onToast("Report submitted") })
            }
        }
    }

    LaunchedEffect(expandSpacesNonce) {
        if (expandSpacesNonce > 0) showSpaces = true
    }

    val activePost = openPostId?.let { findThreadRootForPost(posts, it) }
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
        val focalAvatar = if (focalReply != null) focalReply.avatarRes else activePost.avatarRes
        val focalAvatarUrl = if (focalReply != null) focalReply.avatarUrl else activePost.avatarUrl
        val focalSquare = focalReply?.isSquareAvatar ?: activePost.isSquareAvatar
        val focalVerified = focalReply?.verified ?: activePost.verified
        val focalIsGov = if (focalReply != null) focalReply.isGov else activePost.isGov
        val focalBody = focalReply?.body ?: activePost.body
        val focalImage = if (focalReply != null) focalReply.imageRes else activePost.imageRes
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
        val isFollowing = isHandleFollowed(focalHandle)

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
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
                                if (focalReply != null) "Reply" else if (activePost.threadChildren.isNotEmpty() || activePost.replies.isNotEmpty()) "Thread" else "Post",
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
                            items = if (focalReply != null) {
                                replyMenuActions(focalReply, activePost.id, ancestorReplies.lastOrNull()?.id)
                            } else {
                                postMenuActions(activePost)
                            },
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
                            avatarUrl = activePost.avatarUrl,
                            isSelfAvatar = currentUserHandle.isNotBlank() && activePost.handle.equals(currentUserHandle, ignoreCase = true),
                            isSquare = activePost.isSquareAvatar,
                            verified = activePost.verified,
                            isGov = activePost.isGov,
                            affiliatedOrg = activePost.affiliatedOrg,
                            affiliatedOrgAvatarUrl = activePost.affiliatedOrgAvatarUrl,
                            timeAgo = activePost.timeAgo,
                            body = activePost.body,
                            imageRes = activePost.imageRes,
                            mediaItems = activePost.effectiveMedia,
                            linkPreview = activePost.linkPreview,
                            poll = activePost.poll,
                            space = activePost.space,
                            quotedPost = activePost.quotedPost,
                            postId = activePost.id,
                            currentUserId = currentUserId.orEmpty(),
                            activeSpaceId = activeSpaceId,
                            likes = activePost.likes,
                            liked = activePost.liked,
                            reposts = activePost.reposts,
                            reposted = activePost.reposted,
                            replyCount = countReplies(activePost.replies),
                            onClick = { focusedReplyId = null },
                            onLike = { onToggleLike(activePost.id) },
                            onRepost = { onToggleRepost(activePost.id) },
                            onReply = { replyTarget = null },
                            onVotePoll = { optId -> onVotePoll(activePost.id, optId) },
                            onOpenQuotedPost = { q -> onOpenQuotedPost(q) },
                            onJoinSpace = onJoinSpace,
                            onStartScheduledSpace = onStartScheduledSpace,
                            onToggleSpaceReminder = onToggleSpaceReminder,
                            onOpenProfile = onOpenProfile,
                            onSearchHashtag = onSearchHashtag,
                            onOpenCommunity = onOpenCommunity,
                        )
                    }
                    val collapseAncestors = ancestorReplies.size >= 2 && expandedAncestorsForId != focalReply.id
                    if (collapseAncestors) {
                        val hiddenAnc = ancestorReplies.dropLast(1)
                        val immediateAnc = ancestorReplies.last()
                        item(key = "anc-gap-${focalReply.id}") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandedAncestorsForId = focalReply.id }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.width(38.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    repeat(3) {
                                        Box(modifier = Modifier.size(3.5.dp).clip(CircleShape).background(p.borderStrong))
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                                        hiddenAnc.distinctBy { it.handle.lowercase() }.take(3).forEach { ha ->
                                            KruzAvatar(
                                                initials = ha.initials,
                                                colorHex = ha.accentHex,
                                                drawableRes = ha.avatarRes,
                                                avatarUrl = ha.avatarUrl,
                                                size = 18.dp,
                                                isSquare = ha.isSquareAvatar,
                                            )
                                        }
                                    }
                                    Text(
                                        "Show ${hiddenAnc.size} earlier ${if (hiddenAnc.size == 1) "reply" else "replies"}",
                                        color = p.brand,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                        item(key = "anc-${immediateAnc.id}") {
                            AncestorRow(
                                name = immediateAnc.authorName,
                                handle = immediateAnc.handle,
                                initials = immediateAnc.initials,
                                accentHex = immediateAnc.accentHex,
                                avatarRes = immediateAnc.avatarRes,
                                avatarUrl = immediateAnc.avatarUrl,
                                isSelfAvatar = currentUserHandle.isNotBlank() && immediateAnc.handle.equals(currentUserHandle, ignoreCase = true),
                                isSquare = immediateAnc.isSquareAvatar,
                                verified = immediateAnc.verified,
                                isGov = immediateAnc.isGov,
                                affiliatedOrg = immediateAnc.affiliatedOrg,
                                affiliatedOrgAvatarUrl = immediateAnc.affiliatedOrgAvatarUrl,
                                timeAgo = immediateAnc.timeAgo,
                                body = immediateAnc.body,
                                imageRes = immediateAnc.imageRes,
                                mediaItems = immediateAnc.mediaItems,
                                linkPreview = immediateAnc.linkPreview,
                                postId = activePost.id,
                                likes = immediateAnc.likes,
                                liked = immediateAnc.liked,
                                reposts = immediateAnc.reposts,
                                reposted = immediateAnc.reposted,
                                replyCount = countReplies(immediateAnc.replies),
                                onClick = { focusedReplyId = immediateAnc.id },
                                onLike = { onToggleReplyLike(activePost.id, immediateAnc.id) },
                                onRepost = { onToggleReplyRepost(activePost.id, immediateAnc.id) },
                                onReply = { replyTarget = immediateAnc.id to immediateAnc.handle },
                                onOpenProfile = onOpenProfile,
                                onSearchHashtag = onSearchHashtag,
                                onOpenCommunity = onOpenCommunity,
                            )
                        }
                    } else {
                        if (ancestorReplies.size >= 2) {
                            item(key = "anc-hide-${focalReply.id}") {
                                Text(
                                    "Hide earlier replies",
                                    color = p.inkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clickable { expandedAncestorsForId = null }
                                        .padding(start = 66.dp, top = 2.dp, bottom = 6.dp),
                                )
                            }
                        }
                        items(ancestorReplies, key = { "anc-${it.id}" }) { anc ->
                            AncestorRow(
                                name = anc.authorName,
                                handle = anc.handle,
                                initials = anc.initials,
                                accentHex = anc.accentHex,
                                avatarRes = anc.avatarRes,
                                avatarUrl = anc.avatarUrl,
                                isSelfAvatar = currentUserHandle.isNotBlank() && anc.handle.equals(currentUserHandle, ignoreCase = true),
                                isSquare = anc.isSquareAvatar,
                                verified = anc.verified,
                                isGov = anc.isGov,
                                affiliatedOrg = anc.affiliatedOrg,
                                affiliatedOrgAvatarUrl = anc.affiliatedOrgAvatarUrl,
                                timeAgo = anc.timeAgo,
                                body = anc.body,
                                imageRes = anc.imageRes,
                                mediaItems = anc.mediaItems,
                                linkPreview = anc.linkPreview,
                                postId = activePost.id,
                                likes = anc.likes,
                                liked = anc.liked,
                                reposts = anc.reposts,
                                reposted = anc.reposted,
                                replyCount = countReplies(anc.replies),
                                onClick = { focusedReplyId = anc.id },
                                onLike = { onToggleReplyLike(activePost.id, anc.id) },
                                onRepost = { onToggleReplyRepost(activePost.id, anc.id) },
                                onReply = { replyTarget = anc.id to anc.handle },
                                onOpenProfile = onOpenProfile,
                                onSearchHashtag = onSearchHashtag,
                                onOpenCommunity = onOpenCommunity,
                            )
                        }
                    }
                }

                // Focal Post — Kruz Breathe 20dp matte editorial card
                item {
                    val isFocalHighlighted = focalReply != null && highlightedReplyId == focalReply.id
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isFocalHighlighted) p.brand.copy(alpha = 0.09f) else p.bgSubtle)
                            .border(
                                if (isFocalHighlighted) 1.5.dp else 1.dp,
                                if (isFocalHighlighted) p.brand.copy(alpha = 0.65f) else p.borderHairline,
                                RoundedCornerShape(20.dp),
                            )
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
                                        val focalOrg = if (focalReply != null) focalReply.affiliatedOrg else activePost.affiliatedOrg
                                        val focalOrgAvatar = if (focalReply != null) focalReply.affiliatedOrgAvatarUrl else activePost.affiliatedOrgAvatarUrl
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
                            if (currentUserHandle.isBlank() || normHandle(focalHandle) != normHandle(currentUserHandle)) {
                                Text(
                                    if (isFollowing) "Following" else "Follow",
                                    color = if (isFollowing) p.inkPrimary else p.btnSolidInk,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isFollowing) p.bgCard else p.btnSolidBg)
                                        .clickable { toggleFollowHandle(focalHandle) }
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

                        val activePreview = focalReply?.linkPreview ?: if (focalReply == null && activePost.quotedPost == null) activePost.linkPreview else null
                        val focalDisplayBody = if (activePreview != null) {
                            com.kruz.app.ui.components.kruzStripPreviewUrl(focalBody, activePreview)
                        } else focalBody
                        if (focalDisplayBody.isNotBlank()) {
                            KruzRichText(
                                text = focalDisplayBody,
                                color = p.inkPrimary,
                                fontSize = 17.sp,
                                lineHeight = 25.sp,
                                onMentionClick = { onOpenProfile(it) },
                                onHashtagClick = { onSearchHashtag("#$it") },
                                onCommunityClick = onOpenCommunity,
                            )
                        }
                        if (activePreview != null) {
                            com.kruz.app.ui.components.KruzLinkPreviewCard(
                                preview = activePreview,
                                compact = false,
                            )
                        }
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
                                authorAvatarUrl = if (focalReply != null) focalReply.avatarUrl else activePost.avatarUrl,
                                authorIsSquare = focalReply?.isSquareAvatar ?: activePost.isSquareAvatar,
                                authorVerified = focalReply?.verified ?: activePost.verified,
                                authorIsOrg = focalReply?.isSquareAvatar ?: activePost.isSquareAvatar,
                                authorIsGov = if (focalReply != null) focalReply.isGov else activePost.isGov,
                                authorAffiliatedOrg = if (focalReply != null) focalReply.affiliatedOrg else activePost.affiliatedOrg,
                                authorAffiliatedOrgAvatarUrl = if (focalReply != null) focalReply.affiliatedOrgAvatarUrl else activePost.affiliatedOrgAvatarUrl,
                                caption = focalBody,
                                likes = focalLikes,
                                reposts = focalReposts,
                                replies = countReplies(focalRepliesRaw),
                                liked = focalLiked,
                                reposted = focalReposted,
                                bookmarked = focalBookmarked,
                            )
                        } else if (focalReply == null && activePost.poll != null) {
                            KruzPollCard(activePost.poll) { optId -> onVotePoll(activePost.id, optId) }
                        }
                        if (focalReply == null && activePost.space != null) {
                            com.kruz.app.ui.components.KruzEmbeddedSpaceCard(
                                space = activePost.space,
                                currentUserId = currentUserId,
                                activeSpaceId = activeSpaceId,
                                onJoin = onJoinSpace,
                                onStartScheduled = onStartScheduledSpace,
                                onToggleReminder = onToggleSpaceReminder,
                                onOpenHost = onOpenProfile,
                            )
                        }
                        if (focalReply == null && activePost.quotedPost != null) {
                            EmbeddedQuoteCard(
                                quote = activePost.quotedPost,
                                currentUserId = currentUserId,
                                activeSpaceId = activeSpaceId,
                                compactMedia = focalMedia.isNotEmpty(),
                                onJoinSpace = onJoinSpace,
                                onStartScheduledSpace = onStartScheduledSpace,
                                onToggleSpaceReminder = onToggleSpaceReminder,
                                onOpenHost = onOpenProfile,
                            ) { q ->
                                onOpenQuotedPost(q)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(focalTime, color = p.inkMuted, fontSize = 12.5.sp)
                            val isSelfFocal = focalReply == null && currentUserHandle.isNotBlank() && activePost.handle.equals(currentUserHandle, ignoreCase = true)
                            if (focalReply == null || focalViews > 0) {
                                Row(
                                    modifier = if (isSelfFocal && onOpenPostAnalytics != null) {
                                        Modifier.clip(RoundedCornerShape(8.dp)).clickable { onOpenPostAnalytics(activePost.id) }.padding(horizontal = 6.dp, vertical = 2.dp)
                                    } else {
                                        Modifier
                                    },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (isSelfFocal && onOpenPostAnalytics != null) {
                                        Icon(KruzIcons.ChartBar, contentDescription = "Post analytics", tint = p.inkSecondary, modifier = Modifier.size(14.dp))
                                    }
                                    Text(
                                        buildAnnotatedString {
                                            withStyle(SpanStyle(color = p.inkSecondary, fontWeight = FontWeight.Bold)) { append(fmtCount(focalViews)) }
                                            withStyle(SpanStyle(color = p.inkMuted)) { append(if (focalViews == 1) " view" else " views") }
                                        },
                                        fontSize = 12.5.sp,
                                    )
                                }
                            }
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
                                    contentDescription = "Repost or quote",
                                    tint = if (focalReposted) p.emerald else p.inkSecondary,
                                    modifier = Modifier.size(20.dp).clickable {
                                        if (focalReply != null) repostSheetReply = focalReply
                                        else onOpenRepostMenu(activePost)
                                    },
                                )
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

                // Connected author thread continuation posts (separate from Replies!)
                if (focalReply == null && (activePost.threadChildren.isNotEmpty() || (currentUserHandle.isNotBlank() && currentUserHandle.equals(activePost.handle, ignoreCase = true)))) {
                    val threadKids = activePost.threadChildren
                    val isThreadAuthor = currentUserHandle.isNotBlank() && currentUserHandle.equals(activePost.handle, ignoreCase = true)
                    if (threadKids.isNotEmpty()) {
                        items(threadKids.size, key = { "thr-${threadKids[it].id}" }) { idx ->
                            val child = threadKids[idx]
                            val hasNext = idx < threadKids.lastIndex || isThreadAuthor
                            val childRailColor = p.borderStrong
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .drawBehind {
                                        val railX = 19.dp.toPx()
                                        drawLine(
                                            color = childRailColor,
                                            start = Offset(railX, 0f),
                                            end = Offset(railX, 10.dp.toPx()),
                                            strokeWidth = 2.dp.toPx(),
                                            cap = StrokeCap.Round,
                                        )
                                        if (hasNext) {
                                            val startY = 52.dp.toPx()
                                            if (size.height > startY) {
                                                drawLine(
                                                    color = childRailColor,
                                                    start = Offset(railX, startY),
                                                    end = Offset(railX, size.height),
                                                    strokeWidth = 2.dp.toPx(),
                                                    cap = StrokeCap.Round,
                                                )
                                            }
                                        }
                                    }
                                    .padding(top = 10.dp, bottom = if (hasNext) 14.dp else 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(modifier = Modifier.width(38.dp).clickable { onOpenProfile(child.handle) }) {
                                    KruzAvatar(
                                        initials = child.initials,
                                        colorHex = child.accentHex,
                                        drawableRes = child.avatarRes,
                                        avatarUrl = child.avatarUrl,
                                        isSelfAvatar = isThreadAuthor,
                                        size = 38.dp,
                                        isSquare = child.isSquareAvatar,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(child.authorName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (child.verified) VerifiedBadge(size = 13.dp, isOrg = child.isSquareAvatar, isGov = child.isGov)
                                        if (!child.affiliatedOrg.isNullOrBlank()) {
                                            KruzAffiliateBadge(orgName = child.affiliatedOrg, avatarUrl = child.affiliatedOrgAvatarUrl, size = 14.dp)
                                        }
                                        Text("@${child.handle} · ${child.timeAgo}", color = p.inkMuted, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (child.body.isNotBlank()) {
                                        KruzRichText(
                                            text = child.body,
                                            color = p.inkPrimary,
                                            fontSize = 15.sp,
                                            lineHeight = 22.sp,
                                            onMentionClick = { onOpenProfile(it) },
                                            onHashtagClick = { onSearchHashtag("#$it") },
                                            onCommunityClick = onOpenCommunity,
                                        )
                                    }
                                    val cMedia = child.effectiveMedia
                                    if (cMedia.isNotEmpty()) {
                                        KruzMediaGrid(
                                            media = cMedia,
                                            maxHeightDp = 240.dp,
                                            authorName = child.authorName,
                                            postId = child.id,
                                            authorHandle = child.handle,
                                            authorAvatarUrl = child.avatarUrl,
                                            authorIsSquare = child.isSquareAvatar,
                                            authorVerified = child.verified,
                                            authorIsOrg = child.isSquareAvatar,
                                            authorIsGov = child.isGov,
                                            authorAffiliatedOrg = child.affiliatedOrg,
                                            authorAffiliatedOrgAvatarUrl = child.affiliatedOrgAvatarUrl,
                                            caption = child.body,
                                            likes = child.likes,
                                            reposts = child.reposts + child.quotes,
                                            replies = countReplies(child.replies),
                                            liked = child.liked,
                                            reposted = child.reposted,
                                            bookmarked = child.bookmarked,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Row(modifier = Modifier.clickable { onToggleLike(child.id) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Icon(if (child.liked) KruzIcons.HeartFill else KruzIcons.Heart, contentDescription = "Like", tint = if (child.liked) p.brand else p.inkSecondary, modifier = Modifier.size(18.dp))
                                                Text("${child.likes}", color = if (child.liked) p.brand else p.inkSecondary, fontSize = 12.5.sp)
                                            }
                                            Row(modifier = Modifier.clickable { onOpenRepostMenu(child) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Icon(if (child.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat, contentDescription = "Repost", tint = if (child.reposted) p.emerald else p.inkSecondary, modifier = Modifier.size(18.dp))
                                                Text("${child.reposts + child.quotes}", color = if (child.reposted) p.emerald else p.inkSecondary, fontSize = 12.5.sp)
                                            }
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                if (child.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                                                contentDescription = "Bookmark",
                                                tint = if (child.bookmarked) p.brand else p.inkSecondary,
                                                modifier = Modifier.size(17.dp).clickable { onToggleBookmark(child.id) },
                                            )
                                            Icon(KruzIcons.Export, contentDescription = "Share", tint = p.inkSecondary, modifier = Modifier.size(17.dp).clickable { onOpenShareSheet(child) })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (isThreadAuthor && threadKids.isNotEmpty()) {
                        item(key = "thr-add-another") {
                            var addingOpen by remember(activePost.id) { mutableStateOf(false) }
                            var addDraft by remember(activePost.id) { mutableStateOf("") }
                            val lastChild = threadKids.lastOrNull() ?: activePost
                            val nextPos = threadKids.size + 1
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(11.dp),
                                verticalAlignment = if (addingOpen) Alignment.Top else Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.Center) {
                                    KruzAvatar(
                                        initials = userInitials,
                                        colorHex = 0xFF2E323B,
                                        drawableRes = userAvatarRes,
                                        avatarUrl = userAvatarUrl,
                                        isSelfAvatar = true,
                                        size = 24.dp,
                                        isSquare = activePost.isSquareAvatar,
                                    )
                                }
                                if (!addingOpen) {
                                    Text(
                                        "+ Add another post",
                                        color = p.brand,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clickable { addingOpen = true }
                                            .padding(vertical = 6.dp),
                                    )
                                } else {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        com.kruz.app.ui.components.KruzRichTextField(
                                            value = addDraft,
                                            onValueChange = { if (it.length <= 280) addDraft = it },
                                            placeholder = "Add another post to your thread…",
                                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.5.sp, lineHeight = 20.sp),
                                            placeholderColor = p.inkMuted,
                                            maxLength = 280,
                                            maxLines = 8,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(p.bgSubtle)
                                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                "Post",
                                                color = p.btnSolidInk,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(if (addDraft.isNotBlank()) p.btnSolidBg else p.bgCard)
                                                    .clickable(enabled = addDraft.isNotBlank()) {
                                                        onAppendToThread(activePost.id, lastChild.id, nextPos, addDraft.trim())
                                                        addDraft = ""
                                                        addingOpen = false
                                                    }
                                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                            )
                                            Text(
                                                "Cancel",
                                                color = p.inkMuted,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clickable { addDraft = ""; addingOpen = false }
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item(key = "thr-divider") {
                        HorizontalDivider(thickness = 0.5.dp, color = p.borderHairline, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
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
                            ExpandableReplyBranch(
                                reply = reply,
                                depth = 0,
                                connectDownToSibling = false,
                                rootAuthorHandle = activePost.handle,
                                parentId = focalReply?.id,
                                expandedReplyIds = expandedReplyIds,
                                onToggleExpand = { id ->
                                    expandedReplyIds = if (expandedReplyIds.contains(id)) expandedReplyIds - id else expandedReplyIds + id
                                },
                                onFocus = { focusedReplyId = it.id; replyTarget = null },
                                onReply = { replyTarget = it.id to it.handle },
                                onLike = { onToggleReplyLike(activePost.id, it.id) },
                                onRepost = { repostSheetReply = it },
                                onQuote = { onQuoteReply(activePost, it) },
                                onBookmark = { onToggleReplyBookmark(activePost.id, it.id) },
                                onShare = { onShareReply(activePost, it) },
                                onOpenProfile = onOpenProfile,
                                onSearchHashtag = onSearchHashtag,
                                onOpenCommunity = onOpenCommunity,
                                menuActionsFor = { item, pid -> replyMenuActions(item, activePost.id, pid) },
                            )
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
                    onSelect = { handle -> replyDraftField = textFieldValueAtEnd(insertMentionHandle(replyDraft, handle)) },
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
                if (replyFetchingPreview && replyLinkPreview == null) {
                    Text(
                        "Loading link preview...",
                        color = p.inkMuted,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(start = 42.dp, bottom = 2.dp),
                    )
                }
                val curReplyLp = replyLinkPreview
                if (curReplyLp != null) {
                    com.kruz.app.ui.components.KruzLinkPreviewCard(
                        preview = curReplyLp,
                        compact = true,
                        modifier = Modifier.padding(start = 42.dp, bottom = 4.dp),
                        onRemove = {
                            val typed = com.kruz.app.ui.components.kruzExtractFirstUrl(replyDraft)
                            replyDismissedUrls = buildSet {
                                addAll(replyDismissedUrls)
                                add(curReplyLp.url)
                                if (typed != null) add(typed)
                            }
                            replyLinkPreview = null
                        },
                    )
                }
                if (replyAnon) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Icon(KruzIcons.EyeSlashFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(13.dp))
                            Text("Replying anonymously", color = p.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Text("Turn off", color = p.inkMuted, fontSize = 12.sp, modifier = Modifier.clickable { replyAnon = false })
                    }
                }
                val canSend = replyDraft.isNotBlank() || replyImageUri != null
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (replyAnon) p.brand.copy(alpha = 0.16f) else p.bgCard)
                            .border(if (replyAnon) 1.dp else 0.dp, if (replyAnon) p.brand.copy(alpha = 0.45f) else Color.Transparent, CircleShape)
                            .clickable { replyAnon = !replyAnon },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (replyAnon) KruzIcons.EyeSlashFill else KruzIcons.EyeSlash,
                            contentDescription = "Toggle anonymous reply",
                            tint = if (replyAnon) p.brand else p.inkSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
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
                        com.kruz.app.ui.components.KruzRichTextField(
                            value = replyDraftField,
                            onValueChange = { replyDraftField = it },
                            placeholder = if (replyAnon) "Add anonymous reply..." else "Reply to @${replyTarget?.second ?: focalHandle}",
                            textStyle = TextStyle(color = p.inkPrimary, fontSize = 14.sp),
                            placeholderColor = p.inkMuted,
                            maxLines = 5,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            KruzIcons.At,
                            contentDescription = "Mention",
                            tint = p.inkSecondary,
                            modifier = Modifier.size(17.dp).clickable {
                                val cur = replyDraftField
                                val start = cur.selection.min.coerceIn(0, cur.text.length)
                                val end = cur.selection.max.coerceIn(0, cur.text.length)
                                val before = cur.text.substring(0, start)
                                val after = cur.text.substring(end)
                                val ins = if (before.isNotEmpty() && !before.last().isWhitespace()) " @" else "@"
                                replyDraftField = androidx.compose.ui.text.input.TextFieldValue(
                                    before + ins + after,
                                    androidx.compose.ui.text.TextRange(before.length + ins.length),
                                )
                            },
                        )
                        Text(
                            "GIF",
                            color = if (replyGifEmojiTab == "gif") p.brand else p.inkSecondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .border(1.dp, if (replyGifEmojiTab == "gif") p.brand else p.inkSecondary, RoundedCornerShape(4.dp))
                                .clickable { replyGifEmojiTab = "gif" }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                        Icon(
                            KruzIcons.Smiley,
                            contentDescription = "Custom emojis",
                            tint = if (replyGifEmojiTab == "custom") p.brand else p.inkSecondary,
                            modifier = Modifier.size(18.dp).clickable { replyGifEmojiTab = "custom" },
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
                                val targetPid = replyTarget?.first
                                if (!targetPid.isNullOrBlank()) {
                                    val ancestorChainIds = findReplyChain(activePost.replies, targetPid)?.map { it.id }.orEmpty()
                                    expandedReplyIds = expandedReplyIds + ancestorChainIds + targetPid
                                }
                                com.kruz.app.ui.components.KruzCustomEmojiRegistry.trackUsageInText(replyDraft)
                                onAddReply(activePost.id, replyDraft.trim(), targetPid ?: focalReply?.id, replyImageUri?.toString(), replyLinkPreview, replyAnon)
                                replyDraftField = androidx.compose.ui.text.input.TextFieldValue("")
                                replyImageUri = null
                                replyLinkPreview = null
                                replyDismissedUrls = emptySet()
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
                val rScq = com.kruz.app.ui.components.activeEmojiShortcodeQuery(replyDraftField.text)
                if (rScq != null) {
                    com.kruz.app.ui.components.KruzEmojiShortcodeSuggestions(
                        query = rScq,
                        onSelect = { em ->
                            val next = com.kruz.app.ui.components.insertCustomEmojiTokenAtTail(replyDraftField.text, em)
                            replyDraftField = androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(next.length))
                        },
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            }
            }
            replyGifEmojiTab?.let { tab ->
                com.kruz.app.ui.components.KruzGifEmojiSheet(
                    initialTab = tab,
                    allowGif = true,
                    onSelectGif = { gif ->
                        replyImageUri = android.net.Uri.parse(gif.url)
                        replyGifEmojiTab = null
                    },
                    onSelectEmoji = { token ->
                        val next = replyDraftField.text + token
                        replyDraftField = androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(next.length))
                        replyGifEmojiTab = null
                    },
                    onDismiss = { replyGifEmojiTab = null },
                )
            }
            repostSheetReply?.let { targetReply ->
                RepostActionSheet(
                    reposted = targetReply.reposted,
                    onRepost = {
                        onToggleReplyRepost(activePost.id, targetReply.id)
                        repostSheetReply = null
                    },
                    onQuote = {
                        repostSheetReply = null
                        onQuoteReply(activePost, targetReply)
                    },
                    onDismiss = { repostSheetReply = null },
                )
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

    if (openPostId != null) {
        com.kruz.app.ui.components.KruzDeletedPostScreen(
            reason = com.kruz.app.ui.components.PostTombstoneReason.NOT_FOUND,
            onBack = { onOpenPost(null) },
            onGoHome = { onOpenPost(null) },
        )
        return
    }

    val postIdsKey = remember(posts) { posts.map { it.id } }
    val postTopicsMap = remember(posts) {
        posts.associate { post ->
            post.id to com.kruz.app.core.inferPostTopics(post.topic, null, post.body)
        }
    }
    val orderedIds = remember(
        postIdsKey,
        hiddenPostIds,
        mutedHandles,
        subTab,
        campus,
        rankingEpoch,
        rankingSignals.followingHandles,
        marketVolumesByPostId,
    ) {
        val base = posts.filter {
            if (hiddenPostIds.contains(it.id) || mutedHandles.contains(it.handle)) return@filter false
            when (subTab) {
                1 -> it.category == "campus" || it.campus == campus
                2 -> {
                    val hKey = it.handle.removePrefix("@").lowercase()
                    it.category == "following" || rankingSignals.followingHandles.contains(hKey)
                }
                else -> true
            }
        }
        if (subTab != 0) base.map { it.id }
        else {
            val fresh = base.filter { it.timeAgo == "now" }
            val rest = base.filterNot { it.timeAgo == "now" }
            val scores = KruzRustEngine.rankForYouV16Batch(
                rest.map { post ->
                    val authorReplies = post.replies.count { it.handle == post.handle }.toDouble()
                    val ageH = com.kruz.app.core.parseRelativeAgeHours(post.timeAgo)
                    val authorKey = post.handle.removePrefix("@").lowercase()
                    val topics = postTopicsMap[post.id].orEmpty()
                    val (overlap, topicWeight) = com.kruz.app.core.computeTopicAffinityInputs(rankingSignals, topics)
                    val aSig = rankingSignals.authorSignals[authorKey]
                    val affinity = KruzRustEngine.computeAffinityV16(
                        isFollowing = rankingSignals.followingHandles.contains(authorKey),
                        campusMatch = post.campus == campus,
                        interestOverlap = overlap,
                        authorDwellSecs = (aSig?.dwellMs ?: 0L) / 1000.0,
                        authorSkips = (aSig?.skips ?: 0).toDouble(),
                        authorEngagements = (aSig?.engagements ?: 0).toDouble(),
                        topicWeight = topicWeight,
                    )
                    val dwellSecs = when {
                        post.avgDwellMs > 0 -> post.avgDwellMs / 1000.0
                        aSig != null && aSig.views > 0 -> (aSig.dwellMs.toDouble() / aSig.views) / 1000.0
                        else -> 3.0
                    }
                    com.kruz.app.core.ForYouRankInputV16(
                        likes = post.likes.toDouble(),
                        replies = post.replies.size.toDouble(),
                        authorReplies = authorReplies,
                        reposts = post.reposts.toDouble(),
                        quotes = post.quotes.toDouble(),
                        bookmarks = post.bookmarks.toDouble(),
                        views = post.views.toDouble(),
                        dwellSecs = dwellSecs,
                        kzVolume = marketVolumesByPostId[post.id] ?: 0.0,
                        ageHours = ageH,
                        affinity = affinity,
                        negSignals = (aSig?.skips ?: 0) * 0.2,
                        skips = post.skips.toDouble(),
                        isFreshExplore = ageH < 6.0 && post.views < 50,
                    )
                },
            )
            (fresh + KruzRustEngine.applyAuthorDiversity(rest, scores) { it.handle }).map { it.id }
        }
    }
    val filtered = remember(orderedIds, posts) {
        val byId = posts.associateBy { it.id }
        orderedIds.mapNotNull { byId[it] }
    }
    val tabs = listOf("For You", campus, "Following")

    // Thread detail open/close dwell telemetry
    LaunchedEffect(openPostId) {
        val id = openPostId
        if (!id.isNullOrBlank()) {
            val target = posts.find { it.id == id }
            com.kruz.app.core.KruzFeedTelemetry.onDetailOpen(
                id,
                target?.handle.orEmpty(),
                target?.let { postTopicsMap[it.id] ?: com.kruz.app.core.inferPostTopics(it.topic, null, it.body) }.orEmpty(),
            )
        }
    }
    DisposableEffect(openPostId) {
        val id = openPostId
        onDispose {
            if (!id.isNullOrBlank()) {
                com.kruz.app.core.KruzFeedTelemetry.onDetailClose(id)
            }
        }
    }

    // Viewport >=50% visibility + dwell/skip tracker (debounced off main composition, precomputed topics)
    @OptIn(FlowPreview::class)
    LaunchedEffect(feedListState, filtered, postTopicsMap, openPostId) {
        if (openPostId != null) return@LaunchedEffect
        val postById = filtered.associateBy { it.id }
        snapshotFlow {
            val layout = feedListState.layoutInfo
            val vStart = layout.viewportStartOffset
            val vEnd = layout.viewportEndOffset
            buildMap<String, Pair<String, List<String>>> {
                for (info in layout.visibleItemsInfo) {
                    val key = info.key as? String ?: continue
                    val post = postById[key] ?: continue
                    val size = info.size.coerceAtLeast(1)
                    val visStart = maxOf(info.offset, vStart)
                    val visEnd = minOf(info.offset + size, vEnd)
                    if ((visEnd - visStart).toFloat() / size.toFloat() >= 0.5f) {
                        put(key, post.handle to postTopicsMap[key].orEmpty())
                    }
                }
            }
        }
            .debounce(150L)
            .distinctUntilChanged()
            .collect { visMap ->
                com.kruz.app.core.KruzFeedTelemetry.updateVisiblePosts(visMap)
            }
    }
    val refreshScope = rememberCoroutineScope()
    KruzPullToRefreshOverlay(
        topOffsetDp = topContentPadding + 148.dp,
        previewActive = previewPtr,
        onRefresh = {
            refreshScope.launch { com.kruz.app.core.KruzFeedTelemetry.flushNow() }
            onRefreshFeed()
            onToast("Pulse refreshed")
        },
        modifier = Modifier.fillMaxSize().background(p.bgCanvas),
    ) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
        state = feedListState,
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
                items(tabs.size, contentType = { "tab-pill" }) { index ->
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
                            "Live (${spaces.count { it.status == "live" }})",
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

        if (showSpaces) {
            item(key = "spaces-drawer") {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "create-space-tile") {
                        Column(
                            modifier = Modifier
                                .width(176.dp)
                                .height(98.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.brand.copy(alpha = 0.14f))
                                .border(1.dp, p.brand.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                                .clickable { onOpenCreateSpace() }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(p.brand),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(KruzIcons.Broadcast, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Start or schedule", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                                Text("Go live or set a time", color = p.inkMuted, fontSize = 11.sp)
                            }
                        }
                    }
                    val activeSpaces = spaces.filter { it.status == "live" || it.status == "scheduled" }
                    items(activeSpaces, key = { it.id }, contentType = { "space-tile" }) { sp ->
                        val isSched = sp.status == "scheduled"
                        val isHost = !currentUserId.isNullOrBlank() && sp.hostId == currentUserId
                        Column(
                            modifier = Modifier
                                .width(214.dp)
                                .height(98.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, if (isSched) Color(0xFF5D76FF).copy(alpha = 0.35f) else p.brand.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                                .clickable {
                                    if (isSched) {
                                        if (isHost) onStartScheduledSpace(sp) else onToggleSpaceReminder(sp)
                                    } else {
                                        onJoinSpace(sp)
                                    }
                                }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(6.dp).clip(CircleShape).background(if (isSched) Color(0xFF7B93FF) else p.brand))
                                Text(
                                    if (isSched) "SCHEDULED · ${sp.remindersCount} going" else "${sp.campus} · ${sp.listeners} live",
                                    color = if (isSched) Color(0xFFB5C4FF) else p.inkMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                            Text(sp.title, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                KruzAvatar(sp.avatarOneInitials.ifBlank { "H" }, sp.avatarOneColor, sp.avatarOneRes, avatarUrl = sp.hostAvatarUrl, size = 20.dp, isSquare = sp.hostIsSquare)
                                Text(
                                    sp.hostName.ifBlank { sp.topic },
                                    color = p.inkMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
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

        if (subTab != 1 && repostedComments.isNotEmpty()) {
            items(repostedComments.take(6), key = { "rcfeed-${it.repostKey}" }, contentType = { "reposted_comment" }) { rc ->
                com.kruz.app.ui.components.KruzRepostedCommentCard(
                    item = rc,
                    isSelfReposter = currentUserHandle.isNotBlank() && rc.reposterHandle.equals(currentUserHandle, ignoreCase = true),
                    onOpenTarget = onOpenRepostedComment,
                    onOpenProfile = onOpenProfile,
                )
            }
        }

        items(
            filtered,
            key = { it.id },
            contentType = { post ->
                when {
                    post.threadChildren.isNotEmpty() -> "post_thread"
                    post.space != null -> "post_space"
                    post.effectiveMedia.isNotEmpty() -> "post_media"
                    else -> "post_text"
                }
            },
        ) { post ->
            val menuActions = remember(
                post.id,
                post.handle,
                currentUserHandle,
                pinnedPostId,
                post.bookmarked,
                following,
                globalFollowed,
                replyPermMap[post.id],
            ) {
                postMenuActions(post)
            }
            KruzPulsePostCard(
                post = post,
                currentUserHandle = currentUserHandle,
                selfAvatarRes = userAvatarRes,
                menuActions = menuActions,
                viewCountOverride = liveViewCounts[post.id],
                onOpenPost = { onOpenPost(it) },
                onOpenQuotedPost = onOpenQuotedPost,
                onOpenProfile = onOpenProfile,
                onSearchHashtag = onSearchHashtag,
                onOpenCommunity = onOpenCommunity,
                onToggleLike = onToggleLike,
                onOpenRepostMenu = onOpenRepostMenu,
                onToggleBookmark = onToggleBookmark,
                onOpenPostMarket = onOpenPostMarket,
                onOpenShareSheet = onOpenShareSheet,
                onOpenPostAnalytics = onOpenPostAnalytics,
                onVotePoll = onVotePoll,
                currentUserId = currentUserId,
                activeSpaceId = activeSpaceId,
                onJoinSpace = onJoinSpace,
                onStartScheduledSpace = onStartScheduledSpace,
                onToggleSpaceReminder = onToggleSpaceReminder,
            )
        }
    }
    }
    }
}

@Composable
private fun AncestorRow(
    name: String,
    handle: String,
    initials: String,
    accentHex: Long,
    @DrawableRes avatarRes: Int?,
    avatarUrl: String? = null,
    isSelfAvatar: Boolean = false,
    isSquare: Boolean,
    verified: Boolean,
    isGov: Boolean = false,
    affiliatedOrg: String? = null,
    affiliatedOrgAvatarUrl: String? = null,
    timeAgo: String,
    body: String,
    @DrawableRes imageRes: Int?,
    mediaItems: List<com.kruz.app.model.PostMediaItem> = emptyList(),
    linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    poll: com.kruz.app.model.PollData? = null,
    space: com.kruz.app.model.SpaceItem? = null,
    quotedPost: com.kruz.app.model.QuotedPostSnapshot? = null,
    postId: String = "",
    currentUserId: String = "",
    activeSpaceId: String? = null,
    likes: Int,
    liked: Boolean,
    reposts: Int,
    reposted: Boolean,
    replyCount: Int,
    onClick: () -> Unit,
    onLike: () -> Unit,
    onRepost: () -> Unit,
    onReply: () -> Unit,
    onVotePoll: ((String) -> Unit)? = null,
    onOpenQuotedPost: ((com.kruz.app.model.QuotedPostSnapshot) -> Unit)? = null,
    onJoinSpace: ((com.kruz.app.model.SpaceItem) -> Unit)? = null,
    onStartScheduledSpace: ((com.kruz.app.model.SpaceItem) -> Unit)? = null,
    onToggleSpaceReminder: ((com.kruz.app.model.SpaceItem) -> Unit)? = null,
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
) {
    val p = LocalKruzPalette.current
    val effectiveMedia = mediaItems.ifEmpty { imageRes?.let { listOf(com.kruz.app.model.PostMediaItem(it)) } ?: emptyList() }
    val displayBody = if (linkPreview != null && quotedPost == null) {
        com.kruz.app.ui.components.kruzStripPreviewUrl(body, linkPreview)
    } else body
    val railColor = p.borderStrong
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .drawBehind {
                val railX = 16.dp.toPx() + 20.dp.toPx()
                val startY = 12.dp.toPx() + 44.dp.toPx()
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
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.width(40.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            KruzAvatar(
                initials = initials,
                colorHex = accentHex,
                drawableRes = avatarRes,
                avatarUrl = avatarUrl,
                isSelfAvatar = isSelfAvatar,
                size = 38.dp,
                isSquare = isSquare,
            )
        }
        Column(
            modifier = Modifier.weight(1f).padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                if (verified || isGov) VerifiedBadge(size = 13.dp, isOrg = isSquare, isGov = isGov)
                if (!affiliatedOrg.isNullOrBlank()) {
                    KruzAffiliateBadge(orgName = affiliatedOrg, avatarUrl = affiliatedOrgAvatarUrl, size = 14.dp)
                }
                Text("@$handle · $timeAgo", color = p.inkMuted, fontSize = 12.5.sp)
            }
            if (displayBody.isNotBlank()) {
                KruzRichText(
                    text = displayBody,
                    color = p.inkPrimary,
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    onMentionClick = onOpenProfile,
                    onHashtagClick = { onSearchHashtag("#$it") },
                    onCommunityClick = onOpenCommunity,
                )
            }
            if (linkPreview != null && quotedPost == null) {
                com.kruz.app.ui.components.KruzLinkPreviewCard(preview = linkPreview, compact = true)
            }
            if (effectiveMedia.isNotEmpty()) {
                KruzMediaGrid(
                    media = effectiveMedia,
                    maxHeightDp = 220.dp,
                    postId = postId,
                    authorName = name,
                    authorHandle = handle,
                    authorAvatarUrl = avatarUrl,
                    authorIsSquare = isSquare,
                    authorVerified = verified,
                    authorIsOrg = isSquare,
                    authorIsGov = isGov,
                    authorAffiliatedOrg = affiliatedOrg,
                    authorAffiliatedOrgAvatarUrl = affiliatedOrgAvatarUrl,
                    caption = body,
                    likes = likes,
                    reposts = reposts,
                    replies = replyCount,
                    liked = liked,
                    reposted = reposted,
                )
            } else if (poll != null) {
                KruzPollCard(poll) { optId -> onVotePoll?.invoke(optId) }
            }
            if (space != null && onJoinSpace != null) {
                com.kruz.app.ui.components.KruzEmbeddedSpaceCard(
                    space = space,
                    currentUserId = currentUserId,
                    activeSpaceId = activeSpaceId,
                    onJoin = onJoinSpace,
                    onStartScheduled = onStartScheduledSpace ?: {},
                    onToggleReminder = onToggleSpaceReminder ?: {},
                    onOpenHost = onOpenProfile,
                )
            }
            if (quotedPost != null) {
                EmbeddedQuoteCard(quotedPost, compactMedia = effectiveMedia.isNotEmpty()) { q -> onOpenQuotedPost?.invoke(q) }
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
private fun ExpandableReplyBranch(
    reply: PulseReplyItem,
    depth: Int,
    connectDownToSibling: Boolean,
    rootAuthorHandle: String,
    parentId: String?,
    expandedReplyIds: Set<String>,
    onToggleExpand: (String) -> Unit,
    onFocus: (PulseReplyItem) -> Unit,
    onReply: (PulseReplyItem) -> Unit,
    onLike: (PulseReplyItem) -> Unit,
    onRepost: (PulseReplyItem) -> Unit,
    onQuote: ((PulseReplyItem) -> Unit)? = null,
    onBookmark: (PulseReplyItem) -> Unit,
    onShare: (PulseReplyItem) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    menuActionsFor: (PulseReplyItem, String?) -> List<KruzMenuAction>,
) {
    val p = LocalKruzPalette.current
    val hasChildren = reply.replies.isNotEmpty()
    val totalNested = if (hasChildren) countReplies(reply.replies) else 0
    val canInlineExpand = hasChildren && depth < 4
    val isExpanded = canInlineExpand && expandedReplyIds.contains(reply.id)
    val drawConnectDown = isExpanded || connectDownToSibling

    ReplyRow(
        reply = reply,
        rootAuthorHandle = rootAuthorHandle,
        connectDown = drawConnectDown,
        nestedReplyCount = if (canInlineExpand) totalNested else 0,
        repliesExpanded = isExpanded,
        onToggleExpandReplies = if (canInlineExpand) ({ onToggleExpand(reply.id) }) else null,
        onFocus = onFocus,
        onReply = onReply,
        onLike = onLike,
        onRepost = onRepost,
        onQuote = onQuote,
        onBookmark = onBookmark,
        onShare = onShare,
        onOpenProfile = onOpenProfile,
        onSearchHashtag = onSearchHashtag,
        onOpenCommunity = onOpenCommunity,
        menuActions = menuActionsFor(reply, parentId),
    )

    if (hasChildren && depth >= 4) {
        Text(
            "View $totalNested more ${if (totalNested == 1) "reply" else "replies"}",
            color = p.brand,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .padding(start = 50.dp, bottom = 4.dp)
                .clickable { onFocus(reply) },
        )
    }

    if (canInlineExpand) {
        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (depth >= 1) 24.dp else 0.dp),
            ) {
                reply.replies.forEachIndexed { idx, child ->
                    ExpandableReplyBranch(
                        reply = child,
                        depth = depth + 1,
                        connectDownToSibling = idx < reply.replies.lastIndex,
                        rootAuthorHandle = rootAuthorHandle,
                        parentId = reply.id,
                        expandedReplyIds = expandedReplyIds,
                        onToggleExpand = onToggleExpand,
                        onFocus = onFocus,
                        onReply = onReply,
                        onLike = onLike,
                        onRepost = onRepost,
                        onQuote = onQuote,
                        onBookmark = onBookmark,
                        onShare = onShare,
                        onOpenProfile = onOpenProfile,
                        onSearchHashtag = onSearchHashtag,
                        onOpenCommunity = onOpenCommunity,
                        menuActionsFor = menuActionsFor,
                    )
                }
                if (reply.replies.size >= 4) {
                    Row(
                        modifier = Modifier
                            .padding(start = 50.dp, top = 2.dp, bottom = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onToggleExpand(reply.id) }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(Modifier.width(18.dp).height(1.5.dp).background(p.borderStrong, CircleShape))
                        Text("Hide replies", color = p.inkMuted, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        Icon(
                            KruzIcons.CaretDownBold,
                            contentDescription = "Collapse replies",
                            tint = p.inkMuted,
                            modifier = Modifier.size(11.dp).rotate(180f),
                        )
                    }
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
    nestedReplyCount: Int = 0,
    repliesExpanded: Boolean = false,
    onToggleExpandReplies: (() -> Unit)? = null,
    onFocus: (PulseReplyItem) -> Unit,
    onReply: (PulseReplyItem) -> Unit,
    onLike: (PulseReplyItem) -> Unit,
    onRepost: (PulseReplyItem) -> Unit,
    onQuote: ((PulseReplyItem) -> Unit)? = null,
    onBookmark: (PulseReplyItem) -> Unit,
    onShare: (PulseReplyItem) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    menuActions: List<KruzMenuAction> = emptyList(),
) {
    val p = LocalKruzPalette.current
    val isRootAuthor = reply.handle == rootAuthorHandle
    val replyRailColor = p.borderStrong
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onFocus(reply) }
            .drawBehind {
                if (connectDown) {
                    val railX = 19.dp.toPx()
                    val startY = 40.dp.toPx()
                    val endY = size.height - 4.dp.toPx()
                    if (endY > startY) {
                        drawLine(
                            color = replyRailColor,
                            start = Offset(railX, startY),
                            end = Offset(railX, endY),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .width(38.dp)
                .then(
                    if (connectDown && repliesExpanded && onToggleExpandReplies != null) {
                        Modifier.clickable(onClick = onToggleExpandReplies)
                    } else Modifier,
                ),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (reply.anonymousMask) {
                Box(
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(Color(0xFF2C2C32)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.EyeSlashFill, contentDescription = "Anonymous", tint = Color(0xFFA1A1AA), modifier = Modifier.size(17.dp))
                }
            } else {
                KruzAvatar(reply.initials, reply.accentHex, reply.avatarRes, avatarUrl = reply.avatarUrl, size = 36.dp, isSquare = reply.isSquareAvatar)
            }
        }
        Column(
            modifier = Modifier.weight(1f).padding(bottom = if (connectDown) 14.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.weight(1f)) {
                    Text(if (reply.anonymousMask) "Anonymous" else reply.authorName, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    if (!reply.anonymousMask && reply.verified) VerifiedBadge(size = 13.dp, isOrg = reply.isSquareAvatar, isGov = reply.isGov)
                    if (!reply.anonymousMask && !reply.affiliatedOrg.isNullOrBlank()) {
                        KruzAffiliateBadge(orgName = reply.affiliatedOrg, avatarUrl = reply.affiliatedOrgAvatarUrl, size = 13.dp)
                    }
                    if (!reply.anonymousMask && isRootAuthor) {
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
                    Text(
                        if (reply.anonymousMask) "· ${reply.timeAgo}" else "@${reply.handle} · ${reply.timeAgo}",
                        color = p.inkMuted,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                KruzMoreMenu(items = menuActions, iconSize = 18.dp)
            }
            val replyDisplayBody = if (reply.linkPreview != null) {
                com.kruz.app.ui.components.kruzStripPreviewUrl(reply.body, reply.linkPreview)
            } else reply.body
            if (replyDisplayBody.isNotBlank()) {
                KruzRichText(
                    text = replyDisplayBody,
                    color = p.inkPrimary,
                    fontSize = 14.5.sp,
                    lineHeight = 20.5.sp,
                    onMentionClick = onOpenProfile,
                    onHashtagClick = { onSearchHashtag("#$it") },
                    onCommunityClick = onOpenCommunity,
                )
            }
            if (reply.linkPreview != null) {
                com.kruz.app.ui.components.KruzLinkPreviewCard(
                    preview = reply.linkPreview,
                    compact = true,
                )
            }
            val replyMedia = if (reply.mediaItems.isNotEmpty()) reply.mediaItems else reply.imageRes?.let { listOf(com.kruz.app.model.PostMediaItem(it)) } ?: emptyList()
            if (replyMedia.isNotEmpty()) {
                KruzMediaGrid(
                    media = replyMedia,
                    modifier = Modifier.padding(top = 4.dp),
                    maxHeightDp = 180.dp,
                    authorName = reply.authorName,
                    authorHandle = reply.handle,
                    authorAvatarUrl = reply.avatarUrl,
                    authorIsSquare = reply.isSquareAvatar,
                    authorVerified = reply.verified,
                    authorIsOrg = reply.isSquareAvatar,
                    authorIsGov = reply.isGov,
                    authorAffiliatedOrg = reply.affiliatedOrg,
                    authorAffiliatedOrgAvatarUrl = reply.affiliatedOrgAvatarUrl,
                    caption = reply.body,
                    likes = reply.likes,
                    reposts = reply.reposts + reply.quotes,
                    replies = countReplies(reply.replies),
                    liked = reply.liked,
                    reposted = reply.reposted,
                    bookmarked = reply.bookmarked,
                )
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
                        Icon(if (reply.reposted) KruzIcons.RepeatBold else KruzIcons.Repeat, contentDescription = "Repost or quote", tint = if (reply.reposted) p.emerald else p.inkSecondary, modifier = Modifier.size(16.dp))
                        val repTot = reply.reposts + reply.quotes
                        if (repTot > 0) Text("$repTot", color = if (reply.reposted) p.emerald else p.inkSecondary, fontSize = 12.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (reply.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                        contentDescription = "Bookmark",
                        tint = if (reply.bookmarked) p.brand else p.inkSecondary,
                        modifier = Modifier.size(15.5.dp).clickable { onBookmark(reply) },
                    )
                    Icon(
                        KruzIcons.Export,
                        contentDescription = "Share reply",
                        tint = p.inkSecondary,
                        modifier = Modifier.size(15.5.dp).clickable { onShare(reply) },
                    )
                }
            }
            if (nestedReplyCount > 0 && onToggleExpandReplies != null) {
                Row(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onToggleExpandReplies)
                        .padding(vertical = 4.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.width(18.dp).height(1.5.dp).background(p.borderStrong, CircleShape))
                    Text(
                        if (repliesExpanded) "Hide replies" else if (nestedReplyCount == 1) "View 1 reply" else "View $nestedReplyCount replies",
                        color = if (repliesExpanded) p.inkMuted else p.inkSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        KruzIcons.CaretDownBold,
                        contentDescription = if (repliesExpanded) "Collapse replies" else "Expand replies",
                        tint = if (repliesExpanded) p.inkMuted else p.inkSecondary,
                        modifier = Modifier.size(11.dp).rotate(if (repliesExpanded) 180f else 0f),
                    )
                }
            }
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
