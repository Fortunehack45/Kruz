package com.kruz.app.ui.screens

import android.net.Uri
import com.kruz.app.util.KruzHandleValidator
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kruz.app.ui.components.LocalKruzBlurEnabled
import com.kruz.app.ui.components.LocalKruzHazeState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.kruz.app.R
import com.kruz.app.core.KruzRustEngine
import com.kruz.app.data.KruzFastCache
import com.kruz.app.data.KruzSupabaseClient
import com.kruz.app.model.CommunityItem
import com.kruz.app.model.CreatorPublicMonetization
import com.kruz.app.model.CreatorSubPlanModel
import com.kruz.app.model.PostMarketAssetItem
import com.kruz.app.model.PulsePostItem
import com.kruz.app.model.ReelCardItem
import com.kruz.app.model.SquadThreadItem
import com.kruz.app.model.SubscriptionTier
import com.kruz.app.ui.components.CampusPickerSheet
import com.kruz.app.ui.components.KruzAccountModerationState
import com.kruz.app.ui.components.KruzAffiliateBadge
import com.kruz.app.ui.components.KruzRestrictedOwnerBanner
import com.kruz.app.ui.components.KruzRestrictedProfileGate
import com.kruz.app.ui.components.KruzRulesSheet
import com.kruz.app.ui.components.KruzSuspendedProfileBody
import com.kruz.app.ui.components.KruzAvatar
import com.kruz.app.ui.components.KruzCenteredFeedContainer
import com.kruz.app.ui.components.KruzCropAspect
import com.kruz.app.ui.components.KruzIcons
import com.kruz.app.ui.components.KruzImageCropperOverlay
import com.kruz.app.ui.components.LocalKruzLayoutInfo
import com.kruz.app.ui.components.LocalUserAvatarBitmap
import com.kruz.app.ui.components.LocalUserBannerBitmap
import com.kruz.app.ui.components.KruzMarketPill
import com.kruz.app.ui.components.KruzMediaGrid
import com.kruz.app.ui.components.LocalOpenInAppBrowser
import com.kruz.app.ui.components.KruzMenuAction
import com.kruz.app.ui.components.KruzMoreMenu
import com.kruz.app.ui.components.KruzPullToRefreshOverlay
import com.kruz.app.ui.components.KruzPulsePostCard
import com.kruz.app.ui.components.KruzRichText
import com.kruz.app.ui.components.KruzSquadPostCard
import com.kruz.app.ui.components.KzCoinMark
import com.kruz.app.ui.components.MediaFrame
import com.kruz.app.ui.components.VerifiedAccountSheet
import com.kruz.app.ui.components.VerifiedBadge
import com.kruz.app.ui.components.kruzImeNavPadding
import com.kruz.app.ui.theme.DesignTokens
import com.kruz.app.ui.theme.LocalKruzPalette
import java.util.Locale

private object KruzProfileVisitClientCache {
    val lastRecordedMs = java.util.concurrent.ConcurrentHashMap<String, Long>()
}

private val LEVEL_OPTIONS = listOf("100L", "200L", "300L", "400L", "500L")

/** Kruz Breathe Profile Screen + Full-Screen X-Style Edit Profile Page (exact Phosphor icons). */
@Composable
fun ProfileScreen(
    campus: String,
    posts: List<PulsePostItem>,
    savedPosts: List<PulsePostItem> = emptyList(),
    userName: String = "",
    handle: String = "",
    currentUserHandle: String = "",
    isSelf: Boolean = true,
    userBio: String = "",
    userDept: String = "",
    userLevel: String = "",
    userLocation: String = "",
    userWebsite: String = "",
    @DrawableRes userBannerRes: Int? = null,
    userBannerUrl: String? = null,
    @DrawableRes userAvatarRes: Int? = null,
    userAvatarUrl: String? = null,
    joinedDate: String = "",
    verifiedSince: String = "",
    followingCount: Int = 0,
    followersCount: Int = 0,
    karmaCount: Int = 0,
    isSquareAvatar: Boolean = false,
    onPickAvatarUri: (Uri) -> Unit = {},
    onPickAvatarCropped: (ImageBitmap, ByteArray) -> Unit = { _, _ -> },
    onPickBannerCropped: (ImageBitmap, ByteArray) -> Unit = { _, _ -> },
    allPosts: List<PulsePostItem> = emptyList(),
    squads: List<SquadThreadItem> = emptyList(),
    communities: List<CommunityItem> = emptyList(),
    reels: List<ReelCardItem> = emptyList(),
    repostedReelNotes: Map<String, String> = emptyMap(),
    marketAssets: List<PostMarketAssetItem> = emptyList(),
    kzBalance: Double = 0.0,
    pinnedPostId: String? = null,
    subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    affiliatedOrg: String? = null,
    affiliatedOrgAvatarUrl: String? = null,
    initialTab: Int = 0,
    initialEditOpen: Boolean = false,
    isLoading: Boolean = false,
    onOpenSquad: (String) -> Unit = {},
    onOpenReels: () -> Unit = {},
    onOpenReel: (String) -> Unit = {},
    onOpenProfile: (String) -> Unit = {},
    onSearchHashtag: (String) -> Unit = {},
    onOpenCommunity: (String) -> Unit = {},
    onFollowChanged: (following: Boolean, targetFollowersCount: Int, selfFollowingCount: Int) -> Unit = { _, _, _ -> },
    initialVerifiedSheetOpen: Boolean = false,
    initialAboutOpen: Boolean = false,
    initialConnectionsTab: String? = null,
    onOpenPremium: () -> Unit = {},
    onOpenAchievements: (String, String?) -> Unit = { _, _ -> },
    onOpenMarketAsset: (String) -> Unit = {},
    bottomNavBar: (@Composable () -> Unit)? = null,
    onUpdateProfile: (String, String, String, String, String, String, String, Int?, Int?, Boolean) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdateHandle: (String) -> Unit = {},
    onOpenPost: (String) -> Unit = {},
    onOpenQuotedPost: (com.kruz.app.model.QuotedPostSnapshot) -> Unit = { q -> onOpenPost(q.parentPostId?.takeIf { it.isNotBlank() } ?: q.id) },
    onOpenCommentTarget: (postId: String, commentId: String, postKind: String, communitySlug: String?) -> Unit = { postId, _, _, _ -> onOpenPost(postId) },
    onToggleLike: (String) -> Unit = {},
    onToggleRepost: (String) -> Unit = {},
    onToggleBookmark: (String) -> Unit = {},
    onTogglePinPost: (String) -> Unit = {},
    onDeletePost: (String) -> Unit = {},
    onVotePoll: (String, String) -> Unit = { _, _ -> },
    onOpenPostMarket: (PulsePostItem) -> Unit = {},
    onOpenRepostMenu: (PulsePostItem) -> Unit = {},
    onOpenShareSheet: (PulsePostItem) -> Unit = {},
    onOpenPostAnalytics: ((String) -> Unit)? = null,
    onVoteSquad: (String, Int) -> Unit = { _, _ -> },
    onToggleJoinSquad: (String) -> Unit = {},
    onToggleBookmarkSquad: (String) -> Unit = {},
    onDeleteSquad: (String) -> Unit = {},
    onOpenSquadMarket: (SquadThreadItem) -> Unit = {},
    onOpenSquadRepostMenu: (SquadThreadItem) -> Unit = {},
    onOpenSquadShareSheet: (SquadThreadItem) -> Unit = {},
    onUncrosspostSquad: (SquadThreadItem) -> Unit = {},
    onMessageUser: () -> Unit = {},
    onOpenMonetization: () -> Unit = {},
    onOpenTip: (creatorId: String, handle: String) -> Unit = { _, _ -> },
    onOpenSubscribe: (creatorId: String, handle: String, plan: CreatorSubPlanModel) -> Unit = { _, _, _ -> },
    ownerModeration: KruzAccountModerationState? = null,
    onOpenAppeal: () -> Unit = {},
    onJoinLiveSpace: (spaceId: String, title: String, topic: String, campus: String, listenersCount: Int) -> Unit = { _, _, _, _, _ -> },
    onToast: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val profileScope = rememberCoroutineScope()
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var editOpen by remember(initialEditOpen) { mutableStateOf(initialEditOpen && isSelf) }
    var showVerifiedSheet by remember(initialVerifiedSheetOpen) { mutableStateOf(initialVerifiedSheetOpen) }
    var showAboutAccount by remember(initialAboutOpen) { mutableStateOf(initialAboutOpen) }
    var showPostNotifSheet by remember { mutableStateOf(false) }
    var showProfileShareCard by remember { mutableStateOf(false) }
    var connectionsTab by remember(handle, initialConnectionsTab) { mutableStateOf(initialConnectionsTab) }
    val globalFollowed by KruzFastCache.followingHandlesFlow.collectAsState()
    var followedHandles by remember { mutableStateOf(globalFollowed) }
    var isFollowing by remember(handle) {
        mutableStateOf(
            if (isSelf || handle.isBlank()) false
            else KruzFastCache.isFollowing(handle) || (KruzFastCache.getRelationship(handle)?.optBoolean("following", false) == true),
        )
    }
    LaunchedEffect(globalFollowed, handle, isSelf) {
        followedHandles = globalFollowed
        if (!isSelf && handle.isNotBlank()) {
            val norm = handle.trim().removePrefix("@").lowercase()
            isFollowing = globalFollowed.contains(norm)
        }
    }
    var followsMe by remember(handle) { mutableStateOf(false) }
    var followBusy by remember(handle) { mutableStateOf(false) }
    var notifMode by remember(handle) { mutableStateOf("off") } // all_posts | all_posts_and_replies | live_only | off
    var remoteReplies by remember(handle) { mutableStateOf<List<com.kruz.app.model.ProfileReplyThreadItem>>(emptyList()) }
    var repliesLoading by remember(handle) { mutableStateOf(false) }
    LaunchedEffect(handle) {
        if (handle.isNotBlank()) {
            repliesLoading = true
            remoteReplies = KruzSupabaseClient.listProfileReplies(handle, 40)
            repliesLoading = false
        }
    }
    val localFallbackReplies = remember(allPosts, handle, remoteReplies) {
        val seenIds = remoteReplies.map { it.replyId }.toSet()
        allPosts.flatMap { post ->
            post.replies
                .filter { it.handle.equals(handle, ignoreCase = true) && it.id !in seenIds }
                .map { post to it }
        }
    }
    var showRulesSheet by remember(handle) { mutableStateOf(false) }
    var revealedRestricted by remember(handle) { mutableStateOf(false) }
    var relObj by remember(handle, isSelf) {
        mutableStateOf(if (!isSelf && handle.isNotBlank()) KruzFastCache.getRelationship(handle) else null)
    }
    var creatorMon by remember(handle) {
        mutableStateOf(
            if (!isSelf && handle.isNotBlank()) {
                KruzFastCache.getMonetization(handle)?.let { obj ->
                    val planObj = obj.optJSONObject("subscription_plan")
                    val parsedPlan = if (planObj != null) {
                        val perksArr = planObj.optJSONArray("perks")
                        val perks = buildList {
                            if (perksArr != null) for (i in 0 until perksArr.length()) add(perksArr.optString(i))
                        }
                        CreatorSubPlanModel(
                            enabled = planObj.optBoolean("enabled", false),
                            title = planObj.optString("title", "Supporter Tier"),
                            description = planObj.optString("description"),
                            monthlyPriceKobo = planObj.optLong("monthly_price_kobo", 150_000L),
                            perks = perks,
                            subscribersCount = planObj.optInt("subscribers_count", 0),
                        )
                    } else null
                    CreatorPublicMonetization(
                        creatorId = obj.optString("creator_id"),
                        handle = obj.optString("handle", handle),
                        tipsEnabled = obj.optBoolean("tips_enabled", false),
                        subscriptionPlan = parsedPlan,
                        isSubscribed = obj.optBoolean("is_subscribed", false),
                    )
                }
            } else null,
        )
    }

    // Live-hydrated fields for viewing other users (never leak self data)
    var remoteProf by remember(handle, isSelf) {
        mutableStateOf(if (!isSelf && handle.isNotBlank()) KruzFastCache.getProfile(handle) else null)
    }
    var remoteLoading by remember(handle, isSelf) {
        mutableStateOf(!isSelf && KruzSupabaseClient.isSignedIn && handle.isNotBlank() && remoteProf == null)
    }
    var liveFollowersCount by remember(handle, followersCount) {
        mutableIntStateOf(relObj?.optInt("followers_count", followersCount) ?: followersCount)
    }
    var liveFollowingCount by remember(handle, followingCount) {
        mutableIntStateOf(relObj?.optInt("following_count", followingCount) ?: followingCount)
    }
    var liveConnections by remember(handle, connectionsTab) { mutableStateOf<List<ProfileConnectionEntry>>(emptyList()) }
    var connectionsLoading by remember(handle, connectionsTab) { mutableStateOf(false) }
    var profileRepostedComments by remember(handle) { mutableStateOf<List<com.kruz.app.model.RepostedCommentItem>>(emptyList()) }
    var profileRepostedReels by remember(handle) { mutableStateOf<List<Pair<ReelCardItem, String>>>(emptyList()) }
    var liveSpaceObj by remember(handle, isSelf) { mutableStateOf<org.json.JSONObject?>(null) }
    var profileHighlights by remember(handle, isSelf) { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }

    val targetProfileId = remember(isSelf, remoteProf) {
        if (isSelf) KruzSupabaseClient.currentUserId
        else KruzSupabaseClient.optClean(remoteProf, "id")
    }

    LaunchedEffect(targetProfileId, isSelf) {
        val uid = targetProfileId?.takeIf { it.isNotBlank() && it.length == 36 } ?: return@LaunchedEffect
        if (!KruzSupabaseClient.isSignedIn) return@LaunchedEffect
        launch {
            liveSpaceObj = runCatching { KruzSupabaseClient.getUserActiveSpace(uid) }.getOrNull()
        }
        launch {
            val arr = runCatching { KruzSupabaseClient.listProfileHighlights(uid) }.getOrNull()
            if (arr != null) {
                profileHighlights = buildList {
                    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { add(it) }
                }
            }
        }
    }

    LaunchedEffect(handle, isSelf) {
        if (!KruzSupabaseClient.isSignedIn || handle.isBlank()) {
            remoteLoading = false
            return@LaunchedEffect
        }
        val cachedRel = KruzFastCache.getRelationship(handle)
        if (cachedRel != null) {
            isFollowing = cachedRel.optBoolean("following", false)
            followsMe = cachedRel.optBoolean("follows_me", false)
            notifMode = KruzSupabaseClient.optClean(cachedRel, "notif_mode") ?: "off"
            if (cachedRel.has("followers_count")) liveFollowersCount = cachedRel.optInt("followers_count", liveFollowersCount)
            if (cachedRel.has("following_count")) liveFollowingCount = cachedRel.optInt("following_count", liveFollowingCount)
        }
        coroutineScope {
            // Fetch relationship independently so slow/failing secondary calls NEVER block Follow/Following UI!
            launch {
                runCatching { KruzSupabaseClient.getProfileRelationship(handle).getOrNull() }.getOrNull()?.let { rel ->
                    relObj = rel
                    isFollowing = rel.optBoolean("following", false)
                    followsMe = rel.optBoolean("follows_me", false)
                    notifMode = KruzSupabaseClient.optClean(rel, "notif_mode") ?: "off"
                    if (rel.has("followers_count")) liveFollowersCount = rel.optInt("followers_count", liveFollowersCount)
                    if (rel.has("following_count")) liveFollowingCount = rel.optInt("following_count", liveFollowingCount)
                }
            }
            val dProf = if (!isSelf) async { runCatching { KruzSupabaseClient.fetchProfileByHandle(handle) }.getOrNull() } else null
            val dMon = if (!isSelf) async { runCatching { KruzSupabaseClient.getCreatorMonetizationPublic(handle).getOrNull() }.getOrNull() } else null
            val dRepComments = async { runCatching { KruzSupabaseClient.listProfileRepostedComments(handle, 40) }.getOrNull() }
            val dRepReels = async { runCatching { KruzSupabaseClient.listProfileRepostedReels(handle, 40) }.getOrNull() }

            dRepComments.await()?.let { arr ->
                profileRepostedComments = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val cid = o.optString("id")
                        val pid = o.optString("post_id")
                        if (cid.isBlank() || pid.isBlank()) continue
                        val tierRaw = KruzSupabaseClient.optClean(o, "account_tier")
                        val tier = SubscriptionTier.values().firstOrNull { it.name.equals(tierRaw, ignoreCase = true) } ?: SubscriptionTier.FREE
                        val isAnon = o.optBoolean("anonymous_mask", false)
                        val rHandle = KruzSupabaseClient.optClean(o, "reposter_handle") ?: handle
                        val repAt = KruzSupabaseClient.optClean(o, "reposted_at").orEmpty()
                        add(
                            com.kruz.app.model.RepostedCommentItem(
                                id = cid,
                                repostKey = "$rHandle:$cid:$repAt",
                                reposterHandle = rHandle,
                                reposterName = KruzSupabaseClient.optClean(o, "reposter_name") ?: rHandle,
                                repostedAt = repAt,
                                parentPostId = pid,
                                parentPostKind = KruzSupabaseClient.optClean(o, "post_kind") ?: "pulse",
                                parentCommunitySlug = KruzSupabaseClient.optClean(o, "community_slug"),
                                parentPostSnippet = KruzSupabaseClient.optClean(o, "post_body").orEmpty(),
                                parentPostAuthorHandle = KruzSupabaseClient.optClean(o, "post_author_handle").orEmpty(),
                                authorName = if (isAnon) "Anonymous" else (KruzSupabaseClient.optClean(o, "display_name") ?: KruzSupabaseClient.optClean(o, "handle") ?: "Member"),
                                handle = if (isAnon) "anonymous" else (KruzSupabaseClient.optClean(o, "handle") ?: ""),
                                avatarUrl = if (isAnon) null else KruzSupabaseClient.optClean(o, "avatar_url"),
                                isSquareAvatar = !isAnon && tier.isOrg && KruzSupabaseClient.optClean(o, "avatar_shape") == "square",
                                verified = !isAnon && tier != SubscriptionTier.FREE,
                                isOrg = !isAnon && tier.isOrg,
                                isGov = !isAnon && tier.isGov,
                                affiliatedOrg = if (isAnon) null else KruzSupabaseClient.optClean(o, "affiliated_org"),
                                affiliatedOrgAvatarUrl = if (isAnon) null else KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                                body = KruzSupabaseClient.optClean(o, "body").orEmpty(),
                                mediaUrl = KruzSupabaseClient.optClean(o, "media_url"),
                                timeAgo = "",
                                likes = o.optInt("likes_count", 0),
                                reposts = o.optInt("reposts_count", 0),
                                quotes = o.optInt("quotes_count", 0),
                                liked = o.optBoolean("viewer_liked", false),
                                reposted = o.optBoolean("viewer_reposted", false),
                                bookmarked = o.optBoolean("viewer_bookmarked", false),
                            ),
                        )
                    }
                }
            }

            dRepReels.await()?.let { arr ->
                profileRepostedReels = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val pid = o.optString("post_id")
                        if (pid.isBlank()) continue
                        val aHandle = KruzSupabaseClient.optClean(o, "author_handle") ?: "creator"
                        val aName = KruzSupabaseClient.optClean(o, "author_name") ?: aHandle
                        val tierRaw = KruzSupabaseClient.optClean(o, "author_tier")
                        val tier = SubscriptionTier.values().firstOrNull { it.name.equals(tierRaw, ignoreCase = true) } ?: SubscriptionTier.FREE
                        val mediaArr = o.optJSONArray("media_json")
                        var videoUrl: String? = null
                        var thumbUrl: String? = null
                        if (mediaArr != null) {
                            for (mi in 0 until mediaArr.length()) {
                                val mo = mediaArr.optJSONObject(mi) ?: continue
                                val u = KruzSupabaseClient.optClean(mo, "url")
                                val th = KruzSupabaseClient.optClean(mo, "thumbnail_url")
                                    ?: KruzSupabaseClient.optClean(mo, "poster_url")
                                    ?: KruzSupabaseClient.optClean(mo, "cover_url")
                                val isVid = mo.optString("type") == "video" || (u != null && Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u))
                                if (isVid && videoUrl == null) videoUrl = u
                                if (!th.isNullOrBlank() && thumbUrl == null) thumbUrl = th
                                if (thumbUrl == null && u != null) thumbUrl = u
                            }
                        }
                        val note = KruzSupabaseClient.optClean(o, "repost_note").orEmpty()
                        add(
                            ReelCardItem(
                                id = pid,
                                creatorName = aName,
                                creatorHandle = aHandle,
                                creatorInitials = aName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                                creatorColor = 0xFF2E323B,
                                creatorAvatarUrl = KruzSupabaseClient.optClean(o, "author_avatar_url"),
                                creatorVerified = tier != SubscriptionTier.FREE,
                                creatorIsOrg = tier.isOrg,
                                creatorIsGov = tier.isGov,
                                creatorIsSquare = tier.isOrg && KruzSupabaseClient.optClean(o, "author_avatar_shape") == "square",
                                affiliatedOrg = KruzSupabaseClient.optClean(o, "affiliated_org"),
                                affiliatedOrgAvatarUrl = KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url"),
                                campus = KruzSupabaseClient.optClean(o, "campus") ?: campus,
                                badge = if (o.optBoolean("is_live_pk", false)) "LIVE PK" else "REEL",
                                caption = KruzSupabaseClient.optClean(o, "caption").orEmpty(),
                                soundTitle = KruzSupabaseClient.optClean(o, "sound_title") ?: "Original audio",
                                backdropHex = 0xFF141418,
                                posterUrl = thumbUrl ?: videoUrl,
                                videoUrl = videoUrl ?: thumbUrl,
                                thumbnailUrl = thumbUrl,
                                isLivePk = o.optBoolean("is_live_pk", false),
                                likes = o.optInt("likes_count", 0),
                                shares = o.optInt("reposts_count", 0),
                                commentCount = o.optInt("replies_count", 0),
                                views = o.optInt("views_count", 0),
                            ) to note,
                        )
                    }
                }
            }

            if (dProf != null) {
                val fetched = dProf.await()
                if (fetched != null) remoteProf = fetched
                remoteLoading = false
            }
            val monObj = dMon?.await()
            if (monObj != null) {
                val planObj = monObj.optJSONObject("subscription_plan")
                val parsedPlan = if (planObj != null) {
                    val perksArr = planObj.optJSONArray("perks")
                    val perks = buildList {
                        if (perksArr != null) for (i in 0 until perksArr.length()) add(perksArr.optString(i))
                    }
                    CreatorSubPlanModel(
                        enabled = planObj.optBoolean("enabled", false),
                        title = planObj.optString("title", "Supporter Tier"),
                        description = planObj.optString("description"),
                        monthlyPriceKobo = planObj.optLong("monthly_price_kobo", 150_000L),
                        perks = perks,
                        subscribersCount = planObj.optInt("subscribers_count", 0),
                    )
                } else null
                creatorMon = CreatorPublicMonetization(
                    creatorId = monObj.optString("creator_id"),
                    handle = monObj.optString("handle", handle),
                    tipsEnabled = monObj.optBoolean("tips_enabled", false),
                    subscriptionPlan = parsedPlan,
                    isSubscribed = monObj.optBoolean("is_subscribed", false),
                )
            }
            if (!isSelf && KruzSupabaseClient.resolveEffectiveAccountStatus(remoteProf ?: relObj) != "suspended") {
                val visitKey = handle.trim().removePrefix("@").lowercase()
                val lastVisit = KruzProfileVisitClientCache.lastRecordedMs[visitKey] ?: 0L
                val nowMs = System.currentTimeMillis()
                if (nowMs - lastVisit > 5 * 60 * 1000L) {
                    KruzProfileVisitClientCache.lastRecordedMs[visitKey] = nowMs
                    launch { runCatching { KruzSupabaseClient.recordProfileVisit(handle) } }
                }
            }
        }
    }

    LaunchedEffect(handle, connectionsTab) {
        val activeC = connectionsTab ?: return@LaunchedEffect
        if (!KruzSupabaseClient.isSignedIn || handle.isBlank() || activeC == "Karma") return@LaunchedEffect
        connectionsLoading = true
        try {
            val kind = if (activeC.equals("Following", ignoreCase = true)) "following" else "followers"
            val arr = KruzSupabaseClient.listProfileConnections(handle, kind, 60)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val h = KruzSupabaseClient.optClean(o, "handle") ?: continue
                    val nm = KruzSupabaseClient.optClean(o, "display_name") ?: h
                    val tierRaw = KruzSupabaseClient.optClean(o, "account_tier") ?: "free"
                    val t = SubscriptionTier.values().firstOrNull { it.name.equals(tierRaw, ignoreCase = true) } ?: SubscriptionTier.FREE
                    if (activeC == "Verified" && t == SubscriptionTier.FREE) continue
                    add(
                        ProfileConnectionEntry(
                            name = nm,
                            handle = h,
                            initials = nm.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { "K" },
                            colorHex = 0xFF2E323B,
                            avatarRes = null,
                            avatarUrl = KruzSupabaseClient.optClean(o, "avatar_url"),
                            bio = KruzSupabaseClient.optClean(o, "bio").orEmpty().ifBlank { "${KruzSupabaseClient.optClean(o, "campus") ?: "ALL"} on Kruz" },
                            verified = t != SubscriptionTier.FREE,
                            isOrg = t.isOrg,
                            isGov = t.isGov,
                            affiliatedOrg = if (t != SubscriptionTier.FREE) KruzSupabaseClient.optClean(o, "affiliated_org") else null,
                            affiliatedOrgAvatarUrl = if (t != SubscriptionTier.FREE) KruzSupabaseClient.optClean(o, "affiliated_org_avatar_url") else null,
                            isFollowing = o.optBoolean("is_following", false),
                            followsMe = o.optBoolean("follows_me", isSelf && activeC.equals("Followers", ignoreCase = true)),
                        ),
                    )
                }
            }
            liveConnections = parsed
            val merged = followedHandles.toMutableSet()
            parsed.forEach { entry ->
                val norm = entry.handle.trim().removePrefix("@").lowercase()
                if (entry.isFollowing) {
                    merged.add(norm)
                    KruzFastCache.setFollowState(norm, true)
                } else {
                    merged.remove(norm)
                    KruzFastCache.setFollowState(norm, false)
                }
            }
            followedHandles = merged
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Keep current list on transient failure
        } finally {
            connectionsLoading = false
        }
    }

    val effUserName = if (isSelf) userName else (KruzSupabaseClient.optClean(remoteProf, "display_name") ?: userName)
    val effBio = if (isSelf) userBio else (KruzSupabaseClient.optClean(remoteProf, "bio") ?: userBio)
    val effCampus = if (isSelf) campus else (KruzSupabaseClient.optClean(remoteProf, "campus") ?: campus.takeUnless { it.equals("ALL", ignoreCase = true) }.orEmpty())
    val effDept = if (isSelf) userDept else KruzSupabaseClient.optClean(remoteProf, "department").orEmpty()
    val effLevel = if (isSelf) userLevel else KruzSupabaseClient.optClean(remoteProf, "academic_level").orEmpty()
    val effLocation = if (isSelf) userLocation else KruzSupabaseClient.optClean(remoteProf, "location").orEmpty()
    val effWebsite = if (isSelf) userWebsite else KruzSupabaseClient.optClean(remoteProf, "website").orEmpty()
    val effAvatarUrl = if (isSelf) userAvatarUrl else (KruzSupabaseClient.optClean(remoteProf, "avatar_url") ?: userAvatarUrl)
    val effBannerUrl = if (isSelf) userBannerUrl else KruzSupabaseClient.optClean(remoteProf, "banner_url")
    val effTier = if (isSelf) subscriptionTier else {
        val raw = KruzSupabaseClient.optClean(remoteProf, "account_tier")
        if (raw != null) SubscriptionTier.values().firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: subscriptionTier
        else subscriptionTier
    }
    val effSquare = if (isSelf) isSquareAvatar else (effTier.isOrg && KruzSupabaseClient.optClean(remoteProf, "avatar_shape") == "square")
    val effAffilOrg = if (isSelf) affiliatedOrg else KruzSupabaseClient.optClean(remoteProf, "affiliated_org")
    val effAffilOrgAvatar = if (isSelf) affiliatedOrgAvatarUrl else KruzSupabaseClient.optClean(remoteProf, "affiliated_org_avatar_url")
    val effJoinedDate = if (isSelf) com.kruz.app.model.formatProfileDayMonthYear(joinedDate).ifBlank { joinedDate } else com.kruz.app.model.formatProfileDayMonthYear(KruzSupabaseClient.optClean(remoteProf, "created_at"))
    val effVerifiedSince = if (isSelf) com.kruz.app.model.formatProfileDayMonthYear(verifiedSince).ifBlank { verifiedSince } else com.kruz.app.model.formatProfileDayMonthYear(KruzSupabaseClient.optClean(remoteProf, "verified_since"))
    var achievementsSummary by remember(handle) {
        mutableStateOf(
            com.kruz.app.model.parseAchievementsSummary(
                com.kruz.app.data.KruzFastCache.getAchievementsSummary(handle),
            ),
        )
    }
    LaunchedEffect(handle) {
        if (handle.isNotBlank() && KruzSupabaseClient.isSignedIn) {
            KruzSupabaseClient.fetchAchievementsSummary(handle).onSuccess { obj ->
                com.kruz.app.data.KruzFastCache.putAchievementsSummary(handle, obj)
                achievementsSummary = com.kruz.app.model.parseAchievementsSummary(obj)
            }
        }
    }

    BackHandler(enabled = editOpen || showVerifiedSheet || showAboutAccount || showPostNotifSheet || showProfileShareCard || connectionsTab != null) {
        when {
            showProfileShareCard -> showProfileShareCard = false
            showPostNotifSheet -> showPostNotifSheet = false
            showVerifiedSheet -> showVerifiedSheet = false
            showAboutAccount -> showAboutAccount = false
            connectionsTab != null -> connectionsTab = null
            else -> editOpen = false
        }
    }

    var editName by remember(userName) { mutableStateOf(userName) }
    var editHandleField by remember(handle) { mutableStateOf(com.kruz.app.ui.components.textFieldValueAtEnd(handle)) }
    val editHandle = editHandleField.text
    var handleState by remember { mutableStateOf("current") } // current | checking | available | taken | invalid
    var handleError by remember { mutableStateOf<String?>(null) }
    var editBio by remember(userBio) { mutableStateOf(userBio) }
    var editCampus by remember(campus) { mutableStateOf(campus) }
    var showEditCampusPicker by remember { mutableStateOf(false) }
    var editDept by remember(userDept) { mutableStateOf(userDept) }
    var editLevel by remember(userLevel) { mutableStateOf(userLevel) }
    var editLocation by remember(userLocation) { mutableStateOf(userLocation) }
    var editWebsite by remember(userWebsite) { mutableStateOf(userWebsite) }
    var editBanner by remember(userBannerRes) { mutableStateOf(userBannerRes) }
    var editAvatar by remember(userAvatarRes) { mutableStateOf(userAvatarRes) }
    var editSquare by remember(isSquareAvatar, subscriptionTier) { mutableStateOf(isSquareAvatar && subscriptionTier.isOrg) }

    var pendingCropUri by remember { mutableStateOf<Uri?>(null) }
    var pendingCropAspect by remember { mutableStateOf<KruzCropAspect?>(null) }
    var pendingAvatarBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var pendingAvatarBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingBannerBmp by remember { mutableStateOf<ImageBitmap?>(null) }
    var pendingBannerBytes by remember { mutableStateOf<ByteArray?>(null) }

    val editHandleValidation = remember(editHandle) { KruzHandleValidator.validate(editHandle) }
    val cleanEditHandle = editHandleValidation.handle
    LaunchedEffect(editHandle, handle, editOpen) {
        if (!editOpen) return@LaunchedEffect
        if (editHandleValidation.valid && cleanEditHandle == handle.lowercase()) {
            handleState = "current"
            handleError = null
            return@LaunchedEffect
        }
        if (!editHandleValidation.valid) {
            handleState = "invalid"
            handleError = editHandleValidation.error
            return@LaunchedEffect
        }
        handleState = "checking"
        handleError = null
        delay(360)
        if (!KruzSupabaseClient.isSignedIn) {
            handleState = "available"
            handleError = null
            return@LaunchedEffect
        }
        KruzSupabaseClient.checkHandleStatus(cleanEditHandle).fold(
            onSuccess = {
                when {
                    it.reason == "invalid" -> {
                        handleState = "invalid"
                        handleError = it.message
                    }
                    it.available -> {
                        handleState = "available"
                        handleError = null
                    }
                    else -> {
                        handleState = "taken"
                        handleError = it.message
                    }
                }
            },
            onFailure = {
                handleState = "current"
                handleError = null
            },
        )
    }

    var liveOrgAffiliates by remember(handle, subscriptionTier) { mutableStateOf<List<com.kruz.app.model.KruzOrgAffiliateItem>>(emptyList()) }
    LaunchedEffect(handle, subscriptionTier) {
        val clean = handle.trim().removePrefix("@")
        if (!subscriptionTier.isOrg || clean.isBlank()) {
            liveOrgAffiliates = emptyList()
            return@LaunchedEffect
        }
        KruzSupabaseClient.listProfileOrgAffiliates(clean).onSuccess { arr ->
            liveOrgAffiliates = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val h = KruzSupabaseClient.optClean(obj, "handle") ?: continue
                    val n = KruzSupabaseClient.optClean(obj, "display_name") ?: h
                    val av = KruzSupabaseClient.optClean(obj, "avatar_url")
                    val tier = KruzSupabaseClient.optClean(obj, "account_tier").orEmpty()
                    add(
                        com.kruz.app.model.KruzOrgAffiliateItem(
                            handle = h,
                            displayName = n,
                            status = "verified",
                            avatarUrl = av,
                            isSquare = KruzSupabaseClient.optClean(obj, "avatar_shape") == "square" || tier.startsWith("org_"),
                            verified = tier.isNotBlank() && tier != "free",
                            isGov = tier == "gov_school",
                        ),
                    )
                }
            }
        }
    }
    val orgAffiliates = remember(subscriptionTier, liveOrgAffiliates, allPosts, userName, handle) {
        if (!subscriptionTier.isOrg) emptyList()
        else {
            val fromLive = liveOrgAffiliates
            val fromPosts = allPosts
                .filter { pItem ->
                    val aff = pItem.affiliatedOrg?.trim().orEmpty()
                    aff.isNotBlank() && (aff.equals(userName, ignoreCase = true) || aff.equals(handle, ignoreCase = true))
                }
                .map { pItem ->
                    com.kruz.app.model.KruzOrgAffiliateItem(
                        handle = pItem.handle,
                        displayName = pItem.authorName,
                        status = "verified",
                        avatarUrl = pItem.avatarUrl,
                        isSquare = pItem.isSquareAvatar,
                        verified = pItem.verified,
                        isGov = pItem.isGov,
                    )
                }
            (fromLive + fromPosts).distinctBy { it.handle.lowercase() }
        }
    }
    val tabs = remember(isSelf, orgAffiliates.size) {
        buildList {
            add("Posts")
            if (orgAffiliates.isNotEmpty()) add("Affiliates")
            add("Squads")
            add("Reels")
            add("Reposts")
            add("Replies")
            if (isSelf) add("Likes")
            add("KZ")
        }
    }
    val activeTabLabel = tabs.getOrElse(tab) { "Posts" }
    val profileInitials = userName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase()
        .ifBlank { handle.take(2).uppercase().ifBlank { "K" } }
    val bannerPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
            pendingCropAspect = KruzCropAspect.BANNER_3_1
        }
    }
    val profilePhotoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
            pendingCropAspect = if (editSquare) KruzCropAspect.AVATAR_SQUARE else KruzCropAspect.AVATAR_CIRCLE
        }
    }

    val targetEffectiveStatus = if (isSelf) "active" else {
        val fromProf = KruzSupabaseClient.resolveEffectiveAccountStatus(remoteProf)
        if (fromProf != "active") fromProf else KruzSupabaseClient.resolveEffectiveAccountStatus(relObj)
    }
    val targetRestrictedFeatures = remember(remoteProf, relObj, isSelf) {
        if (isSelf) emptySet()
        else {
            val arr = remoteProf?.optJSONArray("restricted_features") ?: relObj?.optJSONArray("restricted_features")
            buildSet {
                if (arr != null) for (i in 0 until arr.length()) add(arr.optString(i).lowercase())
            }
        }
    }

    if (!isSelf && targetEffectiveStatus == "suspended") {
        KruzSuspendedProfileBody(
            handle = handle,
            displayName = effUserName,
            bannerUrl = effBannerUrl,
            isSquareAvatar = effSquare && effTier.isOrg,
            onLearnMore = { showRulesSheet = true },
            onBack = onBack,
        )
        if (showRulesSheet) {
            KruzRulesSheet(onDismiss = { showRulesSheet = false })
        }
        return
    }

    if (!isSelf && targetEffectiveStatus == "restricted" && !revealedRestricted) {
        KruzRestrictedProfileGate(
            handle = handle,
            displayName = effUserName,
            bannerUrl = effBannerUrl,
            isSquareAvatar = effSquare && effTier.isOrg,
            onReveal = { revealedRestricted = true },
            onBack = onBack,
        )
        return
    }

    if (editOpen && pendingCropUri != null && pendingCropAspect != null) {
        KruzImageCropperOverlay(
            sourceUri = pendingCropUri,
            aspect = pendingCropAspect!!,
            title = if (pendingCropAspect == KruzCropAspect.BANNER_3_1) "Adjust banner" else "Adjust photo",
            onCancel = {
                pendingCropUri = null
                pendingCropAspect = null
            },
            onApply = { cropped ->
                if (pendingCropAspect == KruzCropAspect.BANNER_3_1) {
                    pendingBannerBmp = cropped.bitmap
                    pendingBannerBytes = cropped.jpegBytes
                } else {
                    pendingAvatarBmp = cropped.bitmap
                    pendingAvatarBytes = cropped.jpegBytes
                }
                pendingCropUri = null
                pendingCropAspect = null
            },
        )
        return
    }

    // Full-Screen X-Style Edit Profile Page (NOT floating dialog/sheet)
    if (editOpen) {
        val canSaveProfile = handleState != "taken" && handleState != "invalid" && handleState != "checking"
        val userPickedBannerBmp = pendingBannerBmp ?: LocalUserBannerBitmap.current
        val userPickedBmp = pendingAvatarBmp ?: LocalUserAvatarBitmap.current

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
            com.kruz.app.ui.components.KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(p.bgCanvas)
                    .navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Cancel",
                            color = p.inkSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable { editOpen = false },
                        )
                        Text(
                            "Edit profile",
                            color = p.inkPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "Save",
                            color = if (canSaveProfile) p.btnSolidInk else p.inkMuted,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (canSaveProfile) p.btnSolidBg else p.bgCard)
                                .clickable(enabled = canSaveProfile) {
                                    if (pendingAvatarBmp != null && pendingAvatarBytes != null) {
                                        onPickAvatarCropped(pendingAvatarBmp!!, pendingAvatarBytes!!)
                                    }
                                    if (pendingBannerBmp != null && pendingBannerBytes != null) {
                                        onPickBannerCropped(pendingBannerBmp!!, pendingBannerBytes!!)
                                    }
                                    if (editHandleValidation.valid && cleanEditHandle != handle.lowercase()) {
                                        onUpdateHandle(cleanEditHandle)
                                    }
                                    onUpdateProfile(
                                        editName.trim().ifBlank { userName },
                                        editBio.trim(),
                                        editCampus,
                                        editDept.trim().ifBlank { userDept },
                                        editLevel,
                                        editLocation.trim(),
                                        editWebsite.trim(),
                                        editBanner,
                                        editAvatar,
                                        if (subscriptionTier.isOrg) editSquare else false,
                                    )
                                    editOpen = false
                                }
                                .padding(horizontal = 16.dp, vertical = 7.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .kruzImeNavPadding()
                        .padding(bottom = 28.dp),
                ) {
                    // Editable 3:1 cover banner with X-style crop/adjust
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(144.dp)
                            .background(p.bgSubtle)
                            .clickable {
                                bannerPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                    ) {
                        if (userPickedBannerBmp != null) {
                            Image(
                                bitmap = userPickedBannerBmp,
                                contentDescription = "Change cover photo",
                                contentScale = ContentScale.Crop,
                                alpha = 0.78f,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else if (!userBannerUrl.isNullOrBlank() || editBanner != null) {
                            com.kruz.app.ui.components.KruzMediaImage(
                                resId = editBanner,
                                url = userBannerUrl,
                                contentDescription = "Change cover photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color(0x47000000)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.offset(y = (-8).dp),
                            ) {
                                Box(
                                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Color(0xB80C0C0E)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.CameraBold, contentDescription = "Change banner", tint = Color.White, modifier = Modifier.size(20.dp))
                                }
                                Text("Tap to adjust banner", color = Color.White.copy(alpha = 0.92f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    // Editable overlapping avatar + Circle/Square toggle pills
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .offset(y = (-42).dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        val avatarShape = if (editSquare) RoundedCornerShape(22.dp) else CircleShape
                        Box(
                            modifier = Modifier
                                .size(84.dp)
                                .border(4.dp, p.bgCanvas, avatarShape)
                                .clip(avatarShape)
                                .background(p.bgSubtle)
                                .clickable {
                                    profilePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                        ) {
                            if (userPickedBmp != null) {
                                Image(
                                    bitmap = userPickedBmp,
                                    contentDescription = "Change avatar",
                                    contentScale = ContentScale.Crop,
                                    alpha = 0.82f,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else if (!userAvatarUrl.isNullOrBlank() || editAvatar != null) {
                                com.kruz.app.ui.components.KruzMediaImage(
                                    resId = editAvatar,
                                    url = userAvatarUrl,
                                    contentDescription = "Change avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize().background(p.bgCard), contentAlignment = Alignment.Center) {
                                    Text(profileInitials, color = p.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            Box(
                                modifier = Modifier.fillMaxSize().background(Color(0x47000000)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0xB80C0C0E)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(KruzIcons.CameraBold, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                            }
                        }

                        if (subscriptionTier.isOrg) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                                listOf(false to "Circle", true to "Square").forEach { (sq, label) ->
                                    val active = editSquare == sq
                                    Text(
                                        label,
                                        color = if (active) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else p.bgCard)
                                            .clickable { editSquare = sq }
                                            .padding(horizontal = 13.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Clean X-style form fields inside Kruz matte rounded groups
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp).offset(y = (-24).dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        EditFieldCard(
                            label = "Name",
                            counter = "${editName.length}/16",
                            value = editName,
                            placeholder = "Add your name",
                            onValueChange = { if (it.length <= 16) editName = it },
                        )

                        // Editable Username (@handle) with live availability check
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Username", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                val hLabel = when (handleState) {
                                    "checking" -> "Checking..."
                                    "available" -> "Available"
                                    "taken" -> "Unavailable"
                                    "invalid" -> "Invalid"
                                    else -> "Current"
                                }
                                val hColor = when (handleState) {
                                    "available" -> p.emerald
                                    "taken", "invalid" -> p.crimson
                                    else -> p.inkMuted
                                }
                                Text(hLabel, color = hColor, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("@", color = p.brand, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                                BasicTextField(
                                    value = editHandleField,
                                    onValueChange = { next ->
                                        val sanitized = next.text.replace("\n", "").replace("\r", "").take(24)
                                        val cursor = next.selection.end.coerceIn(0, sanitized.length)
                                        editHandleField = androidx.compose.ui.text.input.TextFieldValue(
                                            text = sanitized,
                                            selection = androidx.compose.ui.text.TextRange(cursor),
                                        )
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                                    cursorBrush = SolidColor(p.brand),
                                    modifier = Modifier.weight(1f),
                                    decorationBox = { inner ->
                                        if (editHandle.isEmpty()) Text("username", color = p.inkMuted, fontSize = 15.sp)
                                        inner()
                                    },
                                )
                            }
                            if ((handleState == "invalid" || handleState == "taken") && !handleError.isNullOrBlank()) {
                                Text(
                                    handleError.orEmpty(),
                                    color = p.crimson,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        EditFieldCard(
                            label = "Bio",
                            counter = "${editBio.length}/160",
                            value = editBio,
                            placeholder = "Add a bio to your profile",
                            minLines = 3,
                            onValueChange = { if (it.length <= 160) editBio = it },
                        )

                        // Campus selector opening full 264-university CampusPickerSheet
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .clickable { showEditCampusPicker = true }
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Campus", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text(editCampus.ifBlank { "Choose your university" }, color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            }
                            Icon(KruzIcons.CaretRightBold, contentDescription = "Pick campus", tint = p.inkMuted, modifier = Modifier.size(14.dp))
                        }

                        EditFieldCard(
                            label = "Department",
                            value = editDept,
                            placeholder = "e.g. Computer Science",
                            onValueChange = { editDept = it },
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Level", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                LEVEL_OPTIONS.forEach { lvl ->
                                    val active = editLevel == lvl
                                    Text(
                                        lvl,
                                        color = if (active) p.btnSolidInk else p.inkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) p.btnSolidBg else p.bgCard)
                                            .clickable { editLevel = lvl }
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }

                        EditFieldCard(
                            label = "Location",
                            value = editLocation,
                            placeholder = "e.g. Lagos, Nigeria",
                            onValueChange = { editLocation = it },
                        )

                        EditFieldCard(
                            label = "Website",
                            value = editWebsite,
                            placeholder = "Add your link",
                            onValueChange = { editWebsite = it },
                        )
                    }
                }
            }
            }

            if (showEditCampusPicker) {
                CampusPickerSheet(
                    campuses = com.kruz.app.model.KruzConfig.campusDirectory,
                    activeCampus = editCampus,
                    onSelect = { c ->
                        editCampus = c
                        showEditCampusPicker = false
                    },
                    onClose = { showEditCampusPicker = false },
                )
            }
        }
        return
    }

    // Full-Screen X-Style "About this account" Page (Kruz style)
    if (showAboutAccount) {
        ProfileAboutAccountPage(
            userName = userName,
            handle = handle,
            profileInitials = profileInitials,
            userAvatarRes = userAvatarRes,
            userAvatarUrl = userAvatarUrl,
            isSelf = isSelf,
            isSquareAvatar = isSquareAvatar,
            subscriptionTier = subscriptionTier,
            effJoinedDate = effJoinedDate,
            effLocation = effLocation,
            effCampus = effCampus,
            effDept = effDept,
            effLevel = effLevel,
            onOpenPremium = {
                showAboutAccount = false
                onOpenPremium()
            },
            onBack = { showAboutAccount = false },
        )
        return
    }

    // Full-Screen X-Style Connections Page (Following / Followers / Verified / Karma)
    val activeConnTab = connectionsTab
    if (activeConnTab != null) {
        val connTabs = listOf("Followers", "Following", "Verified", "Karma")
        val directory = remember(allPosts, posts, liveConnections) {
            if (liveConnections.isNotEmpty() || KruzSupabaseClient.isSignedIn) {
                liveConnections
            } else {
                (allPosts + posts)
                    .distinctBy { it.handle }
                    .filter { it.handle.isNotBlank() && it.handle != handle }
                    .map { pItem ->
                        ProfileConnectionEntry(
                            name = pItem.authorName,
                            handle = pItem.handle,
                            initials = pItem.initials,
                            colorHex = pItem.accentHex,
                            avatarRes = pItem.avatarRes,
                            avatarUrl = pItem.avatarUrl,
                            bio = "${pItem.campus} on Kruz",
                            verified = pItem.verified,
                            isOrg = pItem.isSquareAvatar,
                            isGov = pItem.isGov,
                            affiliatedOrg = pItem.affiliatedOrg,
                            affiliatedOrgAvatarUrl = pItem.affiliatedOrgAvatarUrl,
                        )
                    }
            }
        }
        val filteredPeople = when {
            KruzSupabaseClient.isSignedIn -> directory
            activeConnTab == "Following" -> directory.filter { followedHandles.contains(it.handle.trim().removePrefix("@").lowercase()) }
            activeConnTab == "Verified" -> directory.filter { it.verified }
            else -> directory
        }

        Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
        KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(p.bgCanvas)
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(p.bgCard)
                            .clickable { connectionsTab = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text(effUserName, color = p.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                        Text("@$handle", color = p.inkMuted, fontSize = 12.sp)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    connTabs.forEach { tLabel ->
                        val active = activeConnTab == tLabel
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(CircleShape)
                                .background(if (active) p.btnSolidBg else p.bgCard)
                                .clickable { connectionsTab = tLabel },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                tLabel,
                                color = if (active) p.btnSolidInk else p.inkSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            if (activeConnTab == "Karma") {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.bgSubtle)
                            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Total Karma", color = p.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(String.format(Locale.US, "%,d", karmaCount), color = p.inkPrimary, fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp)
                        Text("Activity score at $effCampus", color = p.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else if (connectionsLoading && filteredPeople.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(6) {
                        com.kruz.app.ui.components.PersonRowSkeleton()
                    }
                }
            } else if (filteredPeople.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                    Text(
                        when (activeConnTab) {
                            "Following" -> "Not following anyone yet."
                            "Verified" -> "No verified connections yet."
                            else -> "No followers yet."
                        },
                        color = p.inkMuted,
                        fontSize = 14.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filteredPeople, key = { it.handle }) { person ->
                        val normPerson = person.handle.trim().removePrefix("@").lowercase()
                        val isFol = globalFollowed.contains(normPerson) || followedHandles.contains(normPerson)
                        val viewerHandle = currentUserHandle.ifBlank { if (isSelf) handle else "" }
                        val isRowSelf = viewerHandle.isNotBlank() && person.handle.equals(viewerHandle, ignoreCase = true)
                        val followLabel = when {
                            isFol -> "Following"
                            person.followsMe || (isSelf && (activeConnTab == "Followers" || activeConnTab == "Verified")) -> "Follow back"
                            else -> "Follow"
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.bgSubtle)
                                .border(1.dp, p.borderHairline, RoundedCornerShape(18.dp))
                                .clickable {
                                    connectionsTab = null
                                    onOpenProfile(person.handle)
                                }
                                .padding(14.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            KruzAvatar(person.initials, person.colorHex, person.avatarRes, avatarUrl = person.avatarUrl, size = 44.dp, isSquare = person.isOrg)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(person.name, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (person.verified) VerifiedBadge(size = 13.5.dp, isOrg = person.isOrg, isGov = person.isGov)
                                    if (!person.affiliatedOrg.isNullOrBlank()) {
                                        KruzAffiliateBadge(orgName = person.affiliatedOrg, avatarUrl = person.affiliatedOrgAvatarUrl, size = 13.5.dp)
                                    }
                                }
                                Text("@${person.handle}", color = p.inkMuted, fontSize = 12.5.sp)
                                Text(person.bio, color = p.inkSecondary, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (!isRowSelf) {
                                Text(
                                    followLabel,
                                    color = if (isFol) p.inkPrimary else p.btnSolidInk,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(if (isFol) p.bgCard else p.btnSolidBg)
                                        .clickable {
                                            val nextFol = !isFol
                                            KruzFastCache.setFollowState(normPerson, nextFol)
                                            followedHandles = if (nextFol) followedHandles + normPerson else followedHandles - normPerson
                                            if (KruzSupabaseClient.isSignedIn) {
                                                profileScope.launch {
                                                    KruzSupabaseClient.toggleFollow(person.handle).onSuccess { res ->
                                                        val srvFol = res.optBoolean("following", nextFol)
                                                        KruzFastCache.setFollowState(normPerson, srvFol, res.optInt("followers_count", -1).takeIf { it >= 0 })
                                                        followedHandles = if (srvFol) followedHandles + normPerson else followedHandles - normPerson
                                                        onFollowChanged(srvFol, res.optInt("followers_count", liveFollowersCount), res.optInt("following_count", liveFollowingCount))
                                                    }.onFailure { err ->
                                                        KruzFastCache.setFollowState(normPerson, isFol)
                                                        followedHandles = if (nextFol) followedHandles - normPerson else followedHandles + normPerson
                                                        onToast(err.message ?: "Could not update follow")
                                                    }
                                                }
                                            }
                                            onToast(if (nextFol) "Following @${person.handle}" else "Unfollowed @${person.handle}")
                                        }
                                        .padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        }
        }
        return
    }

    val listState = rememberLazyListState()
    val profileHazeState = remember { HazeState() }
    val isRobolectric = remember { android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true) }
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val statusTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val headerTotalPx = with(density) { (statusTopDp + 56.dp).toPx() }
    val collapsePx = with(density) { 100.dp.toPx() }
    var navBarHeightPx by remember { mutableFloatStateOf(with(density) { (navBottomDp + 60.dp).toPx() }) }
    val navHideFraction = remember { Animatable(0f) }

    val profileNavNestedScroll = remember(bottomNavBar, navBarHeightPx, listState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (bottomNavBar != null && consumed.y != 0f) {
                    val range = navBarHeightPx.coerceAtLeast(1f)
                    val next = (navHideFraction.value - consumed.y / range).coerceIn(0f, 1f)
                    scope.launch { navHideFraction.snapTo(next) }
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (bottomNavBar != null) {
                    val canScroll = listState.canScrollForward || listState.canScrollBackward
                    val target = if (canScroll && navHideFraction.value >= 0.45f) 1f else 0f
                    navHideFraction.animateTo(target, tween(180, easing = FastOutSlowInEasing))
                }
                return Velocity.Zero
            }
        }
    }

    val scrollPx by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset.toFloat()
            else collapsePx
        }
    }
    val collapseProgress by remember { derivedStateOf { (scrollPx / collapsePx).coerceIn(0f, 1f) } }
    val headerAlpha by remember { derivedStateOf { ((collapseProgress - 0.15f) / 0.7f).coerceIn(0f, 1f) } }
    val titleAlpha by remember { derivedStateOf { ((collapseProgress - 0.45f) / 0.45f).coerceIn(0f, 1f) } }
    val tabsPinned by remember {
        derivedStateOf {
            val tabInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "profile_tabs" }
            when {
                tabInfo != null -> tabInfo.offset <= headerTotalPx - 2f
                else -> listState.firstVisibleItemIndex >= 2
            }
        }
    }
    val topFadeAlpha by remember {
        derivedStateOf {
            if (tabsPinned) 1f else ((headerAlpha - 0.3f) / 0.7f).coerceIn(0f, 1f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .nestedScroll(profileNavNestedScroll),
    ) {
        KruzPullToRefreshOverlay(
            topOffsetDp = 64.dp,
            onRefresh = { onToast("Profile refreshed") },
            modifier = Modifier.fillMaxSize().haze(state = profileHazeState),
        ) {
        val isWideProfileLayout = LocalKruzLayoutInfo.current.isTabletOrWide
        KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().background(p.bgCanvas),
            contentPadding = PaddingValues(bottom = if (bottomNavBar != null) navBottomDp + 84.dp else 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if ((isLoading && isSelf && userName.isBlank()) || (!isSelf && remoteLoading && remoteProf == null)) {
                item(key = "profile_skel") {
                    com.kruz.app.ui.components.ProfilePageSkeleton(isOrg = effSquare)
                }
            } else {
            item(key = "profile_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Parallax cover banner (top bar icons float in sticky overlay above)
                    val mainBannerBmp = if (isSelf) LocalUserBannerBitmap.current else null
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isWideProfileLayout) 210.dp else 156.dp)
                            .clipToBounds()
                            .background(p.bgSubtle),
                    ) {
                        if (mainBannerBmp != null) {
                            Image(
                                bitmap = mainBannerBmp,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { translationY = scrollPx * 0.42f },
                            )
                        } else if (userBannerRes != null || !effBannerUrl.isNullOrBlank()) {
                            com.kruz.app.ui.components.KruzMediaImage(
                                resId = userBannerRes,
                                url = effBannerUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer { translationY = scrollPx * 0.42f },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.14f + collapseProgress * 0.46f)),
                        )
                    }

                    // Decoupled avatar + action button row (clean 12dp breathing gap below banner)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 16.dp),
                    ) {
                        val effectiveSquare = effSquare && effTier.isOrg
                        val avatarShape = if (effectiveSquare) RoundedCornerShape(80.dp * 0.24f + 4.dp) else CircleShape
                        val avatarScale = 1f - 0.42f * collapseProgress
                        val avatarAlpha = (1f - ((collapseProgress - 0.72f) / 0.28f).coerceIn(0f, 1f))
                        val isLiveInSpace = liveSpaceObj != null
                        val spId = liveSpaceObj?.optString("space_id").orEmpty()
                        val spTitle = liveSpaceObj?.optString("title").orEmpty().ifBlank { "Live Space" }
                        val spTopic = liveSpaceObj?.optString("topic").orEmpty()
                        val spCampus = liveSpaceObj?.optString("campus").orEmpty()
                        val spListeners = liveSpaceObj?.optInt("listeners_count", 1) ?: 1
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .wrapContentSize(align = Alignment.TopStart, unbounded = true)
                                .offset(y = (-40).dp)
                                .size(88.dp)
                                .graphicsLayer {
                                    scaleX = avatarScale
                                    scaleY = avatarScale
                                    transformOrigin = TransformOrigin(0f, 1f)
                                    alpha = avatarAlpha
                                }
                                .then(
                                    if (isLiveInSpace) {
                                        Modifier
                                            .background(Brush.linearGradient(listOf(Color(0xFFFF4F04), Color(0xFFA855F7))), avatarShape)
                                            .clickable {
                                                if (spId.isNotBlank()) onJoinLiveSpace(spId, spTitle, spTopic, spCampus, spListeners)
                                            }
                                            .padding(3.dp)
                                            .background(p.bgCanvas, avatarShape)
                                            .padding(2.dp)
                                    } else {
                                        Modifier
                                            .background(p.bgCanvas, avatarShape)
                                            .padding(4.dp)
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            KruzAvatar(
                                initials = effUserName.split(" ").mapNotNull { it.firstOrNull() }.joinToString("").take(2).uppercase().ifBlank { profileInitials },
                                colorHex = 0xFF2E323B,
                                drawableRes = userAvatarRes,
                                avatarUrl = effAvatarUrl,
                                isSelfAvatar = isSelf,
                                size = 80.dp,
                                isSquare = effectiveSquare,
                            )
                            if (isLiveInSpace) {
                                Text(
                                    "LIVE",
                                    color = Color.White,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .offset(y = 6.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF4F04))
                                        .border(1.5.dp, p.bgCanvas, CircleShape)
                                        .padding(horizontal = 7.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 12.dp),
                        ) {
                            if (isSelf) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "Earn",
                                        color = p.brand,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.brand.copy(alpha = 0.14f))
                                            .clickable(onClick = onOpenMonetization)
                                            .padding(horizontal = 13.dp, vertical = 8.dp),
                                    )
                                    Text(
                                        "Edit profile",
                                        color = p.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable { editOpen = true }
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    val notifOn = notifMode != "off"
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(if (notifOn) p.brand.copy(alpha = 0.16f) else p.bgCard)
                                            .clickable { showPostNotifSheet = true },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            KruzIcons.Bell,
                                            contentDescription = "Post notifications",
                                            tint = if (notifOn) p.brand else p.inkPrimary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                    val dmAccess = relObj?.optString("dm_access", "direct").orEmpty().ifBlank { "direct" }
                                    val dmReasonCode = relObj?.optString("dm_reason_code", "").orEmpty()
                                    val dmRestricted = !isSelf && (dmAccess == "restricted" || "messaging" in targetRestrictedFeatures)
                                    Text(
                                        if (dmAccess == "request" && !isSelf) "Request" else "Message",
                                        color = if (dmRestricted) p.inkMuted else p.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.bgCard)
                                            .clickable {
                                                if (!isSelf && "messaging" in targetRestrictedFeatures) {
                                                    onToast("This account is temporarily restricted from messaging.")
                                                } else if (dmRestricted) {
                                                    onToast(
                                                        com.kruz.app.util.KruzErrorFormatter.friendly(
                                                            dmReasonCode,
                                                            "This account isn't accepting new messages right now.",
                                                        ),
                                                    )
                                                } else {
                                                    onMessageUser()
                                                }
                                            }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                    Text(
                                        when {
                                            isFollowing -> "Following"
                                            followsMe -> "Follow back"
                                            else -> "Follow"
                                        },
                                        color = if (isFollowing) p.inkPrimary else p.btnSolidInk,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (isFollowing) p.bgCard else p.btnSolidBg)
                                            .clickable(enabled = !followBusy) {
                                                val prevFol = isFollowing
                                                val prevCount = liveFollowersCount
                                                val nextFol = !prevFol
                                                isFollowing = nextFol
                                                liveFollowersCount = (prevCount + if (nextFol) 1 else -1).coerceAtLeast(0)
                                                if (KruzSupabaseClient.isSignedIn && handle.isNotBlank()) {
                                                    followBusy = true
                                                    profileScope.launch {
                                                        KruzSupabaseClient.toggleFollow(handle)
                                                            .onSuccess { res ->
                                                                val srvFol = res.optBoolean("following", nextFol)
                                                                val srvFollowers = res.optInt("followers_count", liveFollowersCount)
                                                                val srvSelfFollowing = res.optInt("following_count", -1)
                                                                isFollowing = srvFol
                                                                liveFollowersCount = srvFollowers
                                                                onFollowChanged(srvFol, srvFollowers, srvSelfFollowing)
                                                            }
                                                            .onFailure { err ->
                                                                isFollowing = prevFol
                                                                liveFollowersCount = prevCount
                                                                onToast(err.message ?: "Could not update follow")
                                                            }
                                                        followBusy = false
                                                    }
                                                } else {
                                                    onFollowChanged(nextFol, liveFollowersCount, -1)
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Identity & bio column
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(effUserName.ifBlank { "Kruz User" }, color = p.inkPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 21.sp, letterSpacing = (-0.5).sp)
                                if (effTier != SubscriptionTier.FREE) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable { showVerifiedSheet = true }
                                            .padding(1.dp),
                                    ) {
                                        VerifiedBadge(size = 17.dp, isOrg = effTier.isOrg, isGov = effTier.isGov)
                                    }
                                }
                                val cleanAffil = if (effTier != SubscriptionTier.FREE) {
                                    effAffilOrg?.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                                } else null
                                if (cleanAffil != null) {
                                    KruzAffiliateBadge(
                                        orgName = cleanAffil,
                                        avatarUrl = effAffilOrgAvatar,
                                        size = 16.dp,
                                        onClick = { onOpenProfile(cleanAffil.removePrefix("@")) },
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(if (handle.isNotBlank()) "@$handle" else "@kruz_user", color = p.inkMuted, fontSize = 13.5.sp)
                                if (!isSelf && followsMe) {
                                    Text(
                                        "Follows you",
                                        color = p.inkSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(p.bgCard)
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }

                        if (effBio.isNotBlank()) {
                            KruzRichText(
                                text = effBio,
                                color = p.inkPrimary,
                                fontSize = 14.5.sp,
                                lineHeight = 20.5.sp,
                                onMentionClick = { onOpenProfile(it.removePrefix("@")) },
                                onHashtagClick = { onSearchHashtag("#$it") },
                                onCommunityClick = { onOpenCommunity(it) },
                            )
                        }

                        if (liveSpaceObj != null) {
                            val bSpId = liveSpaceObj?.optString("space_id").orEmpty()
                            val bTitle = liveSpaceObj?.optString("title").orEmpty().ifBlank { "Live Space" }
                            val bTopic = liveSpaceObj?.optString("topic").orEmpty()
                            val bCampus = liveSpaceObj?.optString("campus").orEmpty()
                            val bRole = liveSpaceObj?.optString("role").orEmpty()
                            val bListeners = liveSpaceObj?.optInt("listeners_count", 1) ?: 1
                            val roleLabel = when (bRole) {
                                "host" -> "Hosting"
                                "speaker" -> "Speaking"
                                else -> "Listening"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(Brush.horizontalGradient(listOf(Color(0xFFFF4F04).copy(alpha = 0.16f), Color(0xFFA855F7).copy(alpha = 0.14f))))
                                    .border(1.dp, Color(0xFFFF4F04).copy(alpha = 0.36f), RoundedCornerShape(16.dp))
                                    .clickable {
                                        if (bSpId.isNotBlank()) onJoinLiveSpace(bSpId, bTitle, bTopic, bCampus, bListeners)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .background(Brush.linearGradient(listOf(Color(0xFFFF4F04), Color(0xFFA855F7)))),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(KruzIcons.Broadcast, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    }
                                    Column {
                                        Text(
                                            "Live in Space · $bTitle",
                                            color = p.inkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            "$roleLabel · $bListeners listening",
                                            color = p.inkMuted,
                                            fontSize = 11.5.sp,
                                        )
                                    }
                                }
                                Text(
                                    "Join",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFFFF4F04))
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                )
                            }
                        }

                        if (profileHighlights.isNotEmpty()) {
                            LazyRow(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(profileHighlights) { hl ->
                                    val hTitle = hl.optString("title").ifBlank { "Highlight" }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.width(64.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(CircleShape)
                                                .border(2.dp, Color(0xFFFF4F04), CircleShape)
                                                .background(p.bgCard),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                hTitle.take(2).uppercase(),
                                                color = Color(0xFFFF4F04),
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                        Text(
                                            hTitle,
                                            color = p.inkSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        if (isSelf && ownerModeration?.isRestricted == true) {
                            KruzRestrictedOwnerBanner(
                                moderation = ownerModeration,
                                onAppeal = onOpenAppeal,
                            )
                        } else if (!isSelf && targetEffectiveStatus == "restricted" && revealedRestricted) {
                            Text(
                                "This account is temporarily restricted due to unusual activity.",
                                color = p.inkMuted,
                                fontSize = 12.5.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }

                        val locDisplay = effLocation.trim().ifBlank { effCampus.trim().takeUnless { it.equals("ALL", ignoreCase = true) }.orEmpty() }
                        val deptLevel = listOf(effDept.trim(), effLevel.trim()).filter { it.isNotEmpty() }.joinToString(" · ")
                        if (locDisplay.isNotEmpty() || deptLevel.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (locDisplay.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Icon(KruzIcons.MapPin, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                        Text(locDisplay, color = p.inkMuted, fontSize = 12.5.sp)
                                    }
                                }
                                if (deptLevel.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Icon(KruzIcons.GraduationCap, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                        Text(deptLevel, color = p.inkMuted, fontSize = 12.5.sp)
                                    }
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (effWebsite.isNotBlank()) {
                                val openBrowser = LocalOpenInAppBrowser.current
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.clickable { openBrowser(effWebsite) },
                                ) {
                                    Icon(KruzIcons.LinkSimple, contentDescription = null, tint = p.brand, modifier = Modifier.size(14.dp))
                                    Text(effWebsite, color = p.brand, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showAboutAccount = true }
                                    .padding(horizontal = 2.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(KruzIcons.CalendarBlank, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                                Text(if (effJoinedDate.isNotBlank()) "Joined $effJoinedDate" else "Joined recently", color = p.inkMuted, fontSize = 12.5.sp)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { connectionsTab = "Following" }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(String.format(Locale.US, "%,d", liveFollowingCount), color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("Following", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { connectionsTab = "Followers" }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(String.format(Locale.US, "%,d", liveFollowersCount), color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("Followers", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { connectionsTab = "Karma" }
                                    .padding(vertical = 2.dp),
                            ) {
                                val karmaFmt = if (karmaCount >= 1000) String.format(Locale.US, "%.1fK", karmaCount / 1000.0) else "$karmaCount"
                                Text(karmaFmt, color = p.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text("Karma", color = p.inkMuted, fontSize = 13.5.sp)
                            }
                        }

                        if (achievementsSummary.unlockedCount > 0 || isSelf) {
                            com.kruz.app.ui.components.ProfileAchievementsMinimalRow(
                                summary = achievementsSummary,
                                onClick = { onOpenAchievements(handle, null) },
                            )
                        }

                        val cMon = creatorMon
                        val canTip = cMon != null && cMon.creatorId.isNotBlank() && cMon.tipsEnabled
                        val subPlan = cMon?.subscriptionPlan?.takeIf { it.enabled }
                        if (!isSelf && (canTip || subPlan != null)) {
                            Row(
                                modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (canTip && cMon != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(p.brand)
                                            .clickable { onOpenTip(cMon.creatorId, cMon.handle) }
                                            .padding(horizontal = 15.dp, vertical = 7.5.dp),
                                    ) {
                                        Icon(KruzIcons.CoinsFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                        Text(
                                            "Tip",
                                            color = Color.White,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                                if (subPlan != null && cMon != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (cMon.isSubscribed) Color(0x1F10B981) else p.bgCard)
                                            .clickable { onOpenSubscribe(cMon.creatorId, cMon.handle, subPlan) }
                                            .padding(horizontal = 14.dp, vertical = 7.5.dp),
                                    ) {
                                        Icon(
                                            KruzIcons.CrownFill,
                                            contentDescription = null,
                                            tint = if (cMon.isSubscribed) p.emerald else p.brand,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            if (cMon.isSubscribed) "Subscribed" else "Subscribe · ₦${String.format(Locale.US, "%,d", subPlan.monthlyPriceKobo / 100L)}/mo",
                                            color = if (cMon.isSubscribed) p.emerald else p.inkPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "profile_tabs") {
                ProfilePillTabs(
                    tabs = tabs,
                    selectedIndex = tab,
                    onSelect = { tab = it },
                )
            }

                when (activeTabLabel) {
                    "Posts" -> {
                        val sortedPosts = posts.sortedBy { if (it.id == pinnedPostId) 0 else 1 }
                        if (sortedPosts.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No posts yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else items(sortedPosts, key = { it.id }) { post ->
                            KruzPulsePostCard(
                                post = post,
                                currentUserHandle = if (isSelf) handle else "",
                                selfAvatarRes = if (isSelf) userAvatarRes else null,
                                isPinned = post.id == pinnedPostId,
                                menuActions = if (isSelf) listOf(
                                    KruzMenuAction(if (post.id == pinnedPostId) "Unpin from profile" else "Pin to profile", if (post.id == pinnedPostId) KruzIcons.PushPinFill else KruzIcons.PushPin) {
                                        onTogglePinPost(post.id)
                                        onToast(if (post.id == pinnedPostId) "Unpinned" else "Pinned to profile")
                                    },
                                    KruzMenuAction("Change who can reply", KruzIcons.Globe) { onToast("Reply permission updated") },
                                    KruzMenuAction("Delete post", KruzIcons.XBold, destructive = true) { onDeletePost(post.id); onToast("Post deleted") },
                                ) else listOf(
                                    KruzMenuAction("Not interested", KruzIcons.EyeSlash) { onToast("Showing less like this") },
                                    KruzMenuAction("Mute @${post.handle}", KruzIcons.SpeakerSimpleHigh) { onToast("Muted @${post.handle}") },
                                    KruzMenuAction("Report post", KruzIcons.FlagFill, destructive = true) { onToast("Report submitted") },
                                ),
                                onOpenPost = onOpenPost,
                                onOpenQuotedPost = onOpenQuotedPost,
                                onOpenProfile = onOpenProfile,
                                onSearchHashtag = onSearchHashtag,
                                onOpenCommunity = onOpenCommunity,
                                onToggleLike = onToggleLike,
                                onOpenRepostMenu = onOpenRepostMenu,
                                onToggleBookmark = onToggleBookmark,
                                onOpenPostMarket = onOpenPostMarket,
                                onOpenShareSheet = { onOpenShareSheet(it) },
                                onOpenPostAnalytics = onOpenPostAnalytics,
                                onVotePoll = onVotePoll,
                            )
                        }
                    }
                    "Affiliates" -> {
                        items(orgAffiliates, key = { "aff-${it.handle}" }) { aff ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(p.bgSubtle)
                                    .clickable { onOpenProfile(aff.handle) }
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                KruzAvatar(
                                    initials = aff.displayName.take(2).uppercase().ifBlank { "K" },
                                    colorHex = 0xFF2E323B,
                                    avatarUrl = aff.avatarUrl,
                                    size = 42.dp,
                                    isSquare = aff.isSquare,
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(aff.displayName, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                        if (aff.verified) VerifiedBadge(size = 13.5.dp, isOrg = aff.isSquare, isGov = aff.isGov)
                                        KruzAffiliateBadge(orgName = effUserName, avatarUrl = effAvatarUrl, size = 14.dp)
                                    }
                                    Text("@${aff.handle}", color = p.inkMuted, fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                    "Squads" -> {
                        val userSquads = squads.filter { handle.isNotBlank() && it.author.equals(handle, ignoreCase = true) }
                        if (userSquads.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No Squad posts yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(userSquads, key = { "psq-${it.id}" }) { sq ->
                                val isMineSq = isSelf || (handle.isNotBlank() && sq.author.equals(handle, ignoreCase = true))
                                KruzSquadPostCard(
                                    item = sq,
                                    communities = communities,
                                    currentUserHandle = if (isSelf) handle else "",
                                    showJoinButton = true,
                                    canOpenCrosspostSource = sq.crosspostSourceId != null && squads.any { it.id == sq.crosspostSourceId },
                                    menuActions = buildList {
                                        if (isSelf && isMineSq) {
                                            add(KruzMenuAction("Delete post", KruzIcons.XBold, destructive = true) { onDeleteSquad(sq.id) })
                                        }
                                        add(
                                            KruzMenuAction(
                                                if (sq.bookmarked) "Unsave post" else "Save post",
                                                if (sq.bookmarked) KruzIcons.BookmarkSimpleFill else KruzIcons.BookmarkSimple,
                                            ) { onToggleBookmarkSquad(sq.id) },
                                        )
                                    },
                                    onOpenPost = onOpenSquad,
                                    onOpenCommunity = onOpenCommunity,
                                    onOpenProfile = onOpenProfile,
                                    onSearchHashtag = onSearchHashtag,
                                    onToggleJoin = onToggleJoinSquad,
                                    onVote = onVoteSquad,
                                    onOpenRepostMenu = onOpenSquadRepostMenu,
                                    onOpenPostMarket = onOpenSquadMarket,
                                    onOpenShareSheet = onOpenSquadShareSheet,
                                    onOpenPostAnalytics = onOpenPostAnalytics,
                                    onUncrosspost = onUncrosspostSquad,
                                )
                            }
                        }
                    }
                    "Reels" -> {
                        val userReels = reels.filter { handle.isNotBlank() && it.creatorHandle.equals(handle, ignoreCase = true) }
                        if (userReels.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No Reels yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            val gridCols = if (isWideProfileLayout) 3 else 2
                            val pairs = userReels.chunked(gridCols)
                            items(pairs.size, key = { "prl-row-$it" }) { rowIdx ->
                                val pair = pairs[rowIdx]
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    pair.forEach { rl ->
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(9f / 13f)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(Color(rl.backdropHex))
                                                .border(1.dp, p.borderHairline, RoundedCornerShape(16.dp))
                                                .clickable { onOpenReel(rl.id) },
                                        ) {
                                            com.kruz.app.ui.components.KruzMediaImage(
                                                resId = rl.posterRes,
                                                url = rl.thumbnailUrl ?: rl.posterUrl ?: rl.videoUrl,
                                                contentDescription = rl.caption,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(92.dp)
                                                    .align(Alignment.BottomCenter)
                                                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xD9000000)))),
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.TopStart)
                                                    .padding(8.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0x99000000))
                                                    .clickable(enabled = isSelf && onOpenPostAnalytics != null) { onOpenPostAnalytics?.invoke(rl.id) }
                                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                                                Text(com.kruz.app.ui.components.fmtCardCount(rl.views), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 9.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.Bottom,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    rl.caption.ifBlank { "Reel" },
                                                    color = Color.White,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (rl.timeAgo.isNotBlank()) {
                                                    Text(
                                                        rl.timeAgo,
                                                        color = Color.White.copy(alpha = 0.9f),
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .background(Color(0x99000000))
                                                            .padding(horizontal = 5.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    repeat((gridCols - pair.size).coerceAtLeast(0)) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                    "Reposts" -> {
                        val mergedRepostedReels = buildList {
                            val seenR = mutableSetOf<String>()
                            profileRepostedReels.forEach { (rl, note) ->
                                if (isSelf && !repostedReelNotes.containsKey(rl.id)) return@forEach
                                val liveNote = if (isSelf) repostedReelNotes[rl.id].orEmpty() else note
                                if (seenR.add(rl.id)) add(rl to liveNote)
                            }
                            if (isSelf) {
                                reels.forEach { rl ->
                                    if (repostedReelNotes.containsKey(rl.id) && seenR.add(rl.id)) {
                                        add(rl to repostedReelNotes[rl.id].orEmpty())
                                    }
                                }
                            }
                        }
                        val repostedIds = if (isSelf) allPosts.filter { it.reposted }.map { it.id }.toSet() else emptySet()
                        val repostEntries = buildList {
                            val seen = mutableSetOf<String>()
                            if (isSelf) {
                                allPosts.filter { it.reposted }.forEach {
                                    if (seen.add(it.id)) add(it)
                                }
                            }
                            posts.filter { it.quotedPost != null }.forEach {
                                if (seen.add(it.id)) add(it)
                            }
                        }
                        if (repostEntries.isEmpty() && profileRepostedComments.isEmpty() && mergedRepostedReels.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("Reposts & quotes appear here.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            if (mergedRepostedReels.isNotEmpty()) {
                                val rCols = 3
                                item(key = "prp-reels-hdr") {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(KruzIcons.RepeatBold, contentDescription = null, tint = Color(0xFFF5B82E), modifier = Modifier.size(14.dp))
                                        Text("Reposted reels", color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Text("${mergedRepostedReels.size}", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                                items(mergedRepostedReels.chunked(rCols), key = { row -> "prp-rr-${row.first().first.id}" }) { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        row.forEach { (rl, note) ->
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .aspectRatio(9f / 14f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(Color(rl.backdropHex))
                                                    .clickable { onOpenReel(rl.id) },
                                            ) {
                                                com.kruz.app.ui.components.KruzMediaImage(
                                                    resId = rl.posterRes,
                                                    url = rl.thumbnailUrl ?: rl.posterUrl ?: rl.videoUrl,
                                                    contentDescription = rl.caption,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(64.dp)
                                                        .align(Alignment.BottomCenter)
                                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))),
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(6.dp)
                                                        .size(20.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(0xFFF5B82E)),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(KruzIcons.RepeatBold, contentDescription = null, tint = Color(0xFF0C0C0E), modifier = Modifier.size(11.dp))
                                                }
                                                Column(
                                                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    if (note.isNotBlank()) {
                                                        Text(
                                                            note,
                                                            color = Color(0xFFF5B82E),
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                        Icon(KruzIcons.PlayFill, contentDescription = null, tint = Color.White, modifier = Modifier.size(9.dp))
                                                        Text(com.kruz.app.ui.components.fmtCardCount(rl.views), color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        }
                                        repeat((rCols - row.size).coerceAtLeast(0)) {
                                            Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                            if (profileRepostedComments.isNotEmpty()) {
                                items(profileRepostedComments, key = { "prc-${it.repostKey}" }) { rc ->
                                    com.kruz.app.ui.components.KruzRepostedCommentCard(
                                        item = rc,
                                        isSelfReposter = isSelf,
                                        onOpenTarget = { item ->
                                            onOpenCommentTarget(item.parentPostId, item.id, item.parentPostKind, item.parentCommunitySlug)
                                        },
                                        onOpenProfile = onOpenProfile,
                                    )
                                }
                            }
                            items(repostEntries, key = { "prp-${it.id}" }) { rp ->
                                KruzPulsePostCard(
                                    post = rp,
                                    currentUserHandle = if (isSelf) handle else "",
                                    selfAvatarRes = if (isSelf) userAvatarRes else null,
                                    repostBannerText = if (rp.id in repostedIds) "You reposted" else null,
                                    menuActions = if (isSelf && rp.handle.equals(handle, ignoreCase = true)) listOf(
                                        KruzMenuAction("Delete post", KruzIcons.XBold, destructive = true) { onDeletePost(rp.id); onToast("Post deleted") },
                                    ) else emptyList(),
                                    onOpenPost = onOpenPost,
                                    onOpenQuotedPost = onOpenQuotedPost,
                                    onOpenProfile = onOpenProfile,
                                    onSearchHashtag = onSearchHashtag,
                                    onOpenCommunity = onOpenCommunity,
                                    onToggleLike = onToggleLike,
                                    onOpenRepostMenu = onOpenRepostMenu,
                                    onToggleBookmark = onToggleBookmark,
                                    onOpenPostMarket = onOpenPostMarket,
                                    onOpenShareSheet = { onOpenShareSheet(it) },
                                    onVotePoll = onVotePoll,
                                )
                            }
                        }
                    }
                    "Replies" -> {
                        if (repliesLoading && remoteReplies.isEmpty() && localFallbackReplies.isEmpty()) {
                            items(3, key = { "pr-skel-$it" }) {
                                Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
                                    com.kruz.app.ui.components.PersonRowSkeleton(showButton = false)
                                }
                            }
                        } else if (remoteReplies.isEmpty() && localFallbackReplies.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("Replies appear here as you join threads.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(remoteReplies, key = { "prt-${it.replyId}" }) { thread ->
                                ProfileReplyThreadCard(
                                    item = thread,
                                    selfAvatarRes = if (isSelf) userAvatarRes else null,
                                    currentUserHandle = if (isSelf) handle else "",
                                    onOpenParentPost = {
                                        if (!thread.parentPostDeleted) {
                                            when (thread.parentPostKind.lowercase()) {
                                                "squad" -> onOpenSquad(thread.postId)
                                                "reel" -> onOpenReel(thread.postId)
                                                else -> onOpenPost(thread.postId)
                                            }
                                        }
                                    },
                                    onOpenReply = {
                                        onOpenCommentTarget(thread.postId, thread.replyId, thread.parentPostKind, thread.parentCommunitySlug)
                                    },
                                    onOpenProfile = onOpenProfile,
                                )
                            }
                            items(localFallbackReplies, key = { "prl-${it.second.id}" }) { (post, reply) ->
                                val synth = com.kruz.app.model.ProfileReplyThreadItem(
                                    replyId = reply.id,
                                    postId = post.id,
                                    body = reply.body,
                                    createdAt = reply.timeAgo,
                                    author = com.kruz.app.model.ProfileReplyAuthor(
                                        handle = reply.handle,
                                        displayName = reply.authorName.ifBlank { reply.handle },
                                        avatarUrl = reply.avatarUrl,
                                        isSquareAvatar = reply.isSquareAvatar,
                                        verified = reply.verified,
                                        isGov = reply.isGov,
                                    ),
                                    parentPostKind = "pulse",
                                    parentPostBody = post.body,
                                    parentPostCreatedAt = post.timeAgo,
                                    parentPostAuthor = com.kruz.app.model.ProfileReplyAuthor(
                                        handle = post.handle,
                                        displayName = post.authorName.ifBlank { post.handle },
                                        avatarUrl = post.avatarUrl,
                                        isSquareAvatar = post.isSquareAvatar,
                                        verified = post.verified,
                                        isGov = post.isGov,
                                    ),
                                )
                                ProfileReplyThreadCard(
                                    item = synth,
                                    selfAvatarRes = if (isSelf) userAvatarRes else null,
                                    currentUserHandle = if (isSelf) handle else "",
                                    onOpenParentPost = { onOpenPost(post.id) },
                                    onOpenReply = { onOpenCommentTarget(post.id, reply.id, "pulse", null) },
                                    onOpenProfile = onOpenProfile,
                                )
                            }
                        }
                    }
                    "KZ" -> {
                        val investedAssets = marketAssets.filter { it.ownedShares > 0.0 }
                        val pricedEntries = investedAssets.map { asset ->
                            val livePrice = KruzRustEngine.kzSpotPrice(asset.sharesSupply, asset.heatScore, asset.ageHours)
                            val posValue = asset.ownedShares * livePrice
                            val costBasis = asset.ownedShares * asset.avgEntryKz
                            val pnl = posValue - costBasis
                            val pnlPct = if (costBasis > 0.0) (pnl / costBasis) * 100.0 else 0.0
                            Triple(asset, posValue, Pair(pnl, pnlPct))
                        }
                        val totalInvested = pricedEntries.sumOf { it.first.ownedShares * it.first.avgEntryKz }
                        val totalPnl = pricedEntries.sumOf { it.third.first }
                        val pnlPos = totalPnl >= 0.0

                        item(key = "kz_summary") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(p.bgSubtle)
                                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                    .padding(vertical = 14.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Balance", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        KzCoinMark(size = 13.dp)
                                        Text("${String.format(Locale.US, "%.1f", kzBalance)} KZ", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                                Box(Modifier.width(1.dp).height(32.dp).background(p.borderHairline))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Invested", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Text("${String.format(Locale.US, "%.1f", totalInvested)} KZ", color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                Box(Modifier.width(1.dp).height(32.dp).background(p.borderHairline))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Profit / Loss", color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "${if (pnlPos) "+" else ""}${String.format(Locale.US, "%.1f", totalPnl)} KZ",
                                        color = if (pnlPos) p.emerald else p.crimson,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                    )
                                }
                            }
                        }

                        if (pricedEntries.isEmpty()) {
                            item(key = "kz_empty") {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("Posts you back with KZ appear here.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(pricedEntries, key = { it.first.id }) { (asset, posValue, pnlPair) ->
                                val (_, pnlPct) = pnlPair
                                val up = pnlPct >= 0.0
                                val thumbRes = allPosts.find { it.body == asset.postSnippet }?.imageRes
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(p.bgSubtle)
                                        .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                                        .clickable { onOpenMarketAsset(asset.id) }
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            KruzAvatar(
                                                initials = asset.authorInitials,
                                                colorHex = asset.authorColorHex,
                                                drawableRes = asset.authorAvatarRes,
                                                avatarUrl = asset.authorAvatarUrl,
                                                size = 32.dp,
                                                isSquare = asset.authorIsSquare || asset.authorTier.isOrg,
                                            )
                                            Column {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Text(asset.authorName, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    if (asset.authorTier != SubscriptionTier.FREE) {
                                                        VerifiedBadge(size = 13.dp, isOrg = asset.authorTier.isOrg, isGov = asset.authorTier.isGov)
                                                    }
                                                }
                                                Text("@${asset.authorHandle}", color = p.inkMuted, fontSize = 11.5.sp)
                                            }
                                        }
                                        Text(
                                            "${asset.holders} holders",
                                            color = p.inkSecondary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(p.bgCard)
                                                .border(1.dp, p.borderHairline, CircleShape)
                                                .padding(horizontal = 9.dp, vertical = 3.dp),
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            asset.postSnippet,
                                            color = p.inkSecondary,
                                            fontSize = 13.5.sp,
                                            lineHeight = 19.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (thumbRes != null) {
                                            Image(
                                                painter = painterResource(thumbRes),
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)),
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            KzCoinMark(size = 14.dp)
                                            Text(
                                                "${String.format(Locale.US, "%.1f", asset.ownedShares)} sh · Avg ${String.format(Locale.US, "%.2f", asset.avgEntryKz)} KZ",
                                                color = p.inkMuted,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                "${String.format(Locale.US, "%.1f", posValue)} KZ",
                                                color = p.inkPrimary,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                            Text(
                                                "${if (up) "+" else ""}${String.format(Locale.US, "%.1f", pnlPct)}%",
                                                color = if (up) p.emerald else p.crimson,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background((if (up) p.emerald else p.crimson).copy(alpha = 0.14f))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    "Likes" -> {
                        val likedPosts = if (isSelf) allPosts.filter { it.liked } else emptyList()
                        if (isSelf) {
                            item(key = "likes_private_note") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(KruzIcons.EyeSlash, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(13.dp))
                                    Text("Only you can see posts you've liked", color = p.inkMuted, fontSize = 12.sp)
                                }
                            }
                        }
                        if (likedPosts.isEmpty()) {
                            item {
                                Box(modifier = Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
                                    Text("No liked posts yet.", color = p.inkMuted, fontSize = 14.sp)
                                }
                            }
                        } else {
                            items(likedPosts, key = { "plk-${it.id}" }) { sp ->
                                KruzPulsePostCard(
                                    post = sp,
                                    currentUserHandle = if (isSelf) handle else "",
                                    selfAvatarRes = if (isSelf) userAvatarRes else null,
                                    onOpenPost = onOpenPost,
                                    onOpenQuotedPost = onOpenQuotedPost,
                                    onOpenProfile = onOpenProfile,
                                    onSearchHashtag = onSearchHashtag,
                                    onOpenCommunity = onOpenCommunity,
                                    onToggleLike = onToggleLike,
                                    onOpenRepostMenu = onOpenRepostMenu,
                                    onToggleBookmark = onToggleBookmark,
                                    onOpenPostMarket = onOpenPostMarket,
                                    onOpenShareSheet = { onOpenShareSheet(it) },
                                    onVotePoll = onVotePoll,
                                )
                            }
                        }
                    }
                    else -> {}
                }
            }
            }
        }
        }

        // Sticky X-style collapsing top header overlay + pinned Kruz pill tabs
        Column(
            modifier = Modifier
                .then(if (LocalKruzLayoutInfo.current.isTabletOrWide) Modifier.widthIn(max = 680.dp) else Modifier)
                .fillMaxWidth()
                .align(Alignment.TopCenter),
        ) {
            val btnBg = lerp(Color(0x88000000), p.bgCard, headerAlpha)
            val btnTint = lerp(Color.White, p.inkPrimary, headerAlpha)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(p.bgCanvas.copy(alpha = headerAlpha))
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(btnBg)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = btnTint, modifier = Modifier.size(18.dp))
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 46.dp, end = 46.dp)
                        .graphicsLayer {
                            alpha = titleAlpha
                            translationY = (1f - titleAlpha) * 16f
                        },
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            effUserName,
                            color = p.inkPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (effTier != SubscriptionTier.FREE) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable(enabled = titleAlpha > 0.5f) { showVerifiedSheet = true }
                                    .padding(1.dp),
                            ) {
                                VerifiedBadge(size = 14.dp, isOrg = effTier.isOrg, isGov = effTier.isGov)
                            }
                        }
                    }
                    Text("${posts.size} posts", color = p.inkMuted, fontSize = 11.5.sp)
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(btnBg)
                        .clickable { showProfileShareCard = true },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.Export, contentDescription = "Share profile", tint = btnTint, modifier = Modifier.size(18.dp))
                }
            }

            if (tabsPinned) {
                ProfilePillTabs(
                    tabs = tabs,
                    selectedIndex = tab,
                    onSelect = { tab = it },
                )
            }
            if (topFadeAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp)
                        .background(
                            Brush.verticalGradient(
                                0.00f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.94f),
                                0.18f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.69f),
                                0.34f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.50f),
                                0.48f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.35f),
                                0.60f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.23f),
                                0.71f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.14f),
                                0.80f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.075f),
                                0.88f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.036f),
                                0.95f to p.bgCanvas.copy(alpha = topFadeAlpha * 0.012f),
                                1.00f to Color.Transparent,
                            ),
                        ),
                )
            }
        }

        if (bottomNavBar != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .onSizeChanged { if (it.height > 0) navBarHeightPx = it.height.toFloat() }
                    .offset { IntOffset(0, (navBarHeightPx * navHideFraction.value).roundToInt()) },
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalKruzHazeState provides profileHazeState,
                    LocalKruzBlurEnabled provides !isRobolectric,
                ) {
                    bottomNavBar()
                }
            }
        }

        if (showVerifiedSheet) {
            VerifiedAccountSheet(
                accountName = effUserName,
                handle = handle,
                tier = effTier,
                isSelf = isSelf,
                affiliatedOrg = effAffilOrg,
                affiliatedOrgAvatarUrl = effAffilOrgAvatar,
                verifiedSince = effVerifiedSince.ifBlank { effJoinedDate.ifBlank { "Recently" } },
                onOpenPremium = onOpenPremium,
                onDismiss = { showVerifiedSheet = false },
            )
        }

        if (showPostNotifSheet) {
            ProfilePostNotifSheet(
                handle = handle,
                notifMode = notifMode,
                onSelectMode = { mode ->
                    val prev = notifMode
                    notifMode = mode
                    showPostNotifSheet = false
                    if (KruzSupabaseClient.isSignedIn && handle.isNotBlank()) {
                        profileScope.launch {
                            KruzSupabaseClient.setPostNotificationMode(handle, mode)
                                .onFailure { err ->
                                    notifMode = prev
                                    onToast(err.message ?: "Could not update notification settings")
                                }
                        }
                    }
                    onToast(
                        when (mode) {
                            "off" -> "Post notifications turned off for @$handle"
                            "live_only" -> "Notifying for live video from @$handle"
                            "all_posts_and_replies" -> "Notifying for all posts & replies from @$handle"
                            else -> "Notifying for all posts from @$handle"
                        },
                    )
                },
                onDismiss = { showPostNotifSheet = false },
            )
        }

        if (showProfileShareCard) {
            val rawFinish = KruzSupabaseClient.optClean(remoteProf, "pass_finish")?.lowercase().orEmpty()
            val initFinish = com.kruz.app.ui.components.KruzPassFinish.fromId(rawFinish)
            com.kruz.app.ui.components.KruzProfileShareCardDialog(
                displayName = effUserName,
                handle = handle,
                userId = if (isSelf) KruzSupabaseClient.currentUserId.orEmpty() else KruzSupabaseClient.optClean(remoteProf, "id").orEmpty(),
                bio = effBio,
                campus = effCampus,
                location = effLocation,
                avatarUrl = effAvatarUrl,
                avatarRes = userAvatarRes,
                isSquareAvatar = effSquare && effTier.isOrg,
                verified = effTier != SubscriptionTier.FREE,
                isOrg = effTier.isOrg,
                isGov = effTier.isGov,
                affiliatedOrg = if (effTier != SubscriptionTier.FREE) effAffilOrg else null,
                affiliatedOrgAvatarUrl = if (effTier != SubscriptionTier.FREE) effAffilOrgAvatar else null,
                initialFinish = initFinish,
                onFinishChange = if (isSelf) { next ->
                    scope.launch {
                        KruzSupabaseClient.updateProfile(org.json.JSONObject().put("pass_finish", next.id))
                    }
                } else null,
                joinedDate = effJoinedDate,
                followersCount = liveFollowersCount,
                followingCount = liveFollowingCount,
                karmaCount = karmaCount,
                achievementsCount = achievementsSummary?.unlockedCount ?: 0,
                onToast = onToast,
                onDismiss = { showProfileShareCard = false },
            )
        }
    }
}

@Composable
private fun ProfileAboutAccountPage(
    userName: String,
    handle: String,
    profileInitials: String,
    userAvatarRes: Int?,
    userAvatarUrl: String?,
    isSelf: Boolean,
    isSquareAvatar: Boolean,
    subscriptionTier: SubscriptionTier,
    effJoinedDate: String,
    effLocation: String,
    effCampus: String,
    effDept: String,
    effLevel: String,
    onOpenPremium: () -> Unit,
    onBack: () -> Unit,
) {
    val p = LocalKruzPalette.current
    Box(modifier = Modifier.fillMaxSize().background(p.bgCanvas)) {
    KruzCenteredFeedContainer(modifier = Modifier.fillMaxSize(), maxWidth = 680.dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bgCanvas)
            .navigationBarsPadding(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().background(p.bgCanvas).statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(p.bgCard)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(KruzIcons.ArrowLeftBold, contentDescription = "Back", tint = p.inkPrimary, modifier = Modifier.size(18.dp))
                }
                Text(
                    "About this account",
                    color = p.inkPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                KruzAvatar(
                    initials = profileInitials,
                    colorHex = 0xFF2E323B,
                    drawableRes = userAvatarRes,
                    avatarUrl = userAvatarUrl,
                    isSelfAvatar = isSelf,
                    size = 52.dp,
                    isSquare = isSquareAvatar,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(userName, color = p.inkPrimary, fontSize = 16.5.sp, fontWeight = FontWeight.ExtraBold)
                        if (subscriptionTier != SubscriptionTier.FREE) {
                            VerifiedBadge(size = 15.dp, isOrg = subscriptionTier.isOrg, isGov = subscriptionTier.isGov)
                        }
                    }
                    Text("@$handle", color = p.inkMuted, fontSize = 13.5.sp)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(p.bgSubtle)
                    .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                AboutAccountRow(KruzIcons.CalendarBlank, "Date joined", effJoinedDate.takeIf { it.isNotBlank() } ?: "Not set")
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                AboutAccountRow(
                    KruzIcons.MapPin,
                    "Account based in",
                    effLocation.ifBlank { effCampus.takeUnless { it.equals("ALL", ignoreCase = true) }.orEmpty() }.ifBlank { "Not set" },
                )
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                AboutAccountRow(KruzIcons.Phone, "Connected via", "Kruz for Android")
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                AboutAccountRow(KruzIcons.Clock, "Username changes", "0 changes · Never renamed")
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                val campVerifyLabel = listOf(
                    effCampus.takeUnless { it.equals("ALL", ignoreCase = true) }.orEmpty(),
                    effDept,
                    effLevel,
                ).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Not set" }
                AboutAccountRow(KruzIcons.GraduationCap, "Campus verification", campVerifyLabel)
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.borderHairline))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPremium)
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(
                        modifier = Modifier.size(36.dp).clip(CircleShape).background(p.bgCard),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ShieldCheckFill, contentDescription = null, tint = p.brand, modifier = Modifier.size(18.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Subscription & Verification", color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text(subscriptionTier.label, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                    Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                }
            }

            Text(
                "To help keep Kruz transparent, account details such as join date, region, and app platform are shown based on recent verified campus activity and account settings.",
                color = p.inkMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
    }
    }
}

@Composable
private fun ProfilePostNotifSheet(
    handle: String,
    notifMode: String,
    onSelectMode: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val p = LocalKruzPalette.current
    val options = listOf(
        Triple("all_posts", "All Posts", "Get notifications for all of this account's Posts."),
        Triple("all_posts_and_replies", "All Posts & Replies", "Get notifications for this account's Posts & replies."),
        Triple("live_only", "Only live video", "Get notifications only for live broadcasts."),
        Triple("off", "Off", "Turn off notifications for this account's Posts."),
    )
    com.kruz.app.ui.components.KruzDraggableSheet(
        defaultHeightFraction = null,
        allowExpand = false,
        scrimMaxAlpha = 0.56f,
        sheetBg = p.sheetBg,
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Don't miss a thing",
                    color = p.inkPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.4).sp,
                )
                Text("@$handle", color = p.inkMuted, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            }
            options.forEach { (mode, label, desc) ->
                val active = notifMode == mode
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectMode(mode) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(label, color = p.inkPrimary, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
                        Text(desc, color = p.inkMuted, fontSize = 13.sp, lineHeight = 18.sp)
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .border(2.dp, if (active) p.brand else p.borderStrong, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (active) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(p.brand),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfilePillTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(p.bgCanvas)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tabs.forEachIndexed { idx, label ->
            val active = selectedIndex == idx
            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(if (active) p.btnSolidBg else p.bgCard)
                    .clickable { onSelect(idx) }
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (active) p.btnSolidInk else p.inkSecondary,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun EditFieldCard(
    label: String,
    counter: String? = null,
    value: String,
    placeholder: String,
    minLines: Int = 1,
    onValueChange: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (counter != null) {
                Text(counter, color = p.inkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            }
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = TextStyle(color = p.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, lineHeight = 21.sp),
            cursorBrush = SolidColor(p.brand),
            modifier = Modifier.fillMaxWidth().then(if (minLines > 1) Modifier.heightIn(min = 66.dp) else Modifier),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = p.inkMuted, fontSize = 15.sp)
                inner()
            },
        )
    }
}

private data class ProfileConnectionEntry(
    val name: String,
    val handle: String,
    val initials: String,
    val colorHex: Long,
    @DrawableRes val avatarRes: Int?,
    val avatarUrl: String? = null,
    val bio: String,
    val verified: Boolean,
    val isOrg: Boolean,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val isFollowing: Boolean = false,
    val followsMe: Boolean = false,
)

@Composable
private fun AboutAccountRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
) {
    val p = LocalKruzPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(p.bgCard),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = p.inkSecondary, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, color = p.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(value, color = p.inkPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ProfileReplyThreadCard(
    item: com.kruz.app.model.ProfileReplyThreadItem,
    @DrawableRes selfAvatarRes: Int? = null,
    currentUserHandle: String = "",
    onOpenParentPost: () -> Unit,
    onOpenReply: () -> Unit,
    onOpenProfile: (String) -> Unit,
) {
    val p = LocalKruzPalette.current
    val ppAuth = item.parentPostAuthor
    val pcAuth = item.parentCommentAuthor
    val isSelfReply = currentUserHandle.isNotBlank() && item.author.handle.equals(currentUserHandle, ignoreCase = true)
    val ppDate = formatShortIsoDate(item.parentPostCreatedAt)
    val repDate = formatShortIsoDate(item.createdAt)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(p.bgSubtle)
            .border(1.dp, p.borderHairline, RoundedCornerShape(20.dp))
            .padding(14.dp),
    ) {
        // Ancestor Post Row + Vertical Thread Connector Line
        val ancestorRailColor = p.borderStrong
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !item.parentPostDeleted, onClick = onOpenParentPost)
                .drawBehind {
                    val railX = 19.dp.toPx()
                    val startY = 40.dp.toPx()
                    val endY = size.height - 4.dp.toPx()
                    if (endY > startY) {
                        drawLine(
                            color = ancestorRailColor,
                            start = Offset(railX, startY),
                            end = Offset(railX, endY),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier.width(38.dp),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (item.parentPostDeleted || ppAuth == null) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(p.bgCard),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(KruzIcons.ChatCircle, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(16.dp))
                    }
                } else {
                    KruzAvatar(
                        initials = ppAuth.displayName.take(2).uppercase(),
                        colorHex = 0xFF2E323B,
                        avatarUrl = ppAuth.avatarUrl,
                        size = 36.dp,
                        isSquare = ppAuth.isSquareAvatar,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f).padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (item.parentPostDeleted) {
                    Text(
                        if (item.parentPostDeletedReason == "moderator") "This post is unavailable because it violated the Kruz Rules."
                        else "This post was deleted by the post author.",
                        color = p.inkMuted,
                        fontSize = 13.sp,
                        fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                    )
                } else if (ppAuth != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.clickable {
                            if (ppAuth.handle != "anonymous") onOpenProfile(ppAuth.handle)
                        },
                    ) {
                        Text(ppAuth.displayName, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (ppAuth.verified) VerifiedBadge(size = 12.dp, isOrg = ppAuth.isSquareAvatar, isGov = ppAuth.isGov)
                        Text(
                            "@${ppAuth.handle}${if (ppDate.isNotBlank()) " · $ppDate" else ""}",
                            color = p.inkMuted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.parentPostTitle.isNullOrBlank()) {
                        Text(item.parentPostTitle, color = p.inkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (!item.parentPostFlair.isNullOrBlank()) {
                        com.kruz.app.ui.components.KruzFlairPill(
                            name = item.parentPostFlair,
                            bgColorHex = item.parentPostFlairColor,
                            textColorHex = item.parentPostFlairTextColor,
                        )
                    }
                    if (item.parentPostBody.isNotBlank()) {
                        com.kruz.app.ui.components.KruzRichText(
                            text = item.parentPostBody,
                            color = p.inkSecondary,
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (!item.parentPostMediaUrl.isNullOrBlank()) {
                        com.kruz.app.ui.components.KruzMediaImage(
                            resId = null,
                            url = item.parentPostMediaUrl,
                            contentDescription = "Parent media",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .fillMaxWidth()
                                .height(110.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clipToBounds(),
                        )
                    }
                }
            }
        }

        // X-style dotted thread gap indicator when replies sit between root post and parent comment
        if (item.hiddenRepliesCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenReply)
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.width(38.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .size(3.5.dp)
                                .clip(CircleShape)
                                .background(p.borderStrong),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (item.hiddenReplyAuthors.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
                            item.hiddenReplyAuthors.take(3).forEach { ha ->
                                Box(
                                    modifier = Modifier
                                        .background(p.bgSubtle, if (ha.isSquareAvatar) RoundedCornerShape(5.dp) else CircleShape)
                                        .padding(1.5.dp),
                                ) {
                                    KruzAvatar(
                                        initials = ha.displayName.take(2).uppercase(),
                                        colorHex = 0xFF334155,
                                        avatarUrl = ha.avatarUrl,
                                        size = 18.dp,
                                        isSquare = ha.isSquareAvatar,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        if (item.hiddenRepliesCount == 1) "1 more reply" else "${item.hiddenRepliesCount} more replies",
                        color = p.brand,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(KruzIcons.CaretRightBold, contentDescription = null, tint = p.brand, modifier = Modifier.size(11.dp))
                }
            }
        }

        // Optional Intermediate Parent Comment Row
        if (item.parentCommentId != null && (item.parentCommentDeleted || !item.parentCommentBody.isNullOrBlank())) {
            val parentCommentRailColor = p.borderStrong
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenReply)
                    .drawBehind {
                        val railX = 19.dp.toPx()
                        val startY = 34.dp.toPx()
                        val endY = size.height - 4.dp.toPx()
                        if (endY > startY) {
                            drawLine(
                                color = parentCommentRailColor,
                                start = Offset(railX, startY),
                                end = Offset(railX, endY),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier.width(38.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    if (item.parentCommentDeleted || pcAuth == null) {
                        Box(modifier = Modifier.size(30.dp).clip(CircleShape).background(p.bgCard))
                    } else {
                        KruzAvatar(
                            initials = pcAuth.displayName.take(2).uppercase(),
                            colorHex = 0xFF334155,
                            avatarUrl = pcAuth.avatarUrl,
                            size = 30.dp,
                            isSquare = pcAuth.isSquareAvatar,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    if (item.parentCommentDeleted) {
                        Text("This reply was deleted.", color = p.inkMuted, fontSize = 12.5.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                    } else if (pcAuth != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(pcAuth.displayName, color = p.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("@${pcAuth.handle}", color = p.inkMuted, fontSize = 12.sp)
                        }
                        if (!item.parentCommentReplyToHandle.isNullOrBlank()) {
                            Text(
                                "Replying to @${item.parentCommentReplyToHandle}",
                                color = p.inkMuted,
                                fontSize = 11.5.sp,
                            )
                        }
                        Text(item.parentCommentBody.orEmpty(), color = p.inkSecondary, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        // User's Reply Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenReply),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            KruzAvatar(
                initials = item.author.displayName.take(2).uppercase(),
                colorHex = 0xFF2E323B,
                drawableRes = if (isSelfReply) selfAvatarRes else null,
                avatarUrl = item.author.avatarUrl,
                isSelfAvatar = isSelfReply,
                size = 38.dp,
                isSquare = item.author.isSquareAvatar,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(item.author.displayName, color = p.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (item.author.verified) VerifiedBadge(size = 12.5.dp, isOrg = item.author.isSquareAvatar, isGov = item.author.isGov)
                    Text(
                        "@${item.author.handle}${if (repDate.isNotBlank()) " · $repDate" else ""}",
                        color = p.inkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val replyToHandle = pcAuth?.handle ?: ppAuth?.handle
                if (!replyToHandle.isNullOrBlank() && replyToHandle != "anonymous") {
                    Text(
                        "Replying to @$replyToHandle",
                        color = p.inkMuted,
                        fontSize = 12.sp,
                    )
                }
                Text(item.body, color = p.inkPrimary, fontSize = 14.5.sp, lineHeight = 20.sp)
                if (!item.mediaUrl.isNullOrBlank()) {
                    com.kruz.app.ui.components.KruzMediaImage(
                        resId = null,
                        url = item.mediaUrl,
                        contentDescription = "Reply media",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(KruzIcons.Heart, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                        if (item.likesCount > 0) Text("${item.likesCount}", color = p.inkMuted, fontSize = 11.5.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(KruzIcons.Repeat, contentDescription = null, tint = p.inkMuted, modifier = Modifier.size(14.dp))
                        if (item.repostsCount + item.quotesCount > 0) Text("${item.repostsCount + item.quotesCount}", color = p.inkMuted, fontSize = 11.5.sp)
                    }
                }
            }
        }
    }
}

private fun formatShortIsoDate(raw: String): String {
    if (raw.isBlank()) return ""
    if (!raw.contains("T") && raw.length <= 10) return raw
    return runCatching {
        val clean = raw.replace(Regex("\\.\\d+"), "").replace("+00:00", "Z")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        val d = fmt.parse(clean) ?: return@runCatching ""
        val diffMin = ((System.currentTimeMillis() - d.time) / 60_000L).coerceAtLeast(0L)
        when {
            diffMin < 1 -> "now"
            diffMin < 60 -> "${diffMin}m"
            diffMin < 1440 -> "${diffMin / 60}h"
            diffMin < 10080 -> "${diffMin / 1440}d"
            else -> java.text.SimpleDateFormat("MMM d", java.util.Locale.US).format(d)
        }
    }.getOrDefault(raw)
}
