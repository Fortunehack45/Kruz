import SwiftUI

enum KruzTab: String, CaseIterable, Identifiable {
    case pulse, squads, vibe, reels, chat
    var id: String { rawValue }

    var label: String {
        switch self {
        case .pulse: return "Home"
        case .squads: return "Squads"
        case .vibe: return "Vibe"
        case .reels: return "Reels"
        case .chat: return "Chat"
        }
    }

    var systemIcon: String {
        switch self {
        case .pulse: return "house"
        case .squads: return "person.3"
        case .vibe: return "video"
        case .reels: return "play.circle"
        case .chat: return "bubble.left"
        }
    }
}

struct PulsePollOption: Identifiable {
    let id: String
    let label: String
    var votes: Int
}

struct PulsePoll: Identifiable {
    let id: String
    var options: [PulsePollOption]
    let endsIn: String
    var selectedId: String? = nil
}

struct PulseCashtag {
    let symbol: String
    let price: String
    let change: String
    let positive: Bool
    let points: [CGFloat]
}

struct PulseReplyItem: Identifiable {
    let id: String
    let authorName: String
    let handle: String
    let initials: String
    var avatarImage: String? = nil
    let accentHex: UInt32
    let verified: Bool
    let timeAgo: String
    let body: String
    var likes: Int
    var liked: Bool = false
    var reposts: Int = 0
    var views: Int = 120
    var replies: [PulseReplyItem] = []
}

struct PostMediaItem: Identifiable, Hashable {
    var id: String { "\(type)-\(imageName)-\(durationLabel ?? "")" }
    let imageName: String
    var type: String = "image" // "image" | "video"
    var durationLabel: String? = nil
}

struct StorySlideItem: Identifiable {
    let id: String
    let type: String // "photo" | "text"
    var imageName: String? = nil
    let caption: String
    var musicTag: String? = nil
    var campusSticker: String? = nil
    let timeAgo: String
    var liked: Bool = false
}

struct StoryUserGroup: Identifiable {
    let id: String
    let authorName: String
    let handle: String
    let campus: String
    let initials: String
    let accentHex: UInt32
    var avatarImage: String? = nil
    var verified: Bool = false
    var affiliatedOrg: String? = nil
    var affiliatedOrgAvatarUrl: String? = nil
    var isCloseFriends: Bool = false
    var seen: Bool = false
    var slides: [StorySlideItem]
}

struct PulsePostItem: Identifiable {
    let id: String
    let authorName: String
    let handle: String
    let campus: String
    let initials: String
    var avatarImage: String? = nil
    var imageName: String? = nil
    var mediaItems: [PostMediaItem] = []
    let accentHex: UInt32
    let isSquareAvatar: Bool
    let verified: Bool
    let affiliatedOrg: String?
    var affiliatedOrgAvatarUrl: String? = nil
    let timeAgo: String
    let timestampFull: String
    let body: String
    var poll: PulsePoll? = nil
    var cashtag: PulseCashtag? = nil
    var views: Int
    var likes: Int
    var liked: Bool = false
    var reposts: Int
    var reposted: Bool = false
    var quotes: Int = 0
    var bookmarks: Int = 0
    var bookmarked: Bool = false
    var replies: [PulseReplyItem] = []
}

struct SquadCommentItem: Identifiable {
    let id: String
    let author: String
    let campus: String
    let timeAgo: String
    let body: String
    var score: Int
    var userVote: Int = 0
    let isOp: Bool
    let anonymousMask: Bool
    var children: [SquadCommentItem] = []
}

struct SquadThreadItem: Identifiable {
    let id: String
    let community: String
    let author: String
    let campus: String
    let timeAgo: String
    let flair: String
    let anonymousMask: Bool
    let title: String
    let body: String
    var avatarImage: String? = nil
    var imageName: String? = nil
    var score: Int
    var userVote: Int = 0
    var joined: Bool = false
    let commentCount: Int
    var comments: [SquadCommentItem] = []
    var crosspostedTo: String? = nil
    var crosspostSourceId: String? = nil
    var crosspostOriginCommunity: String? = nil
    var crosspostOriginAuthor: String? = nil
}

struct VibePeerItem: Identifiable {
    let id: String
    let name: String
    let campus: String
    let course: String
    let level: String
    let initials: String
    var avatarImage: String? = nil
    var posterImage: String? = nil
    let accentHex: UInt32
    let interest: String
    let icebreakers: [String]
}

struct ReelCommentItem: Identifiable {
    let id: String
    let user: String
    let initials: String
    var avatarImage: String? = nil
    let accentHex: UInt32
    let text: String
    let timeAgo: String
    var likes: Int
    var liked: Bool = false
    var verified: Bool = false
    var isOrg: Bool = false
    var isGov: Bool = false
    var affiliatedOrg: String? = nil
    var affiliatedOrgAvatarUrl: String? = nil
    var isCreator: Bool = false
    var likedByCreator: Bool = false
    var replies: [ReelCommentItem] = []
}

struct ReelCardItem: Identifiable {
    let id: String
    let creatorHandle: String
    let campus: String
    let badge: String
    let caption: String
    let soundTitle: String
    let backdropHex: UInt32
    var avatarImage: String? = nil
    var posterImage: String? = nil
    var thumbnailUrl: String? = nil
    var videoUrl: String? = nil
    var opponentPosterImage: String? = nil
    let isLivePk: Bool
    var hostScore: Int
    let opponentCampus: String
    let opponentScore: Int
    var likes: Int
    var liked: Bool = false
    var shares: Int = 0
    var commentCount: Int = 0
    var comments: [ReelCommentItem] = []
}

struct StoryReplyAttachment: Codable, Hashable {
    var storyId: String = ""
    var authorName: String = ""
    var authorHandle: String = ""
    var slideType: String = "photo"
    var mediaUrl: String? = nil
    var caption: String = ""
    var textOverlay: String = ""
    var bgHexStart: String = "#141720"
    var bgHexEnd: String = "#281816"
}

struct ChatMessageItem: Identifiable {
    let id: String
    let sender: String
    var text: String
    let time: String
    let isMe: Bool
    var reactions: [String] = []
    var storyReply: StoryReplyAttachment? = nil
    var edited: Bool = false
    var unsent: Bool = false
    var status: String = "seen"
}

struct CommunityItem: Identifiable, Hashable {
    var id: String { slug }
    let slug: String
    var name: String
    var description: String = ""
    var rules: [String] = []
    var campus: String = "ALL"
    var accentHex: UInt32 = 0xFF4F04
    var avatarUrl: String? = nil
    var bannerUrl: String? = nil
    var membersCount: Int = 0
    var joined: Bool = false
    var isAdmin: Bool = false
    var isPrivate: Bool = false
}

struct ChatThreadItem: Identifiable {
    let id: String
    let type: String
    var name: String
    var subtitle: String
    let initials: String
    var avatarImage: String? = nil
    var peerUserId: String? = nil
    var peerHandle: String? = nil
    var affiliatedOrg: String? = nil
    var affiliatedOrgAvatarUrl: String? = nil
    var description: String = ""
    var rules: [String] = []
    var inviteCode: String? = nil
    var isPublic: Bool = true
    var isAdmin: Bool = false
    let accentHex: UInt32
    var lastTime: String = "now"
    var verified: Bool = false
    var online: Bool = false
    var isSquareAvatar: Bool = false
    let encrypted: Bool
    var unread: Int
    var messages: [ChatMessageItem] = []
}

struct EscrowDealItem: Identifiable {
    let id: String
    let title: String
    let counterparty: String
    let campus: String
    let amountNgn: Int
    var status: String
}

enum KruzConfig {
    static let sevenDayKzRewards: [Int] = [10, 15, 20, 25, 35, 50, 75]
    static let spaces: [(String, String, String, Int, String?)] = []
    static let stories: [StoryUserGroup] = []
    static let vibePeers: [VibePeerItem] = []
    static let pulsePosts: [PulsePostItem] = []
    static let squadThreads: [SquadThreadItem] = []
    static let reels: [ReelCardItem] = []
    static let threads: [ChatThreadItem] = []
}
