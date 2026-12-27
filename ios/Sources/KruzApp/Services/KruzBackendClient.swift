import Foundation

/// Kruz iOS Backend & Supabase client pointing to the live Kruz Supabase project.
/// Uses the publishable key ONLY — never embed service_role secrets in client apps.
public final class KruzBackendClient {
    public static let shared = KruzBackendClient()

    public var supabaseURL: String = "https://zdtajtdueppkadhjqvgb.supabase.co"
    public var supabasePublishableKey: String = "sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy"
    public var railwayBaseURL: String = "https://kruz-production.up.railway.app"
    public var publicAppURL: String = "https://app.kruzsocial.xyz"

    public func postShareURL(_ id: String) -> String {
        "\(publicAppURL)/post/\(id.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? id)"
    }
    public func profileShareURL(_ handle: String) -> String {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        return "\(publicAppURL)/u/\(clean.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? clean)"
    }
    public func communityShareURL(_ slug: String) -> String {
        let clean = slug.hasPrefix("k/") ? String(slug.dropFirst(2)) : slug
        return "\(publicAppURL)/k/\(clean.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? clean)"
    }
    public func groupShareURL(_ codeOrId: String) -> String {
        "\(publicAppURL)/g/\(codeOrId.addingPercentEncoding(withAllowedCharacters: .urlPathAllowed) ?? codeOrId)"
    }

    public var accessToken: String? = nil
    public var currentUserId: String? = nil

    public var isSignedIn: Bool {
        !(accessToken ?? "").isEmpty && !(currentUserId ?? "").isEmpty
    }

    private init() {}

    public func fetchTable(_ table: String, query: String = "") async -> [[String: Any]] {
        let qs = query.isEmpty ? "" : "?\(query.trimmingCharacters(in: CharacterSet(charactersIn: "?")))"
        guard let url = URL(string: "\(supabaseURL)/rest/v1/\(table)\(qs)") else { return [] }
        var req = URLRequest(url: url)
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return []
        }
        return arr
    }

    public func callRPC(_ fnName: String, body: [String: Any] = [:]) async -> [String: Any]? {
        guard let url = URL(string: "\(supabaseURL)/rest/v1/rpc/\(fnName)") else { return nil }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return nil
        }
        return obj
    }

    public func signIn(email: String, password: String) async -> Result<[String: Any], Error> {
        guard let url = URL(string: "\(supabaseURL)/auth/v1/token?grant_type=password") else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Invalid server URL"]))
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["email": email, "password": password])
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(code) {
                let msg = (obj["msg"] as? String) ?? (obj["error_description"] as? String) ?? "Invalid email or password"
                return .failure(NSError(domain: "KruzAuth", code: code, userInfo: [NSLocalizedDescriptionKey: msg]))
            }
            if let token = obj["access_token"] as? String,
               let user = obj["user"] as? [String: Any],
               let uid = user["id"] as? String {
                accessToken = token
                currentUserId = uid
            }
            return .success(obj)
        } catch {
            return .failure(error)
        }
    }

    public func signUp(email: String, password: String, metadata: [String: Any] = [:]) async -> Result<[String: Any], Error> {
        guard let url = URL(string: "\(supabaseURL)/auth/v1/signup") else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Invalid server URL"]))
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        var body: [String: Any] = ["email": email, "password": password]
        if !metadata.isEmpty {
            body["data"] = metadata
        }
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(code) {
                let msg = (obj["msg"] as? String) ?? (obj["error_description"] as? String) ?? "Sign up failed"
                return .failure(NSError(domain: "KruzAuth", code: code, userInfo: [NSLocalizedDescriptionKey: msg]))
            }
            if let token = obj["access_token"] as? String,
               let user = obj["user"] as? [String: Any],
               let uid = user["id"] as? String {
                accessToken = token
                currentUserId = uid
            }
            return .success(obj)
        } catch {
            return .failure(error)
        }
    }

    public func googleOAuthURL(redirectTo: String = "kruz://auth/callback") -> URL? {
        let encoded = redirectTo.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? redirectTo
        return URL(string: "\(supabaseURL)/auth/v1/authorize?provider=google&redirect_to=\(encoded)")
    }

    public func signOut() {
        accessToken = nil
        currentUserId = nil
    }

    public struct HandleCheckResult {
        public let handle: String
        public let valid: Bool
        public let available: Bool
        public let reason: String // "available" | "taken" | "reserved" | "invalid" | "error"
    }

    public func checkHandleAvailability(_ handle: String) async -> HandleCheckResult {
        let clean = handle
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .replacingOccurrences(of: "^@+", with: "", options: .regularExpression)
            .filter { $0.isLetter || $0.isNumber || $0 == "_" }
        guard clean.count >= 3 && clean.count <= 24 else {
            return HandleCheckResult(handle: clean, valid: false, available: false, reason: "invalid")
        }
        guard let obj = await callRPC("check_handle_availability", body: ["p_handle": clean]) else {
            return HandleCheckResult(handle: clean, valid: true, available: false, reason: "error")
        }
        return HandleCheckResult(
            handle: (obj["handle"] as? String) ?? clean,
            valid: (obj["valid"] as? Bool) ?? false,
            available: (obj["available"] as? Bool) ?? false,
            reason: (obj["reason"] as? String) ?? "error"
        )
    }

    // MARK: - Multi-Account Vault (max 10 accounts)
    public static let maxSavedAccounts = 10

    public struct SavedIOSAccount: Codable, Identifiable {
        public var id: String { userId }
        public let userId: String
        public let email: String
        public let displayName: String
        public let handle: String
        public let avatarUrl: String?
        public let accessToken: String
        public let refreshToken: String
    }

    public func listSavedAccounts() -> [SavedIOSAccount] {
        guard let data = UserDefaults.standard.data(forKey: "kruz_saved_accounts_v1"),
              let list = try? JSONDecoder().decode([SavedIOSAccount].self, from: data) else {
            return []
        }
        return list
    }

    public func upsertSavedAccount(_ acc: SavedIOSAccount) {
        var list = listSavedAccounts().filter { $0.userId != acc.userId }
        guard list.count < Self.maxSavedAccounts else { return }
        list.insert(acc, at: 0)
        if let data = try? JSONEncoder().encode(Array(list.prefix(Self.maxSavedAccounts))) {
            UserDefaults.standard.set(data, forKey: "kruz_saved_accounts_v1")
        }
    }

    // MARK: - v30–v32.5 Production RPCs (Delete, Analytics, Calls, Push, Pin)
    public func deleteOwnPost(_ postId: String) async -> Bool {
        await callRPC("delete_own_post", body: ["p_post_id": postId]) != nil
    }

    public func fetchMyAnalytics(range: String = "28D") async -> [String: Any]? {
        await callRPC("fetch_my_analytics", body: ["p_range": range])
    }

    public func createCall(callType: String, title: String, inviteeIds: [String], scheduledForIso: String?) async -> [String: Any]? {
        var payload: [String: Any] = [
            "p_call_type": callType,
            "p_title": title,
            "p_invitee_ids": inviteeIds,
        ]
        if let iso = scheduledForIso { payload["p_scheduled_for"] = iso }
        return await callRPC("create_call", body: payload)
    }

    public func inviteToCall(callId: String, inviteeId: String) async -> [String: Any]? {
        await callRPC("invite_to_call", body: ["p_call_id": callId, "p_invitee_id": inviteeId])
    }

    public func respondToCall(callId: String, action: String) async -> [String: Any]? {
        await callRPC("respond_to_call", body: ["p_call_id": callId, "p_action": action])
    }

    public func joinCallByCode(_ code: String) async -> [String: Any]? {
        await callRPC("join_call_by_code", body: ["p_invite_code": code])
    }

    // MARK: - Paystack Payments & Monetization (via Railway API)
    public func fetchMonetizationStatus() async -> [String: Any]? {
        await callRPC("get_my_monetization_status")
    }

    public func initializePaystackCheckout(kind: String, billingCycle: String = "monthly", verificationRequestId: String? = nil) async -> Result<[String: Any], Error> {
        guard let token = accessToken, !token.isEmpty else {
            return .failure(NSError(domain: "KruzPay", code: 401, userInfo: [NSLocalizedDescriptionKey: "Sign in required"]))
        }
        guard let url = URL(string: "\(railwayBaseURL)/v1/payments/paystack/initialize") else {
            return .failure(NSError(domain: "KruzPay", code: -1, userInfo: [NSLocalizedDescriptionKey: "Invalid payment endpoint"]))
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        var body: [String: Any] = [
            "kind": kind,
            "billingCycle": billingCycle,
            "source": "ios",
            "callbackUrl": "kruz://payment/callback",
        ]
        if let vId = verificationRequestId, !vId.isEmpty {
            body["verificationRequestId"] = vId
        }
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(code) || (obj["ok"] as? Bool) == false {
                let msg = (obj["error"] as? String) ?? "Could not start Paystack checkout"
                return .failure(NSError(domain: "KruzPay", code: code, userInfo: [NSLocalizedDescriptionKey: msg]))
            }
            return .success(obj)
        } catch {
            return .failure(error)
        }
    }

    public func verifyPaystackPayment(reference: String) async -> [String: Any]? {
        guard let token = accessToken, !token.isEmpty,
              let enc = reference.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let url = URL(string: "\(railwayBaseURL)/v1/payments/paystack/verify?reference=\(enc)") else { return nil }
        var req = URLRequest(url: url)
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        guard let (data, _) = try? await URLSession.shared.data(for: req),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return obj
    }

    public func initializeWalletDeposit(amountKobo: Int) async -> Result<[String: Any], Error> {
        guard let token = accessToken, !token.isEmpty,
              let url = URL(string: "\(railwayBaseURL)/v1/wallet/deposit/initialize") else {
            return .failure(NSError(domain: "KruzPay", code: 401, userInfo: [NSLocalizedDescriptionKey: "Sign in required"]))
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.httpBody = try? JSONSerialization.data(withJSONObject: [
            "amountKobo": amountKobo,
            "source": "ios",
            "callbackUrl": "kruz://payment/callback",
        ])
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(code) || (obj["ok"] as? Bool) == false {
                return .failure(NSError(domain: "KruzPay", code: code, userInfo: [NSLocalizedDescriptionKey: (obj["error"] as? String) ?? "Deposit failed"]))
            }
            return .success(obj)
        } catch {
            return .failure(error)
        }
    }

    public func sendWalletP2P(recipientHandle: String, amountKobo: Int, note: String, pin: String) async -> [String: Any]? {
        await callRPC("send_wallet_p2p", body: [
            "p_recipient_handle": recipientHandle,
            "p_amount_kobo": amountKobo,
            "p_note": note,
            "p_pin": pin,
        ])
    }

    public func setWalletPin(pin: String, currentPin: String? = nil) async -> [String: Any]? {
        var payload: [String: Any] = ["p_pin": pin]
        if let currentPin, !currentPin.isEmpty { payload["p_current_pin"] = currentPin }
        return await callRPC("set_wallet_pin", body: payload)
    }

    public func suggestAvailableHandles(base: String, exclude: String? = nil, limit: Int = 5) async -> [String]? {
        guard let url = URL(string: "\(supabaseURL)/rest/v1/rpc/suggest_available_handles") else { return nil }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        var payload: [String: Any] = ["p_base": base, "p_limit": max(1, min(8, limit))]
        if let exclude, !exclude.isEmpty {
            payload["p_exclude"] = exclude.lowercased()
        }
        req.httpBody = try? JSONSerialization.data(withJSONObject: payload)
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [String] else {
            return nil
        }
        return arr
    }

    // MARK: - v32.5–v32.7 Public Groups, Org Affiliate Invites & 15-Min Premium Edit

    public func inviteOrgAffiliate(handle: String, accessToken: String) async -> Bool {
        await callVoidRpc(name: "invite_org_affiliate", body: ["p_handle": handle.replacingOccurrences(of: "@", with: "")], accessToken: accessToken)
    }

    public func removeOrgAffiliate(handle: String, accessToken: String) async -> Bool {
        await callVoidRpc(name: "remove_org_affiliate", body: ["p_handle": handle.replacingOccurrences(of: "@", with: "")], accessToken: accessToken)
    }

    public func respondOrgAffiliateInvite(orgId: String, accept: Bool, accessToken: String) async -> Bool {
        await callVoidRpc(name: "respond_org_affiliate_invite", body: ["p_org_id": orgId, "p_accept": accept], accessToken: accessToken)
    }

    public func editOwnPost(postId: String, body: String, title: String? = nil, accessToken: String) async -> Bool {
        var payload: [String: Any] = ["p_post_id": postId, "p_body": body]
        if let title { payload["p_title"] = title }
        return await callVoidRpc(name: "edit_own_post", body: payload, accessToken: accessToken)
    }

    public func editOwnComment(commentId: String, body: String, accessToken: String) async -> Bool {
        await callVoidRpc(name: "edit_own_comment", body: ["p_comment_id": commentId, "p_body": body], accessToken: accessToken)
    }

    public func deleteOwnComment(commentId: String, accessToken: String) async -> Bool {
        await callVoidRpc(name: "delete_own_comment", body: ["p_comment_id": commentId], accessToken: accessToken)
    }

    public func deleteOwnCommentAny(commentId: String) async -> Bool {
        guard let token = accessToken, !token.isEmpty else { return false }
        return await callVoidRpc(name: "delete_own_comment_any", body: ["p_comment_id": commentId], accessToken: token)
    }

    public func toggleFollow(handle: String) async -> [String: Any]? {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        return await callRPC("toggle_follow", body: ["p_target_handle": clean])
    }

    public func getProfileRelationship(handle: String) async -> [String: Any]? {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        return await callRPC("get_profile_relationship", body: ["p_target_handle": clean])
    }

    public func setPostNotificationMode(handle: String, mode: String) async -> Bool {
        guard let token = accessToken, !token.isEmpty else { return false }
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        return await callVoidRpc(name: "set_post_notification_mode", body: ["p_target_handle": clean, "p_mode": mode], accessToken: token)
    }

    public func listCommunityMembers(slug: String, limit: Int = 60) async -> [[String: Any]] {
        let norm = slug.hasPrefix("k/") ? slug : "k/\(slug)"
        guard let url = URL(string: "\(supabaseURL)/rest/v1/rpc/list_community_members") else { return [] }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["p_slug": norm, "p_limit": limit])
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return []
        }
        return arr
    }

    // MARK: - v34 Stories, Comment Engagements & Daily KZ Reward

    public func recordStoryView(storyId: String) async -> [String: Any]? {
        await callRPC("record_story_view", body: ["p_story_id": storyId])
    }

    public func toggleStoryLike(storyId: String) async -> [String: Any]? {
        await callRPC("toggle_story_like", body: ["p_story_id": storyId])
    }

    public func listStoryViewers(storyId: String) async -> [[String: Any]] {
        guard let url = URL(string: "\(supabaseURL)/rest/v1/rpc/list_story_viewers") else { return [] }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["p_story_id": storyId])
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse,
              (200...299).contains(http.statusCode),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return []
        }
        return arr
    }

    public func deleteOwnStory(storyId: String) async -> Bool {
        guard let token = accessToken, !token.isEmpty else { return false }
        return await callVoidRpc(name: "delete_own_story", body: ["p_story_id": storyId], accessToken: token)
    }

    public func toggleCommentEngagement(commentId: String, kind: String) async -> [String: Any]? {
        await callRPC("toggle_comment_engagement", body: ["p_comment_id": commentId, "p_kind": kind])
    }

    public func claimDailyKzReward() async -> [String: Any]? {
        await callRPC("claim_daily_kz_reward", body: [:])
    }

    public func sendStoryReplyMessage(
        conversationId: String,
        senderId: String,
        body: String,
        storyReply: StoryReplyAttachment
    ) async -> Bool {
        guard let url = URL(string: "\(supabaseURL)/rest/v1/messages"),
              let token = accessToken, !token.isEmpty else { return false }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        var sr: [String: Any] = [
            "story_id": storyReply.storyId,
            "author_name": storyReply.authorName,
            "author_handle": storyReply.authorHandle,
            "slide_type": storyReply.slideType,
            "caption": storyReply.caption,
            "text_overlay": storyReply.textOverlay,
            "bg_hex_start": storyReply.bgHexStart,
            "bg_hex_end": storyReply.bgHexEnd,
        ]
        if let mediaUrl = storyReply.mediaUrl { sr["media_url"] = mediaUrl }
        let payload: [String: Any] = [
            "conversation_id": conversationId,
            "sender_id": senderId,
            "body": body,
            "status": "sent",
            "story_reply": sr,
        ]
        req.httpBody = try? JSONSerialization.data(withJSONObject: payload)
        guard let (_, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse else { return false }
        return (200...299).contains(http.statusCode)
    }

    private func callVoidRpc(name: String, body: [String: Any], accessToken: String) async -> Bool {
        guard let url = URL(string: "\(supabaseURL)/rest/v1/rpc/\(name)") else { return false }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(accessToken)", forHTTPHeaderField: "Authorization")
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        guard let (_, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse else { return false }
        return (200...299).contains(http.statusCode)
    }
}
