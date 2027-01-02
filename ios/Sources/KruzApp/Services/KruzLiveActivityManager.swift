import Foundation
import KruzLiveActivities

#if canImport(ActivityKit)
import ActivityKit
#endif

/// Manages iOS Dynamic Island & Lock Screen Live Activities for Calls, Spaces/Replays, and Uploads.
/// Guards all ActivityKit APIs with `#if canImport(ActivityKit)` & `@available(iOS 16.2, *)` so
/// cross-platform SwiftPM checks compile cleanly.
public final class KruzLiveActivityManager {
    public static let shared = KruzLiveActivityManager()

    #if canImport(ActivityKit)
    private var activeCallActivityId: String? = nil
    private var activeSpaceActivityId: String? = nil
    private var activeUploadActivityId: String? = nil
    private var spaceStartedAtById: [String: Date] = [:]
    #endif

    private init() {}

    public func cleanupStaleActivities() {
        #if canImport(ActivityKit)
        spaceStartedAtById.removeAll()
        if #available(iOS 16.2, *) {
            Task {
                for act in Activity<KruzCallAttributes>.activities {
                    await act.end(dismissalPolicy: .immediate)
                }
                for act in Activity<KruzSpaceAttributes>.activities {
                    await act.end(dismissalPolicy: .immediate)
                }
                for act in Activity<KruzUploadAttributes>.activities {
                    await act.end(dismissalPolicy: .immediate)
                }
            }
        }
        #endif
    }

    // MARK: - Call Live Activity

    public func startOrUpdateCall(
        callId: String,
        peerName: String,
        callKind: String,
        statusLabel: String,
        isMuted: Bool,
        isVideo: Bool,
        participantCount: Int,
        startedAt: Date = Date()
    ) {
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
            let state = KruzCallAttributes.ContentState(
                statusLabel: isMuted ? "Muted" : statusLabel,
                isMuted: isMuted,
                isVideo: isVideo,
                participantCount: max(1, participantCount),
                startedAt: startedAt
            )
            if let existing = Activity<KruzCallAttributes>.activities.first(where: { $0.attributes.callId == callId }) {
                Task {
                    await existing.update(ActivityContent(state: state, staleDate: Date().addingTimeInterval(3600)))
                }
                activeCallActivityId = existing.id
                return
            }
            let attrs = KruzCallAttributes(callId: callId, peerName: peerName, callKind: callKind)
            do {
                let activity = try Activity.request(
                    attributes: attrs,
                    content: ActivityContent(state: state, staleDate: Date().addingTimeInterval(3600)),
                    pushType: nil
                )
                activeCallActivityId = activity.id
            } catch {
                activeCallActivityId = nil
            }
        }
        #endif
    }

    public func updateCall(
        callId: String,
        peerName: String,
        callKind: String,
        statusLabel: String,
        isMuted: Bool,
        isVideo: Bool,
        participantCount: Int,
        startedAt: Date = Date()
    ) {
        startOrUpdateCall(
            callId: callId,
            peerName: peerName,
            callKind: callKind,
            statusLabel: statusLabel,
            isMuted: isMuted,
            isVideo: isVideo,
            participantCount: participantCount,
            startedAt: startedAt
        )
    }

    public func endCall(callId: String? = nil) {
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            Task {
                for act in Activity<KruzCallAttributes>.activities {
                    if callId == nil || act.attributes.callId == callId || act.id == activeCallActivityId {
                        await act.end(dismissalPolicy: .immediate)
                    }
                }
                if callId == nil { activeCallActivityId = nil }
            }
        }
        #endif
    }

    // MARK: - Space / Replay Live Activity

    public func startOrUpdateSpace(
        spaceId: String,
        title: String,
        hostName: String,
        listenersCount: Int,
        isPlaying: Bool,
        isReplay: Bool,
        progress: Double = 0,
        speakerLabel: String = "Host",
        isMuted: Bool = false,
        isHost: Bool = false,
        startedAt: Date? = nil
    ) {
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
            let resolvedStart = startedAt ?? spaceStartedAtById[spaceId] ?? Date()
            spaceStartedAtById[spaceId] = resolvedStart
            let state = KruzSpaceAttributes.ContentState(
                listenersCount: max(1, listenersCount),
                isPlaying: isPlaying,
                isReplay: isReplay,
                progress: min(1.0, max(0.0, progress)),
                speakerLabel: speakerLabel,
                isMuted: isMuted,
                isHost: isHost,
                startedAt: resolvedStart
            )
            if let existing = Activity<KruzSpaceAttributes>.activities.first(where: { $0.attributes.spaceId == spaceId }) {
                Task {
                    await existing.update(ActivityContent(state: state, staleDate: Date().addingTimeInterval(3600)))
                }
                activeSpaceActivityId = existing.id
                return
            }
            let attrs = KruzSpaceAttributes(spaceId: spaceId, title: title, hostName: hostName)
            do {
                let activity = try Activity.request(
                    attributes: attrs,
                    content: ActivityContent(state: state, staleDate: Date().addingTimeInterval(3600)),
                    pushType: nil
                )
                activeSpaceActivityId = activity.id
            } catch {
                activeSpaceActivityId = nil
            }
        }
        #endif
    }

    public func updateSpace(
        spaceId: String,
        title: String,
        hostName: String,
        listenersCount: Int,
        isPlaying: Bool,
        isReplay: Bool,
        progress: Double = 0,
        speakerLabel: String = "Host",
        isMuted: Bool = false,
        isHost: Bool = false,
        startedAt: Date? = nil
    ) {
        startOrUpdateSpace(
            spaceId: spaceId,
            title: title,
            hostName: hostName,
            listenersCount: listenersCount,
            isPlaying: isPlaying,
            isReplay: isReplay,
            progress: progress,
            speakerLabel: speakerLabel,
            isMuted: isMuted,
            isHost: isHost,
            startedAt: startedAt
        )
    }

    public func endSpace(spaceId: String? = nil) {
        #if canImport(ActivityKit)
        if let spaceId {
            spaceStartedAtById.removeValue(forKey: spaceId)
        } else {
            spaceStartedAtById.removeAll()
        }
        if #available(iOS 16.2, *) {
            Task {
                for act in Activity<KruzSpaceAttributes>.activities {
                    if spaceId == nil || act.attributes.spaceId == spaceId || act.id == activeSpaceActivityId {
                        await act.end(dismissalPolicy: .immediate)
                    }
                }
                if spaceId == nil { activeSpaceActivityId = nil }
            }
        }
        #endif
    }

    // MARK: - Upload Progress Live Activity

    public func startOrUpdateUpload(uploadId: String, mediaKind: String, statusLabel: String, progress: Double) {
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            guard ActivityAuthorizationInfo().areActivitiesEnabled else { return }
            let clamped = min(1.0, max(0.0, progress))
            let state = KruzUploadAttributes.ContentState(
                statusLabel: statusLabel,
                progress: clamped,
                isCompleted: clamped >= 1.0
            )
            if let existing = Activity<KruzUploadAttributes>.activities.first(where: { $0.attributes.uploadId == uploadId }) {
                Task {
                    await existing.update(ActivityContent(state: state, staleDate: Date().addingTimeInterval(600)))
                }
                activeUploadActivityId = existing.id
                return
            }
            let attrs = KruzUploadAttributes(uploadId: uploadId, mediaKind: mediaKind)
            do {
                let activity = try Activity.request(
                    attributes: attrs,
                    content: ActivityContent(state: state, staleDate: Date().addingTimeInterval(600)),
                    pushType: nil
                )
                activeUploadActivityId = activity.id
            } catch {
                activeUploadActivityId = nil
            }
        }
        #endif
    }

    public func updateUpload(uploadId: String, mediaKind: String, statusLabel: String, progress: Double) {
        startOrUpdateUpload(uploadId: uploadId, mediaKind: mediaKind, statusLabel: statusLabel, progress: progress)
    }

    public func finishUpload(uploadId: String, label: String = "Published") {
        #if canImport(ActivityKit)
        if #available(iOS 16.2, *) {
            startOrUpdateUpload(uploadId: uploadId, mediaKind: "Post", statusLabel: label, progress: 1.0)
            DispatchQueue.main.asyncAfter(deadline: .now() + 2.0) {
                Task {
                    for act in Activity<KruzUploadAttributes>.activities where act.attributes.uploadId == uploadId {
                        await act.end(dismissalPolicy: .immediate)
                    }
                }
            }
        }
        #endif
    }
}
