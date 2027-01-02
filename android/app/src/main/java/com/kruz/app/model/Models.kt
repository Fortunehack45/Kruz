package com.kruz.app.model

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import com.kruz.app.R

enum class KruzTab(val label: String) {
    PULSE("Home"),
    SQUADS("Squads"),
    VIBE("Vibe"),
    REELS("Reels"),
    CHAT("Chat"),
}

@Immutable
data class PostMediaItem(
    @DrawableRes val resId: Int? = null,
    val url: String? = null,
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
    val durationLabel: String = "",
    val altText: String = "",
)

@Immutable
data class StoryViewerItem(
    val id: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val liked: Boolean = false,
    val viewedAt: String = "",
)

@Immutable
data class StorySharedPostData(
    val postId: String,
    val postKind: String = "pulse", // "pulse" | "squad" | "reel"
    val authorName: String = "",
    val authorHandle: String = "",
    val authorAvatarUrl: String? = null,
    val authorIsSquare: Boolean = false,
    val authorVerified: Boolean = false,
    val authorIsGov: Boolean = false,
    val authorAffiliatedOrg: String? = null,
    val authorAffiliatedOrgAvatarUrl: String? = null,
    val community: String? = null,
    val title: String = "",
    val body: String = "",
    val mediaUrl: String? = null,
    val thumbnailUrl: String? = null,
    val isVideo: Boolean = false,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val scale: Float = 1f,
)

@Immutable
data class StorySlideItem(
    val id: String,
    val type: String, // "photo" | "video" | "text" | "post"
    @DrawableRes val mediaRes: Int? = null,
    val mediaUri: String? = null,
    val mediaFit: String = "fit", // "fit" (lossless any ratio) | "fill" (edge-to-edge crop)
    val sharedPost: StorySharedPostData? = null,
    val caption: String = "",
    val bgHexStart: Long = 0xFF141720,
    val bgHexEnd: Long = 0xFF281816,
    val musicTag: String? = null,
    val campusSticker: String? = null,
    val locationStyle: Int = 0, // 0 white | 1 dark | 2 coral
    val locationOffsetX: Float = 0f,
    val locationOffsetY: Float = 0f,
    val textOverlay: String = "",
    val textStyle: Int = 0, // 0 bold shadow | 1 white pill | 2 coral pill
    val textOffsetX: Float = 0f,
    val textOffsetY: Float = 0f,
    val timeAgo: String = "now",
    val durationMs: Long = 5500L,
    val liked: Boolean = false,
    val viewsCount: Int = 0,
    val viewers: List<String> = emptyList(),
    val viewerItems: List<StoryViewerItem> = emptyList(),
    val stickersJson: String = "[]",
    val filterId: String? = null,
)

@Immutable
data class StoryUserGroup(
    val id: String,
    val authorName: String,
    val handle: String,
    val campus: String,
    val initials: String,
    val accentHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val isCloseFriends: Boolean = false,
    val isSelf: Boolean = false,
    val seen: Boolean = false,
    val slides: List<StorySlideItem> = emptyList(),
)

data class PollOptionData(
    val id: String,
    val label: String,
    val votes: Int,
)

data class PollData(
    val totalVotes: Int,
    val endsIn: String,
    val options: List<PollOptionData>,
    val userVotedId: String? = null,
)

data class CashtagData(
    val ticker: String,
    val label: String,
    val priceNgn: Int,
    val changePct: Float,
    val sparkline: List<Float>,
)

data class SpaceSpeakerItem(
    val name: String,
    val role: String,
    val initials: String,
    val colorHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val isSquare: Boolean = false,
    val speaking: Boolean = false,
)

data class SpaceItem(
    val id: String,
    val title: String,
    val campus: String,
    val topic: String = "Tech & Vibes",
    val listeners: Int,
    val avatarOneRes: Int? = null,
    val avatarOneInitials: String = "H",
    val avatarOneColor: Long = 0xFF2E323B,
    val avatarTwoRes: Int? = null,
    val avatarTwoInitials: String = "",
    val avatarTwoColor: Long = 0xFF2E323B,
    val hostId: String = "",
    val hostName: String = "",
    val hostHandle: String = "",
    val hostAvatarUrl: String? = null,
    val hostIsSquare: Boolean = false,
    val hostVerified: Boolean = false,
    val hostIsGov: Boolean = false,
    val hostAffiliatedOrg: String? = null,
    val hostAffiliatedOrgAvatarUrl: String? = null,
    val status: String = "live", // "scheduled" | "live" | "ended"
    val scheduledForIso: String? = null,
    val startedAtIso: String? = null,
    val endedAtIso: String? = null,
    val recordSpace: Boolean = false,
    val peakListeners: Int = 1,
    val remindersCount: Int = 0,
    val reminded: Boolean = false,
    val postId: String? = null,
    val audioUrl: String? = null,
    val durationSec: Int? = null,
    val speakers: List<SpaceSpeakerItem> = emptyList(),
)

@Immutable
data class PulseReplyItem(
    val id: String,
    val authorId: String = "",
    val authorName: String,
    val handle: String,
    val initials: String,
    val accentHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val timeAgo: String,
    val body: String,
    val likes: Int,
    val liked: Boolean = false,
    val reposts: Int = 0,
    val reposted: Boolean = false,
    val quotes: Int = 0,
    val bookmarks: Int = 0,
    val bookmarked: Boolean = false,
    @DrawableRes val imageRes: Int? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    val views: Int = 0,
    val replies: List<PulseReplyItem> = emptyList(),
    val editedAt: String? = null,
    val editCount: Int = 0,
    val anonymousMask: Boolean = false,
)

@Immutable
data class QuotedPostSnapshot(
    val id: String,
    val authorName: String,
    val handle: String,
    val campus: String,
    val initials: String,
    val accentHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val timeAgo: String = "",
    val body: String,
    @DrawableRes val imageRes: Int? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val space: SpaceItem? = null,
    val isComment: Boolean = false,
    val parentPostId: String? = null,
    val parentPostKind: String? = null,
    val parentCommunitySlug: String? = null,
    val authorSuspended: Boolean = false,
    val isDeleted: Boolean = false,
    val deletedReason: String? = null,
)

@Immutable
data class PulsePostItem(
    val id: String,
    val authorName: String,
    val handle: String,
    val campus: String,
    val initials: String,
    val accentHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean,
    val verified: Boolean,
    val isGov: Boolean = false,
    val affiliatedOrg: String?,
    val affiliatedOrgAvatarUrl: String? = null,
    val timeAgo: String,
    val timestampFull: String,
    val category: String = "for-you",
    val body: String,
    @DrawableRes val imageRes: Int? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    val poll: PollData? = null,
    val cashtag: CashtagData? = null,
    val quotedPost: QuotedPostSnapshot? = null,
    val space: SpaceItem? = null,
    val views: Int,
    val likes: Int,
    val liked: Boolean = false,
    val reposts: Int,
    val reposted: Boolean = false,
    val quotes: Int = 0,
    val bookmarks: Int = 0,
    val bookmarked: Boolean = false,
    val replies: List<PulseReplyItem> = emptyList(),
    val parentPostId: String? = null,
    val threadRootId: String? = null,
    val threadPosition: Int = 0,
    val threadChildren: List<PulsePostItem> = emptyList(),
    val isDeleted: Boolean = false,
    val deletedReason: String? = null,
    val topic: String? = null,
    val avgDwellMs: Int = 0,
    val watchCompletions: Int = 0,
    val rewatches: Int = 0,
    val skips: Int = 0,
    val editedAt: String? = null,
    val editCount: Int = 0,
    val createdAtIso: String = "",
) {
    val effectiveMedia: List<PostMediaItem>
        get() = if (mediaItems.isNotEmpty()) mediaItems else imageRes?.let { listOf(PostMediaItem(it)) } ?: emptyList()
}

@Immutable
data class SquadCommentItem(
    val id: String,
    val authorId: String = "",
    val author: String,
    val campus: String,
    val timeAgo: String,
    val body: String,
    val mediaUrl: String? = null,
    val linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    val score: Int,
    val userVote: Int = 0,
    val liked: Boolean = false,
    val reposted: Boolean = false,
    val reposts: Int = 0,
    val bookmarked: Boolean = false,
    val quotes: Int = 0,
    val isOp: Boolean = false,
    val anonymousMask: Boolean = false,
    val authorAvatarUrl: String? = null,
    val authorIsSquare: Boolean = false,
    val authorVerified: Boolean = false,
    val authorIsGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val children: List<SquadCommentItem> = emptyList(),
    val editedAt: String? = null,
    val editCount: Int = 0,
)

@Immutable
data class SquadThreadItem(
    val id: String,
    val community: String,
    val communityMono: String,
    val communityBg: Long,
    @DrawableRes val communityAvatarRes: Int? = null,
    val communityAvatarUrl: String? = null,
    val author: String,
    val authorAvatarUrl: String? = null,
    val authorIsSquare: Boolean = false,
    val authorVerified: Boolean = false,
    val authorIsGov: Boolean = false,
    val campus: String,
    val timeAgo: String,
    val flair: String,
    val flairId: String? = null,
    val flairColor: String? = null,
    val flairTextColor: String? = null,
    val anonymousMask: Boolean,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val title: String,
    val body: String,
    @DrawableRes val imageRes: Int? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    val score: Int,
    val downvotes: Int = 0,
    val userVote: Int = 0,
    val joined: Boolean = false,
    val bookmarked: Boolean = false,
    val reposts: Int = 0,
    val reposted: Boolean = false,
    val commentCount: Int,
    val comments: List<SquadCommentItem> = emptyList(),
    val crosspostedTo: String? = null,
    val crosspostSourceId: String? = null,
    val crosspostOriginCommunity: String? = null,
    val crosspostOriginAuthor: String? = null,
    val isDeleted: Boolean = false,
    val deletedReason: String? = null,
    val views: Int = 0,
    val avgDwellMs: Int = 0,
    val skips: Int = 0,
    val editedAt: String? = null,
    val editCount: Int = 0,
    val createdAtIso: String = "",
) {
    val effectiveMedia: List<PostMediaItem>
        get() = if (mediaItems.isNotEmpty()) mediaItems else imageRes?.let { listOf(PostMediaItem(it)) } ?: emptyList()
}

@Immutable
data class VibePeerItem(
    val id: String,
    val name: String,
    val handle: String = "",
    val campus: String,
    val course: String,
    val level: String,
    val initials: String,
    val accentHex: Long,
    @DrawableRes val posterRes: Int? = null,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val posterUrl: String? = null,
    val interest: String,
    val icebreaker: String,
    val verified: Boolean = true,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val isAnonymous: Boolean = false,
)

@Immutable
data class ReelCommentItem(
    val id: String,
    val authorId: String = "",
    val user: String,
    val initials: String,
    val accentHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val text: String,
    val mediaUrl: String? = null,
    val timeAgo: String,
    val likes: Int,
    val liked: Boolean = false,
    val reposts: Int = 0,
    val reposted: Boolean = false,
    val bookmarks: Int = 0,
    val bookmarked: Boolean = false,
    val quotes: Int = 0,
    val isCreator: Boolean = false,
    val isVerified: Boolean = false,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val likedByCreator: Boolean = false,
    val replies: List<ReelCommentItem> = emptyList(),
    val editedAt: String? = null,
    val editCount: Int = 0,
    val anonymousMask: Boolean = false,
)

@Immutable
data class BookmarkedCommentItem(
    val id: String,
    val postId: String,
    val postKind: String,
    val postBody: String,
    val postAuthorHandle: String,
    val authorName: String,
    val handle: String,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val body: String,
    val likes: Int = 0,
    val reposts: Int = 0,
    val quotes: Int = 0,
    val viewerLiked: Boolean = false,
    val viewerReposted: Boolean = false,
    val timeAgo: String = "",
)

@Immutable
data class RepostedCommentItem(
    val id: String,
    val repostKey: String,
    val reposterHandle: String,
    val reposterName: String,
    val repostedAt: String = "",
    val parentPostId: String,
    val parentPostKind: String = "pulse",
    val parentCommunitySlug: String? = null,
    val parentPostSnippet: String = "",
    val parentPostAuthorHandle: String = "",
    val authorName: String,
    val handle: String,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val isOrg: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val body: String,
    val mediaUrl: String? = null,
    val timeAgo: String = "",
    val likes: Int = 0,
    val reposts: Int = 0,
    val quotes: Int = 0,
    val liked: Boolean = false,
    val reposted: Boolean = false,
    val bookmarked: Boolean = false,
)

@Immutable
data class ReelCardItem(
    val id: String,
    val creatorName: String = "",
    val creatorHandle: String,
    val creatorInitials: String,
    val creatorColor: Long,
    @DrawableRes val creatorAvatarRes: Int? = null,
    val creatorAvatarUrl: String? = null,
    val creatorVerified: Boolean = false,
    val creatorIsOrg: Boolean = false,
    val creatorIsGov: Boolean = false,
    val creatorIsSquare: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val campus: String,
    val badge: String,
    val caption: String,
    val soundTitle: String,
    val backdropHex: Long,
    @DrawableRes val posterRes: Int? = null,
    val posterUrl: String? = null,
    val videoUrl: String? = null,
    val thumbnailUrl: String? = null,
    @DrawableRes val opponentPosterRes: Int? = null,
    val opponentPosterUrl: String? = null,
    val isLivePk: Boolean,
    val hostScore: Int = 0,
    val opponentCampus: String = "",
    val opponentScore: Int = 0,
    val likes: Int,
    val liked: Boolean = false,
    val bookmarked: Boolean = false,
    val shares: Int = 0,
    val commentCount: Int = 0,
    val timeAgo: String = "",
    val comments: List<ReelCommentItem> = emptyList(),
    val friendRepostAuthor: String? = null,
    val friendRepostInitials: String? = null,
    val friendRepostColor: Long = 0xFF3730A3,
    @DrawableRes val friendRepostAvatarRes: Int? = null,
    val friendRepostAvatarUrl: String? = null,
    val friendRepostIsSquare: Boolean = false,
    val friendRepostNote: String? = null,
    val views: Int = 0,
    val avgDwellMs: Int = 0,
    val watchCompletions: Int = 0,
    val rewatches: Int = 0,
    val skips: Int = 0,
    val editedAt: String? = null,
    val editCount: Int = 0,
)

enum class SubscriptionTier(val label: String, val isOrg: Boolean = false, val isGov: Boolean = false) {
    FREE("Free"),
    PREMIUM("Premium"),
    PREMIUM_PRO("Premium Pro"),
    GOV_SCHOOL("Campus & SUG Official", isOrg = false, isGov = true),
    ORG_STARTER("Starter Org", isOrg = true),
    ORG_GROWTH("Growth Business", isOrg = true),
    ORG_SCALE("Scale Enterprise", isOrg = true),
    ORG_CUSTOM("Custom Enterprise", isOrg = true),
}

data class ChatReactionItem(
    val emoji: String,
    val count: Int,
    val reacted: Boolean = false,
)

data class ReplyRef(
    val author: String,
    val text: String,
    val messageId: String = "",
    val authorVerified: Boolean = false,
    val authorIsOrg: Boolean = false,
    val authorIsGov: Boolean = false,
    val authorAffiliatedOrg: String? = null,
    val authorAffiliatedOrgAvatarUrl: String? = null,
)

@Immutable
data class MessageReaderItem(
    val userId: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val readAt: String = "",
)

fun SubscriptionTier.maxPinnedMessages(): Int = when (this) {
    SubscriptionTier.FREE -> 5
    SubscriptionTier.PREMIUM -> 8
    else -> 12
}

fun SubscriptionTier.maxPinnedChats(): Int = when (this) {
    SubscriptionTier.FREE -> 3
    SubscriptionTier.PREMIUM -> 5
    else -> 10
}

@Immutable
data class StoryReplyAttachment(
    val storyId: String = "",
    val authorName: String = "",
    val authorHandle: String = "",
    val slideType: String = "photo", // "photo" | "video" | "text"
    val mediaUrl: String? = null,
    val caption: String = "",
    val textOverlay: String = "",
    val bgHexStart: Long = 0xFF141720,
    val bgHexEnd: Long = 0xFF281816,
)

@Immutable
data class ChatAttachment(
    val kind: String = "", // "video" | "location" | "post"
    val thumbnailUrl: String? = null,
    val durationLabel: String? = null,
    val label: String? = null,
    val address: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val postId: String? = null,
    val postKind: String? = null,
    val authorName: String? = null,
    val authorHandle: String? = null,
    val authorAvatarUrl: String? = null,
    val authorIsSquare: Boolean = false,
    val authorVerified: Boolean = false,
    val authorIsGov: Boolean = false,
    val authorAffiliatedOrg: String? = null,
    val authorAffiliatedOrgAvatarUrl: String? = null,
    val body: String? = null,
    val mediaUrl: String? = null,
    val isVideo: Boolean = false,
    val amountKobo: Long = 0L,
    val reference: String? = null,
    val note: String? = null,
    val senderHandle: String? = null,
    val recipientHandle: String? = null,
)

data class ChatMessageItem(
    val id: String,
    val sender: String, // "me" | "them" | "system"
    val senderId: String? = null,
    val senderName: String? = null,
    val senderAvatarUrl: String? = null,
    val senderIsSquare: Boolean = false,
    val senderVerified: Boolean = false,
    val senderIsOrg: Boolean = false,
    val senderIsGov: Boolean = false,
    val senderAffiliatedOrg: String? = null,
    val senderAffiliatedOrgAvatarUrl: String? = null,
    val text: String,
    val time: String,
    val isVoiceNote: Boolean = false,
    val voiceDuration: String? = null,
    val mediaUrl: String? = null,
    val mediaType: String? = null, // "image" | "video" | "audio"
    val linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    val attachment: ChatAttachment? = null,
    val reactions: List<String> = emptyList(),
    val discordReactions: List<ChatReactionItem> = emptyList(),
    val replyTo: ReplyRef? = null,
    val storyReply: StoryReplyAttachment? = null,
    val edited: Boolean = false,
    val unsent: Boolean = false,
    val status: String = "seen", // "sent" | "delivered" | "seen"
    val createdAtIso: String = "",
)

data class DiscordChannelItem(
    val id: String,
    val name: String,
    val type: String, // "text" | "voice" | "announcement"
    val topic: String,
    val unread: Int = 0,
    val activeCount: Int = 0,
    val messages: List<ChatMessageItem> = emptyList(),
)

data class DiscordServerItem(
    val id: String,
    val name: String,
    val initials: String,
    val colorHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val onlineCount: Int,
    val memberCount: Int,
    val verifiedOrg: Boolean = false,
    val channels: List<DiscordChannelItem> = emptyList(),
)

data class MarketTraderMessageItem(
    val id: String,
    val author: String,
    val handle: String,
    val initials: String,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val colorHex: Long,
    val text: String,
    val time: String,
    val shares: Double,
    val pnlPct: Int,
)

@Immutable
data class PostMarketAssetItem(
    val id: String,
    val ticker: String,
    val postSnippet: String,
    val authorName: String,
    val authorHandle: String,
    val authorInitials: String,
    @DrawableRes val authorAvatarRes: Int? = null,
    val authorAvatarUrl: String? = null,
    val authorIsSquare: Boolean = false,
    val authorColorHex: Long,
    val authorTier: SubscriptionTier,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val campus: String,
    val sharesSupply: Double,
    val heatScore: Int,
    val ageHours: Double,
    val priceFloorKz: Double = 0.10,
    val change24hPct: Double,
    val volumeKz: Double,
    val holders: Int,
    val ownedShares: Double,
    val avgEntryKz: Double,
    val sparkline: List<Float>,
    val views: Int,
    val category: String, // "trending" | "early" | "campus"
    @DrawableRes val mediaRes: Int? = null,
    val mediaUrl: String? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val thumbnailUrl: String? = null,
    val mediaCount: Int = 0,
    val isVideo: Boolean = false,
    val videoDurationLabel: String = "",
    val postKind: String = "pulse", // "pulse" | "squad" | "reel"
    val traderChat: List<MarketTraderMessageItem> = emptyList(),
)

data class WalletTransactionItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val amountKz: Double,
    val category: String, // "claims" | "market" | "royalties"
    val timeAgo: String,
    val pending: Boolean = false,
)

data class CampusInfo(
    val code: String,
    val fullName: String,
    val city: String,
    val studentsCount: String,
    val category: String = "Federal",
    val institutionType: String = "University",
    val logoUrl: String = "",
)

data class InspirationTrendItem(
    val id: String,
    val tag: String,
    val title: String,
    val hook: String,
    val sound: String,
    val growthLabel: String,
    val postsCount: String,
)

@Immutable
data class CommunityItem(
    val slug: String,
    val name: String,
    val description: String = "",
    val rules: List<String> = emptyList(),
    val campus: String = "ALL",
    val accentHex: Long = 0xFFFF4F04,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val creatorId: String? = null,
    val membersCount: Int = 0,
    val joined: Boolean = false,
    val isAdmin: Boolean = false,
    val isPrivate: Boolean = false,
    val requirePostFlair: Boolean = false,
)

@Immutable
data class CommunityFlairItem(
    val id: String,
    val communitySlug: String,
    val name: String,
    val bgColor: String = "#FF4F04",
    val textColor: String = "#FFFFFF",
    val emoji: String? = null,
    val modOnly: Boolean = false,
    val sortOrder: Int = 0,
) {
    companion object {
        fun fromJson(obj: org.json.JSONObject): CommunityFlairItem = CommunityFlairItem(
            id = obj.optString("id"),
            communitySlug = obj.optString("community_slug"),
            name = obj.optString("name"),
            bgColor = obj.optString("bg_color", "#FF4F04").ifBlank { "#FF4F04" },
            textColor = obj.optString("text_color", "#FFFFFF").ifBlank { "#FFFFFF" },
            emoji = obj.optString("emoji").takeIf { it.isNotBlank() && it != "null" },
            modOnly = obj.optBoolean("mod_only", false),
            sortOrder = obj.optInt("sort_order", 0),
        )
    }
}

@Immutable
data class ProfileReplyAuthor(
    val id: String = "",
    val handle: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val isGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
) {
    companion object {
        fun fromJson(obj: org.json.JSONObject?): ProfileReplyAuthor? {
            if (obj == null) return null
            val handle = obj.optString("handle").takeIf { it.isNotBlank() && it != "null" } ?: return null
            val tier = obj.optString("account_tier", "free")
            val shape = obj.optString("avatar_shape", "circle")
            val vs = obj.optString("verified_since").takeIf { it.isNotBlank() && it != "null" }
            return ProfileReplyAuthor(
                id = obj.optString("id").takeIf { it != "null" }.orEmpty(),
                handle = handle,
                displayName = obj.optString("display_name").takeIf { it.isNotBlank() && it != "null" } ?: handle,
                avatarUrl = obj.optString("avatar_url").takeIf { it.isNotBlank() && it != "null" },
                isSquareAvatar = tier.startsWith("org_") && shape == "square",
                verified = vs != null || tier != "free",
                isGov = tier == "gov_school" || tier == "gov",
                affiliatedOrg = if (tier != "free") obj.optString("affiliated_org").takeIf { it.isNotBlank() && it != "null" } else null,
                affiliatedOrgAvatarUrl = if (tier != "free") obj.optString("affiliated_org_avatar_url").takeIf { it.isNotBlank() && it != "null" } else null,
            )
        }
    }
}

@Immutable
data class ProfileReplyThreadItem(
    val replyId: String,
    val postId: String,
    val parentCommentId: String? = null,
    val body: String,
    val mediaUrl: String? = null,
    val createdAt: String = "",
    val likesCount: Int = 0,
    val repostsCount: Int = 0,
    val bookmarksCount: Int = 0,
    val quotesCount: Int = 0,
    val author: ProfileReplyAuthor,
    val parentPostKind: String = "pulse",
    val parentCommunitySlug: String? = null,
    val parentPostTitle: String? = null,
    val parentPostBody: String = "",
    val parentPostFlair: String? = null,
    val parentPostFlairColor: String? = null,
    val parentPostFlairTextColor: String? = null,
    val parentPostCreatedAt: String = "",
    val parentPostDeleted: Boolean = false,
    val parentPostDeletedReason: String? = null,
    val parentPostAuthor: ProfileReplyAuthor? = null,
    val parentPostMediaUrl: String? = null,
    val parentCommentBody: String? = null,
    val parentCommentCreatedAt: String? = null,
    val parentCommentDeleted: Boolean = false,
    val parentCommentAuthor: ProfileReplyAuthor? = null,
    val hiddenRepliesCount: Int = 0,
    val parentCommentReplyToHandle: String? = null,
    val hiddenReplyAuthors: List<ProfileReplyAuthor> = emptyList(),
) {
    companion object {
        fun fromJson(obj: org.json.JSONObject): ProfileReplyThreadItem? {
            val replyId = obj.optString("reply_id").takeIf { it.isNotBlank() && it != "null" } ?: return null
            val postId = obj.optString("post_id").takeIf { it.isNotBlank() && it != "null" } ?: return null
            val pp = obj.optJSONObject("parent_post")
            val pc = obj.optJSONObject("parent_comment")
            val author = ProfileReplyAuthor.fromJson(obj.optJSONObject("author")) ?: return null
            val ppMedia = pp?.optJSONArray("media_json")
            val firstMediaUrl = ppMedia?.optJSONObject(0)?.let {
                it.optString("thumbnail_url").takeIf { s -> s.isNotBlank() && s != "null" }
                    ?: it.optString("url").takeIf { s -> s.isNotBlank() && s != "null" }
            }
            return ProfileReplyThreadItem(
                replyId = replyId,
                postId = postId,
                parentCommentId = obj.optString("parent_comment_id").takeIf { it.isNotBlank() && it != "null" },
                body = obj.optString("body", ""),
                mediaUrl = obj.optString("media_url").takeIf { it.isNotBlank() && it != "null" },
                createdAt = obj.optString("created_at", ""),
                likesCount = obj.optInt("likes_count", 0),
                repostsCount = obj.optInt("reposts_count", 0),
                bookmarksCount = obj.optInt("bookmarks_count", 0),
                quotesCount = obj.optInt("quotes_count", 0),
                author = author,
                parentPostKind = pp?.optString("kind", "pulse")?.ifBlank { "pulse" } ?: "pulse",
                parentCommunitySlug = pp?.optString("community_slug")?.takeIf { it.isNotBlank() && it != "null" },
                parentPostTitle = pp?.optString("title")?.takeIf { it.isNotBlank() && it != "null" },
                parentPostBody = pp?.optString("body", "").orEmpty(),
                parentPostFlair = pp?.optString("flair")?.takeIf { it.isNotBlank() && it != "null" },
                parentPostFlairColor = pp?.optString("flair_color")?.takeIf { it.isNotBlank() && it != "null" },
                parentPostFlairTextColor = pp?.optString("flair_text_color")?.takeIf { it.isNotBlank() && it != "null" },
                parentPostCreatedAt = pp?.optString("created_at", "").orEmpty(),
                parentPostDeleted = pp?.optBoolean("deleted", false) ?: false,
                parentPostDeletedReason = pp?.optString("deleted_reason")?.takeIf { it.isNotBlank() && it != "null" },
                parentPostAuthor = ProfileReplyAuthor.fromJson(pp?.optJSONObject("author")),
                parentPostMediaUrl = firstMediaUrl,
                parentCommentBody = pc?.optString("body")?.takeIf { it.isNotBlank() && it != "null" },
                parentCommentCreatedAt = pc?.optString("created_at")?.takeIf { it.isNotBlank() && it != "null" },
                parentCommentDeleted = pc?.optBoolean("deleted", false) ?: false,
                parentCommentAuthor = ProfileReplyAuthor.fromJson(pc?.optJSONObject("author")),
                hiddenRepliesCount = obj.optInt("hidden_replies_count", 0),
                parentCommentReplyToHandle = obj.optString("parent_comment_reply_to_handle").takeIf { it.isNotBlank() && it != "null" },
                hiddenReplyAuthors = buildList {
                    val haArr = obj.optJSONArray("hidden_reply_authors")
                    if (haArr != null) {
                        for (i in 0 until haArr.length()) {
                            ProfileReplyAuthor.fromJson(haArr.optJSONObject(i))?.let { add(it) }
                        }
                    }
                },
            )
        }
    }
}

@Immutable
data class AnalyticsSeriesPoint(
    val label: String,
    val impressions: Int,
    val engagements: Int,
    val profileVisits: Int,
    val newFollowers: Int,
    val likes: Int,
    val replies: Int,
    val reposts: Int,
    val bookmarks: Int,
)

@Immutable
data class PostAnalyticsModel(
    val postId: String,
    val kind: String,
    val title: String?,
    val body: String,
    val mediaUrl: String?,
    val communitySlug: String?,
    val flair: String?,
    val flairColor: String?,
    val flairTextColor: String?,
    val publishedAt: String,
    val authorName: String,
    val authorHandle: String,
    val authorAvatarUrl: String?,
    val authorIsSquare: Boolean,
    val authorVerified: Boolean,
    val authorIsGov: Boolean,
    val authorAffiliatedOrg: String?,
    val authorAffiliatedOrgAvatarUrl: String?,
    val impressions: Int,
    val engagements: Int,
    val engagementRate: Double,
    val likes: Int,
    val upvotes: Int,
    val downvotes: Int,
    val score: Int,
    val replies: Int,
    val reposts: Int,
    val quotes: Int,
    val bookmarks: Int,
    val detailExpands: Int,
    val profileVisits: Int,
    val linkClicks: Int,
    val newFollowers: Int,
    val avgDwellSec: Double,
    val watchCompletions: Int,
    val series: List<Pair<String, Int>>,
    val soundTitle: String? = null,
    val campus: String? = null,
    val anonymousMask: Boolean = false,
    val communityIconUrl: String? = null,
) {
    companion object {
        fun fromJson(obj: org.json.JSONObject): PostAnalyticsModel {
            val postObj = obj.optJSONObject("post") ?: org.json.JSONObject()
            val authObj = postObj.optJSONObject("author") ?: org.json.JSONObject()
            val mediaArr = postObj.optJSONArray("media_json")
            val mediaUrl = mediaArr?.optJSONObject(0)?.let {
                it.optString("thumbnail_url").takeIf { s -> s.isNotBlank() && s != "null" }
                    ?: it.optString("url").takeIf { s -> s.isNotBlank() && s != "null" }
            }
            val tier = authObj.optString("account_tier", "free")
            val shape = authObj.optString("avatar_shape", "circle")
            val vs = authObj.optString("verified_since").takeIf { it.isNotBlank() && it != "null" }
            val sArr = obj.optJSONArray("series")
            val pts = buildList {
                if (sArr != null) {
                    for (i in 0 until sArr.length()) {
                        sArr.optJSONObject(i)?.let {
                            add(it.optString("label") to it.optInt("impressions", it.optInt("views", 0)))
                        }
                    }
                }
            }
            return PostAnalyticsModel(
                postId = postObj.optString("id"),
                kind = postObj.optString("kind", "pulse"),
                title = postObj.optString("title").takeIf { it.isNotBlank() && it != "null" },
                body = postObj.optString("body", ""),
                mediaUrl = mediaUrl,
                communitySlug = postObj.optString("community_slug").takeIf { it.isNotBlank() && it != "null" },
                flair = postObj.optString("flair").takeIf { it.isNotBlank() && it != "null" },
                flairColor = postObj.optString("flair_color").takeIf { it.isNotBlank() && it != "null" },
                flairTextColor = postObj.optString("flair_text_color").takeIf { it.isNotBlank() && it != "null" },
                publishedAt = postObj.optString("published_at", postObj.optString("created_at", "")),
                authorName = authObj.optString("display_name").ifBlank { authObj.optString("handle", "You") },
                authorHandle = authObj.optString("handle", ""),
                authorAvatarUrl = authObj.optString("avatar_url").takeIf { it.isNotBlank() && it != "null" },
                authorIsSquare = tier.startsWith("org_") && shape == "square",
                authorVerified = vs != null || tier != "free",
                authorIsGov = tier == "gov_school" || tier == "gov",
                authorAffiliatedOrg = if (tier != "free") authObj.optString("affiliated_org").takeIf { it.isNotBlank() && it != "null" } else null,
                authorAffiliatedOrgAvatarUrl = if (tier != "free") authObj.optString("affiliated_org_avatar_url").takeIf { it.isNotBlank() && it != "null" } else null,
                impressions = obj.optInt("impressions", obj.optInt("views", 0)),
                engagements = obj.optInt("engagements", 0),
                engagementRate = obj.optDouble("engagement_rate", 0.0),
                likes = obj.optInt("likes", 0),
                upvotes = obj.optInt("upvotes", 0),
                downvotes = obj.optInt("downvotes", 0),
                score = obj.optInt("score", 0),
                replies = obj.optInt("replies", 0),
                reposts = obj.optInt("reposts", 0),
                quotes = obj.optInt("quotes", 0),
                bookmarks = obj.optInt("bookmarks", 0),
                detailExpands = obj.optInt("detail_expands", 0),
                profileVisits = obj.optInt("profile_visits", 0),
                linkClicks = obj.optInt("link_clicks", 0),
                newFollowers = obj.optInt("new_followers", 0),
                avgDwellSec = obj.optDouble("avg_dwell_sec", 0.0),
                watchCompletions = obj.optInt("watch_completions", 0),
                series = pts,
                soundTitle = postObj.optString("sound_title").takeIf { it.isNotBlank() && it != "null" },
                campus = postObj.optString("campus").takeIf { it.isNotBlank() && it != "null" },
                anonymousMask = postObj.optBoolean("anonymous_mask", false),
                communityIconUrl = postObj.optString("community_icon_url").takeIf { it.isNotBlank() && it != "null" },
            )
        }
    }
}

@Immutable
data class TopPostAnalyticsItem(
    val id: String,
    val kind: String,
    val title: String?,
    val body: String,
    val views: Int,
    val likes: Int,
    val replies: Int,
    val reposts: Int,
    val bookmarks: Int,
    val engagements: Int,
    val engagementRate: Double,
    val mediaUrl: String?,
    val createdAt: String,
    val communitySlug: String? = null,
    val communityIconUrl: String? = null,
    val flair: String? = null,
    val flairColor: String? = null,
    val flairTextColor: String? = null,
    val soundTitle: String? = null,
    val campus: String? = null,
    val anonymousMask: Boolean = false,
    val upvotes: Int = 0,
    val downvotes: Int = 0,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val editedAt: String? = null,
    val editCount: Int = 0,
)

@Immutable
data class ChatThreadItem(
    val id: String,
    val type: String,
    val name: String,
    val subtitle: String,
    val initials: String,
    val accentHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val avatarUrl: String? = null,
    val bannerUrl: String? = null,
    val description: String = "",
    val rules: List<String> = emptyList(),
    val inviteCode: String? = null,
    val isPublic: Boolean = true,
    val isAdmin: Boolean = false,
    val creatorId: String? = null,
    val isSquareAvatar: Boolean = false,
    val verified: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val peerUserId: String? = null,
    val peerHandle: String? = null,
    val isGov: Boolean = false,
    val online: Boolean = false,
    val encrypted: Boolean,
    val unread: Int,
    val lastTime: String,
    val memberCount: Int = 0,
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val pinnedMessageIds: List<String> = emptyList(),
    val isGlobalSquare: Boolean = false,
    val slowModeSeconds: Int = 0,
    val isReadOnly: Boolean = false,
    val myRole: String = "member",
    val mutedUntil: String? = null,
    val notifyMemberJoins: Boolean = true,
    val lastActivityAtMs: Long = 0L,
    val pinnedAtMs: Long = 0L,
    val messages: List<ChatMessageItem> = emptyList(),
)

fun formatSlowModeLabel(seconds: Int): String = when {
    seconds <= 0 -> "Off"
    seconds >= 60 && seconds % 60 == 0 -> "${seconds / 60}m"
    else -> "${seconds}s"
}

fun isSlowModeExempt(isGroupAdmin: Boolean, isGlobalSquare: Boolean, myRole: String): Boolean {
    if (isGroupAdmin) return true
    val r = myRole.lowercase()
    return r == "owner" || r == "admin" || (isGlobalSquare && r == "mod")
}

data class ExCoinAssetItem(
    val id: String,
    val ticker: String,
    val title: String,
    val creator: String,
    val priceNgn: Int,
    val changePct: Float,
    val owned: Int,
    val sparkline: List<Float>,
)

data class AiAgentSwitchItem(
    val key: String,
    val label: String,
    val description: String,
    val enabled: Boolean = false,
)

data class NotificationPrefs(
    val pushEnabled: Boolean = true,
    val posts: Boolean = true,
    val suggestedPosts: Boolean = true,
    val communityPosts: Boolean = true,
    val mentionsReplies: Boolean = true,
    val likesReposts: Boolean = true,
    val newFollowers: Boolean = true,
    val contactJoined: Boolean = true,
    val profileVisits: Boolean = true,
    val directMessages: Boolean = true,
    val vibeCalls: Boolean = true,
    val liveSpaces: Boolean = true,
    val campusHighlights: Boolean = true,
    val walletMonetization: Boolean = true,
    val accountAlerts: Boolean = true,
    val draftReminders: Boolean = true,
) {
    fun allowsKind(kind: String): Boolean = when (kind.lowercase()) {
        "profile_visit" -> profileVisits
        "mention", "reply", "comment", "comment_reply" -> mentionsReplies
        "like", "repost", "quote", "story_like", "comment_like" -> likesReposts
        "follow" -> newFollowers
        "contact_joined" -> contactJoined
        "message", "message_reaction", "pinned_message", "group_join", "dm_typing" -> directMessages
        "vibe", "call", "missed_call" -> vibeCalls
        "live", "space" -> liveSpaces
        "post", "scheduled_published" -> posts
        "suggested_post", "suggested" -> suggestedPosts
        "community_post" -> communityPosts
        "campus", "community_join" -> campusHighlights
        "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward" -> walletMonetization
        "verification", "affiliate", "account" -> accountAlerts
        "draft_reminder" -> draftReminders
        else -> true
    }

    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("push_enabled", pushEnabled)
        .put("posts", posts)
        .put("suggested_posts", suggestedPosts)
        .put("community_posts", communityPosts)
        .put("mentions_replies", mentionsReplies)
        .put("likes_reposts", likesReposts)
        .put("new_followers", newFollowers)
        .put("contact_joined", contactJoined)
        .put("profile_visits", profileVisits)
        .put("direct_messages", directMessages)
        .put("vibe_calls", vibeCalls)
        .put("live_spaces", liveSpaces)
        .put("campus_highlights", campusHighlights)
        .put("wallet_monetization", walletMonetization)
        .put("account_alerts", accountAlerts)
        .put("draft_reminders", draftReminders)

    companion object {
        fun fromJson(obj: org.json.JSONObject?): NotificationPrefs {
            if (obj == null) return NotificationPrefs()
            return NotificationPrefs(
                pushEnabled = obj.optBoolean("push_enabled", true),
                posts = obj.optBoolean("posts", true),
                suggestedPosts = obj.optBoolean(
                    "suggested_posts",
                    obj.optBoolean("suggested", true),
                ),
                communityPosts = obj.optBoolean("community_posts", true),
                mentionsReplies = obj.optBoolean("mentions_replies", true),
                likesReposts = obj.optBoolean("likes_reposts", true),
                newFollowers = obj.optBoolean("new_followers", true),
                contactJoined = obj.optBoolean("contact_joined", true),
                profileVisits = obj.optBoolean("profile_visits", true),
                directMessages = obj.optBoolean("direct_messages", true),
                vibeCalls = obj.optBoolean("vibe_calls", true),
                liveSpaces = obj.optBoolean("live_spaces", true),
                campusHighlights = obj.optBoolean("campus_highlights", true),
                walletMonetization = obj.optBoolean("wallet_monetization", true),
                accountAlerts = obj.optBoolean("account_alerts", true),
                draftReminders = obj.optBoolean("draft_reminders", true),
            )
        }
    }
}

data class NotificationItem(
    val id: String,
    val type: String,
    val category: String,
    val actorName: String,
    val actorHandle: String,
    val actorInitials: String,
    val accentHex: Long,
    @DrawableRes val avatarRes: Int? = null,
    val actorAvatarUrl: String? = null,
    val actorIsSquare: Boolean = false,
    val actorVerified: Boolean = false,
    val actorIsGov: Boolean = false,
    val affiliatedOrg: String? = null,
    val affiliatedOrgAvatarUrl: String? = null,
    val title: String,
    val body: String,
    val timeAgo: String,
    val read: Boolean = false,
    val actorId: String? = null,
    val targetTab: String? = null,
    val targetPostId: String? = null,
    val targetCommentId: String? = null,
    val targetConversationId: String? = null,
    val targetCommunitySlug: String? = null,
    val targetDraftId: String? = null,
    val metadataJson: org.json.JSONObject? = null,
    val postMediaUrl: String? = null,
    val postMediaCount: Int = 0,
    val postMediaIsVideo: Boolean = false,
    val stickerUrl: String? = null,
    val mediaType: String? = null,
    val customEmojiUrl: String? = null,
)

data class DraftThreadItemPayload(
    val body: String = "",
    val mediaUrls: List<String> = emptyList(),
    val id: String? = null,
) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .apply {
            if (!id.isNullOrBlank()) put("id", id)
        }
        .put("text", body)
        .put(
            "media_items",
            org.json.JSONArray().apply {
                mediaUrls.forEach { u ->
                    val isVid = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u)
                    put(
                        org.json.JSONObject()
                            .put("url", u)
                            .put("type", if (isVid) "video" else "image"),
                    )
                }
            },
        )

    companion object {
        fun fromJson(obj: org.json.JSONObject?): DraftThreadItemPayload {
            if (obj == null) return DraftThreadItemPayload()
            val arr = obj.optJSONArray("media_items")
                ?: obj.optJSONArray("media_urls")
                ?: obj.optJSONArray("media_json")
            val urls = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val entry = arr.opt(i)
                        val s = when (entry) {
                            is org.json.JSONObject -> entry.optString("url").orEmpty().trim()
                            is String -> entry.trim()
                            else -> ""
                        }
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
            val textVal = obj.optString("text", "").ifBlank { obj.optString("body", "") }
            val idVal = obj.optString("id").takeIf { it.isNotBlank() && it != "null" }
            return DraftThreadItemPayload(
                body = textVal,
                mediaUrls = urls,
                id = idVal,
            )
        }
    }
}

data class PostDraftItem(
    val id: String,
    val kind: String = "pulse",
    val title: String? = null,
    val body: String = "",
    val communitySlug: String? = null,
    val flair: String? = null,
    val flairId: String? = null,
    val replyPolicy: String = "everyone",
    val mediaUrls: List<String> = emptyList(),
    val threadItems: List<DraftThreadItemPayload> = emptyList(),
    val pollJson: org.json.JSONObject? = null,
    val linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    val reminderAt: String? = null,
    val reminderEnabled: Boolean = false,
    val updatedAt: String = "",
) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", id)
        put("kind", kind)
        if (!title.isNullOrBlank()) put("title", title)
        put("body", body)
        if (!communitySlug.isNullOrBlank()) put("community_slug", communitySlug)
        if (!flair.isNullOrBlank()) put("flair", flair)
        if (!flairId.isNullOrBlank()) put("flair_id", flairId)
        put("reply_policy", normalizeDraftReplyPolicy(replyPolicy))
        put("media_urls", org.json.JSONArray(mediaUrls))
        put("thread_items", org.json.JSONArray().apply { threadItems.forEach { put(it.toJson()) } })
        if (pollJson != null) put("poll_json", pollJson)
        if (linkPreview != null) put("link_preview_json", linkPreview.toJsonObject())
        if (!reminderAt.isNullOrBlank()) put("reminder_at", reminderAt)
        put("reminder_enabled", reminderEnabled)
        if (updatedAt.isNotBlank()) put("updated_at", updatedAt)
    }

    companion object {
        fun normalizeDraftReplyPolicy(raw: String?): String = when (raw?.trim()?.lowercase()) {
            "following" -> "following"
            "verified" -> "verified"
            "mentioned", "mentions" -> "mentions"
            else -> "everyone"
        }

        fun fromJson(obj: org.json.JSONObject): PostDraftItem {
            val mediaArr = obj.optJSONArray("media_urls") ?: obj.optJSONArray("media_json")
            val media = buildList {
                if (mediaArr != null) {
                    for (i in 0 until mediaArr.length()) {
                        val entry = mediaArr.opt(i)
                        val s = when (entry) {
                            is org.json.JSONObject -> entry.optString("url").orEmpty().trim()
                            is String -> entry.trim()
                            else -> ""
                        }
                        if (s.isNotEmpty()) add(s)
                    }
                }
            }
            val threadArr = obj.optJSONArray("thread_items") ?: obj.optJSONArray("thread_items_json")
            val threads = buildList {
                if (threadArr != null) {
                    for (i in 0 until threadArr.length()) {
                        threadArr.optJSONObject(i)?.let { add(DraftThreadItemPayload.fromJson(it)) }
                    }
                }
            }
            val reminderAtRaw = obj.optString("reminder_at").takeIf { it.isNotBlank() && it != "null" }
            val titleRaw = obj.optString("title").takeIf { it.isNotBlank() && it != "null" }
            val slugRaw = obj.optString("community_slug").takeIf { it.isNotBlank() && it != "null" }
            val flairRaw = obj.optString("flair").takeIf { it.isNotBlank() && it != "null" }
            val flairIdRaw = obj.optString("flair_id").takeIf { it.isNotBlank() && it != "null" }
            val primaryBody = obj.optString("body", "").ifBlank {
                threads.firstOrNull()?.body.orEmpty()
            }
            val primaryMedia = if (media.isNotEmpty()) media else threads.firstOrNull()?.mediaUrls.orEmpty()
            return PostDraftItem(
                id = obj.optString("id"),
                kind = obj.optString("kind", "pulse").ifBlank { "pulse" },
                title = titleRaw,
                body = primaryBody,
                communitySlug = slugRaw,
                flair = flairRaw,
                flairId = flairIdRaw,
                replyPolicy = normalizeDraftReplyPolicy(obj.optString("reply_policy", "everyone")),
                mediaUrls = primaryMedia,
                threadItems = threads,
                pollJson = obj.optJSONObject("poll_json"),
                linkPreview = com.kruz.app.ui.components.KruzLinkPreview.fromJson(obj.optJSONObject("link_preview_json")),
                reminderAt = reminderAtRaw,
                reminderEnabled = obj.optBoolean("reminder_enabled", reminderAtRaw != null),
                updatedAt = obj.optString("updated_at", ""),
            )
        }
    }
}

data class ScheduledPostItem(
    val id: String,
    val kind: String = "pulse",
    val title: String? = null,
    val body: String = "",
    val communitySlug: String? = null,
    val flair: String? = null,
    val flairId: String? = null,
    val replyPolicy: String = "everyone",
    val mediaUrls: List<String> = emptyList(),
    val mediaItems: List<PostMediaItem> = emptyList(),
    val linkPreview: com.kruz.app.ui.components.KruzLinkPreview? = null,
    val anonymousMask: Boolean = false,
    val soundTitle: String? = null,
    val pollJson: org.json.JSONObject? = null,
    val scheduledFor: String = "",
    val status: String = "scheduled",
    val createdAt: String = "",
    val threadItems: List<DraftThreadItemPayload> = emptyList(),
) {
    val resolvedMediaItems: List<PostMediaItem>
        get() = if (mediaItems.isNotEmpty()) mediaItems else mediaUrls.map { u ->
            PostMediaItem(
                url = u,
                isVideo = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(u),
            )
        }

    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("id", id)
        put("kind", kind)
        if (!title.isNullOrBlank()) put("title", title)
        put("body", body)
        if (!communitySlug.isNullOrBlank()) put("community_slug", communitySlug)
        if (!flair.isNullOrBlank()) put("flair", flair)
        if (!flairId.isNullOrBlank()) put("flair_id", flairId)
        put("reply_policy", PostDraftItem.normalizeDraftReplyPolicy(replyPolicy))
        put("media_urls", org.json.JSONArray(mediaUrls))
        if (mediaItems.isNotEmpty()) {
            put(
                "media_json",
                org.json.JSONArray().apply {
                    mediaItems.forEach { m ->
                        if (!m.url.isNullOrBlank()) {
                            put(org.json.JSONObject().put("url", m.url).put("type", if (m.isVideo) "video" else "image"))
                        }
                    }
                },
            )
        }
        if (linkPreview != null) put("link_preview_json", linkPreview.toJsonObject())
        put("anonymous_mask", anonymousMask)
        if (!soundTitle.isNullOrBlank()) put("sound_title", soundTitle)
        if (pollJson != null) put("poll_json", pollJson)
        put("scheduled_for", scheduledFor)
        put("status", status)
        if (createdAt.isNotBlank()) put("created_at", createdAt)
        if (threadItems.isNotEmpty()) {
            put("thread_items", org.json.JSONArray().apply { threadItems.forEach { put(it.toJson()) } })
        }
    }

    companion object {
        fun fromJson(obj: org.json.JSONObject): ScheduledPostItem {
            val mediaArr = obj.optJSONArray("media_json") ?: obj.optJSONArray("media_urls")
            val mediaUrlsList = mutableListOf<String>()
            val parsedMediaItems = mutableListOf<PostMediaItem>()
            val videoExt = Regex("\\.(mp4|mov|webm|mkv|m4v)(\\?|$)", RegexOption.IGNORE_CASE)
            if (mediaArr != null) {
                for (i in 0 until mediaArr.length()) {
                    val entry = mediaArr.opt(i)
                    val (url, isVid) = when (entry) {
                        is org.json.JSONObject -> {
                            val u = entry.optString("url").orEmpty().trim()
                            val t = entry.optString("type").orEmpty().trim().lowercase()
                            u to (t == "video" || videoExt.containsMatchIn(u))
                        }
                        is String -> {
                            val u = entry.trim()
                            u to videoExt.containsMatchIn(u)
                        }
                        else -> "" to false
                    }
                    if (url.isNotEmpty()) {
                        mediaUrlsList.add(url)
                        parsedMediaItems.add(PostMediaItem(url = url, isVideo = isVid))
                    }
                }
            }
            val titleRaw = obj.optString("title").takeIf { it.isNotBlank() && it != "null" }
            val slugRaw = obj.optString("community_slug").takeIf { it.isNotBlank() && it != "null" }
            val flairRaw = obj.optString("flair").takeIf { it.isNotBlank() && it != "null" }
            val flairIdRaw = obj.optString("flair_id").takeIf { it.isNotBlank() && it != "null" }
            val soundRaw = obj.optString("sound_title").takeIf { it.isNotBlank() && it != "null" }
            val parsedLp = com.kruz.app.ui.components.KruzLinkPreview.fromJson(obj.optJSONObject("link_preview_json"))
            val parsedThreadArr = obj.optJSONArray("thread_items") ?: obj.optJSONArray("thread_items_json")
            val parsedThreads = buildList {
                if (parsedThreadArr != null) {
                    for (i in 0 until parsedThreadArr.length()) {
                        parsedThreadArr.optJSONObject(i)?.let { add(DraftThreadItemPayload.fromJson(it)) }
                    }
                }
            }
            return ScheduledPostItem(
                id = obj.optString("id"),
                kind = obj.optString("kind", "pulse").ifBlank { "pulse" },
                title = titleRaw,
                body = obj.optString("body", ""),
                communitySlug = slugRaw,
                flair = flairRaw,
                flairId = flairIdRaw,
                replyPolicy = PostDraftItem.normalizeDraftReplyPolicy(obj.optString("reply_policy", "everyone")),
                mediaUrls = mediaUrlsList,
                mediaItems = parsedMediaItems,
                linkPreview = parsedLp,
                anonymousMask = obj.optBoolean("anonymous_mask", false),
                soundTitle = soundRaw,
                pollJson = obj.optJSONObject("poll_json"),
                scheduledFor = obj.optString("scheduled_for", ""),
                status = obj.optString("status", "scheduled").ifBlank { "scheduled" },
                createdAt = obj.optString("created_at", ""),
                threadItems = parsedThreads,
            )
        }
    }
}

/**
 * Real non-mock runtime configuration & preview container for Kruz Android.
 * Zero fake users, posts, chats, or demo balances exist in production source.
 */
object KruzConfig {
    val campusDirectory: List<CampusInfo> = NIGERIAN_UNIVERSITIES
    val sevenDayKzRewards: List<Int> = listOf(10, 15, 20, 25, 35, 50, 75)
    val defaultAiSwitches: List<AiAgentSwitchItem> = listOf(
        AiAgentSwitchItem("allow_post_media", "allow_post_media", "Let AI agents read uploaded media", false),
        AiAgentSwitchItem("allow_account_profiles", "allow_account_profiles", "Share campus & bio with AI tools", false),
        AiAgentSwitchItem("allow_bio_websites", "allow_bio_websites", "Expose external links from bio", false),
        AiAgentSwitchItem("allow_account_mentions", "allow_account_mentions", "Allow AI access to @mentions", false),
        AiAgentSwitchItem("allow_user_location", "allow_user_location", "Share approximate campus location", false),
    )
}

/** Test-only data holder passed by Robolectric screenshot tests; null in production builds. */
data class KruzPreviewData(
    val userName: String = "",
    val userHandle: String = "",
    val userBio: String = "",
    val userDept: String = "",
    val userLevel: String = "",
    val userLocation: String = "",
    val userWebsite: String = "",
    @DrawableRes val userAvatarRes: Int? = null,
    @DrawableRes val userBannerRes: Int? = null,
    val subscriptionTier: SubscriptionTier = SubscriptionTier.FREE,
    val affiliatedOrg: String? = null,
    val followingCount: Int = 0,
    val followersCount: Int = 0,
    val karmaCount: Int = 0,
    val composeInitialMediaRes: Int? = null,
    val composeInitialThreadDrafts: List<com.kruz.app.ui.screens.ComposeThreadEntry>? = null,
    val posts: List<PulsePostItem> = emptyList(),
    val threads: List<SquadThreadItem> = emptyList(),
    val communities: List<CommunityItem> = emptyList(),
    val reels: List<ReelCardItem> = emptyList(),
    val stories: List<StoryUserGroup> = emptyList(),
    val spaces: List<SpaceItem> = emptyList(),
    val vibePeers: List<VibePeerItem> = emptyList(),
    val chats: List<ChatThreadItem> = emptyList(),
    val discordServers: List<DiscordServerItem> = emptyList(),
    val marketAssets: List<PostMarketAssetItem> = emptyList(),
    val walletTxs: List<WalletTransactionItem> = emptyList(),
    val notifications: List<NotificationItem> = emptyList(),
    val inspiration: List<InspirationTrendItem> = emptyList(),
    val kzBalance: Double = 0.0,
    val lifetimeEarnedKz: Double = 0.0,
    val streakCount: Int = 0,
)

@Immutable
data class MonetizationGateItem(
    val key: String,
    val label: String,
    val current: Long,
    val target: Long,
    val met: Boolean,
)

@Immutable
data class PayoutAccountItem(
    val id: String,
    val bankCode: String,
    val bankName: String,
    val accountNumber: String,
    val accountName: String,
    val isDefault: Boolean,
)

@Immutable
data class CashLedgerEntryItem(
    val id: String,
    val entryType: String,
    val amountKobo: Long,
    val status: String,
    val title: String,
    val subtitle: String,
    val sourceRef: String = "",
    val createdAt: String = "",
    val availableAt: String = "",
    val reference: String = "",
    val note: String = "",
)

@Immutable
data class NigerianBankItem(
    val code: String,
    val name: String,
)

@Immutable
data class VirtualAccountModel(
    val bankName: String = "",
    val accountNumber: String = "",
    val accountName: String = "",
)

@Immutable
data class CreatorSubPlanModel(
    val enabled: Boolean = false,
    val title: String = "Supporter Tier",
    val description: String = "Exclusive posts, early drops & subscriber badge.",
    val monthlyPriceKobo: Long = 150_000L,
    val perks: List<String> = listOf("Subscriber-only posts", "Supporter badge on replies", "Priority DM attention"),
    val subscribersCount: Int = 0,
)

@Immutable
data class CreatorPublicMonetization(
    val creatorId: String = "",
    val handle: String = "",
    val tipsEnabled: Boolean = true,
    val subscriptionPlan: CreatorSubPlanModel? = null,
    val isSubscribed: Boolean = false,
)

@Immutable
data class PayoutRequestModel(
    val id: String = "",
    val reference: String = "",
    val amountKobo: Long = 0L,
    val transferFeeKobo: Long = 0L,
    val stampDutyKobo: Long = 0L,
    val netKobo: Long = 0L,
    val status: String = "pending_review",
    val failureReason: String = "",
    val createdAt: String = "",
)

@Immutable
data class MonetizationStatusModel(
    val hasPin: Boolean = false,
    val virtualAccount: VirtualAccountModel? = null,
    val subscriptionPlan: CreatorSubPlanModel? = null,
    val availableKobo: Long = 0L,
    val pendingKobo: Long = 0L,
    val lifetimeEarnedKobo: Long = 0L,
    val estimatedCycleKobo: Long = 0L,
    val currentCycleQualityScore: Long = 0L,
    val currentCycleQualifiedViews: Int = 0,
    val tierMultiplierBps: Int = 10000,
    val tipsEnabled: Boolean = false,
    val rewardsEnabled: Boolean = false,
    val tier1Eligible: Boolean = false,
    val tier2Eligible: Boolean = false,
    val minWithdrawalKobo: Long = 200_000L,
    val tier1Gates: List<MonetizationGateItem> = emptyList(),
    val tier2Gates: List<MonetizationGateItem> = emptyList(),
    val accounts: List<PayoutAccountItem> = emptyList(),
    val payoutRequests: List<PayoutRequestModel> = emptyList(),
    val ledger: List<CashLedgerEntryItem> = emptyList(),
)

@Immutable
data class KruzEditHistoryVersion(
    val versionNumber: Int,
    val isLatest: Boolean = false,
    val body: String = "",
    val title: String? = null,
    val flair: String? = null,
    val soundTitle: String? = null,
    val mediaItems: List<PostMediaItem> = emptyList(),
    val editedAt: String = "",
)

@Immutable
data class KruzDeviceSessionItem(
    val id: String,
    val deviceKey: String,
    val platform: String,
    val deviceName: String,
    val osName: String,
    val osVersion: String,
    val appOrBrowser: String,
    val ipAddress: String,
    val locationLabel: String,
    val status: String,
    val verifiedByUser: Boolean,
    val isCurrent: Boolean,
    val createdAt: String,
    val lastSeenAt: String,
    val revokedAt: String? = null,
)

@Immutable
data class KruzOrgAffiliateItem(
    val handle: String,
    val displayName: String,
    val status: String,
    val avatarUrl: String? = null,
    val isSquare: Boolean = false,
    val verified: Boolean = false,
    val isGov: Boolean = false,
)

@Immutable
data class KruzStickerItem(
    val id: String,
    val title: String = "",
    val packName: String = "My Stickers",
    val imageUrl: String,
    val isAnimated: Boolean = false,
    val creatorId: String? = null,
    val creatorHandle: String? = null,
    val creatorName: String? = null,
    val usageCount: Int = 0,
    val isSaved: Boolean = false,
    val isMine: Boolean = false,
)

@Immutable
data class CustomEmojiItem(
    val id: String,
    val shortcode: String,
    val imageUrl: String,
    val isAnimated: Boolean = false,
    val isPublic: Boolean = true,
    val creatorId: String? = null,
    val creatorHandle: String? = null,
    val usageCount: Int = 0,
    val saved: Boolean = false,
)

@Immutable
data class KruzGifItem(
    val id: String,
    val title: String,
    val url: String,
    val previewUrl: String = url,
    val width: Int = 320,
    val height: Int = 240,
    val provider: String = "kruz",
)

@Immutable
data class KruzGifPage(
    val items: List<KruzGifItem> = emptyList(),
    val nextPos: String = "",
    val provider: String = "kruz",
    val needsGiphyKey: Boolean = false,
)

@Immutable
data class UserSearchHistoryItem(
    val id: String,
    val scope: String = "global",
    val query: String,
    val resultType: String = "query",
    val targetHandle: String? = null,
    val targetLabel: String? = null,
    val targetAvatarUrl: String? = null,
)

@Immutable
data class TypingUserInfo(
    val userId: String,
    val name: String,
    val handle: String = "",
    val avatarUrl: String? = null,
    val expiresAtMs: Long = System.currentTimeMillis() + 5500L,
)

