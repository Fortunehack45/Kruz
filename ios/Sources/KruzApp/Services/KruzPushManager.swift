import Foundation
import UserNotifications

#if canImport(UIKit)
import UIKit
#endif

public struct KruzDeepLinkTarget: Equatable {
    public var tab: KruzTab? = nil
    public var postId: String? = nil
    public var commentId: String? = nil
    public var postKind: String? = nil
    public var draftId: String? = nil
    public var conversationId: String? = nil
    public var communitySlug: String? = nil
    public var profileHandle: String? = nil
    public var recipientUserId: String? = nil
    public var recipientHandle: String? = nil
    public var callId: String? = nil
    public var callAction: String? = nil
    public var spaceId: String? = nil
    public var spaceAction: String? = nil
    public var walletSection: String? = nil // "cash" | "kz"
    public var openWallet: Bool = false
    public var openNotifications: Bool = false
    public var openCallsHub: Bool = false
    public var openPremium: Bool = false
    public var paystackReference: String? = nil
    public var oauthCode: String? = nil
    public var oauthAccessToken: String? = nil
    public var oauthRefreshToken: String? = nil
}

/// Manages APNs registration, foreground presentation, silent call-dismiss handling,
/// and tap deep-linking across all 8 transaction push types, calls, chats, and posts.
public final class KruzPushManager: NSObject, ObservableObject, UNUserNotificationCenterDelegate {
    public static let shared = KruzPushManager()

    @Published public var permissionGranted: Bool = false
    @Published public var apnsTokenHex: String? = nil
    public var activeConversationId: String? = nil
    public var onDeepLink: ((KruzDeepLinkTarget) -> Void)?
    public var onSilentCallDismiss: ((_ callId: String, _ status: String) -> Void)?

    public func cancelTypingNotification(conversationId: String) {
        guard !conversationId.isEmpty else { return }
        let center = UNUserNotificationCenter.current()
        center.getDeliveredNotifications { items in
            let ids = items.compactMap { notif -> String? in
                let info = notif.request.content.userInfo
                let k = ("\(info["kind"] ?? info["kruz_notif_kind"] ?? "")").lowercased()
                let cid = "\(info["conversation_id"] ?? info["target_conversation_id"] ?? "")"
                return (k == "dm_typing" && cid == conversationId) ? notif.request.identifier : nil
            }
            if !ids.isEmpty {
                center.removeDeliveredNotifications(withIdentifiers: ids)
            }
        }
    }

    private override init() {
        super.init()
    }

    public func configure() {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        refreshAuthorizationStatus()
    }

    public func refreshAuthorizationStatus() {
        UNUserNotificationCenter.current().getNotificationSettings { [weak self] settings in
            DispatchQueue.main.async {
                self?.permissionGranted = settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional
            }
        }
    }

    public func requestAuthorizationAndRegister() {
        UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge]) { [weak self] granted, _ in
            DispatchQueue.main.async {
                self?.permissionGranted = granted
                #if canImport(UIKit)
                if granted {
                    UIApplication.shared.registerForRemoteNotifications()
                }
                #endif
            }
        }
    }

    public func didRegisterDeviceToken(_ deviceToken: Data) {
        let hex = deviceToken.map { String(format: "%02x", $0) }.joined()
        apnsTokenHex = hex
        #if canImport(UIKit)
        let label = UIDevice.current.model
        #else
        let label = "iOS"
        #endif
        Task {
            _ = await KruzBackendClient.shared.registerPushTokenForAllSavedAccounts(token: hex, deviceLabel: label)
        }
    }

    /// Call from AppDelegate `didReceiveRemoteNotification` for silent background pushes (e.g., call ended/declined).
    public func handleSilentRemoteNotification(_ userInfo: [AnyHashable: Any]) -> Bool {
        let kind = ("\(userInfo["kind"] ?? "")").lowercased()
        let status = ("\(userInfo["status"] ?? "")").lowercased()
        let callId = "\(userInfo["call_id"] ?? "")"
        if kind == "call" && (status == "ended" || status == "declined") && !callId.isEmpty {
            DispatchQueue.main.async { [weak self] in
                KruzLiveActivityManager.shared.endCall(callId: callId)
                self?.onSilentCallDismiss?(callId, status)
            }
            return true
        }
        return false
    }

    public func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        let info = notification.request.content.userInfo
        if handleSilentRemoteNotification(info) {
            completionHandler([])
            return
        }
        let kind = ("\(info["kind"] ?? info["kruz_notif_kind"] ?? "")").lowercased()
        let convId = "\(info["conversation_id"] ?? info["target_conversation_id"] ?? "")"
        if kind == "dm_typing" && !convId.isEmpty && convId == activeConversationId {
            completionHandler([])
            return
        }
        if kind == "message" && !convId.isEmpty {
            cancelTypingNotification(conversationId: convId)
        }
        if kind == "dm_typing" {
            completionHandler([.banner])
            return
        }
        completionHandler([.banner, .sound, .badge])
    }

    public func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let info = response.notification.request.content.userInfo
        let target = Self.parseNotificationUserInfo(info)
        DispatchQueue.main.async { [weak self] in
            self?.onDeepLink?(target)
        }
        completionHandler()
    }

    public static func parseNotificationUserInfo(_ info: [AnyHashable: Any]) -> KruzDeepLinkTarget {
        func str(_ keys: String...) -> String {
            for k in keys {
                if let v = info[k] {
                    let s = "\(v)".trimmingCharacters(in: .whitespacesAndNewlines)
                    if !s.isEmpty && s.lowercased() != "null" { return s }
                }
            }
            return ""
        }

        let kind = str("kind", "kruz_notif_kind").lowercased()
        let txType = str("tx_type").lowercased()
        let targetTab = str("target_tab", "kruz_target_tab").lowercased()
        let callId = str("call_id", "kruz_call_id")
        let convId = str("target_conversation_id", "conversation_id", "kruz_target_conv_id")
        let postId = str("target_post_id", "post_id", "kruz_target_post_id")
        let commSlug = str("target_community_slug", "community_slug", "kruz_target_comm_slug")
        let commentId = str("comment_id", "target_comment_id", "kruz_target_comment_id")
        let postKind = str("post_kind", "kruz_post_kind")
        let draftId = str("draft_id", "kruz_draft_id")
        let actorHandle = str("actor_handle", "visitor_handle", "follower_handle", "kruz_actor_handle")
        let recipientUid = str("recipient_user_id", "user_id", "kruz_recipient_user_id")
        let recipientHandle = str("recipient_handle", "kruz_recipient_handle").replacingOccurrences(of: "@", with: "")

        var target = KruzDeepLinkTarget()
        target.recipientUserId = recipientUid.isEmpty ? nil : recipientUid
        target.recipientHandle = recipientHandle.isEmpty ? nil : recipientHandle
        if !commentId.isEmpty { target.commentId = commentId }
        if !postKind.isEmpty { target.postKind = postKind }
        if kind == "draft_reminder" || !draftId.isEmpty {
            target.draftId = draftId.isEmpty ? nil : draftId
            return target
        }
        if kind == "scheduled_published" && !postId.isEmpty {
            target.tab = postKind == "squad" ? .squads : (postKind == "reel" ? .reels : .pulse)
            target.postId = postId
            return target
        }
        if !callId.isEmpty || kind == "call" || targetTab == "calls" {
            target.callId = callId.isEmpty ? nil : callId
            target.openCallsHub = true
            return target
        }
        if !convId.isEmpty || kind == "dm_typing" || kind == "message" || kind == "message_reaction" || kind == "pinned_message" || kind == "group_join" || targetTab == "chat" {
            target.tab = .chat
            target.conversationId = convId.isEmpty ? nil : convId
            return target
        }
        // All 8 transaction push types
        switch kind {
        case "market_trade":
            target.tab = .pulse
            target.postId = postId.isEmpty ? nil : postId
            return target
        case "kz_reward":
            target.openWallet = true
            target.walletSection = "kz"
            return target
        case "tip", "transfer", "withdrawal":
            target.openWallet = true
            target.walletSection = "cash"
            return target
        case "subscribe":
            if txType == "org_verification" {
                target.openPremium = true
            } else {
                target.openWallet = true
                target.walletSection = "cash"
            }
            return target
        default:
            break
        }

        if targetTab == "wallet" {
            target.openWallet = true
            target.walletSection = "cash"
            return target
        }
        if !postId.isEmpty {
            target.tab = str("post_kind") == "squad" ? .squads : (str("post_kind") == "reel" ? .reels : .pulse)
            target.postId = postId
            return target
        }
        if !commSlug.isEmpty {
            target.tab = .squads
            target.communitySlug = commSlug
            return target
        }
        if !actorHandle.isEmpty && (kind == "profile_visit" || kind == "follow" || kind == "contact_joined") {
            target.profileHandle = actorHandle
            return target
        }
        if kind == "vibe" || targetTab == "vibe" {
            target.tab = .vibe
            return target
        }
        target.openNotifications = true
        return target
    }

    /// Parses incoming `kruz://` and `https://app.kruzsocial.xyz/` URLs.
    public static func parseDeepLinkURL(_ url: URL) -> KruzDeepLinkTarget {
        var target = KruzDeepLinkTarget()
        let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)
        let queryItems = Dictionary(uniqueKeysWithValues: (comps?.queryItems ?? []).compactMap { item -> (String, String)? in
            guard let v = item.value else { return nil }
            return (item.name.lowercased(), v)
        })

        // Parse fragment parameters (Supabase OAuth implicit flow)
        var fragItems: [String: String] = [:]
        if let frag = url.fragment {
            for pair in frag.split(separator: "&") {
                let kv = pair.split(separator: "=", maxSplits: 1)
                if kv.count == 2 {
                    fragItems[String(kv[0]).lowercased()] = String(kv[1]).removingPercentEncoding ?? String(kv[1])
                }
            }
        }

        let scheme = (url.scheme ?? "").lowercased()
        let host = (url.host ?? "").lowercased()
        let pathParts = url.pathComponents.filter { $0 != "/" }

        if scheme == "kruz" && host == "auth" && pathParts.first?.lowercased() == "callback" {
            target.oauthCode = queryItems["code"]
            target.oauthAccessToken = fragItems["access_token"] ?? queryItems["access_token"]
            target.oauthRefreshToken = fragItems["refresh_token"] ?? queryItems["refresh_token"]
            return target
        }

        if scheme == "kruz" && host == "payment" && pathParts.first?.lowercased() == "callback" {
            target.paystackReference = queryItems["paystack_ref"] ?? queryItems["reference"] ?? queryItems["trxref"]
            target.openWallet = true
            target.walletSection = "cash"
            return target
        }

        if let payRef = queryItems["paystack_ref"] ?? queryItems["reference"] {
            target.paystackReference = payRef
            target.openWallet = true
            target.walletSection = "cash"
            return target
        }

        if let composeDraft = queryItems["composedraft"] ?? queryItems["draft_id"] {
            target.draftId = composeDraft
            return target
        }

        if scheme == "kruz" && host == "shortcut" {
            let first = pathParts.first?.lowercased() ?? ""
            let second = pathParts.dropFirst().first
            switch first {
            case "call":
                target.callId = second
                target.callAction = queryItems["action"] ?? (queryItems["accept"] == "1" ? "accept" : nil)
                target.openCallsHub = true
            case "space":
                target.spaceId = second
                target.spaceAction = queryItems["action"]
            case "chat":
                target.tab = .chat
                target.conversationId = second
            case "calls":
                target.openCallsHub = true
            case "vibe":
                target.tab = .vibe
            case "reels":
                target.tab = .reels
            case "squads":
                target.tab = .squads
            case "wallet":
                target.openWallet = true
                target.walletSection = queryItems["section"] ?? "cash"
            case "notifications":
                target.openNotifications = true
            default:
                target.tab = .pulse
            }
            return target
        }

        // Universal / scheme routes: /post/<id>, /u/<handle>, /k/<slug>, /g/<codeOrId>
        let routeKey = (scheme == "kruz" && !host.isEmpty) ? host : (pathParts.first?.lowercased() ?? "")
        let routeVal = (scheme == "kruz" && !host.isEmpty) ? pathParts.first : pathParts.dropFirst().first
        switch routeKey {
        case "post":
            target.tab = queryItems["post_kind"] == "squad" ? .squads : .pulse
            target.postId = routeVal
        case "u":
            target.profileHandle = routeVal?.replacingOccurrences(of: "@", with: "")
        case "k":
            target.tab = .squads
            target.communitySlug = routeVal.map { $0.hasPrefix("k/") ? $0 : "k/\($0)" }
        case "g":
            target.tab = .chat
            target.conversationId = routeVal
        case "compose":
            if let did = queryItems["draft_id"] ?? queryItems["composedraft"] ?? routeVal {
                target.draftId = did
            }
        default:
            break
        }
        return target
    }

    // MARK: - Local Draft Reminder Notifications (UNCalendarNotificationTrigger)

    public func scheduleDraftReminder(
        draftId: String,
        title: String = "Draft waiting on Kruz",
        body: String,
        fireDate: Date,
        enabled: Bool = true
    ) {
        let cleanId = draftId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanId.isEmpty else { return }
        cancelDraftReminder(draftId: cleanId)
        guard enabled, fireDate > Date() else { return }

        let content = UNMutableNotificationContent()
        content.title = title
        content.body = String(body.trimmingCharacters(in: .whitespacesAndNewlines).prefix(90))
        if content.body.isEmpty {
            content.body = "Finish and publish your saved draft on Kruz."
        }
        content.sound = .default
        content.userInfo = [
            "kind": "draft_reminder",
            "draft_id": cleanId,
            "target_tab": "compose",
        ]

        let comps = Calendar.current.dateComponents([.year, .month, .day, .hour, .minute, .second], from: fireDate)
        let trigger = UNCalendarNotificationTrigger(dateMatching: comps, repeats: false)
        let request = UNNotificationRequest(identifier: "kruz-draft-\(cleanId)", content: content, trigger: trigger)
        UNUserNotificationCenter.current().add(request) { _ in }
    }

    public func cancelDraftReminder(draftId: String) {
        let cleanId = draftId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanId.isEmpty else { return }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: ["kruz-draft-\(cleanId)"])
    }
}
