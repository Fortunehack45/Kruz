import Foundation

#if canImport(ActivityKit)
import ActivityKit

@available(iOS 16.2, *)
public struct KruzCallAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        public var statusLabel: String // "Connecting" | "Live" | "Muted" | "Ringing"
        public var isMuted: Bool
        public var isVideo: Bool
        public var participantCount: Int
        public var startedAt: Date

        public init(
            statusLabel: String = "Live",
            isMuted: Bool = false,
            isVideo: Bool = false,
            participantCount: Int = 2,
            startedAt: Date = Date()
        ) {
            self.statusLabel = statusLabel
            self.isMuted = isMuted
            self.isVideo = isVideo
            self.participantCount = participantCount
            self.startedAt = startedAt
        }
    }

    public var callId: String
    public var peerName: String
    public var callKind: String // "Voice" | "Video" | "Group" | "VibeMatch"

    public init(callId: String, peerName: String, callKind: String) {
        self.callId = callId
        self.peerName = peerName
        self.callKind = callKind
    }
}

@available(iOS 16.2, *)
public struct KruzSpaceAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        public var listenersCount: Int
        public var isPlaying: Bool
        public var isReplay: Bool
        public var progress: Double // 0.0...1.0 for replays
        public var speakerLabel: String
        public var isMuted: Bool
        public var isHost: Bool
        public var startedAt: Date

        public init(
            listenersCount: Int = 1,
            isPlaying: Bool = true,
            isReplay: Bool = false,
            progress: Double = 0,
            speakerLabel: String = "Host",
            isMuted: Bool = false,
            isHost: Bool = false,
            startedAt: Date = Date()
        ) {
            self.listenersCount = listenersCount
            self.isPlaying = isPlaying
            self.isReplay = isReplay
            self.progress = progress
            self.speakerLabel = speakerLabel
            self.isMuted = isMuted
            self.isHost = isHost
            self.startedAt = startedAt
        }
    }

    public var spaceId: String
    public var title: String
    public var hostName: String

    public init(spaceId: String, title: String, hostName: String) {
        self.spaceId = spaceId
        self.title = title
        self.hostName = hostName
    }
}

@available(iOS 16.2, *)
public struct KruzUploadAttributes: ActivityAttributes {
    public struct ContentState: Codable, Hashable {
        public var statusLabel: String
        public var progress: Double // 0.0...1.0
        public var isCompleted: Bool

        public init(
            statusLabel: String = "Uploading...",
            progress: Double = 0,
            isCompleted: Bool = false
        ) {
            self.statusLabel = statusLabel
            self.progress = progress
            self.isCompleted = isCompleted
        }
    }

    public var uploadId: String
    public var mediaKind: String // "Reel" | "Story" | "Post"

    public init(uploadId: String, mediaKind: String) {
        self.uploadId = uploadId
        self.mediaKind = mediaKind
    }
}
#endif
