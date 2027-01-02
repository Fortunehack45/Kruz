import Foundation
import SwiftUI

public enum KruzTab: String, CaseIterable, Identifiable {
    case pulse, squads, vibe, reels, chat
    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .pulse: return "Home"
        case .squads: return "Squads"
        case .vibe: return "Vibe"
        case .reels: return "Reels"
        case .chat: return "Chat"
        }
    }

    public var systemIcon: String {
        switch self {
        case .pulse: return "house"
        case .squads: return "person.3"
        case .vibe: return "video"
        case .reels: return "play.circle"
        case .chat: return "bubble.left"
        }
    }
}

public enum SubscriptionTier: String, CaseIterable, Codable, Hashable {
    case free = "free"
    case premium = "premium"
    case premiumPro = "premium_pro"
    case govSchool = "gov_school"
    case orgStarter = "org_starter"
    case orgGrowth = "org_growth"
    case orgScale = "org_scale"
    case orgCustom = "org_custom"

    public var label: String {
        switch self {
        case .free: return "Free"
        case .premium: return "Premium"
        case .premiumPro: return "Premium Pro"
        case .govSchool: return "Campus & SUG Official"
        case .orgStarter: return "Starter Org"
        case .orgGrowth: return "Growth Business"
        case .orgScale: return "Scale Enterprise"
        case .orgCustom: return "Custom Enterprise"
        }
    }

    public var isOrg: Bool {
        switch self {
        case .orgStarter, .orgGrowth, .orgScale, .orgCustom: return true
        default: return false
        }
    }

    public var isGov: Bool { self == .govSchool }
    public var isVerified: Bool { self != .free }

    public var maxPinnedMessages: Int {
        switch self {
        case .free: return 5
        case .premium: return 8
        default: return 12
        }
    }

    public var maxPinnedChats: Int {
        switch self {
        case .free: return 3
        case .premium: return 5
        default: return 10
        }
    }

    public static func parse(_ raw: String?) -> SubscriptionTier {
        switch (raw ?? "free").trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "premium", "basic": return .premium
        case "premium_pro": return .premiumPro
        case "gov", "gov_school": return .govSchool
        case "org_starter": return .orgStarter
        case "org_growth": return .orgGrowth
        case "org_scale", "org_enterprise": return .orgScale
        case "org_custom": return .orgCustom
        default: return .free
        }
    }
}

public struct KruzUserProfile: Identifiable, Hashable {
    public let id: String
    public var handle: String
    public var displayName: String
    public var bio: String
    public var campus: String
    public var homeHub: String
    public var department: String
    public var academicLevel: String
    public var location: String
    public var website: String
    public var avatarUrl: String?
    public var bannerUrl: String?
    public var isSquareAvatar: Bool
    public var tier: SubscriptionTier
    public var affiliatedOrg: String?
    public var affiliatedOrgAvatarUrl: String?
    public var followersCount: Int
    public var followingCount: Int
    public var karmaCount: Int
    public var kzBalance: Double
    public var lifetimeEarnedKz: Double
    public var streakCount: Int
    public var lastKzClaimDate: String?
    public var pinnedPostId: String?
    public var joinedAt: String
    public var verifiedSince: String
    public var isOnline: Bool
    public var accountStatus: String
    public var isBanned: Bool
    public var banReason: String?
    public var restrictedUntil: String?
    public var restrictionReason: String?
    public var restrictedFeatures: [String]
    public var suspendedAt: String?
    public var passFinish: String

    public var isSuspended: Bool { isBanned || accountStatus.lowercased() == "suspended" }
    public var isRestricted: Bool { !isSuspended && accountStatus.lowercased() == "restricted" }

    public init(
        id: String = "",
        handle: String = "",
        displayName: String = "Kruz User",
        bio: String = "",
        campus: String = "UNILAG",
        homeHub: String = "Lagos",
        department: String = "",
        academicLevel: String = "",
        location: String = "",
        website: String = "",
        avatarUrl: String? = nil,
        bannerUrl: String? = nil,
        isSquareAvatar: Bool = false,
        tier: SubscriptionTier = .free,
        affiliatedOrg: String? = nil,
        affiliatedOrgAvatarUrl: String? = nil,
        followersCount: Int = 0,
        followingCount: Int = 0,
        karmaCount: Int = 0,
        kzBalance: Double = 0,
        lifetimeEarnedKz: Double = 0,
        streakCount: Int = 0,
        lastKzClaimDate: String? = nil,
        pinnedPostId: String? = nil,
        joinedAt: String = "2026",
        verifiedSince: String = "",
        isOnline: Bool = false,
        accountStatus: String = "active",
        isBanned: Bool = false,
        banReason: String? = nil,
        restrictedUntil: String? = nil,
        restrictionReason: String? = nil,
        restrictedFeatures: [String] = [],
        suspendedAt: String? = nil,
        passFinish: String = "flame"
    ) {
        self.id = id
        self.handle = handle
        self.displayName = displayName
        self.bio = bio
        self.campus = campus
        self.homeHub = homeHub
        self.department = department
        self.academicLevel = academicLevel
        self.location = location
        self.website = website
        self.avatarUrl = avatarUrl
        self.bannerUrl = bannerUrl
        self.isSquareAvatar = isSquareAvatar
        self.tier = tier
        self.affiliatedOrg = affiliatedOrg
        self.affiliatedOrgAvatarUrl = affiliatedOrgAvatarUrl
        self.followersCount = followersCount
        self.followingCount = followingCount
        self.karmaCount = karmaCount
        self.kzBalance = kzBalance
        self.lifetimeEarnedKz = lifetimeEarnedKz
        self.streakCount = streakCount
        self.lastKzClaimDate = lastKzClaimDate
        self.pinnedPostId = pinnedPostId
        self.joinedAt = joinedAt
        self.verifiedSince = verifiedSince
        self.isOnline = isOnline
        self.accountStatus = accountStatus
        self.isBanned = isBanned
        self.banReason = banReason
        self.restrictedUntil = restrictedUntil
        self.restrictionReason = restrictionReason
        self.restrictedFeatures = restrictedFeatures
        self.suspendedAt = suspendedAt
        self.passFinish = passFinish
    }
}

public struct PostMediaItem: Identifiable, Hashable {
    public var id: String { "\(type)-\(url ?? imageName)-\(durationLabel ?? "")" }
    public var imageName: String = ""
    public var url: String? = nil
    public var thumbnailUrl: String? = nil
    public var type: String = "image" // "image" | "video"
    public var isVideo: Bool { type == "video" }
    public var durationLabel: String? = nil
    public var altText: String = ""

    public init(
        imageName: String = "",
        url: String? = nil,
        thumbnailUrl: String? = nil,
        type: String = "image",
        durationLabel: String? = nil,
        altText: String = ""
    ) {
        self.imageName = imageName
        self.url = url
        self.thumbnailUrl = thumbnailUrl
        self.type = type
        self.durationLabel = durationLabel
        self.altText = altText
    }
}

// MARK: - Stories

public struct StoryViewerItem: Identifiable, Hashable {
    public let id: String
    public let handle: String
    public let displayName: String
    public let avatarUrl: String?
    public let isSquareAvatar: Bool
    public let verified: Bool
    public let isOrg: Bool
    public let isGov: Bool
    public let affiliatedOrg: String?
    public let affiliatedOrgAvatarUrl: String?
    public let liked: Bool
    public let viewedAt: String
}

public struct StorySharedPostData: Hashable {
    public let postId: String
    public let postKind: String // "pulse" | "squad" | "reel"
    public let authorName: String
    public let authorHandle: String
    public let authorAvatarUrl: String?
    public let authorIsSquare: Bool
    public let authorVerified: Bool
    public let authorIsGov: Bool
    public let authorAffiliatedOrg: String?
    public let authorAffiliatedOrgAvatarUrl: String?
    public let community: String?
    public let title: String
    public let body: String
    public let mediaUrl: String?
    public let thumbnailUrl: String?
    public let isVideo: Bool
    public var offsetX: Double = 0
    public var offsetY: Double = 0
    public var scale: Double = 1
}

public struct StorySlideItem: Identifiable, Hashable {
    public let id: String
    public let type: String // "photo" | "video" | "text" | "post"
    public var imageName: String? = nil
    public var mediaUrl: String? = nil
    public var mediaFit: String = "fit"
    public var sharedPost: StorySharedPostData? = nil
    public var caption: String = ""
    public var bgHexStart: UInt32 = 0x141720
    public var bgHexEnd: UInt32 = 0x281816
    public var musicTag: String? = nil
    public var campusSticker: String? = nil
    public var locationStyle: Int = 0
    public var locationOffsetX: Double = 0
    public var locationOffsetY: Double = 0
    public var textOverlay: String = ""
    public var textStyle: Int = 0
    public var timeAgo: String = "now"
    public var durationMs: Int = 5500
    public var liked: Bool = false
    public var viewsCount: Int = 0
    public var viewers: [String] = []
    public var viewerItems: [StoryViewerItem] = []
}

public struct StoryUserGroup: Identifiable, Hashable {
    public let id: String
    public let authorName: String
    public let handle: String
    public let campus: String
    public let initials: String
    public let accentHex: UInt32
    public var avatarImage: String? = nil
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public var verified: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var isCloseFriends: Bool = false
    public var isSelf: Bool = false
    public var seen: Bool = false
    public var slides: [StorySlideItem] = []
}

// MARK: - Polls, Cashtags & Spaces

public struct PulsePollOption: Identifiable, Hashable {
    public let id: String
    public let label: String
    public var votes: Int
}

public struct PulsePoll: Identifiable, Hashable {
    public let id: String
    public var options: [PulsePollOption]
    public let endsIn: String
    public var selectedId: String? = nil
    public var totalVotes: Int { options.reduce(0) { $0 + $1.votes } }
}

public struct PulseCashtag: Hashable {
    public let symbol: String
    public let label: String
    public let priceNgn: Int
    public let price: String
    public let change: String
    public let changePct: Double
    public let positive: Bool
    public let points: [CGFloat]
}

public struct SpaceSpeakerItem: Identifiable, Hashable {
    public var id: String { "\(name)-\(role)" }
    public let name: String
    public let role: String
    public let initials: String
    public let colorHex: UInt32
    public var avatarUrl: String? = nil
    public var isSquare: Bool = false
    public var speaking: Bool = false
}

public struct SpaceItem: Identifiable, Hashable {
    public let id: String
    public var title: String
    public var campus: String
    public var topic: String = "General"
    public var listeners: Int
    public var avatarOneInitials: String = "H"
    public var avatarOneColor: UInt32 = 0x2E323B
    public var hostId: String = ""
    public var hostName: String = ""
    public var hostHandle: String = ""
    public var hostAvatarUrl: String? = nil
    public var hostIsSquare: Bool = false
    public var hostVerified: Bool = false
    public var hostIsGov: Bool = false
    public var hostAffiliatedOrg: String? = nil
    public var hostAffiliatedOrgAvatarUrl: String? = nil
    public var status: String = "live" // "scheduled" | "live" | "ended"
    public var scheduledForIso: String? = nil
    public var startedAtIso: String? = nil
    public var endedAtIso: String? = nil
    public var recordSpace: Bool = false
    public var peakListeners: Int = 1
    public var remindersCount: Int = 0
    public var reminded: Bool = false
    public var postId: String? = nil
    public var audioUrl: String? = nil
    public var durationSec: Int? = nil
    public var speakers: [SpaceSpeakerItem] = []
}

// MARK: - Pulse Feed, Quotes & Replies

public struct PulseReplyItem: Identifiable, Hashable {
    public var id: String
    public let authorId: String
    public let authorName: String
    public let handle: String
    public let initials: String
    public var avatarImage: String? = nil
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public let accentHex: UInt32
    public let verified: Bool
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public let timeAgo: String
    public var body: String
    public var likes: Int
    public var liked: Bool = false
    public var reposts: Int = 0
    public var reposted: Bool = false
    public var quotes: Int = 0
    public var bookmarks: Int = 0
    public var bookmarked: Bool = false
    public var mediaItems: [PostMediaItem] = []
    public var linkPreview: KruzLinkPreviewData? = nil
    public var views: Int = 0
    public var replies: [PulseReplyItem] = []
    public var editedAt: String? = nil
    public var editCount: Int = 0
    public var anonymousMask: Bool = false
}

public struct QuotedPostSnapshot: Identifiable, Hashable {
    public let id: String
    public let authorName: String
    public let handle: String
    public let campus: String
    public let initials: String
    public let accentHex: UInt32
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public var verified: Bool = false
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var timeAgo: String = ""
    public let body: String
    public var mediaItems: [PostMediaItem] = []
    public var space: SpaceItem? = nil
    public var isComment: Bool = false
    public var parentPostId: String? = nil
    public var parentPostKind: String? = nil
    public var parentCommunitySlug: String? = nil
    public var authorSuspended: Bool = false
}

public struct PulsePostItem: Identifiable, Hashable {
    public let id: String
    public var authorId: String = ""
    public let authorName: String
    public let handle: String
    public let campus: String
    public let initials: String
    public var avatarImage: String? = nil
    public var avatarUrl: String? = nil
    public var imageName: String? = nil
    public var mediaItems: [PostMediaItem] = []
    public let accentHex: UInt32
    public let isSquareAvatar: Bool
    public let verified: Bool
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public let affiliatedOrg: String?
    public var affiliatedOrgAvatarUrl: String? = nil
    public let timeAgo: String
    public let timestampFull: String
    public var createdAtIso: String = ""
    public var category: String = "for-you"
    public var body: String
    public var poll: PulsePoll? = nil
    public var cashtag: PulseCashtag? = nil
    public var quotedPost: QuotedPostSnapshot? = nil
    public var space: SpaceItem? = nil
    public var replyPolicy: String = "everyone"
    public var isSubscriberOnly: Bool = false
    public var unlockedForViewer: Bool = true
    public var isPinned: Bool = false
    public var edited: Bool = false
    public var linkPreviewUrl: String? = nil
    public var linkPreviewTitle: String? = nil
    public var linkPreviewDescription: String? = nil
    public var linkPreviewImage: String? = nil
    public var views: Int
    public var likes: Int
    public var liked: Bool = false
    public var reposts: Int
    public var reposted: Bool = false
    public var quotes: Int = 0
    public var bookmarks: Int = 0
    public var bookmarked: Bool = false
    public var replies: [PulseReplyItem] = []
    public var parentPostId: String? = nil
    public var threadRootId: String? = nil
    public var threadPosition: Int = 0
    public var threadChildren: [PulsePostItem] = []
    public var topic: String? = nil
    public var avgDwellMs: Int = 0
    public var watchCompletions: Int = 0
    public var rewatches: Int = 0
    public var skips: Int = 0
    public var editedAt: String? = nil
    public var editCount: Int = 0

    public var effectiveMedia: [PostMediaItem] {
        if !mediaItems.isEmpty { return mediaItems }
        if let img = imageName, !img.isEmpty { return [PostMediaItem(imageName: img)] }
        return []
    }
}

// MARK: - Squads & Communities

public struct SquadCommentItem: Identifiable, Hashable {
    public var id: String
    public var authorId: String = ""
    public let author: String
    public let campus: String
    public let timeAgo: String
    public var body: String
    public var mediaUrl: String? = nil
    public var linkPreview: KruzLinkPreviewData? = nil
    public var score: Int
    public var userVote: Int = 0
    public var liked: Bool = false
    public var reposted: Bool = false
    public var reposts: Int = 0
    public var bookmarked: Bool = false
    public var quotes: Int = 0
    public let isOp: Bool
    public let anonymousMask: Bool
    public var authorAvatarUrl: String? = nil
    public var authorIsSquare: Bool = false
    public var authorVerified: Bool = false
    public var authorIsOrg: Bool = false
    public var authorIsGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var children: [SquadCommentItem] = []
    public var editedAt: String? = nil
    public var editCount: Int = 0
}

public struct SquadThreadItem: Identifiable, Hashable {
    public let id: String
    public var authorId: String = ""
    public let community: String
    public var communityMono: String = ""
    public var communityBg: UInt32 = 0x1E293B
    public var communityAvatarUrl: String? = nil
    public let author: String
    public var authorAvatarUrl: String? = nil
    public var authorIsSquare: Bool = false
    public var authorVerified: Bool = false
    public var authorIsOrg: Bool = false
    public var authorIsGov: Bool = false
    public let campus: String
    public let timeAgo: String
    public let flair: String
    public var flairId: String? = nil
    public var flairColor: String? = nil
    public var flairTextColor: String? = nil
    public let anonymousMask: Bool
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var title: String
    public var body: String
    public var avatarImage: String? = nil
    public var imageName: String? = nil
    public var mediaItems: [PostMediaItem] = []
    public var score: Int
    public var downvotes: Int = 0
    public var userVote: Int = 0
    public var joined: Bool = false
    public var bookmarked: Bool = false
    public var reposts: Int = 0
    public var reposted: Bool = false
    public var commentCount: Int
    public var comments: [SquadCommentItem] = []
    public var crosspostedTo: String? = nil
    public var crosspostSourceId: String? = nil
    public var crosspostOriginCommunity: String? = nil
    public var crosspostOriginAuthor: String? = nil
    public var views: Int = 0
    public var avgDwellMs: Int = 0
    public var skips: Int = 0
    public var editedAt: String? = nil
    public var editCount: Int = 0

    public var effectiveMedia: [PostMediaItem] {
        if !mediaItems.isEmpty { return mediaItems }
        if let img = imageName, !img.isEmpty { return [PostMediaItem(imageName: img)] }
        return []
    }
}

public struct CommunityItem: Identifiable, Hashable {
    public var id: String { slug }
    public let slug: String
    public var name: String
    public var description: String = ""
    public var rules: [String] = []
    public var campus: String = "ALL"
    public var accentHex: UInt32 = 0xFF4F04
    public var avatarUrl: String? = nil
    public var bannerUrl: String? = nil
    public var creatorId: String? = nil
    public var membersCount: Int = 0
    public var joined: Bool = false
    public var isAdmin: Bool = false
    public var isPrivate: Bool = false
    public var requirePostFlair: Bool = false
}

// MARK: - v80 Community Flairs, Profile Reply Threads & Analytics

public struct CommunityFlairItem: Identifiable, Hashable {
    public let id: String
    public let communitySlug: String
    public var name: String
    public var bgColor: String
    public var textColor: String
    public var emoji: String? = nil
    public var modOnly: Bool = false
    public var sortOrder: Int = 0
}

public struct ProfileReplyAuthor: Hashable {
    public var id: String? = nil
    public var handle: String
    public var displayName: String
    public var avatarUrl: String? = nil
    public var avatarShape: String = "circle"
    public var accountTier: String = "free"
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil

    public var isVerified: Bool { accountTier.lowercased() != "free" && !accountTier.isEmpty }
    public var isOrg: Bool { accountTier.lowercased().hasPrefix("org_") }
    public var isGov: Bool { accountTier.lowercased() == "gov_school" }
    public var isSquare: Bool { isOrg && avatarShape.lowercased() == "square" }
}

public struct ProfileReplyThreadItem: Identifiable, Hashable {
    public var id: String { replyId }
    public let replyId: String
    public let postId: String
    public var parentCommentId: String? = nil
    public var createdAt: String = ""
    public var body: String = ""
    public var mediaUrl: String? = nil
    public var likesCount: Int = 0
    public var repostsCount: Int = 0
    public var bookmarksCount: Int = 0
    public var quotesCount: Int = 0
    public var author: ProfileReplyAuthor
    public var parentPostKind: String = "pulse"
    public var parentCommunitySlug: String? = nil
    public var parentPostTitle: String? = nil
    public var parentPostBody: String = ""
    public var parentMediaUrl: String? = nil
    public var parentCreatedAt: String = ""
    public var parentDeleted: Bool = false
    public var parentAuthor: ProfileReplyAuthor? = nil
    public var parentCommentBody: String? = nil
    public var parentCommentAuthor: ProfileReplyAuthor? = nil
    public var parentCommentDeleted: Bool = false
    public var hiddenRepliesCount: Int = 0
    public var parentCommentReplyToHandle: String? = nil
    public var hiddenReplyAuthors: [ProfileReplyAuthor] = []
}

public struct PostAnalyticsPoint: Identifiable, Hashable {
    public var id: String { label }
    public let label: String
    public let views: Int
    public let impressions: Int
}

public struct PostAnalyticsModel: Hashable {
    public let postId: String
    public let kind: String
    public var title: String? = nil
    public var body: String = ""
    public var communitySlug: String? = nil
    public var flair: String? = nil
    public var flairColor: String? = nil
    public var flairTextColor: String? = nil
    public var createdAt: String = ""
    public var publishedAt: String = ""
    public var author: ProfileReplyAuthor
    public var impressions: Int = 0
    public var views: Int = 0
    public var engagements: Int = 0
    public var engagementRate: Double = 0
    public var likes: Int = 0
    public var upvotes: Int = 0
    public var downvotes: Int = 0
    public var score: Int = 0
    public var replies: Int = 0
    public var reposts: Int = 0
    public var quotes: Int = 0
    public var bookmarks: Int = 0
    public var detailExpands: Int = 0
    public var profileVisits: Int = 0
    public var linkClicks: Int = 0
    public var newFollowers: Int = 0
    public var avgDwellSec: Double = 0
    public var watchCompletions: Int = 0
    public var series: [PostAnalyticsPoint] = []
    public var soundTitle: String? = nil
    public var campus: String? = nil
    public var anonymousMask: Bool = false
    public var communityIconUrl: String? = nil
    public var mediaUrl: String? = nil
}

public struct TopPostAnalyticsItem: Identifiable, Hashable {
    public let id: String
    public let kind: String
    public var title: String? = nil
    public var body: String = ""
    public var views: Int = 0
    public var likes: Int = 0
    public var replies: Int = 0
    public var reposts: Int = 0
    public var bookmarks: Int = 0
    public var engagements: Int = 0
    public var engagementRate: Double = 0
    public var createdAt: String = ""
    public var communitySlug: String? = nil
    public var communityIconUrl: String? = nil
    public var flair: String? = nil
    public var flairColor: String? = nil
    public var flairTextColor: String? = nil
    public var soundTitle: String? = nil
    public var campus: String? = nil
    public var anonymousMask: Bool = false
    public var upvotes: Int = 0
    public var downvotes: Int = 0
    public var mediaUrl: String? = nil
    public var mediaItems: [PostMediaItem] = []
    public var editedAt: String? = nil
    public var editCount: Int = 0
}

// MARK: - VibeMatch

public struct VibePeerItem: Identifiable, Hashable {
    public let id: String
    public let name: String
    public let handle: String
    public let campus: String
    public let course: String
    public let level: String
    public let initials: String
    public var avatarImage: String? = nil
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public var posterImage: String? = nil
    public var posterUrl: String? = nil
    public let accentHex: UInt32
    public let interest: String
    public let icebreakers: [String]
    public var verified: Bool = true
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var isAnonymous: Bool = false

    public init(
        id: String,
        name: String,
        handle: String = "",
        campus: String,
        course: String = "",
        level: String = "",
        initials: String,
        avatarImage: String? = nil,
        avatarUrl: String? = nil,
        isSquareAvatar: Bool = false,
        posterImage: String? = nil,
        posterUrl: String? = nil,
        accentHex: UInt32 = 0x2E323B,
        interest: String = "Campus",
        icebreakers: [String] = ["What's the vibe on campus today?"],
        verified: Bool = true,
        isOrg: Bool = false,
        isGov: Bool = false,
        affiliatedOrg: String? = nil,
        affiliatedOrgAvatarUrl: String? = nil,
        isAnonymous: Bool = false
    ) {
        self.id = id
        self.name = name
        self.handle = handle
        self.campus = campus
        self.course = course
        self.level = level
        self.initials = initials
        self.avatarImage = avatarImage
        self.avatarUrl = avatarUrl
        self.isSquareAvatar = isSquareAvatar
        self.posterImage = posterImage
        self.posterUrl = posterUrl
        self.accentHex = accentHex
        self.interest = interest
        self.icebreakers = icebreakers
        self.verified = verified
        self.isOrg = isOrg
        self.isGov = isGov
        self.affiliatedOrg = affiliatedOrg
        self.affiliatedOrgAvatarUrl = affiliatedOrgAvatarUrl
        self.isAnonymous = isAnonymous
    }
}

public struct VibeSessionModel: Identifiable, Hashable {
    public let id: String
    public let roomKey: String
    public let mode: String // "video" | "voice"
    public let campus: String
    public let topic: String
    public let status: String // "active" | "ended" | "skipped" | "reported"
    public let peer: VibePeerItem
}

public struct VibeMessageItem: Identifiable, Hashable {
    public let id: String
    public let sessionId: String
    public let senderId: String
    public let isMe: Bool
    public let body: String
    public let createdAt: String
}

// MARK: - Reels & Bookmarked Comments

public struct ReelCommentItem: Identifiable, Hashable {
    public var id: String
    public var authorId: String = ""
    public let user: String
    public let initials: String
    public var avatarImage: String? = nil
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public let accentHex: UInt32
    public let text: String
    public var mediaUrl: String? = nil
    public let timeAgo: String
    public var likes: Int
    public var liked: Bool = false
    public var reposts: Int = 0
    public var reposted: Bool = false
    public var bookmarks: Int = 0
    public var bookmarked: Bool = false
    public var quotes: Int = 0
    public var verified: Bool = false
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var isCreator: Bool = false
    public var likedByCreator: Bool = false
    public var replies: [ReelCommentItem] = []
    public var editedAt: String? = nil
    public var editCount: Int = 0
    public var anonymousMask: Bool = false
}

public struct RepostedCommentItem: Identifiable, Hashable {
    public let id: String
    public let repostKey: String
    public let reposterHandle: String
    public let reposterName: String
    public var repostedAt: String = ""
    public let parentPostId: String
    public var parentPostKind: String = "pulse"
    public var parentCommunitySlug: String? = nil
    public var parentPostSnippet: String = ""
    public var parentPostAuthorHandle: String = ""
    public let authorName: String
    public let handle: String
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public var verified: Bool = false
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public let body: String
    public var mediaUrl: String? = nil
    public var timeAgo: String = ""
    public var likes: Int = 0
    public var reposts: Int = 0
    public var quotes: Int = 0
    public var liked: Bool = false
    public var reposted: Bool = false
    public var bookmarked: Bool = false
}

public struct BookmarkedCommentItem: Identifiable, Hashable {
    public let id: String
    public let postId: String
    public let postKind: String
    public let postBody: String
    public let postAuthorHandle: String
    public let authorName: String
    public let handle: String
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public var verified: Bool = false
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public let body: String
    public var likes: Int = 0
    public var reposts: Int = 0
    public var quotes: Int = 0
    public var viewerLiked: Bool = false
    public var viewerReposted: Bool = false
    public var timeAgo: String = ""
}

public struct ReelCardItem: Identifiable, Hashable {
    public let id: String
    public var creatorId: String = ""
    public var creatorName: String = ""
    public let creatorHandle: String
    public var creatorInitials: String = ""
    public let campus: String
    public let badge: String
    public let caption: String
    public let soundTitle: String
    public let backdropHex: UInt32
    public var avatarImage: String? = nil
    public var creatorAvatarUrl: String? = nil
    public var creatorVerified: Bool = false
    public var creatorIsOrg: Bool = false
    public var creatorIsGov: Bool = false
    public var creatorIsSquare: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var posterImage: String? = nil
    public var posterUrl: String? = nil
    public var thumbnailUrl: String? = nil
    public var videoUrl: String? = nil
    public var opponentPosterImage: String? = nil
    public var opponentPosterUrl: String? = nil
    public let isLivePk: Bool
    public var hostScore: Int
    public let opponentCampus: String
    public let opponentScore: Int
    public var likes: Int
    public var liked: Bool = false
    public var bookmarked: Bool = false
    public var shares: Int = 0
    public var commentCount: Int = 0
    public var timeAgo: String = ""
    public var comments: [ReelCommentItem] = []
    public var friendRepostAuthor: String? = nil
    public var friendRepostNote: String? = nil
    public var views: Int = 0
    public var avgDwellMs: Int = 0
    public var watchCompletions: Int = 0
    public var rewatches: Int = 0
    public var skips: Int = 0
    public var editedAt: String? = nil
    public var editCount: Int = 0
}

// MARK: - Chat & Rich Attachments

public struct ChatReactionItem: Hashable {
    public let emoji: String
    public var count: Int
    public var reacted: Bool = false
}

public struct ReplyRef: Hashable {
    public let author: String
    public let text: String
    public var messageId: String = ""
    public var authorVerified: Bool = false
    public var authorIsOrg: Bool = false
    public var authorIsGov: Bool = false
    public var authorAffiliatedOrg: String? = nil
    public var authorAffiliatedOrgAvatarUrl: String? = nil
}

public struct MessageReaderItem: Identifiable, Hashable {
    public var id: String { userId }
    public let userId: String
    public let handle: String
    public let displayName: String
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public var verified: Bool = false
    public var isGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var readAt: String = ""
}

public struct StoryReplyAttachment: Codable, Hashable {
    public var storyId: String = ""
    public var authorName: String = ""
    public var authorHandle: String = ""
    public var slideType: String = "photo"
    public var mediaUrl: String? = nil
    public var caption: String = ""
    public var textOverlay: String = ""
    public var bgHexStart: String = "#141720"
    public var bgHexEnd: String = "#281816"

    public init(
        storyId: String = "",
        authorName: String = "",
        authorHandle: String = "",
        slideType: String = "photo",
        mediaUrl: String? = nil,
        caption: String = "",
        textOverlay: String = "",
        bgHexStart: String = "#141720",
        bgHexEnd: String = "#281816"
    ) {
        self.storyId = storyId
        self.authorName = authorName
        self.authorHandle = authorHandle
        self.slideType = slideType
        self.mediaUrl = mediaUrl
        self.caption = caption
        self.textOverlay = textOverlay
        self.bgHexStart = bgHexStart
        self.bgHexEnd = bgHexEnd
    }
}

public struct ChatAttachment: Codable, Hashable {
    public var kind: String = "" // "video" | "location" | "post" | "wallet_transfer"
    public var thumbnailUrl: String? = nil
    public var durationLabel: String? = nil
    public var label: String? = nil
    public var address: String? = nil
    public var lat: Double? = nil
    public var lng: Double? = nil
    public var postId: String? = nil
    public var postKind: String? = nil
    public var authorName: String? = nil
    public var authorHandle: String? = nil
    public var authorAvatarUrl: String? = nil
    public var authorIsSquare: Bool = false
    public var authorVerified: Bool = false
    public var authorIsGov: Bool = false
    public var authorAffiliatedOrg: String? = nil
    public var authorAffiliatedOrgAvatarUrl: String? = nil
    public var body: String? = nil
    public var mediaUrl: String? = nil
    public var isVideo: Bool = false
    public var amountKobo: Int64 = 0
    public var reference: String? = nil
    public var note: String? = nil
    public var senderHandle: String? = nil
    public var recipientHandle: String? = nil
}

public struct ChatMessageItem: Identifiable, Hashable {
    public let id: String
    public let sender: String
    public var senderId: String? = nil
    public var senderName: String? = nil
    public var senderAvatarUrl: String? = nil
    public var senderIsSquare: Bool = false
    public var senderVerified: Bool = false
    public var senderIsOrg: Bool = false
    public var senderIsGov: Bool = false
    public var senderAffiliatedOrg: String? = nil
    public var senderAffiliatedOrgAvatarUrl: String? = nil
    public var text: String
    public let time: String
    public let isMe: Bool
    public var isSystem: Bool = false
    public var isVoiceNote: Bool = false
    public var voiceDuration: String? = nil
    public var mediaUrl: String? = nil
    public var mediaType: String? = nil
    public var linkPreview: KruzLinkPreviewData? = nil
    public var attachment: ChatAttachment? = nil
    public var reactions: [String] = []
    public var discordReactions: [ChatReactionItem] = []
    public var replyTo: ReplyRef? = nil
    public var storyReply: StoryReplyAttachment? = nil
    public var edited: Bool = false
    public var unsent: Bool = false
    public var status: String = "seen"
    public var createdAtIso: String = ""
}

public struct ChatThreadItem: Identifiable, Hashable {
    public let id: String
    public let type: String // "dm" | "group"
    public var name: String
    public var subtitle: String
    public let initials: String
    public var avatarImage: String? = nil
    public var avatarUrl: String? = nil
    public var bannerUrl: String? = nil
    public var peerUserId: String? = nil
    public var peerHandle: String? = nil
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public var description: String = ""
    public var rules: [String] = []
    public var inviteCode: String? = nil
    public var isPublic: Bool = true
    public var isAdmin: Bool = false
    public var creatorId: String? = nil
    public let accentHex: UInt32
    public var lastTime: String = "now"
    public var verified: Bool = false
    public var isOrg: Bool = false
    public var isGov: Bool = false
    public var online: Bool = false
    public var isSquareAvatar: Bool = false
    public let encrypted: Bool
    public var unread: Int
    public var memberCount: Int = 0
    public var pinned: Bool = false
    public var lastActivityAtMs: Int64 = 0
    public var pinnedAtMs: Int64 = 0
    public var muted: Bool = false
    public var pinnedMessageIds: [String] = []
    public var isGlobalSquare: Bool = false
    public var slowModeSeconds: Int = 0
    public var isReadOnly: Bool = false
    public var myRole: String = "member"
    public var mutedUntilIso: String? = nil
    public var notifyMemberJoins: Bool = true
    public var messages: [ChatMessageItem] = []
}

public func formatSlowModeLabel(_ seconds: Int) -> String {
    if seconds <= 0 { return "Off" }
    if seconds >= 60 && seconds % 60 == 0 { return "\(seconds / 60)m" }
    return "\(seconds)s"
}

public func isSlowModeExempt(isGroupAdmin: Bool, isGlobalSquare: Bool, myRole: String) -> Bool {
    if isGroupAdmin { return true }
    let r = myRole.lowercased()
    return r == "owner" || r == "admin" || (isGlobalSquare && r == "mod")
}

// MARK: - Calls

public enum KruzCallVisualKind: String, Hashable {
    case direct
    case group
    case multi
}

public struct KruzCallParticipantItem: Identifiable, Hashable {
    public let id: String
    public let displayName: String
    public let handle: String
    public let avatarUrl: String?
    public let role: String
    public let status: String
    public var isSquareAvatar: Bool = false

    public init(id: String, displayName: String, handle: String, avatarUrl: String? = nil, role: String = "participant", status: String = "invited", isSquareAvatar: Bool = false) {
        self.id = id
        self.displayName = displayName
        self.handle = handle
        self.avatarUrl = avatarUrl
        self.role = role
        self.status = status
        self.isSquareAvatar = isSquareAvatar
    }
}

public struct KruzCallItem: Identifiable, Hashable {
    public let id: String
    public let hostId: String
    public let callType: String // "voice" | "video"
    public let mode: String // "direct" | "group" | "multi" | "scheduled"
    public let title: String
    public var status: String // "ringing" | "active" | "scheduled" | "ended" | "declined" | "missed"
    public let inviteCode: String
    public let scheduledFor: String?
    public var myStatus: String
    public var participants: [KruzCallParticipantItem]
    public var groupName: String?
    public var groupAvatarUrl: String?
    public var conversationId: String?

    public var visualKind: KruzCallVisualKind {
        if !(groupName ?? "").isEmpty || (!(conversationId ?? "").isEmpty && mode != "direct") {
            return .group
        }
        if mode == "multi" || (mode != "direct" && participants.count >= 3) || (mode == "group" && participants.count >= 2) {
            return .multi
        }
        return .direct
    }

    public init(
        id: String,
        hostId: String,
        callType: String,
        mode: String,
        title: String,
        status: String,
        inviteCode: String,
        scheduledFor: String? = nil,
        myStatus: String = "invited",
        participants: [KruzCallParticipantItem] = [],
        groupName: String? = nil,
        groupAvatarUrl: String? = nil,
        conversationId: String? = nil
    ) {
        self.id = id
        self.hostId = hostId
        self.callType = callType
        self.mode = mode
        self.title = title
        self.status = status
        self.inviteCode = inviteCode
        self.scheduledFor = scheduledFor
        self.myStatus = myStatus
        self.participants = participants
        self.groupName = groupName
        self.groupAvatarUrl = groupAvatarUrl
        self.conversationId = conversationId
    }
}

public struct MutualFriendEntry: Identifiable, Hashable {
    public let id: String
    public let displayName: String
    public let handle: String
    public let avatarUrl: String?
    public let campus: String
    public var isSquareAvatar: Bool = false

    public init(id: String, displayName: String, handle: String, avatarUrl: String? = nil, campus: String = "ALL", isSquareAvatar: Bool = false) {
        self.id = id
        self.displayName = displayName
        self.handle = handle
        self.avatarUrl = avatarUrl
        self.campus = campus
        self.isSquareAvatar = isSquareAvatar
    }
}

// MARK: - Post Market & Creator Studio

public struct MarketTraderMessageItem: Identifiable, Hashable {
    public let id: String
    public let author: String
    public let handle: String
    public let initials: String
    public var avatarUrl: String? = nil
    public var isSquareAvatar: Bool = false
    public let colorHex: UInt32
    public let text: String
    public let time: String
    public let shares: Double
    public let pnlPct: Int
}

public struct PostMarketAssetItem: Identifiable, Hashable {
    public let id: String
    public let ticker: String
    public let postSnippet: String
    public let authorName: String
    public let authorHandle: String
    public let authorInitials: String
    public var authorAvatarUrl: String? = nil
    public var authorIsSquare: Bool = false
    public let authorColorHex: UInt32
    public let authorTier: SubscriptionTier
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public let campus: String
    public var sharesSupply: Double
    public var heatScore: Int
    public let ageHours: Double
    public var priceFloorKz: Double = 0.10
    public var change24hPct: Double
    public var volumeKz: Double
    public var holders: Int
    public var ownedShares: Double
    public var avgEntryKz: Double
    public var sparkline: [CGFloat]
    public var views: Int
    public var category: String // "trending" | "early" | "campus"
    public var mediaUrl: String? = nil
    public var mediaItems: [PostMediaItem] = []
    public var thumbnailUrl: String? = nil
    public var mediaCount: Int = 0
    public var isVideo: Bool = false
    public var videoDurationLabel: String = ""
    public var postKind: String = "pulse"
    public var traderChat: [MarketTraderMessageItem] = []

    public var spotPriceKz: Double {
        max(priceFloorKz, KruzRustEngine.kzSpotPrice(sharesSupply: sharesSupply, heatScore: Double(heatScore), ageHours: ageHours))
    }
}

public struct InspirationTrendItem: Identifiable, Hashable {
    public let id: String
    public let tag: String
    public let title: String
    public let hook: String
    public let sound: String
    public let growthLabel: String
    public let postsCount: String
}

// MARK: - Wallet, Monetization & Receipts

public struct WalletTransactionItem: Identifiable, Hashable {
    public let id: String
    public let title: String
    public let subtitle: String
    public let amountKz: Double
    public let category: String // "claims" | "market" | "royalties"
    public let timeAgo: String
    public var pending: Bool = false
}

public struct MonetizationGateItem: Identifiable, Hashable {
    public var id: String { key }
    public let key: String
    public let label: String
    public let current: Int64
    public let target: Int64
    public let met: Bool
}

public struct PayoutAccountItem: Identifiable, Hashable {
    public let id: String
    public let bankCode: String
    public let bankName: String
    public let accountNumber: String
    public let accountName: String
    public let isDefault: Bool
}

public struct CashLedgerEntryItem: Identifiable, Hashable {
    public let id: String
    public let entryType: String
    public let amountKobo: Int64
    public let status: String
    public let title: String
    public let subtitle: String
    public var sourceRef: String = ""
    public var createdAt: String = ""
    public var availableAt: String = ""
    public var reference: String = ""
    public var note: String = ""
}

public struct NigerianBankItem: Identifiable, Hashable {
    public var id: String { code }
    public let code: String
    public let name: String
}

public struct VirtualAccountModel: Hashable {
    public let bankName: String
    public let accountNumber: String
    public let accountName: String
}

public struct CreatorSubPlanModel: Hashable {
    public var enabled: Bool = false
    public var title: String = "Supporter Tier"
    public var description: String = "Exclusive posts, early drops & subscriber badge."
    public var monthlyPriceKobo: Int64 = 150_000
    public var perks: [String] = ["Subscriber-only posts", "Supporter badge on replies", "Priority DM attention"]
    public var subscribersCount: Int = 0
}

public struct CreatorPublicMonetization: Hashable {
    public var creatorId: String = ""
    public var handle: String = ""
    public var tipsEnabled: Bool = true
    public var subscriptionPlan: CreatorSubPlanModel? = nil
    public var isSubscribed: Bool = false
}

public struct PayoutRequestModel: Identifiable, Hashable {
    public let id: String
    public let reference: String
    public let amountKobo: Int64
    public let transferFeeKobo: Int64
    public let stampDutyKobo: Int64
    public let netKobo: Int64
    public let status: String
    public let failureReason: String
    public let createdAt: String
}

public struct MonetizationStatusModel: Hashable {
    public var hasPin: Bool = false
    public var virtualAccount: VirtualAccountModel? = nil
    public var subscriptionPlan: CreatorSubPlanModel? = nil
    public var availableKobo: Int64 = 0
    public var pendingKobo: Int64 = 0
    public var lifetimeEarnedKobo: Int64 = 0
    public var estimatedCycleKobo: Int64 = 0
    public var currentCycleQualityScore: Int64 = 0
    public var currentCycleQualifiedViews: Int = 0
    public var tierMultiplierBps: Int = 10000
    public var tipsEnabled: Bool = false
    public var rewardsEnabled: Bool = false
    public var tier1Eligible: Bool = false
    public var tier2Eligible: Bool = false
    public var minWithdrawalKobo: Int64 = 200_000
    public var tier1Gates: [MonetizationGateItem] = []
    public var tier2Gates: [MonetizationGateItem] = []
    public var accounts: [PayoutAccountItem] = []
    public var payoutRequests: [PayoutRequestModel] = []
    public var ledger: [CashLedgerEntryItem] = []
}

public struct KruzReceiptData: Identifiable, Hashable {
    public var id: String { reference }
    public let title: String
    public let subtitle: String
    public let amountFormatted: String
    public let isCredit: Bool
    public let status: String
    public let reference: String
    public let dateFormatted: String
    public let category: String
    public let note: String
}

// MARK: - Notifications, 16-Key Prefs & AI Privacy

public struct AiAgentSwitchItem: Identifiable, Hashable {
    public var id: String { key }
    public let key: String
    public let label: String
    public let description: String
    public var enabled: Bool
}

public struct NotificationPrefs: Codable, Hashable {
    public var pushEnabled: Bool = true
    public var posts: Bool = true
    public var suggestedPosts: Bool = true
    public var communityPosts: Bool = true
    public var mentionsReplies: Bool = true
    public var likesReposts: Bool = true
    public var newFollowers: Bool = true
    public var contactJoined: Bool = true
    public var profileVisits: Bool = true
    public var directMessages: Bool = true
    public var vibeCalls: Bool = true
    public var liveSpaces: Bool = true
    public var campusHighlights: Bool = true
    public var walletMonetization: Bool = true
    public var accountAlerts: Bool = true
    public var draftReminders: Bool = true

    public init(
        pushEnabled: Bool = true,
        posts: Bool = true,
        suggestedPosts: Bool = true,
        communityPosts: Bool = true,
        mentionsReplies: Bool = true,
        likesReposts: Bool = true,
        newFollowers: Bool = true,
        contactJoined: Bool = true,
        profileVisits: Bool = true,
        directMessages: Bool = true,
        vibeCalls: Bool = true,
        liveSpaces: Bool = true,
        campusHighlights: Bool = true,
        walletMonetization: Bool = true,
        accountAlerts: Bool = true,
        draftReminders: Bool = true
    ) {
        self.pushEnabled = pushEnabled
        self.posts = posts
        self.suggestedPosts = suggestedPosts
        self.communityPosts = communityPosts
        self.mentionsReplies = mentionsReplies
        self.likesReposts = likesReposts
        self.newFollowers = newFollowers
        self.contactJoined = contactJoined
        self.profileVisits = profileVisits
        self.directMessages = directMessages
        self.vibeCalls = vibeCalls
        self.liveSpaces = liveSpaces
        self.campusHighlights = campusHighlights
        self.walletMonetization = walletMonetization
        self.accountAlerts = accountAlerts
        self.draftReminders = draftReminders
    }

    public func allowsKind(_ kind: String) -> Bool {
        switch kind.lowercased() {
        case "profile_visit": return profileVisits
        case "mention", "reply", "comment", "comment_reply": return mentionsReplies
        case "like", "repost", "quote", "story_like", "comment_like": return likesReposts
        case "follow": return newFollowers
        case "contact_joined": return contactJoined
        case "message", "message_reaction", "pinned_message", "group_join": return directMessages
        case "vibe", "call", "missed_call": return vibeCalls
        case "live", "space": return liveSpaces
        case "post", "scheduled_published": return posts
        case "suggested_post", "suggested": return suggestedPosts
        case "community_post": return communityPosts
        case "campus", "community_join": return campusHighlights
        case "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward": return walletMonetization
        case "verification", "affiliate", "account", "achievement": return accountAlerts
        case "draft_reminder": return draftReminders
        default: return true
        }
    }

    public func toDictionary() -> [String: Any] {
        [
            "push_enabled": pushEnabled,
            "posts": posts,
            "suggested_posts": suggestedPosts,
            "community_posts": communityPosts,
            "mentions_replies": mentionsReplies,
            "likes_reposts": likesReposts,
            "new_followers": newFollowers,
            "contact_joined": contactJoined,
            "profile_visits": profileVisits,
            "direct_messages": directMessages,
            "vibe_calls": vibeCalls,
            "live_spaces": liveSpaces,
            "campus_highlights": campusHighlights,
            "wallet_monetization": walletMonetization,
            "account_alerts": accountAlerts,
            "draft_reminders": draftReminders,
        ]
    }

    public static func fromDictionary(_ dict: [String: Any]?) -> NotificationPrefs {
        guard let d = dict else { return NotificationPrefs() }
        return NotificationPrefs(
            pushEnabled: (d["push_enabled"] as? Bool) ?? true,
            posts: (d["posts"] as? Bool) ?? true,
            suggestedPosts: (d["suggested_posts"] as? Bool) ?? ((d["suggested"] as? Bool) ?? true),
            communityPosts: (d["community_posts"] as? Bool) ?? true,
            mentionsReplies: (d["mentions_replies"] as? Bool) ?? true,
            likesReposts: (d["likes_reposts"] as? Bool) ?? true,
            newFollowers: (d["new_followers"] as? Bool) ?? true,
            contactJoined: (d["contact_joined"] as? Bool) ?? true,
            profileVisits: (d["profile_visits"] as? Bool) ?? true,
            directMessages: (d["direct_messages"] as? Bool) ?? true,
            vibeCalls: (d["vibe_calls"] as? Bool) ?? true,
            liveSpaces: (d["live_spaces"] as? Bool) ?? true,
            campusHighlights: (d["campus_highlights"] as? Bool) ?? true,
            walletMonetization: (d["wallet_monetization"] as? Bool) ?? true,
            accountAlerts: (d["account_alerts"] as? Bool) ?? true,
            draftReminders: (d["draft_reminders"] as? Bool) ?? true
        )
    }
}

// MARK: - Drafts & Scheduled Posts

public struct DraftMediaRef: Codable, Hashable {
    public var url: String
    public var type: String = "image"
    public var altText: String = ""
    public var thumbnailUrl: String? = nil

    enum CodingKeys: String, CodingKey {
        case url, type
        case altText = "alt_text"
        case thumbnailUrl = "thumbnail_url"
    }

    public init(url: String, type: String = "image", altText: String = "", thumbnailUrl: String? = nil) {
        self.url = url
        self.type = type
        self.altText = altText
        self.thumbnailUrl = thumbnailUrl
    }
}

public struct DraftThreadItem: Codable, Identifiable, Hashable {
    public var id: String
    public var text: String
    public var mediaItems: [DraftMediaRef]

    enum CodingKeys: String, CodingKey {
        case id, text
        case mediaItems = "media_items"
    }

    public init(id: String = UUID().uuidString, text: String = "", mediaItems: [DraftMediaRef] = []) {
        self.id = id
        self.text = text
        self.mediaItems = mediaItems
    }
}

public struct PostDraftItem: Identifiable, Hashable {
    public let id: String
    public var userId: String = ""
    public var kind: String = "pulse" // "pulse" | "squad" | "reel"
    public var threadItems: [DraftThreadItem] = []
    public var title: String? = nil
    public var communitySlug: String? = nil
    public var flair: String? = nil
    public var flairId: String? = nil
    public var anonymousMask: Bool = false
    public var pollOptions: [String] = []
    public var pollDays: Int = 1
    public var replyPolicy: String = "everyone"
    public var locationTag: String? = nil
    public var quotedPostId: String? = nil
    public var quotedCommentId: String? = nil
    public var subscriberOnly: Bool = false
    public var soundTitle: String? = nil
    public var durationSec: Int = 0
    public var isLivePk: Bool = false
    public var mediaItems: [DraftMediaRef] = []
    public var linkPreview: KruzLinkPreviewData? = nil
    public var scheduledForIso: String? = nil
    public var reminderAtIso: String? = nil
    public var lastRemindedAtIso: String? = nil
    public var reminderCount: Int = 0
    public var createdAtIso: String = ""
    public var updatedAtIso: String = ""

    public var previewText: String {
        if let t = title?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty { return t }
        if let first = threadItems.first?.text.trimmingCharacters(in: .whitespacesAndNewlines), !first.isEmpty { return first }
        if !mediaItems.isEmpty || threadItems.contains(where: { !$0.mediaItems.isEmpty }) { return "Media draft" }
        return "Untitled draft"
    }
}

public struct ScheduledPostItem: Identifiable, Hashable {
    public let id: String
    public var kind: String = "pulse" // "pulse" | "squad" | "reel"
    public var title: String? = nil
    public var body: String = ""
    public var campus: String = DesignTokens.defaultCampus
    public var communitySlug: String? = nil
    public var flair: String? = nil
    public var flairId: String? = nil
    public var anonymousMask: Bool = false
    public var replyPolicy: String = "everyone"
    public var subscriberOnly: Bool = false
    public var mediaItems: [PostMediaItem] = []
    public var linkPreview: KruzLinkPreviewData? = nil
    public var pollOptions: [String] = []
    public var pollDays: Int = 1
    public var soundTitle: String? = nil
    public var scheduledForIso: String = ""
    public var createdAtIso: String = ""
    public var threadItemsCount: Int = 1
    public var threadItems: [DraftThreadItem] = []

    public var previewText: String {
        let t = (title ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if !t.isEmpty { return t }
        let b = body.trimmingCharacters(in: .whitespacesAndNewlines)
        return b.isEmpty ? "Scheduled \(kind)" : b
    }
}

public struct NotificationItem: Identifiable, Hashable {
    public let id: String
    public let type: String
    public let category: String
    public let actorName: String
    public let actorHandle: String
    public let actorInitials: String
    public let accentHex: UInt32
    public var actorAvatarUrl: String? = nil
    public var actorIsSquare: Bool = false
    public var actorVerified: Bool = false
    public var actorIsGov: Bool = false
    public var affiliatedOrg: String? = nil
    public var affiliatedOrgAvatarUrl: String? = nil
    public let title: String
    public let body: String
    public let timeAgo: String
    public var read: Bool = false
    public var actorId: String? = nil
    public var targetTab: String? = nil
    public var targetPostId: String? = nil
    public var targetCommentId: String? = nil
    public var targetConversationId: String? = nil
    public var targetCommunitySlug: String? = nil
    public var targetDraftId: String? = nil
    public var txType: String? = nil
    public var loginSessionId: String? = nil
    public var loginDeviceName: String? = nil
    public var loginOsLabel: String? = nil
    public var loginAppBrowser: String? = nil
    public var loginLocation: String? = nil
    public var loginIp: String? = nil
    public var loginVerifiedByUser: Bool = false
    public var loginResolvedStatus: String? = nil
    public var postMediaUrl: String? = nil
    public var postMediaCount: Int = 0
    public var postMediaIsVideo: Bool = false
    public var stickerUrl: String? = nil
    public var mediaType: String? = nil
    public var customEmojiUrl: String? = nil
}

/// Crash-safe compact number formatter shared across Pulse, Squads, Reels, and Analytics.
public enum KruzFormat {
    public static func compactCount(_ n: Int) -> String {
        if n <= 0 { return "0" }
        let v = Double(n)
        if n < 1_000 { return "\(n)" }
        if n < 999_950 {
            let k = v / 1_000.0
            if k >= 100.0 { return "\(Int((k).rounded()))K" }
            let s = String(format: "%.1f", k)
            return s.hasSuffix(".0") ? "\(s.dropLast(2))K" : "\(s)K"
        }
        if n < 999_950_000 {
            let m = v / 1_000_000.0
            if m >= 100.0 { return "\(Int((m).rounded()))M" }
            let s = String(format: "%.1f", m)
            return s.hasSuffix(".0") ? "\(s.dropLast(2))M" : "\(s)M"
        }
        let b = v / 1_000_000_000.0
        let s = String(format: "%.1f", b)
        return s.hasSuffix(".0") ? "\(s.dropLast(2))B" : "\(s)B"
    }
}

public struct KruzEditHistoryVersion: Identifiable, Hashable {
    public var id: String { "\(isLatest)-\(versionNumber)-\(editedAt)" }
    public let versionNumber: Int
    public let isLatest: Bool
    public let body: String
    public let title: String?
    public let flair: String?
    public let soundTitle: String?
    public let mediaItems: [PostMediaItem]
    public let editedAt: String
}

public struct KruzDeviceSessionItem: Identifiable, Hashable {
    public let id: String
    public let deviceKey: String
    public let platform: String
    public let deviceName: String
    public let osName: String
    public let osVersion: String
    public let appOrBrowser: String
    public let ipAddress: String
    public let locationLabel: String
    public let status: String
    public let verifiedByUser: Bool
    public let isCurrent: Bool
    public let createdAt: String
    public let lastSeenAt: String
    public let revokedAt: String?
}

public struct KruzOrgAffiliateItem: Identifiable, Hashable {
    public var id: String { handle }
    public let handle: String
    public let displayName: String
    public let status: String
    public let avatarUrl: String?
    public let isSquare: Bool
    public let isVerified: Bool
    public let isGov: Bool
}

public enum KruzConfig {
    public static let sevenDayKzRewards: [Int] = [10, 15, 20, 25, 35, 50, 75]
    public static let defaultAiSwitches: [AiAgentSwitchItem] = [
        AiAgentSwitchItem(key: "allow_post_media", label: "Post media", description: "Let AI agents read uploaded media", enabled: false),
        AiAgentSwitchItem(key: "allow_account_profiles", label: "Account profiles", description: "Share campus & bio with AI tools", enabled: false),
        AiAgentSwitchItem(key: "allow_bio_websites", label: "Bio websites", description: "Expose external links from bio", enabled: false),
        AiAgentSwitchItem(key: "allow_account_mentions", label: "Account mentions", description: "Allow AI access to @mentions", enabled: false),
        AiAgentSwitchItem(key: "allow_user_location", label: "Campus location", description: "Share approximate campus location", enabled: false),
    ]
    public static let vibeTopics: [String] = ["Any", "Late Night", "Music", "Tech", "Study", "Banter"]
    public static let vibeRegions: [String] = ["All Regions", "Lagos", "Abuja", "UNILAG", "OAU", "UI", "Port Harcourt"]
}

// MARK: - v109: Custom Emojis, GIFs & Typing Indicator

public struct CustomEmojiItem: Identifiable, Hashable {
    public let id: String
    public let shortcode: String
    public let imageUrl: String
    public var isAnimated: Bool = false
    public var creatorId: String? = nil
    public var isGlobal: Bool = false
    public var usageCount: Int = 0
}

public struct KruzGifItem: Identifiable, Hashable {
    public let id: String
    public let title: String
    public let url: String
    public var previewUrl: String? = nil
    public var width: Int = 240
    public var height: Int = 180
    public var category: String = "trending"
}

public struct TypingUserInfo: Identifiable, Hashable {
    public let id: String
    public let userId: String
    public let displayName: String
    public let startedAt: TimeInterval
}
