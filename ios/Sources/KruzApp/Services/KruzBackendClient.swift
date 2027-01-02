import Foundation
import CryptoKit
import Security
#if canImport(UIKit)
import UIKit
#endif

/// Kruz iOS Backend & Supabase client pointing to the live Kruz Supabase project.
/// Uses the publishable key ONLY — never embed service_role secrets in client apps.
public final class KruzBackendClient {
    public static let shared = KruzBackendClient()

    /// Tuned HTTP/2 URLSession with generous connection pooling and shared URLCache.
    public let session: URLSession = {
        let cfg = URLSessionConfiguration.default
        cfg.httpMaximumConnectionsPerHost = 12
        cfg.timeoutIntervalForRequest = 15
        cfg.timeoutIntervalForResource = 60
        cfg.urlCache = URLCache(memoryCapacity: 50 * 1024 * 1024, diskCapacity: 200 * 1024 * 1024)
        cfg.requestCachePolicy = .useProtocolCachePolicy
        return URLSession(configuration: cfg)
    }()

    public var supabaseURL: String = "https://zdtajtdueppkadhjqvgb.supabase.co"
    public var supabasePublishableKey: String = "sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy"
    public var railwayBaseURL: String = "https://kruz-production.up.railway.app"
    public var publicAppURL: String = "https://app.kruzsocial.xyz"

    private let sessionDefaultsKey = "kruz_auth_session_v2"
    private let pkceVerifierKey = "kruz_pkce_verifier_v1"
    private let savedAccountsKey = "kruz_saved_accounts_v2"
    private let apnsTokenKey = "kruz_last_apns_token_v1"
    private let keychainService = "xyz.kruzsocial.auth"

    public var accessToken: String? = nil
    public var refreshToken: String? = nil
    public var currentUserId: String? = nil
    public var currentEmail: String? = nil

    public var isSignedIn: Bool {
        !(accessToken ?? "").isEmpty && !(currentUserId ?? "").isEmpty
    }

    private init() {
        _ = restoreSession()
    }

    // MARK: - Share URLs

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

    // MARK: - Session Persistence (Keychain + UserDefaults fallback)

    private struct StoredSession: Codable {
        let accessToken: String
        let refreshToken: String?
        let userId: String
        let email: String?
    }

    @discardableResult
    public func restoreSession() -> Bool {
        if let kcData = readKeychain(account: sessionDefaultsKey),
           let s = try? JSONDecoder().decode(StoredSession.self, from: kcData),
           !s.accessToken.isEmpty, !s.userId.isEmpty {
            accessToken = s.accessToken
            refreshToken = s.refreshToken
            currentUserId = s.userId
            currentEmail = s.email
            return true
        }
        if let udData = UserDefaults.standard.data(forKey: sessionDefaultsKey),
           let s = try? JSONDecoder().decode(StoredSession.self, from: udData),
           !s.accessToken.isEmpty, !s.userId.isEmpty {
            accessToken = s.accessToken
            refreshToken = s.refreshToken
            currentUserId = s.userId
            currentEmail = s.email
            return true
        }
        return false
    }

    private func persistSession(access: String, refresh: String?, userId: String, email: String?) {
        accessToken = access
        refreshToken = refresh
        currentUserId = userId
        if let email, !email.isEmpty { currentEmail = email }
        let stored = StoredSession(accessToken: access, refreshToken: refresh, userId: userId, email: email ?? currentEmail)
        if let data = try? JSONEncoder().encode(stored) {
            writeKeychain(data: data, account: sessionDefaultsKey)
            UserDefaults.standard.set(data, forKey: sessionDefaultsKey)
        }
        // Keep rotated access/refresh tokens synced inside savedAccountsKey
        var saved = listSavedAccounts()
        if let idx = saved.firstIndex(where: { $0.userId == userId }) {
            let old = saved[idx]
            saved[idx] = SavedIOSAccount(
                userId: old.userId,
                email: email ?? old.email,
                displayName: old.displayName,
                handle: old.handle,
                avatarUrl: old.avatarUrl,
                accessToken: access,
                refreshToken: refresh ?? old.refreshToken,
                accountTier: old.accountTier,
                isSquareAvatar: old.isSquareAvatar
            )
            if let encoded = try? JSONEncoder().encode(saved) {
                UserDefaults.standard.set(encoded, forKey: savedAccountsKey)
            }
        }
    }

    public func signOut() {
        accessToken = nil
        refreshToken = nil
        currentUserId = nil
        currentEmail = nil
        KruzFastCache.shared.clearAll()
        deleteKeychain(account: sessionDefaultsKey)
        UserDefaults.standard.removeObject(forKey: sessionDefaultsKey)
        UserDefaults.standard.removeObject(forKey: pkceVerifierKey)
    }

    private func writeKeychain(data: Data, account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: account,
        ]
        SecItemDelete(query as CFDictionary)
        var attrs = query
        attrs[kSecValueData as String] = data
        attrs[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(attrs as CFDictionary, nil)
    }

    private func readKeychain(account: String) -> Data? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        guard status == errSecSuccess, let data = result as? Data else { return nil }
        return data
    }

    private func deleteKeychain(account: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: keychainService,
            kSecAttrAccount as String: account,
        ]
        SecItemDelete(query as CFDictionary)
    }

    // MARK: - Core HTTP Helpers

    private func buildRequest(
        method: String,
        urlString: String,
        body: Any? = nil,
        bearer: String? = nil,
        extraHeaders: [String: String] = [:],
        timeout: TimeInterval = 18
    ) -> URLRequest? {
        guard let url = URL(string: urlString) else { return nil }
        var req = URLRequest(url: url, timeoutInterval: timeout)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(bearer ?? accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        for (k, v) in extraHeaders {
            req.setValue(v, forHTTPHeaderField: k)
        }
        if let body {
            req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        }
        return req
    }

    private func performWithRefresh(_ req: URLRequest, isAuthEndpoint: Bool = false) async throws -> (Data, HTTPURLResponse) {
        let (data, resp) = try await URLSession.shared.data(for: req)
        guard let http = resp as? HTTPURLResponse else {
            throw NSError(domain: "KruzNet", code: -1, userInfo: [NSLocalizedDescriptionKey: "Network error"])
        }
        if http.statusCode == 401 && !isAuthEndpoint && !(refreshToken ?? "").isEmpty {
            if await refreshSession() {
                var retried = req
                retried.setValue("Bearer \(accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
                let (d2, r2) = try await URLSession.shared.data(for: retried)
                if let h2 = r2 as? HTTPURLResponse {
                    return (d2, h2)
                }
            }
        }
        return (data, http)
    }

    public func fetchTable(_ table: String, query: String = "") async -> [[String: Any]] {
        let qs = query.isEmpty ? "" : "?\(query.trimmingCharacters(in: CharacterSet(charactersIn: "?")))"
        guard let req = buildRequest(method: "GET", urlString: "\(supabaseURL)/rest/v1/\(table)\(qs)") else { return [] }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return []
        }
        return arr
    }

    public func insertRow(_ table: String, payload: [String: Any]) async -> [String: Any]? {
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/rest/v1/\(table)",
            body: payload,
            extraHeaders: ["Prefer": "return=representation"]
        ) else { return nil }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return nil
        }
        return arr.first
    }

    public func patchTable(_ table: String, query: String, payload: [String: Any]) async -> Bool {
        let qs = query.isEmpty ? "" : "?\(query.trimmingCharacters(in: CharacterSet(charactersIn: "?")))"
        guard let req = buildRequest(
            method: "PATCH",
            urlString: "\(supabaseURL)/rest/v1/\(table)\(qs)",
            body: payload,
            extraHeaders: ["Prefer": "return=minimal"]
        ) else { return false }
        guard let (_, http) = try? await performWithRefresh(req) else { return false }
        return (200...299).contains(http.statusCode)
    }

    public func deleteRow(_ table: String, query: String) async -> Bool {
        let cleanQ = query.trimmingCharacters(in: CharacterSet(charactersIn: "?"))
        guard !cleanQ.isEmpty,
              let req = buildRequest(method: "DELETE", urlString: "\(supabaseURL)/rest/v1/\(table)?\(cleanQ)") else { return false }
        guard let (_, http) = try? await performWithRefresh(req) else { return false }
        return (200...299).contains(http.statusCode)
    }

    public func callRPC(_ fnName: String, body: [String: Any] = [:]) async -> [String: Any]? {
        guard let req = buildRequest(method: "POST", urlString: "\(supabaseURL)/rest/v1/rpc/\(fnName)", body: body) else { return nil }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode) else {
            return nil
        }
        if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
            return obj
        }
        if let str = try? JSONSerialization.jsonObject(with: data) as? String {
            return ["value": str]
        }
        if let rawStr = String(data: data, encoding: .utf8)?.trimmingCharacters(in: CharacterSet(charactersIn: "\" \n\r")), !rawStr.isEmpty {
            return ["value": rawStr]
        }
        return [:]
    }

    public func callRPCResult(_ fnName: String, body: [String: Any] = [:]) async -> Result<[String: Any], Error> {
        guard let req = buildRequest(method: "POST", urlString: "\(supabaseURL)/rest/v1/rpc/\(fnName)", body: body) else {
            return .failure(NSError(domain: "KruzRPC", code: -1, userInfo: [NSLocalizedDescriptionKey: "Something went wrong. Please try again."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req)
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) {
                let rawMsg = (obj["message"] as? String) ?? (obj["error"] as? String) ?? (obj["hint"] as? String) ?? String(data: data, encoding: .utf8)
                return .failure(NSError(domain: "KruzRPC", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(rawMsg)]))
            }
            if let ok = obj["ok"] as? Bool, ok == false {
                let rawMsg = (obj["error"] as? String) ?? (obj["message"] as? String)
                return .failure(NSError(domain: "KruzRPC", code: 400, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(rawMsg)]))
            }
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzRPC", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func callRPCArray(_ fnName: String, body: [String: Any] = [:]) async -> [[String: Any]] {
        guard let req = buildRequest(method: "POST", urlString: "\(supabaseURL)/rest/v1/rpc/\(fnName)", body: body) else { return [] }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode),
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return []
        }
        return arr
    }

    public func railwayRequest(method: String, path: String, body: [String: Any]? = nil) async -> Result<[String: Any], Error> {
        guard let token = accessToken, !token.isEmpty else {
            return .failure(NSError(domain: "KruzAPI", code: 401, userInfo: [NSLocalizedDescriptionKey: "Your session expired. Please sign in again."]))
        }
        guard let url = URL(string: "\(railwayBaseURL)\(path)") else {
            return .failure(NSError(domain: "KruzAPI", code: -1, userInfo: [NSLocalizedDescriptionKey: "Something went wrong. Please try again."]))
        }
        var req = URLRequest(url: url, timeoutInterval: 22)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        if let body {
            req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(code) || (obj["ok"] as? Bool) == false {
                let rawErr = (obj["error"] as? String) ?? (obj["message"] as? String)
                return .failure(NSError(domain: "KruzAPI", code: code, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(rawErr)]))
            }
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzAPI", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    // MARK: - Auth & OAuth (PKCE + Implicit + Session Refresh)

    public func signIn(email: String, password: String) async -> Result<[String: Any], Error> {
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/auth/v1/token?grant_type=password",
            body: ["email": email.trimmingCharacters(in: .whitespacesAndNewlines), "password": password],
            bearer: supabasePublishableKey
        ) else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Something went wrong. Please try again."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req, isAuthEndpoint: true)
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) {
                let raw = (obj["msg"] as? String) ?? (obj["error_description"] as? String) ?? (obj["error"] as? String)
                return .failure(NSError(domain: "KruzAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(raw, fallback: "Incorrect email or password.")]))
            }
            if let token = obj["access_token"] as? String,
               let user = obj["user"] as? [String: Any],
               let uid = user["id"] as? String {
                persistSession(
                    access: token,
                    refresh: obj["refresh_token"] as? String,
                    userId: uid,
                    email: user["email"] as? String
                )
            }
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func signUp(email: String, password: String, metadata: [String: Any] = [:]) async -> Result<[String: Any], Error> {
        var body: [String: Any] = ["email": email.trimmingCharacters(in: .whitespacesAndNewlines), "password": password]
        if !metadata.isEmpty { body["data"] = metadata }
        let redirect = "https://app.kruzsocial.xyz".addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "https://app.kruzsocial.xyz"
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/auth/v1/signup?redirect_to=\(redirect)",
            body: body,
            bearer: supabasePublishableKey
        ) else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Something went wrong. Please try again."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req, isAuthEndpoint: true)
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) {
                let raw = (obj["msg"] as? String) ?? (obj["error_description"] as? String) ?? (obj["error"] as? String)
                return .failure(NSError(domain: "KruzAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(raw, fallback: "Could not create your account. Please try again.")]))
            }
            if let token = obj["access_token"] as? String,
               let user = obj["user"] as? [String: Any],
               let uid = user["id"] as? String {
                persistSession(
                    access: token,
                    refresh: obj["refresh_token"] as? String,
                    userId: uid,
                    email: user["email"] as? String
                )
            }
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func refreshSession() async -> Bool {
        guard let rt = refreshToken, !rt.isEmpty,
              let req = buildRequest(
                method: "POST",
                urlString: "\(supabaseURL)/auth/v1/token?grant_type=refresh_token",
                body: ["refresh_token": rt],
                bearer: supabasePublishableKey
              ) else { return false }
        guard let (data, http) = try? await URLSession.shared.data(for: req),
              let resp = http as? HTTPURLResponse,
              (200...299).contains(resp.statusCode),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let token = obj["access_token"] as? String,
              let user = obj["user"] as? [String: Any],
              let uid = user["id"] as? String else {
            return false
        }
        persistSession(
            access: token,
            refresh: (obj["refresh_token"] as? String) ?? rt,
            userId: uid,
            email: user["email"] as? String
        )
        return true
    }

    public func signUpWithPhone(
        phone: String,
        dialCode: String,
        countryCode: String,
        password: String,
        email: String? = nil,
        metadata: [String: Any] = [:]
    ) async -> Result<[String: Any], Error> {
        guard let e164 = KruzContactsManager.normalizePhoneE164(phone, defaultDialCode: dialCode) else {
            return .failure(NSError(domain: "KruzAuth", code: 400, userInfo: [NSLocalizedDescriptionKey: "Enter a valid phone number."]))
        }
        guard let cleanEmail = email?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
              !cleanEmail.isEmpty, cleanEmail.contains("@"), cleanEmail.contains(".") else {
            return .failure(NSError(domain: "KruzAuth", code: 400, userInfo: [NSLocalizedDescriptionKey: "Enter a valid email address."]))
        }
        var body: [String: Any] = [
            "phone": e164,
            "dial_code": dialCode,
            "country_code": countryCode,
            "email": cleanEmail,
            "password": password,
        ]
        if !metadata.isEmpty { body["data"] = metadata }
        guard let req = buildRequest(method: "POST", urlString: "\(railwayBaseURL)/v1/auth/phone-signup", body: body, bearer: nil) else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Could not create your account. Please try again."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req, isAuthEndpoint: true)
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) || (obj["ok"] as? Bool) == false {
                let raw = obj["error"] as? String
                return .failure(NSError(domain: "KruzAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(raw, fallback: "Could not create your account. Please try again.")]))
            }
            if let token = obj["access_token"] as? String,
               let user = obj["user"] as? [String: Any],
               let uid = user["id"] as? String {
                persistSession(access: token, refresh: obj["refresh_token"] as? String, userId: uid, email: user["email"] as? String)
            }
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func signInWithPhone(phone: String, dialCode: String = "+234", password: String) async -> Result<[String: Any], Error> {
        guard let e164 = KruzContactsManager.normalizePhoneE164(phone, defaultDialCode: dialCode) else {
            return .failure(NSError(domain: "KruzAuth", code: 400, userInfo: [NSLocalizedDescriptionKey: "Enter a valid phone number."]))
        }
        let body: [String: Any] = ["phone": e164, "dial_code": dialCode, "password": password]
        guard let req = buildRequest(method: "POST", urlString: "\(railwayBaseURL)/v1/auth/phone-login", body: body, bearer: nil) else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Incorrect phone number or password."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req, isAuthEndpoint: true)
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) || (obj["ok"] as? Bool) == false {
                let raw = obj["error"] as? String
                return .failure(NSError(domain: "KruzAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(raw, fallback: "Incorrect phone number or password.")]))
            }
            if let token = obj["access_token"] as? String,
               let user = obj["user"] as? [String: Any],
               let uid = user["id"] as? String {
                persistSession(access: token, refresh: obj["refresh_token"] as? String, userId: uid, email: user["email"] as? String)
            }
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func registerUserPhone(phoneE164: String, countryCode: String = "NG") async -> Bool {
        guard let token = accessToken,
              let req = buildRequest(
                method: "POST",
                urlString: "\(supabaseURL)/rest/v1/rpc/register_user_phone",
                body: ["p_phone_e164": phoneE164, "p_country_code": countryCode, "p_verified": false],
                bearer: token
              ) else { return false }
        guard let (_, http) = try? await performWithRefresh(req) else { return false }
        return (200...299).contains(http.statusCode)
    }

    public func syncUserContacts(_ entries: [KruzHashedContactEntry]) async -> (ok: Bool, matchCount: Int) {
        guard let token = accessToken else { return (false, 0) }
        let payload = entries.prefix(2000).map { ["phone_hash": $0.phoneHash, "contact_name": $0.contactName] }
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/rest/v1/rpc/sync_user_contacts",
            body: ["p_contacts": payload],
            bearer: token
        ) else { return (false, 0) }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true else { return (false, 0) }
        let matches = obj["matches"] as? [[String: Any]] ?? []
        return (true, matches.count)
    }

    public func deleteSyncedContacts() async -> Bool {
        guard let token = accessToken,
              let req = buildRequest(
                method: "POST",
                urlString: "\(supabaseURL)/rest/v1/rpc/delete_synced_contacts",
                body: [:],
                bearer: token
              ) else { return false }
        guard let (_, http) = try? await performWithRefresh(req) else { return false }
        return (200...299).contains(http.statusCode)
    }

    public func validateSession() async -> Bool {
        guard let token = accessToken, !token.isEmpty,
              let req = buildRequest(method: "GET", urlString: "\(supabaseURL)/auth/v1/user", bearer: token) else {
            return false
        }
        guard let (data, http) = try? await performWithRefresh(req) else { return isSignedIn }
        if http.statusCode == 401 || http.statusCode == 403 {
            signOut()
            return false
        }
        if (200...299).contains(http.statusCode),
           let user = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let uid = user["id"] as? String {
            currentUserId = uid
            if let email = user["email"] as? String { currentEmail = email }
            return true
        }
        return isSignedIn
    }

    public static let appleOAuthEnabled = false

    public struct KruzOnboardingState: Equatable {
        public let onboardingCompleted: Bool
        public let provider: String
        public let isOAuth: Bool
        public let email: String
        public let displayName: String
        public let avatarUrl: String?
        public let handle: String
        public let campus: String
        public let homeHub: String
        public let hasPhone: Bool
    }

    public func isOAuthProviderEnabled(_ provider: String) async -> Bool {
        let clean = provider.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if clean == "apple" && !Self.appleOAuthEnabled { return false }
        guard let req = buildRequest(method: "GET", urlString: "\(supabaseURL)/auth/v1/settings", bearer: nil) else {
            return false
        }
        guard let (data, http) = try? await performWithRefresh(req, isAuthEndpoint: true),
              (200...299).contains(http.statusCode),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let external = obj["external"] as? [String: Any] else {
            return false
        }
        return (external[clean] as? Bool) == true
    }

    public func oauthURL(provider: String = "google", redirectTo: String = "kruz://auth/callback") -> URL? {
        let clean = provider.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        var bytes = [UInt8](repeating: 0, count: 32)
        _ = SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes)
        let verifier = Data(bytes).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
        UserDefaults.standard.set(verifier, forKey: pkceVerifierKey)
        let digest = SHA256.hash(data: Data(verifier.utf8))
        let challenge = Data(digest).base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
        let encodedRedirect = redirectTo.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? redirectTo
        let promptParam = clean == "google" ? "&prompt=select_account" : ""
        return URL(string: "\(supabaseURL)/auth/v1/authorize?provider=\(clean)&redirect_to=\(encodedRedirect)&code_challenge=\(challenge)&code_challenge_method=S256\(promptParam)")
    }

    public func googleOAuthURL(redirectTo: String = "kruz://auth/callback") -> URL? {
        oauthURL(provider: "google", redirectTo: redirectTo)
    }

    public func fetchMyOnboardingState() async -> KruzOnboardingState? {
        guard let token = accessToken, !token.isEmpty,
              let req = buildRequest(
                  method: "POST",
                  urlString: "\(supabaseURL)/rest/v1/rpc/get_my_onboarding_state",
                  body: [:],
                  bearer: token
              ) else { return nil }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              (obj["ok"] as? Bool) == true else { return nil }
        let rawAvatar = (obj["avatar_url"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines)
        return KruzOnboardingState(
            onboardingCompleted: (obj["onboarding_completed"] as? Bool) ?? true,
            provider: ((obj["provider"] as? String) ?? "email").lowercased(),
            isOAuth: (obj["is_oauth"] as? Bool) ?? false,
            email: (obj["email"] as? String) ?? "",
            displayName: (obj["display_name"] as? String) ?? "",
            avatarUrl: (rawAvatar?.isEmpty == false) ? rawAvatar : nil,
            handle: (obj["handle"] as? String) ?? "",
            campus: (obj["campus"] as? String) ?? "ALL",
            homeHub: (obj["home_hub"] as? String) ?? "Lagos",
            hasPhone: (obj["has_phone"] as? Bool) ?? false
        )
    }

    public func completeOAuthOnboarding(
        displayName: String,
        handle: String,
        phoneE164: String,
        countryCode: String = "NG",
        dobIso: String,
        gender: String,
        campus: String,
        homeHub: String,
        interests: [String],
        avatarUrl: String? = nil,
        clearAvatar: Bool = false
    ) async -> Result<[String: Any], Error> {
        guard let token = accessToken, !token.isEmpty else {
            return .failure(NSError(domain: "KruzAuth", code: 401, userInfo: [NSLocalizedDescriptionKey: "Please sign in first."]))
        }
        var body: [String: Any] = [
            "p_display_name": String(displayName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(50)),
            "p_handle": handle.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
            "p_phone_e164": phoneE164,
            "p_country_code": countryCode.isEmpty ? "NG" : countryCode,
            "p_dob": dobIso,
            "p_gender": gender.lowercased(),
            "p_campus": campus.isEmpty ? "ALL" : campus,
            "p_home_hub": homeHub.isEmpty ? (campus.isEmpty ? "Lagos" : campus) : homeHub,
            "p_interests": interests,
            "p_clear_avatar": clearAvatar,
        ]
        if let av = avatarUrl, !av.isEmpty {
            body["p_avatar_url"] = av
        } else {
            body["p_avatar_url"] = NSNull()
        }
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/rest/v1/rpc/complete_oauth_onboarding",
            body: body,
            bearer: token
        ) else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Could not finish account setup."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req)
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) {
                let raw = (obj["error"] as? String) ?? (obj["message"] as? String)
                return .failure(NSError(domain: "KruzAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(raw, fallback: "Could not finish account setup.")]))
            }
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func exchangeOAuthCode(_ code: String) async -> Result<[String: Any], Error> {
        guard let verifier = UserDefaults.standard.string(forKey: pkceVerifierKey), !verifier.isEmpty else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Google sign-in expired. Please try again."]))
        }
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/auth/v1/token?grant_type=pkce",
            body: ["auth_code": code, "code_verifier": verifier],
            bearer: supabasePublishableKey
        ) else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Something went wrong. Please try again."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req, isAuthEndpoint: true)
            let obj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) {
                let raw = (obj["msg"] as? String) ?? (obj["error_description"] as? String)
                return .failure(NSError(domain: "KruzAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(raw, fallback: "Google sign-in failed. Please try again.")]))
            }
            if let token = obj["access_token"] as? String,
               let user = obj["user"] as? [String: Any],
               let uid = user["id"] as? String {
                persistSession(
                    access: token,
                    refresh: obj["refresh_token"] as? String,
                    userId: uid,
                    email: user["email"] as? String
                )
            }
            UserDefaults.standard.removeObject(forKey: pkceVerifierKey)
            return .success(obj)
        } catch {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func completeOAuthImplicit(token: String, refresh: String? = nil) async -> Result<[String: Any], Error> {
        guard let req = buildRequest(method: "GET", urlString: "\(supabaseURL)/auth/v1/user", bearer: token) else {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: "Could not verify Google session."]))
        }
        do {
            let (data, http) = try await performWithRefresh(req, isAuthEndpoint: true)
            let userObj = (try? JSONSerialization.jsonObject(with: data) as? [String: Any]) ?? [:]
            if !(200...299).contains(http.statusCode) {
                return .failure(NSError(domain: "KruzAuth", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: "Could not verify Google session."]))
            }
            if let uid = userObj["id"] as? String {
                persistSession(access: token, refresh: refresh, userId: uid, email: userObj["email"] as? String)
            }
            return .success(["access_token": token, "refresh_token": refresh ?? "", "user": userObj])
        } catch {
            return .failure(NSError(domain: "KruzAuth", code: -1, userInfo: [NSLocalizedDescriptionKey: KruzErrorFormatter.friendly(error: error)]))
        }
    }

    public func sendPasswordResetEmail(_ identifier: String) async -> Bool {
        let clean = identifier.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return false }
        if let beReq = buildRequest(
            method: "POST",
            urlString: "\(railwayBaseURL)/v1/auth/forgot-password",
            body: ["identifier": clean],
            bearer: nil
        ), let (_, beHttp) = try? await performWithRefresh(beReq, isAuthEndpoint: true) {
            if (200...299).contains(beHttp.statusCode) { return true }
            if beHttp.statusCode == 503 || beHttp.statusCode == 429 { return false }
        }
        guard clean.contains("@"), !clean.hasPrefix("@"),
              let req = buildRequest(
                  method: "POST",
                  urlString: "\(supabaseURL)/auth/v1/recover?redirect_to=https%3A%2F%2Fapp.kruzsocial.xyz%3Freset_password%3D1",
                  body: ["email": clean],
                  bearer: supabasePublishableKey
              ) else { return false }
        guard let (_, http) = try? await performWithRefresh(req, isAuthEndpoint: true) else { return false }
        return (200...299).contains(http.statusCode)
    }

    // MARK: - Onboarding, Handles & Profile Sync

    public struct HandleValidationResult {
        public let valid: Bool
        public let handle: String
        public let code: String
        public let error: String?
    }

    public enum KruzHandleValidator {
        public static let minLen = 4
        public static let maxLen = 15

        public static func normalizeRaw(_ raw: String) -> String {
            let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            let stripped = trimmed.hasPrefix("@") ? String(trimmed.dropFirst()) : trimmed
            return stripped.lowercased()
        }

        private static func isAllowedAscii(_ ch: Character) -> Bool {
            guard let scalar = ch.unicodeScalars.first, ch.unicodeScalars.count == 1 else { return false }
            let v = scalar.value
            return (v >= 0x61 && v <= 0x7A) || (v >= 0x30 && v <= 0x39) || v == 0x5F
        }

        private static func isAsciiLetter(_ ch: Character) -> Bool {
            guard let scalar = ch.unicodeScalars.first, ch.unicodeScalars.count == 1 else { return false }
            let v = scalar.value
            return v >= 0x61 && v <= 0x7A
        }

        public static func validate(_ raw: String) -> HandleValidationResult {
            let handle = normalizeRaw(raw)
            if handle.isEmpty {
                return HandleValidationResult(valid: false, handle: "", code: "empty", error: "Enter a username.")
            }
            if !handle.allSatisfy(isAllowedAscii) {
                return HandleValidationResult(
                    valid: false,
                    handle: handle,
                    code: "invalid_chars",
                    error: "Only letters, numbers, and underscores (_) are allowed — no spaces or signs."
                )
            }
            if handle.hasPrefix("_") || handle.hasSuffix("_") {
                return HandleValidationResult(
                    valid: false,
                    handle: handle,
                    code: "edge_underscore",
                    error: "Username cannot start or end with an underscore."
                )
            }
            if handle.contains("__") {
                return HandleValidationResult(
                    valid: false,
                    handle: handle,
                    code: "double_underscore",
                    error: "Username cannot contain consecutive underscores."
                )
            }
            if handle.count < minLen || handle.count > maxLen {
                return HandleValidationResult(
                    valid: false,
                    handle: handle,
                    code: "invalid_length",
                    error: "Username must be 4 to 15 characters."
                )
            }
            if !handle.contains(where: isAsciiLetter) {
                return HandleValidationResult(
                    valid: false,
                    handle: handle,
                    code: "needs_letter",
                    error: "Username must include at least one letter."
                )
            }
            return HandleValidationResult(valid: true, handle: handle, code: "ok", error: nil)
        }
    }

    public struct HandleCheckResult {
        public let handle: String
        public let valid: Bool
        public let available: Bool
        public let reason: String
        public let reservedForYou: Bool
        public let message: String?
    }

    public func checkHandleAvailability(_ handle: String, email: String? = nil, phoneE164: String? = nil) async -> HandleCheckResult {
        let v = KruzHandleValidator.validate(handle)
        guard v.valid else {
            return HandleCheckResult(handle: v.handle, valid: false, available: false, reason: "invalid", reservedForYou: false, message: v.error)
        }
        let clean = v.handle
        var payload: [String: Any] = ["p_handle": clean]
        if let email, !email.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            payload["p_email"] = email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        }
        if let phoneE164, !phoneE164.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            payload["p_phone_e164"] = phoneE164.trimmingCharacters(in: .whitespacesAndNewlines)
        }
        guard let obj = await callRPC("check_handle_availability", body: payload) else {
            return HandleCheckResult(handle: clean, valid: true, available: false, reason: "error", reservedForYou: false, message: nil)
        }
        return HandleCheckResult(
            handle: (obj["handle"] as? String) ?? clean,
            valid: (obj["valid"] as? Bool) ?? false,
            available: (obj["available"] as? Bool) ?? false,
            reason: (obj["reason"] as? String) ?? "error",
            reservedForYou: (obj["reserved_for_you"] as? Bool) ?? false,
            message: obj["message"] as? String
        )
    }

    public func suggestAvailableHandles(base: String, exclude: String? = nil, limit: Int = 5) async -> [String]? {
        var payload: [String: Any] = ["p_base": base, "p_limit": max(1, min(8, limit))]
        if let exclude, !exclude.isEmpty { payload["p_exclude"] = exclude.lowercased() }
        guard let req = buildRequest(method: "POST", urlString: "\(supabaseURL)/rest/v1/rpc/suggest_available_handles", body: payload) else { return nil }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode) else { return nil }
        if let arr = try? JSONSerialization.jsonObject(with: data) as? [String] { return arr }
        if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let arr = obj["suggestions"] as? [String] { return arr }
        return nil
    }

    public func fetchOnboardingSuggestions(limitSquads: Int = 12, limitCreators: Int = 10) async -> [String: Any]? {
        await callRPC("get_onboarding_suggestions", body: [
            "p_limit_squads": limitSquads,
            "p_limit_creators": limitCreators,
        ])
    }

    public func fetchSuggestedCreators(limit: Int = 10) async -> [[String: Any]] {
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/rest/v1/rpc/get_suggested_creators",
            body: ["p_limit": limit]
        ) else { return [] }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode) else { return [] }
        if let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] {
            return arr
        }
        if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
           let arr = obj["creators"] as? [[String: Any]] {
            return arr
        }
        return []
    }

    public func upsertProfile(
        handle: String,
        displayName: String,
        campus: String,
        homeHub: String,
        interests: [String],
        bio: String = "",
        website: String = "",
        location: String = "",
        dobIso: String? = nil,
        gender: String? = nil,
        avatarUrl: String? = nil,
        onboardingCompleted: Bool = false
    ) async -> Bool {
        guard let uid = currentUserId, !uid.isEmpty else { return false }
        let v = KruzHandleValidator.validate(handle)
        let uidAscii = String(uid.lowercased().filter { ch in
            guard let sc = ch.unicodeScalars.first, ch.unicodeScalars.count == 1 else { return false }
            let val = sc.value
            return (val >= 0x61 && val <= 0x7A) || (val >= 0x30 && val <= 0x39)
        }.prefix(6))
        let safeHandle = v.valid ? v.handle : "kruz_\(uidAscii.isEmpty ? "user01" : uidAscii)"
        var payload: [String: Any] = [
            "id": uid,
            "handle": safeHandle,
            "display_name": String(displayName.trimmingCharacters(in: .whitespacesAndNewlines).prefix(16)),
            "campus": campus.isEmpty ? "ALL" : campus,
            "home_hub": homeHub.isEmpty ? "Lagos" : homeHub,
            "bio": String(bio.prefix(160)),
            "website": String(website.prefix(120)),
            "location": String(location.prefix(80)),
            "interests": interests,
        ]
        if let dobIso, !dobIso.isEmpty { payload["dob"] = dobIso }
        if let gender, !gender.isEmpty { payload["gender"] = gender.lowercased() }
        if let avatarUrl, !avatarUrl.isEmpty { payload["avatar_url"] = avatarUrl }
        if onboardingCompleted { payload["onboarding_completed"] = true }
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/rest/v1/profiles",
            body: payload,
            extraHeaders: ["Prefer": "resolution=merge-duplicates,return=minimal"]
        ) else { return false }
        if let (_, http) = try? await performWithRefresh(req), (200...299).contains(http.statusCode) {
            return true
        }
        // Railway sync-profile fallback
        let fb = await railwayRequest(method: "POST", path: "/v1/auth/sync-profile", body: payload)
        if case .success = fb { return true }
        return false
    }

    public func updateProfile(_ fields: [String: Any]) async -> Bool {
        guard let uid = currentUserId, !uid.isEmpty else { return false }
        return await patchTable("profiles", query: "id=eq.\(uid)", payload: fields)
    }

    // MARK: - Media Upload (`kruz-media` Storage)

    public func uploadMedia(folder: String, fileName: String, data: Data, contentType: String = "image/jpeg") async -> String? {
        guard let uid = currentUserId, !uid.isEmpty else { return nil }
        let safeName = fileName.replacingOccurrences(of: "[^a-zA-Z0-9._-]", with: "_", options: .regularExpression)
        let path = "\(uid)/\(folder)/\(Int(Date().timeIntervalSince1970 * 1000))_\(safeName)"
        guard let url = URL(string: "\(supabaseURL)/storage/v1/object/kruz-media/\(path)") else { return nil }
        var req = URLRequest(url: url, timeoutInterval: 90)
        req.httpMethod = "POST"
        req.setValue(supabasePublishableKey, forHTTPHeaderField: "apikey")
        req.setValue("Bearer \(accessToken ?? supabasePublishableKey)", forHTTPHeaderField: "Authorization")
        req.setValue(contentType, forHTTPHeaderField: "Content-Type")
        req.setValue("true", forHTTPHeaderField: "x-upsert")
        req.httpBody = data
        guard let (_, http) = try? await performWithRefresh(req), (200...299).contains(http.statusCode) else {
            return nil
        }
        return "\(supabaseURL)/storage/v1/object/public/kruz-media/\(path)"
    }

    // MARK: - Multi-Account Vault (max 10 accounts)

    public static let maxSavedAccounts = 10

    public struct SavedIOSAccount: Codable, Identifiable, Hashable {
        public var id: String { userId }
        public let userId: String
        public let email: String
        public let displayName: String
        public let handle: String
        public let avatarUrl: String?
        public let accessToken: String
        public let refreshToken: String
        public let accountTier: String
        public let isSquareAvatar: Bool
    }

    public func listSavedAccounts() -> [SavedIOSAccount] {
        guard let data = UserDefaults.standard.data(forKey: savedAccountsKey),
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
            UserDefaults.standard.set(data, forKey: savedAccountsKey)
        }
    }

    public func switchAccount(userId: String) -> Bool {
        guard let target = listSavedAccounts().first(where: { $0.userId == userId }) else { return false }
        persistSession(
            access: target.accessToken,
            refresh: target.refreshToken.isEmpty ? nil : target.refreshToken,
            userId: target.userId,
            email: target.email
        )
        return true
    }

    public func removeSavedAccount(userId: String) {
        let remaining = listSavedAccounts().filter { $0.userId != userId }
        if let data = try? JSONEncoder().encode(remaining) {
            UserDefaults.standard.set(data, forKey: savedAccountsKey)
        }
    }

    // MARK: - Posts, Comments, Polls, Squads, Communities & Stories

    public func deleteOwnPost(_ postId: String) async -> Bool {
        await callRPC("delete_own_post", body: ["p_post_id": postId]) != nil
    }

    public func editOwnPost(
        postId: String,
        body: String? = nil,
        title: String? = nil,
        mediaJson: [[String: Any]]? = nil,
        flair: String? = nil,
        flairId: String? = nil,
        soundTitle: String? = nil
    ) async -> Result<[String: Any], Error> {
        var payload: [String: Any] = ["p_post_id": postId]
        if let body { payload["p_body"] = body }
        if let title { payload["p_title"] = title }
        if let mediaJson { payload["p_media_json"] = mediaJson }
        if let flair { payload["p_flair"] = flair }
        if let flairId { payload["p_flair_id"] = flairId }
        if let soundTitle { payload["p_sound_title"] = soundTitle }
        return await callRPCResult("edit_own_post", body: payload)
    }

    public func getPostEditHistory(postId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("get_post_edit_history", body: ["p_post_id": postId])
    }

    public func getCommentEditHistory(commentId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("get_comment_edit_history", body: ["p_comment_id": commentId])
    }

    public func updateOwnScheduledPost(
        postId: String,
        body: String? = nil,
        title: String? = nil,
        scheduledForIso: String? = nil,
        mediaJson: [[String: Any]]? = nil,
        pollJson: [String: Any]? = nil,
        replyPolicy: String? = nil,
        communitySlug: String? = nil,
        flair: String? = nil,
        linkPreviewJson: [String: Any]? = nil,
        clearLinkPreview: Bool = false,
        threadItemsJson: [[String: Any]]? = nil
    ) async -> Result<[String: Any], Error> {
        var payload: [String: Any] = ["p_post_id": postId]
        if let body { payload["p_body"] = body }
        if let title { payload["p_title"] = title }
        if let scheduledForIso { payload["p_scheduled_for"] = scheduledForIso }
        if let mediaJson { payload["p_media_json"] = mediaJson }
        if let pollJson { payload["p_poll_json"] = pollJson }
        if let replyPolicy { payload["p_reply_policy"] = replyPolicy }
        if let communitySlug { payload["p_community_slug"] = communitySlug }
        if let flair { payload["p_flair"] = flair }
        if clearLinkPreview {
            payload["p_link_preview_json"] = [String: Any]()
        } else if let linkPreviewJson {
            payload["p_link_preview_json"] = linkPreviewJson
        }
        if let threadItemsJson {
            payload["p_thread_items_json"] = threadItemsJson
        }
        return await callRPCResult("update_own_scheduled_post", body: payload)
    }

    public func publishScheduledPostNow(postId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("publish_scheduled_post_now", body: ["p_post_id": postId])
    }

    public func fetchFeedPage(
        kind: String = "pulse",
        tab: String = "for-you",
        campus: String = "ALL",
        cursorTs: String? = nil,
        cursorId: String? = nil,
        limit: Int = 30
    ) async -> (items: [[String: Any]], nextCursorTs: String?, nextCursorId: String?, hasMore: Bool) {
        var payload: [String: Any] = [
            "p_kind": kind,
            "p_tab": tab,
            "p_campus": campus,
            "p_limit": max(1, min(limit, 100)),
        ]
        if let cursorTs, !cursorTs.isEmpty { payload["p_cursor_ts"] = cursorTs }
        if let cursorId, !cursorId.isEmpty { payload["p_cursor_id"] = cursorId }
        guard let res = await callRPC("fetch_feed_page", body: payload) else {
            return ([], nil, nil, false)
        }
        let items = (res["items"] as? [[String: Any]]) ?? []
        let nextTs = res["next_cursor_ts"] as? String
        let nextId = res["next_cursor_id"] as? String
        let hasMore = (res["has_more"] as? Bool) ?? false
        return (items, nextTs, nextId, hasMore)
    }

    // MARK: - Post Drafts & Scheduled Posts

    public func fetchMyDrafts() async -> [PostDraftItem] {
        guard let uid = currentUserId, !uid.isEmpty else { return [] }
        let rows = await fetchTable(
            "post_drafts",
            query: "select=*&user_id=eq.\(uid)&order=updated_at.desc&limit=50"
        )
        return rows.compactMap { KruzSupabaseDataService.parsePostDraft($0) }
    }

    public func fetchDraftById(_ draftId: String) async -> PostDraftItem? {
        guard let uid = currentUserId, !uid.isEmpty, !draftId.isEmpty else { return nil }
        let rows = await fetchTable(
            "post_drafts",
            query: "select=*&id=eq.\(draftId)&user_id=eq.\(uid)&limit=1"
        )
        return rows.first.flatMap { KruzSupabaseDataService.parsePostDraft($0) }
    }

    public func upsertDraft(_ draft: PostDraftItem) async -> PostDraftItem? {
        guard let uid = currentUserId, !uid.isEmpty else { return nil }
        let normPolicy = draft.replyPolicy == "mentioned" ? "mentions" : draft.replyPolicy
        let threadPayload: [[String: Any]] = draft.threadItems.map { item in
            let mediaArr: [[String: Any]] = item.mediaItems.map { m in
                var dict: [String: Any] = [
                    "url": m.url,
                    "type": m.type,
                    "alt_text": m.altText,
                ]
                if let thumb = m.thumbnailUrl { dict["thumbnail_url"] = thumb }
                return dict
            }
            return [
                "id": item.id,
                "text": item.text,
                "media_items": mediaArr,
            ]
        }
        let mediaPayload: [[String: Any]] = draft.mediaItems.map { m in
            var dict: [String: Any] = [
                "url": m.url,
                "type": m.type,
                "alt_text": m.altText,
            ]
            if let thumb = m.thumbnailUrl { dict["thumbnail_url"] = thumb }
            return dict
        }
        var payload: [String: Any] = [
            "user_id": uid,
            "kind": draft.kind,
            "thread_items_json": threadPayload,
            "title": draft.title ?? NSNull(),
            "community_slug": draft.communitySlug ?? NSNull(),
            "flair": draft.flair ?? NSNull(),
            "flair_id": draft.flairId ?? NSNull(),
            "anonymous_mask": draft.anonymousMask,
            "reply_policy": ["everyone", "following", "verified", "mentions"].contains(normPolicy) ? normPolicy : "everyone",
            "location_tag": draft.locationTag ?? NSNull(),
            "quoted_post_id": draft.quotedPostId ?? NSNull(),
            "quoted_comment_id": draft.quotedCommentId ?? NSNull(),
            "subscriber_only": draft.subscriberOnly,
            "sound_title": draft.soundTitle ?? NSNull(),
            "duration_sec": max(0, draft.durationSec),
            "is_live_pk": draft.isLivePk,
            "media_json": mediaPayload,
            "link_preview_json": draft.linkPreview?.jsonDictionary ?? NSNull(),
            "scheduled_for": draft.scheduledForIso ?? NSNull(),
            "reminder_at": draft.reminderAtIso ?? NSNull(),
            "updated_at": ISO8601DateFormatter().string(from: Date()),
        ]
        if !draft.pollOptions.filter({ !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }).isEmpty {
            payload["poll_json"] = [
                "options": draft.pollOptions,
                "days": draft.pollDays,
            ]
        } else {
            payload["poll_json"] = NSNull()
        }

        let isUuid = draft.id.count == 36 && draft.id.filter({ $0 == "-" }).count == 4
        if isUuid {
            guard let req = buildRequest(
                method: "PATCH",
                urlString: "\(supabaseURL)/rest/v1/post_drafts?id=eq.\(draft.id)&user_id=eq.\(uid)",
                body: payload,
                extraHeaders: ["Prefer": "return=representation"]
            ) else { return nil }
            if let (data, http) = try? await performWithRefresh(req),
               (200...299).contains(http.statusCode),
               let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]],
               let first = arr.first {
                return KruzSupabaseDataService.parsePostDraft(first)
            }
        }
        if let inserted = await insertRow("post_drafts", payload: payload) {
            return KruzSupabaseDataService.parsePostDraft(inserted)
        }
        return nil
    }

    public func deleteDraft(_ draftId: String) async -> Bool {
        guard let uid = currentUserId, !uid.isEmpty, !draftId.isEmpty else { return false }
        KruzPushManager.shared.cancelDraftReminder(draftId: draftId)
        return await deleteRow("post_drafts", query: "id=eq.\(draftId)&user_id=eq.\(uid)")
    }

    public func fetchMyScheduledPosts() async -> [ScheduledPostItem] {
        guard let uid = currentUserId, !uid.isEmpty else { return [] }
        let rows = await fetchTable(
            "posts",
            query: "select=*&author_id=eq.\(uid)&status=eq.scheduled&deleted_at=is.null&thread_root_id=is.null&order=scheduled_for.asc&limit=50"
        )
        var roots = rows.compactMap { KruzSupabaseDataService.parseScheduledPost($0) }
        guard !roots.isEmpty else { return [] }
        let rootIds = roots.map { $0.id }.filter { $0.count == 36 }
        var childrenByRoot: [String: [DraftThreadItem]] = [:]
        if !rootIds.isEmpty {
            let childRows = await fetchTable(
                "posts",
                query: "select=id,thread_root_id,thread_position,body,media_json&author_id=eq.\(uid)&status=eq.scheduled&deleted_at=is.null&thread_root_id=in.(\(rootIds.joined(separator: ",")))&order=thread_position.asc"
            )
            for row in childRows {
                guard let rid = row["thread_root_id"] as? String, !rid.isEmpty else { continue }
                let cid = (row["id"] as? String) ?? UUID().uuidString
                let body = (row["body"] as? String) ?? ""
                let mediaRefs: [DraftMediaRef] = ((row["media_json"] as? [[String: Any]]) ?? []).compactMap { m in
                    guard let u = m["url"] as? String, !u.isEmpty else { return nil }
                    return DraftMediaRef(url: u, type: (m["type"] as? String) ?? "image", altText: (m["alt_text"] as? String) ?? "", thumbnailUrl: m["thumbnail_url"] as? String)
                }
                childrenByRoot[rid, default: []].append(DraftThreadItem(id: cid, text: body, mediaItems: mediaRefs))
            }
        }
        for i in roots.indices {
            let rootMediaRefs = roots[i].mediaItems.compactMap { m -> DraftMediaRef? in
                guard let u = m.url, !u.isEmpty else { return nil }
                return DraftMediaRef(url: u, type: m.isVideo ? "video" : "image")
            }
            let combined = [DraftThreadItem(id: roots[i].id, text: roots[i].body, mediaItems: rootMediaRefs)] + (childrenByRoot[roots[i].id] ?? [])
            roots[i].threadItems = combined
            roots[i].threadItemsCount = combined.count
        }
        return roots
    }

    public func setPinnedPost(_ postId: String?) async -> Bool {
        await updateProfile(["pinned_post_id": postId ?? NSNull()])
    }

    public func setPostReplyPolicy(postId: String, policy: String) async -> Bool {
        await patchTable("posts", query: "id=eq.\(postId)", payload: ["reply_policy": policy])
    }

    public func togglePostEngagementRPC(postId: String, kind: String, note: String? = nil) async -> [String: Any]? {
        var body: [String: Any] = ["p_post_id": postId, "p_kind": kind]
        if let note {
            body["p_note"] = String(note.trimmingCharacters(in: .whitespacesAndNewlines).prefix(280))
        }
        return await callRPC("toggle_post_engagement", body: body)
    }

    public func togglePostEngagement(postId: String, kind: String, active: Bool, note: String? = nil) async -> Bool {
        guard let uid = currentUserId, !uid.isEmpty else { return false }
        if active {
            var payload: [String: Any] = ["post_id": postId, "user_id": uid, "kind": kind]
            if let note { payload["note"] = String(note.trimmingCharacters(in: .whitespacesAndNewlines).prefix(280)) }
            guard let req = buildRequest(
                method: "POST",
                urlString: "\(supabaseURL)/rest/v1/post_engagements?on_conflict=post_id,user_id,kind",
                body: payload,
                extraHeaders: ["Prefer": "resolution=merge-duplicates,return=minimal"]
            ) else { return false }
            guard let (_, http) = try? await performWithRefresh(req) else { return false }
            return (200...299).contains(http.statusCode)
        } else {
            return await deleteRow("post_engagements", query: "post_id=eq.\(postId)&user_id=eq.\(uid)&kind=eq.\(kind)")
        }
    }

    public func togglePollVote(postId: String, optionId: String) async -> [String: Any]? {
        await callRPC("toggle_poll_vote", body: ["p_post_id": postId, "p_option_id": optionId])
    }

    public func setSquadVote(postId: String, direction: Int) async -> [String: Any]? {
        await callRPC("set_squad_vote", body: ["p_post_id": postId, "p_direction": max(-1, min(1, direction))])
    }

    public func insertComment(postId: String, body: String, parentId: String? = nil, anonymousMask: Bool = false, mediaUrl: String? = nil, linkPreview: [String: Any]? = nil) async -> [String: Any]? {
        guard let uid = currentUserId, !uid.isEmpty else { return nil }
        var payload: [String: Any] = [
            "post_id": postId,
            "author_id": uid,
            "body": body,
            "anonymous_mask": anonymousMask,
        ]
        if let parentId, !parentId.isEmpty { payload["parent_comment_id"] = parentId }
        if let mediaUrl, !mediaUrl.isEmpty { payload["media_url"] = mediaUrl }
        if let linkPreview { payload["link_preview_json"] = linkPreview }
        return await insertRow("post_comments", payload: payload)
    }

    public func editOwnComment(
        commentId: String,
        body: String? = nil,
        mediaUrl: String? = nil,
        clearMedia: Bool = false
    ) async -> Result<[String: Any], Error> {
        var payload: [String: Any] = ["p_comment_id": commentId, "p_clear_media": clearMedia]
        if let body { payload["p_body"] = body }
        if let mediaUrl, !clearMedia { payload["p_media_url"] = mediaUrl }
        return await callRPCResult("edit_own_comment", body: payload)
    }

    public func deleteOwnCommentAny(commentId: String? = nil, postId: String? = nil, body: String? = nil) async -> Bool {
        let payload: [String: Any] = [
            "p_comment_id": commentId ?? NSNull(),
            "p_post_id": postId ?? NSNull(),
            "p_body": body ?? NSNull(),
        ]
        guard let res = await callRPC("delete_own_comment_any", body: payload) else {
            return false
        }
        if let deletedInt = res["deleted"] as? Int {
            return deletedInt > 0
        }
        if let deletedBool = res["deleted"] as? Bool {
            return deletedBool
        }
        if let deletedNum = res["deleted"] as? NSNumber {
            return deletedNum.intValue > 0
        }
        return false
    }

    public func toggleCommentEngagement(commentId: String, kind: String) async -> [String: Any]? {
        await callRPC("toggle_comment_engagement", body: ["p_comment_id": commentId, "p_kind": kind])
    }

    public func joinCommunity(slug: String) async -> Bool {
        await callRPC("join_community", body: ["p_slug": slug]) != nil
    }

    public func leaveCommunity(slug: String) async -> Bool {
        await callRPC("leave_community", body: ["p_slug": slug]) != nil
    }

    public func createCommunity(slug: String, name: String, description: String, campus: String, accentColor: String, iconUrl: String?, bannerUrl: String?, rules: [String], isPrivate: Bool) async -> Result<[String: Any], Error> {
        await callRPCResult("create_community", body: [
            "p_slug": slug,
            "p_name": name,
            "p_description": description,
            "p_campus": campus,
            "p_accent_color": accentColor,
            "p_icon_url": iconUrl ?? NSNull(),
            "p_banner_url": bannerUrl ?? NSNull(),
            "p_rules": rules,
            "p_is_private": isPrivate,
        ])
    }

    public func updateCommunity(slug: String, name: String, description: String, iconUrl: String?, bannerUrl: String?, rules: [String], isPrivate: Bool) async -> Result<[String: Any], Error> {
        await callRPCResult("update_community", body: [
            "p_slug": slug,
            "p_name": name,
            "p_description": description,
            "p_icon_url": iconUrl ?? NSNull(),
            "p_banner_url": bannerUrl ?? NSNull(),
            "p_rules": rules,
            "p_is_private": isPrivate,
        ])
    }

    public func listCommunityMembers(slug: String, limit: Int = 60) async -> [[String: Any]] {
        let norm = slug.hasPrefix("k/") ? slug : "k/\(slug)"
        return await callRPCArray("list_community_members", body: ["p_slug": norm, "p_limit": limit])
    }

    public func setCommunityMemberRole(slug: String, targetUserId: String, role: String) async -> Bool {
        await callRPC("set_community_member_role", body: ["p_slug": slug, "p_target_user_id": targetUserId, "p_role": role]) != nil
    }

    // Stories
    public func recordStoryView(storyId: String) async -> [String: Any]? {
        await callRPC("record_story_view", body: ["p_story_id": storyId])
    }

    public func batchRecordPostViews(_ events: [[String: Any]]) async -> [String: Int] {
        guard !events.isEmpty,
              let res = await callRPC("batch_record_post_views", body: ["p_events": events]),
              let counts = res["counts"] as? [String: Any] else { return [:] }
        var out: [String: Int] = [:]
        for (k, v) in counts {
            if let i = v as? Int { out[k] = i }
            else if let d = v as? Double { out[k] = Int(d) }
        }
        return out
    }

    public func fetchMyRankingSignals() async -> KruzRankingSignals? {
        guard let res = await callRPC("get_my_ranking_signals", body: [:]),
              (res["ok"] as? Bool) == true else { return nil }
        let interests = (res["interests"] as? [String]) ?? []
        let campus = (res["campus"] as? String) ?? ""
        let homeHub = (res["home_hub"] as? String) ?? ""
        let following = Set(((res["following_handles"] as? [String]) ?? []).map { $0.lowercased() })
        let squads = Set(((res["joined_squads"] as? [String]) ?? []).map { $0.lowercased() })
        let blocked = Set(((res["blocked_user_ids"] as? [String]) ?? []).map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty })
        let hidden = Set(((res["hidden_post_ids"] as? [String]) ?? []).map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty })
        var topics: [String: Double] = [:]
        if let tw = res["topic_weights"] as? [String: Any] {
            for (k, v) in tw {
                if let d = v as? Double { topics[k.lowercased()] = d }
                else if let i = v as? Int { topics[k.lowercased()] = Double(i) }
            }
        }
        var authors: [String: AuthorAffinitySignal] = [:]
        if let au = res["author_signals"] as? [String: [String: Any]] {
            for (k, r) in au {
                let score = (r["score"] as? Double) ?? Double((r["score"] as? Int) ?? 0)
                let dwell = Int64((r["dwell_ms"] as? Int) ?? Int((r["dwell_ms"] as? Double) ?? 0))
                let views = (r["views"] as? Int) ?? Int((r["views"] as? Double) ?? 0)
                let skips = (r["skips"] as? Int) ?? Int((r["skips"] as? Double) ?? 0)
                let engs = (r["engagements"] as? Int) ?? Int((r["engagements"] as? Double) ?? 0)
                authors[k.lowercased()] = AuthorAffinitySignal(score: score, dwellMs: dwell, views: views, skips: skips, engagements: engs)
            }
        }
        return KruzRankingSignals(
            interests: interests,
            campus: campus,
            homeHub: homeHub,
            followingHandles: following,
            joinedSquads: squads,
            blockedUserIds: blocked,
            hiddenPostIds: hidden,
            topicWeights: topics,
            authorSignals: authors
        )
    }

    public func seedOnboardingInterestSignals(_ interests: [String]) async -> Bool {
        let clean = interests.map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
        guard !clean.isEmpty else { return true }
        let res = await callRPC("seed_onboarding_interest_signals", body: ["p_interests": clean])
        return (res?["ok"] as? Bool) == true
    }

    public func toggleStoryLike(storyId: String) async -> [String: Any]? {
        await callRPC("toggle_story_like", body: ["p_story_id": storyId])
    }

    public func listStoryViewers(storyId: String) async -> [[String: Any]] {
        await callRPCArray("list_story_viewers", body: ["p_story_id": storyId])
    }

    public func deleteOwnStory(storyId: String) async -> Bool {
        await callRPC("delete_own_story", body: ["p_story_id": storyId]) != nil
    }

    // MARK: - Spaces

    public func createSpace(title: String, topic: String, campus: String, scheduledForIso: String?, recordSpace: Bool, postBody: String?) async -> Result<[String: Any], Error> {
        await callRPCResult("create_space", body: [
            "p_title": title,
            "p_topic": topic,
            "p_campus": campus,
            "p_scheduled_for": scheduledForIso ?? NSNull(),
            "p_record_space": recordSpace,
            "p_post_body": postBody ?? NSNull(),
        ])
    }

    public func startScheduledSpace(spaceId: String) async -> Bool {
        await callRPC("start_scheduled_space", body: ["p_space_id": spaceId]) != nil
    }

    public func endSpace(spaceId: String) async -> Bool {
        await callRPC("end_space", body: ["p_space_id": spaceId]) != nil
    }

    public func joinSpace(spaceId: String) async -> [String: Any]? {
        await callRPC("join_space", body: ["p_space_id": spaceId])
    }

    public func leaveSpace(spaceId: String) async -> Bool {
        await callRPC("leave_space", body: ["p_space_id": spaceId]) != nil
    }

    public func toggleSpaceReminder(spaceId: String) async -> [String: Any]? {
        await callRPC("toggle_space_reminder", body: ["p_space_id": spaceId])
    }

    public func listProfileRepostedComments(handle: String, limit: Int = 40) async -> [[String: Any]] {
        let clean = handle.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "@", with: "")
        guard !clean.isEmpty else { return [] }
        return await callRPCArray("list_profile_reposted_comments", body: ["p_handle": clean, "p_limit": limit])
    }

    public func listFeedRepostedComments(limit: Int = 20) async -> [[String: Any]] {
        await callRPCArray("list_feed_reposted_comments", body: ["p_limit": limit])
    }

    public func setPostRepost(postId: String, active: Bool, note: String? = nil) async -> (ok: Bool, active: Bool, note: String, repostsCount: Int) {
        var body: [String: Any] = ["p_post_id": postId, "p_active": active]
        if let note {
            body["p_note"] = note
        }
        guard let res = await callRPC("set_post_repost", body: body) else {
            return (false, !active, note ?? "", -1)
        }
        let ok = (res["ok"] as? Bool) ?? false
        let resActive = (res["active"] as? Bool) ?? active
        let resNote = (res["note"] as? String) ?? ""
        let count: Int
        if let n = res["reposts_count"] as? Int {
            count = n
        } else if let n = res["reposts_count"] as? Int64 {
            count = Int(n)
        } else if let n = res["reposts_count"] as? Double {
            count = Int(n)
        } else {
            count = -1
        }
        return (ok, resActive, resNote, count)
    }

    public func listReelFriendReposts(postIds: [String]) async -> [[String: Any]] {
        let validIds = postIds.filter { $0.count == 36 }
        guard !validIds.isEmpty else { return [] }
        return await callRPCArray("list_reel_friend_reposts", body: ["p_post_ids": validIds])
    }

    public func listProfileRepostedReels(handle: String, limit: Int = 40) async -> [[String: Any]] {
        let clean = handle.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "@", with: "")
        guard !clean.isEmpty else { return [] }
        return await callRPCArray("list_profile_reposted_reels", body: ["p_handle": clean, "p_limit": max(1, min(100, limit))])
    }

    public func fetchSinglePostRowWithComments(postId: String) async -> ([String: Any]?, [[String: Any]]) {
        guard postId.count == 36 else { return (nil, []) }
        async let pRows = fetchTable("posts", query: "select=*,author:profiles!posts_author_id_fkey(*)&id=eq.\(postId)&status=eq.published&deleted_at=is.null&limit=1")
        async let cRows = fetchTable(
            "post_comments",
            query: "select=id,post_id,parent_comment_id,author_id,body,media_url,link_preview_json,anonymous_mask,likes_count,reposts_count,bookmarks_count,quotes_count,upvotes_count,downvotes_count,liked_by_creator,created_at,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url)&post_id=eq.\(postId)&deleted_at=is.null&order=created_at.asc"
        )
        let fetchedPosts = await pRows
        let fetchedComments = await cRows
        return (fetchedPosts.first, fetchedComments)
    }

    public func getSpaceRoomState(spaceId: String) async -> [String: Any]? {
        await callRPC("get_space_room_state", body: ["p_space_id": spaceId])
    }

    public func setSpaceMute(spaceId: String, muted: Bool, targetUserId: String? = nil) async -> Bool {
        var body: [String: Any] = ["p_space_id": spaceId, "p_muted": muted]
        if let targetUserId { body["p_target_user_id"] = targetUserId }
        return await callRPC("set_space_mute", body: body) != nil
    }

    public func toggleSpaceHand(spaceId: String, raised: Bool) async -> Bool {
        await callRPC("toggle_space_hand", body: ["p_space_id": spaceId, "p_raised": raised]) != nil
    }

    public func sendSpaceMessage(spaceId: String, body: String) async -> Bool {
        await callRPC("send_space_message", body: ["p_space_id": spaceId, "p_body": body]) != nil
    }

    public func sendSpaceReaction(spaceId: String, emoji: String) async -> Bool {
        await callRPC("send_space_reaction", body: ["p_space_id": spaceId, "p_emoji": emoji]) != nil
    }

    public func saveSpaceRecording(spaceId: String, audioUrl: String, durationSec: Int?) async -> Bool {
        var body: [String: Any] = ["p_space_id": spaceId, "p_audio_url": audioUrl]
        if let durationSec { body["p_duration_sec"] = durationSec }
        return await callRPC("save_space_recording", body: body) != nil
    }

    // MARK: - Chat, Groups, Calls & VibeMatch

    public func startOrGetDm(otherUserId: String) async -> String? {
        guard let res = await callRPC("start_or_get_dm", body: ["p_other_user_id": otherUserId]) else { return nil }
        return (res["value"] as? String) ?? (res["id"] as? String)
    }

    public struct DmPrivacySettings: Equatable {
        public var dmPolicy: String = "everyone"
        public var minAccountAgeDays: Int = 0
        public var routeNonMutualsToRequests: Bool = true
        public var allowMediaInRequests: Bool = false
        public var readReceiptsInRequests: Bool = false
        public var allowGroupInvites: String = "following"

        public init(
            dmPolicy: String = "everyone",
            minAccountAgeDays: Int = 0,
            routeNonMutualsToRequests: Bool = true,
            allowMediaInRequests: Bool = false,
            readReceiptsInRequests: Bool = false,
            allowGroupInvites: String = "following"
        ) {
            self.dmPolicy = dmPolicy
            self.minAccountAgeDays = minAccountAgeDays
            self.routeNonMutualsToRequests = routeNonMutualsToRequests
            self.allowMediaInRequests = allowMediaInRequests
            self.readReceiptsInRequests = readReceiptsInRequests
            self.allowGroupInvites = allowGroupInvites
        }
    }

    public struct MessageRequestItem: Identifiable {
        public var id: String { conversationId }
        public let conversationId: String
        public let otherUserId: String
        public let displayName: String
        public let handle: String
        public let avatarUrl: String?
        public let accountTier: String
        public let verified: Bool
        public let campus: String?
        public let accountAgeDays: Int
        public let reason: String
        public let lastMessageBody: String
    }

    public func getDmPrivacySettings() async -> DmPrivacySettings? {
        guard let res = await callRPC("get_dm_privacy_settings", body: [:]) else { return nil }
        return DmPrivacySettings(
            dmPolicy: (res["dm_policy"] as? String) ?? "everyone",
            minAccountAgeDays: (res["dm_min_account_age_days"] as? Int) ?? 0,
            routeNonMutualsToRequests: (res["dm_route_non_mutuals_to_requests"] as? Bool) ?? true,
            allowMediaInRequests: (res["dm_allow_media_in_requests"] as? Bool) ?? false,
            readReceiptsInRequests: (res["dm_read_receipts_in_requests"] as? Bool) ?? false,
            allowGroupInvites: (res["dm_allow_group_invites"] as? String) ?? "following"
        )
    }

    public func updateDmPrivacySettings(_ settings: DmPrivacySettings) async -> Bool {
        let body: [String: Any] = [
            "p_dm_policy": settings.dmPolicy,
            "p_min_account_age_days": settings.minAccountAgeDays,
            "p_route_non_mutuals": settings.routeNonMutualsToRequests,
            "p_allow_media_in_requests": settings.allowMediaInRequests,
            "p_read_receipts_in_requests": settings.readReceiptsInRequests,
            "p_allow_group_invites": settings.allowGroupInvites,
        ]
        return await callRPC("update_dm_privacy_settings", body: body) != nil
    }

    public func listMessageRequests() async -> [MessageRequestItem] {
        guard let res = await callRPC("list_message_requests", body: [:]),
              let rows = res["requests"] as? [[String: Any]] else {
            return []
        }
        return rows.compactMap { row in
            guard let cid = row["conversation_id"] as? String, !cid.isEmpty else { return nil }
            return MessageRequestItem(
                conversationId: cid,
                otherUserId: (row["other_user_id"] as? String) ?? "",
                displayName: (row["display_name"] as? String) ?? "Kruz user",
                handle: (row["handle"] as? String) ?? "",
                avatarUrl: row["avatar_url"] as? String,
                accountTier: (row["account_tier"] as? String) ?? "free",
                verified: (row["verified"] as? Bool) ?? false,
                campus: row["campus"] as? String,
                accountAgeDays: (row["account_age_days"] as? Int) ?? 0,
                reason: (row["dm_request_reason"] as? String) ?? "not_following",
                lastMessageBody: (row["last_message_body"] as? String) ?? "Wants to send you a message"
            )
        }
    }

    public func respondToMessageRequest(conversationId: String, action: String) async -> Bool {
        let body: [String: Any] = [
            "p_conversation_id": conversationId,
            "p_action": action,
        ]
        return await callRPC("respond_to_message_request", body: body) != nil
    }

    public func sendMessageDetailed(
        conversationId: String,
        body: String,
        replyToId: String? = nil,
        storyReply: StoryReplyAttachment? = nil,
        mediaUrl: String? = nil,
        mediaType: String? = nil,
        isVoiceNote: Bool = false,
        voiceDuration: String? = nil,
        attachment: [String: Any]? = nil,
        linkPreview: [String: Any]? = nil
    ) async -> Result<[String: Any], Error> {
        guard let uid = currentUserId, !uid.isEmpty else {
            return .failure(NSError(domain: "Kruz", code: 401, userInfo: [NSLocalizedDescriptionKey: "Not signed in"]))
        }
        var payload: [String: Any] = [
            "conversation_id": conversationId,
            "sender_id": uid,
            "body": body,
            "status": "sent",
        ]
        if let replyToId, !replyToId.isEmpty { payload["reply_to_id"] = replyToId }
        if let storyReply {
            payload["story_reply"] = [
                "story_id": storyReply.storyId,
                "author_name": storyReply.authorName,
                "author_handle": storyReply.authorHandle,
                "slide_type": storyReply.slideType,
                "media_url": storyReply.mediaUrl ?? NSNull(),
                "caption": storyReply.caption,
                "text_overlay": storyReply.textOverlay,
                "bg_hex_start": storyReply.bgHexStart,
                "bg_hex_end": storyReply.bgHexEnd,
            ]
        }
        if let mediaUrl { payload["media_url"] = mediaUrl }
        if let mediaType { payload["media_type"] = mediaType }
        if isVoiceNote {
            payload["is_voice_note"] = true
            if let voiceDuration { payload["voice_duration"] = voiceDuration }
        }
        if let attachment { payload["attachment"] = attachment }
        if let linkPreview { payload["link_preview_json"] = linkPreview }
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/rest/v1/messages",
            body: payload,
            extraHeaders: ["Prefer": "return=representation"]
        ) else {
            return .failure(NSError(domain: "Kruz", code: 400, userInfo: [NSLocalizedDescriptionKey: "Invalid request"]))
        }
        do {
            let (data, http) = try await performWithRefresh(req)
            guard (200...299).contains(http.statusCode) else {
                let msg = (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["message"] as? String ?? "Message could not be sent."
                return .failure(NSError(domain: "Kruz", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: msg]))
            }
            if let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]], let first = arr.first {
                return .success(first)
            }
            return .failure(NSError(domain: "Kruz", code: 500, userInfo: [NSLocalizedDescriptionKey: "Message could not be sent."]))
        } catch {
            return .failure(error)
        }
    }

    public func ensureTheSquareMembership() async -> [String: Any]? {
        await callRPC("ensure_the_square_membership", body: [:])
    }

    public func getTheSquareOverview(msgLimit: Int = 40, memberQuery: String = "", memberLimit: Int = 80) async -> Result<[String: Any], Error> {
        await callRPCResult("get_the_square_admin_overview", body: [
            "p_msg_limit": msgLimit,
            "p_member_query": memberQuery,
            "p_member_limit": memberLimit,
        ])
    }

    public func updateTheSquareSettings(title: String? = nil, description: String? = nil, avatarUrl: String? = nil, slowModeSeconds: Int? = nil, isReadOnly: Bool? = nil) async -> Result<[String: Any], Error> {
        var payload: [String: Any] = [:]
        if let title { payload["p_title"] = title }
        if let description { payload["p_description"] = description }
        if let avatarUrl { payload["p_avatar_url"] = avatarUrl }
        if let slowModeSeconds { payload["p_slow_mode_seconds"] = slowModeSeconds }
        if let isReadOnly { payload["p_is_read_only"] = isReadOnly }
        return await callRPCResult("update_the_square_settings", body: payload)
    }

    public func setGroupJoinNotifications(conversationId: String, enabled: Bool) async -> Result<[String: Any], Error> {
        await callRPCResult("set_group_join_notifications", body: [
            "p_conversation_id": conversationId,
            "p_enabled": enabled,
        ])
    }

    public func setGroupSlowMode(conversationId: String, seconds: Int) async -> Result<[String: Any], Error> {
        await callRPCResult("set_group_slow_mode", body: [
            "p_conversation_id": conversationId,
            "p_seconds": seconds,
        ])
    }

    public func manageSquareMember(targetUserId: String, action: String, durationMinutes: Int? = nil, reason: String = "") async -> Result<[String: Any], Error> {
        var payload: [String: Any] = [
            "p_target_user_id": targetUserId,
            "p_action": action,
            "p_reason": reason,
        ]
        if let durationMinutes { payload["p_duration_minutes"] = durationMinutes }
        return await callRPCResult("manage_square_member", body: payload)
    }

    public func squareDeleteMessage(messageId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("square_delete_message", body: ["p_message_id": messageId])
    }

    public func squarePinMessage(messageId: String, pin: Bool? = nil) async -> Result<[String: Any], Error> {
        var payload: [String: Any] = ["p_message_id": messageId]
        if let pin { payload["p_pin"] = pin }
        return await callRPCResult("square_pin_message", body: payload)
    }

    public func sendMessage(
        conversationId: String,
        body: String,
        replyToId: String? = nil,
        storyReply: StoryReplyAttachment? = nil,
        mediaUrl: String? = nil,
        mediaType: String? = nil,
        isVoiceNote: Bool = false,
        voiceDuration: String? = nil,
        attachment: [String: Any]? = nil,
        linkPreview: [String: Any]? = nil
    ) async -> [String: Any]? {
        let res = await sendMessageDetailed(
            conversationId: conversationId,
            body: body,
            replyToId: replyToId,
            storyReply: storyReply,
            mediaUrl: mediaUrl,
            mediaType: mediaType,
            isVoiceNote: isVoiceNote,
            voiceDuration: voiceDuration,
            attachment: attachment,
            linkPreview: linkPreview
        )
        if case .success(let obj) = res { return obj }
        return nil
    }

    private func parseStickerDict(_ o: [String: Any]) -> KruzStickerItem? {
        guard let id = (o["id"] as? String ?? o["sticker_id"] as? String), !id.isEmpty,
              let url = o["image_url"] as? String, !url.isEmpty else { return nil }
        return KruzStickerItem(
            id: id,
            title: (o["title"] as? String) ?? "",
            packName: (o["pack_name"] as? String) ?? "My Stickers",
            imageUrl: url,
            isAnimated: (o["is_animated"] as? Bool) ?? url.lowercased().contains(".gif"),
            creatorId: o["creator_id"] as? String,
            creatorHandle: o["creator_handle"] as? String,
            creatorName: o["creator_name"] as? String,
            usageCount: (o["usage_count"] as? Int) ?? 0,
            isSaved: (o["is_saved"] as? Bool) ?? false,
            isMine: (o["is_mine"] as? Bool) ?? false
        )
    }

    public func listMyStickers(limit: Int = 120) async -> (mine: [KruzStickerItem], discover: [KruzStickerItem]) {
        guard case .success(let obj) = await callRPCResult("list_my_stickers", body: ["p_limit": limit]) else {
            return ([], [])
        }
        let mine = ((obj["my_stickers"] as? [[String: Any]]) ?? []).compactMap(parseStickerDict)
        let discover = ((obj["discover_stickers"] as? [[String: Any]]) ?? []).compactMap(parseStickerDict)
        return (mine, discover)
    }

    public func createSticker(imageUrl: String, title: String = "", packName: String = "My Stickers", isAnimated: Bool = false) async -> KruzStickerItem? {
        let res = await callRPCResult("create_sticker", body: [
            "p_image_url": imageUrl,
            "p_title": String(title.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40)),
            "p_pack_name": packName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "My Stickers" : String(packName.prefix(40)),
            "p_is_animated": isAnimated,
        ])
        if case .success(let obj) = res { return parseStickerDict(obj) }
        return nil
    }

    public func saveStickerToCollection(stickerId: String? = nil, imageUrl: String? = nil, title: String = "", packName: String = "Saved Stickers") async -> KruzStickerItem? {
        let res = await callRPCResult("save_sticker_to_collection", body: [
            "p_sticker_id": (stickerId?.isEmpty == false ? stickerId! : NSNull()),
            "p_image_url": (imageUrl?.isEmpty == false ? imageUrl! : NSNull()),
            "p_title": String(title.trimmingCharacters(in: .whitespacesAndNewlines).prefix(40)),
            "p_pack_name": packName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Saved Stickers" : String(packName.prefix(40)),
        ])
        if case .success(let obj) = res {
            var item = parseStickerDict(obj)
            item?.isSaved = true
            return item
        }
        return nil
    }

    public func removeStickerFromCollection(stickerId: String, deleteIfOwner: Bool = false) async -> Bool {
        let res = await callRPCResult("remove_sticker_from_collection", body: [
            "p_sticker_id": stickerId,
            "p_delete_if_owner": deleteIfOwner,
        ])
        if case .success = res { return true }
        return false
    }

    public func triggerDmTypingPush(conversationId: String) async -> Bool {
        guard let token = accessToken, !token.isEmpty else { return false }
        guard let url = URL(string: "\(railwayBaseURL)/v1/chat/typing-push") else { return false }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.httpBody = try? JSONSerialization.data(withJSONObject: ["conversationId": conversationId])
        req.timeoutInterval = 8
        do {
            let (_, resp) = try await session.data(for: req)
            return (resp as? HTTPURLResponse)?.statusCode == 200
        } catch {
            return false
        }
    }

    public func editMessage(messageId: String, newBody: String) async -> Bool {
        let res = await editChatMessageResult(messageId: messageId, newBody: newBody)
        return res.ok
    }

    public func editChatMessageResult(messageId: String, newBody: String) async -> (ok: Bool, error: String?) {
        let res = await callRPCResult("edit_chat_message", body: [
            "p_message_id": messageId,
            "p_body": newBody,
        ])
        switch res {
        case .success:
            return (true, nil)
        case .failure(let err):
            return (false, err.localizedDescription)
        }
    }

    public func unsendMessage(messageId: String) async -> Bool {
        let iso = ISO8601DateFormatter().string(from: Date())
        return await patchTable("messages", query: "id=eq.\(messageId)", payload: ["body": "", "unsent_at": iso])
    }

    public func markConversationRead(conversationId: String) async -> Bool {
        if await callRPC("mark_conversation_messages_read", body: ["p_conversation_id": conversationId]) != nil {
            return true
        }
        guard let uid = currentUserId else { return false }
        return await patchTable("conversation_members", query: "conversation_id=eq.\(conversationId)&user_id=eq.\(uid)", payload: ["unread_count": 0])
    }

    public func markConversationDelivered(conversationId: String) async -> Bool {
        guard currentUserId != nil else { return false }
        return await callRPC("mark_conversation_messages_delivered", body: ["p_conversation_id": conversationId]) != nil
    }

    public func markConversationUnread(conversationId: String) async -> Bool {
        if await callRPC("mark_conversation_unread", body: ["p_conversation_id": conversationId]) != nil {
            return true
        }
        guard let uid = currentUserId else { return false }
        return await patchTable("conversation_members", query: "conversation_id=eq.\(conversationId)&user_id=eq.\(uid)", payload: ["unread_count": 1])
    }

    public func setConversationMuted(conversationId: String, muted: Bool, snoozeHours: Int? = nil) async -> Bool {
        await callRPC("set_conversation_muted", body: [
            "p_conversation_id": conversationId,
            "p_muted": muted,
            "p_snooze_hours": snoozeHours ?? NSNull(),
        ]) != nil
    }

    public func togglePinConversation(conversationId: String) async -> [String: Any]? {
        await callRPC("toggle_pin_conversation", body: ["p_conversation_id": conversationId])
    }

    public func togglePinMessage(conversationId: String, messageId: String) async -> [String: Any]? {
        await callRPC("toggle_pin_message", body: ["p_conversation_id": conversationId, "p_message_id": messageId])
    }

    public func listMessageReaders(messageId: String) async -> [String: Any]? {
        await callRPC("list_message_readers", body: ["p_message_id": messageId])
    }

    public func createGroupChat(title: String, description: String, rules: [String], avatarUrl: String?, bannerUrl: String?, accentColor: String, isPublic: Bool) async -> Result<[String: Any], Error> {
        await callRPCResult("create_group_chat", body: [
            "p_title": title,
            "p_description": description,
            "p_rules": rules,
            "p_avatar_url": avatarUrl ?? NSNull(),
            "p_banner_url": bannerUrl ?? NSNull(),
            "p_accent_color": accentColor,
            "p_is_public": isPublic,
        ])
    }

    public func updateGroupChat(conversationId: String, title: String, description: String, rules: [String], avatarUrl: String?, bannerUrl: String?, isPublic: Bool) async -> Result<[String: Any], Error> {
        await callRPCResult("update_group_chat", body: [
            "p_conversation_id": conversationId,
            "p_title": title,
            "p_description": description,
            "p_rules": rules,
            "p_avatar_url": avatarUrl ?? NSNull(),
            "p_banner_url": bannerUrl ?? NSNull(),
            "p_is_public": isPublic,
        ])
    }

    public func joinGroupChat(conversationId: String? = nil, inviteCode: String? = nil) async -> Result<[String: Any], Error> {
        await callRPCResult("join_group_chat", body: [
            "p_conversation_id": conversationId ?? NSNull(),
            "p_invite_code": inviteCode ?? NSNull(),
        ])
    }

    public func leaveGroupChat(conversationId: String) async -> Bool {
        await callRPC("leave_group_chat", body: ["p_conversation_id": conversationId]) != nil
    }

    // Calls
    public func listMutualFriends() async -> [[String: Any]] {
        await callRPCArray("list_mutual_friends")
    }

    public func listMyCalls() async -> [[String: Any]] {
        await callRPCArray("list_my_calls")
    }

    public func createCall(callType: String, title: String, inviteeIds: [String], scheduledForIso: String? = nil, conversationId: String? = nil) async -> Result<[String: Any], Error> {
        var payload: [String: Any] = [
            "p_call_type": callType,
            "p_title": title,
            "p_invitee_ids": inviteeIds,
            "p_scheduled_for": scheduledForIso ?? NSNull(),
        ]
        if let conversationId, !conversationId.isEmpty {
            payload["p_conversation_id"] = conversationId
        }
        return await callRPCResult("create_call", body: payload)
    }

    public func inviteToCall(callId: String, inviteeId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("invite_to_call", body: ["p_call_id": callId, "p_invitee_id": inviteeId])
    }

    public func respondToCall(callId: String, action: String) async -> Result<[String: Any], Error> {
        await callRPCResult("respond_to_call", body: ["p_call_id": callId, "p_action": action])
    }

    public func joinCallByCode(_ code: String) async -> Result<[String: Any], Error> {
        await callRPCResult("join_call_by_code", body: ["p_invite_code": code])
    }

    public func markCallMissed(callId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("mark_call_missed", body: ["p_call_id": callId])
    }

    // VibeMatch RPCs (v107 5-arg join with anonymous mode + heartbeat + leave + end + report + whisper)
    public func joinVibeQueue(mode: String, campus: String, topic: String, verifiedOnly: Bool, anonymous: Bool = false) async -> Result<[String: Any], Error> {
        await callRPCResult("join_vibe_queue", body: [
            "p_mode": mode,
            "p_campus": campus,
            "p_topic": topic,
            "p_verified_only": verifiedOnly,
            "p_anonymous": anonymous,
        ])
    }

    public func heartbeatVibeQueue() async {
        _ = await callRPC("heartbeat_vibe_queue")
    }

    public func leaveVibeQueue() async {
        _ = await callRPC("leave_vibe_queue")
    }

    public func endVibeSession(sessionId: String, reason: String = "ended") async -> Bool {
        await callRPC("end_vibe_session", body: ["p_session_id": sessionId, "p_reason": reason]) != nil
    }

    public func reportVibeSession(sessionId: String, reason: String = "inappropriate") async -> Bool {
        await callRPC("report_vibe_session", body: ["p_session_id": sessionId, "p_reason": reason]) != nil
    }

    public func sendVibeMessage(sessionId: String, body: String) async -> Bool {
        await callRPC("send_vibe_message", body: ["p_session_id": sessionId, "p_body": body]) != nil
    }

    // MARK: - Follow, Profile, Analytics, Notifications & Push

    public func fetchMyFollowingHandles() async -> [String] {
        guard let req = buildRequest(method: "POST", urlString: "\(supabaseURL)/rest/v1/rpc/get_my_following_handles", body: [:]) else { return [] }
        guard let (data, http) = try? await performWithRefresh(req),
              (200...299).contains(http.statusCode),
              let list = try? JSONSerialization.jsonObject(with: data) as? [String] else { return [] }
        KruzFastCache.shared.setFollowingHandles(list)
        return list
    }

    public func fetchPostAvailability(postId: String) async -> [String: Any]? {
        let clean = postId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return nil }
        return await callRPC("get_post_availability", body: ["p_post_id": clean])
    }

    public func listShareRecipients(query: String = "", limit: Int = 20) async -> [[String: Any]] {
        let clean = query.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        return await callRPCArray("list_share_recipients", body: ["p_query": clean, "p_limit": max(1, min(limit, 60))])
    }

    public func toggleFollow(handle: String) async -> [String: Any]? {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        guard let res = await callRPC("toggle_follow", body: ["p_target_handle": clean]) else { return nil }
        let following = (res["following"] as? Bool) ?? false
        let count = res["followers_count"] as? Int
        KruzFastCache.shared.setFollowState(handle: clean, following: following, followersCount: count)
        return res
    }

    public func getProfileRelationship(handle: String) async -> [String: Any]? {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        guard let res = await callRPC("get_profile_relationship", body: ["p_target_handle": clean]) else { return nil }
        KruzFastCache.shared.store(relationship: res, for: clean)
        KruzFastCache.shared.setFollowState(
            handle: clean,
            following: (res["following"] as? Bool) ?? false,
            followersCount: res["followers_count"] as? Int
        )
        return res
    }

    public func getMyModerationStatus() async -> KruzAccountModerationModel? {
        guard let obj = await callRPC("get_my_account_moderation_status", body: [:]) else { return nil }
        var appealModel: KruzAccountAppealModel? = nil
        if let a = obj["latest_appeal"] as? [String: Any], let aid = a["id"] as? String, !aid.isEmpty {
            appealModel = KruzAccountAppealModel(
                id: aid,
                appealType: (a["appeal_type"] as? String) ?? "suspended",
                message: (a["message"] as? String) ?? "",
                status: (a["status"] as? String) ?? "pending",
                reviewerNote: (a["reviewer_note"] as? String) ?? "",
                createdAt: (a["created_at"] as? String) ?? ""
            )
        }
        let rf = (obj["restricted_features"] as? [String]) ?? []
        let effStatus = KruzSupabaseDataService.resolveEffectiveAccountStatus(obj)
        return KruzAccountModerationModel(
            accountStatus: effStatus,
            isBanned: (obj["is_banned"] as? Bool) ?? false,
            banReason: (obj["ban_reason"] as? String) ?? "",
            restrictionReason: (obj["restriction_reason"] as? String) ?? "",
            restrictedUntil: obj["restricted_until"] as? String,
            restrictedFeatures: rf,
            suspendedAt: obj["suspended_at"] as? String,
            latestAppeal: appealModel
        )
    }

    public func submitAccountAppeal(message: String) async -> (ok: Bool, error: String?, appeal: KruzAccountAppealModel?) {
        let clean = message.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 10 else {
            return (false, "Please write at least 10 characters for your appeal.", nil)
        }
        guard let res = await callRPC("submit_account_appeal", body: ["p_message": clean]) else {
            return (false, "Could not submit your appeal right now.", nil)
        }
        var appealModel: KruzAccountAppealModel? = nil
        if let a = res["appeal"] as? [String: Any], let aid = a["id"] as? String, !aid.isEmpty {
            appealModel = KruzAccountAppealModel(
                id: aid,
                appealType: (a["appeal_type"] as? String) ?? "suspended",
                message: (a["message"] as? String) ?? clean,
                status: (a["status"] as? String) ?? "pending",
                reviewerNote: (a["reviewer_note"] as? String) ?? "",
                createdAt: (a["created_at"] as? String) ?? ""
            )
        }
        return (true, nil, appealModel)
    }

    public func fetchAchievementsSummary(handle: String) async -> KruzProfileAchievementsSummary? {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        guard !clean.isEmpty else { return nil }
        guard let obj = await callRPC("get_profile_achievements_summary", body: ["p_handle": clean]) else { return nil }
        return KruzAchievementParser.parseSummary(obj)
    }

    public func fetchProfileAchievements(handle: String) async -> (isOwner: Bool, items: [KruzAchievementItem]) {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        guard !clean.isEmpty else { return (false, []) }
        guard let obj = await callRPC("list_profile_achievements", body: ["p_handle": clean]) else { return (false, []) }
        return KruzAchievementParser.parseProfileItems(obj)
    }

    public func togglePinAchievement(slug: String) async -> (ok: Bool, error: String?) {
        let clean = slug.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.isEmpty else { return (false, "Invalid achievement.") }
        guard let res = await callRPC("toggle_pin_achievement", body: ["p_slug": clean]) else {
            return (false, "Could not update pinned achievement.")
        }
        if let ok = res["ok"] as? Bool, !ok {
            return (false, (res["error"] as? String) ?? "Could not update pinned achievement.")
        }
        return (true, nil)
    }

    public func setPostNotificationMode(handle: String, mode: String) async -> Bool {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        return await callRPC("set_post_notification_mode", body: ["p_target_handle": clean, "p_mode": mode]) != nil
    }

    public func fetchMyAnalytics(range: String = "28D") async -> [String: Any]? {
        await callRPC("fetch_my_analytics", body: ["p_range": range])
    }

    // MARK: - v80 Post Analytics, Profile Replies & Community Flairs

    public func fetchPostAnalytics(postId: String) async -> [String: Any]? {
        await callRPC("fetch_post_analytics", body: ["p_post_id": postId])
    }

    public func recordPostAnalyticsEvent(postId: String, kind: String) async {
        guard !postId.isEmpty, !kind.isEmpty else { return }
        _ = await callRPC("record_post_analytics_event", body: ["p_post_id": postId, "p_kind": kind])
    }

    public func listProfileReplies(handle: String, limit: Int = 40) async -> [[String: Any]] {
        let clean = handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
        guard !clean.isEmpty else { return [] }
        return await callRPCArray("list_profile_replies", body: ["p_handle": clean, "p_limit": limit])
    }

    public func listCommunityFlairs(communitySlug: String) async -> (ok: Bool, requirePostFlair: Bool, isAdmin: Bool, flairs: [CommunityFlairItem]) {
        guard let dict = await callRPC("list_community_flairs", body: ["p_community_slug": communitySlug]) else {
            return (false, false, false, [])
        }
        let ok = (dict["ok"] as? Bool) ?? true
        let req = (dict["require_post_flair"] as? Bool) ?? false
        let isAdmin = (dict["is_admin"] as? Bool) ?? false
        let raw = (dict["flairs"] as? [[String: Any]]) ?? []
        let parsed = raw.compactMap { KruzSupabaseDataService.parseCommunityFlair($0) }
        return (ok, req, isAdmin, parsed)
    }

    public func createCommunityFlair(
        communitySlug: String,
        name: String,
        bgColor: String,
        textColor: String,
        emoji: String?,
        modOnly: Bool
    ) async -> Result<CommunityFlairItem, Error> {
        let res = await callRPCResult("create_community_flair", body: [
            "p_community_slug": communitySlug,
            "p_name": name,
            "p_bg_color": bgColor,
            "p_text_color": textColor,
            "p_emoji": emoji ?? NSNull(),
            "p_mod_only": modOnly,
        ])
        switch res {
        case .success(let dict):
            if let flairDict = dict["flair"] as? [String: Any],
               let parsed = KruzSupabaseDataService.parseCommunityFlair(flairDict) {
                return .success(parsed)
            }
            return .failure(NSError(domain: "KruzFlair", code: -1, userInfo: [NSLocalizedDescriptionKey: (dict["error"] as? String) ?? "Could not create tag"]))
        case .failure(let err):
            return .failure(err)
        }
    }

    public func updateCommunityFlair(
        flairId: String,
        name: String,
        bgColor: String,
        textColor: String,
        emoji: String?,
        modOnly: Bool
    ) async -> Result<CommunityFlairItem, Error> {
        let res = await callRPCResult("update_community_flair", body: [
            "p_flair_id": flairId,
            "p_name": name,
            "p_bg_color": bgColor,
            "p_text_color": textColor,
            "p_emoji": emoji ?? NSNull(),
            "p_mod_only": modOnly,
        ])
        switch res {
        case .success(let dict):
            if let flairDict = dict["flair"] as? [String: Any],
               let parsed = KruzSupabaseDataService.parseCommunityFlair(flairDict) {
                return .success(parsed)
            }
            return .failure(NSError(domain: "KruzFlair", code: -1, userInfo: [NSLocalizedDescriptionKey: (dict["error"] as? String) ?? "Could not update tag"]))
        case .failure(let err):
            return .failure(err)
        }
    }

    public func deleteCommunityFlair(flairId: String) async -> Bool {
        await callRPC("delete_community_flair", body: ["p_flair_id": flairId]) != nil
    }

    public func setCommunityFlairSettings(communitySlug: String, requirePostFlair: Bool) async -> Bool {
        await callRPC("set_community_flair_settings", body: [
            "p_community_slug": communitySlug,
            "p_require_post_flair": requirePostFlair,
        ]) != nil
    }

    public func markNotificationsRead(notificationId: String? = nil) async -> Bool {
        await callRPC("mark_notifications_read", body: ["p_notification_id": notificationId ?? NSNull()]) != nil
    }

    public func updateNotificationPreferences(_ prefs: NotificationPrefs) async -> Bool {
        await callRPC("update_notification_preferences", body: ["p_prefs": prefs.toDictionary()]) != nil
    }

    public func sendTestPushNotification() async -> Result<[String: Any], Error> {
        await railwayRequest(method: "POST", path: "/v1/push/test", body: [:])
    }

    public func registerPushToken(token: String, deviceLabel: String = "iPhone") async -> Bool {
        UserDefaults.standard.set(token, forKey: apnsTokenKey)
        guard let uid = currentUserId, !uid.isEmpty, let access = accessToken, !access.isEmpty else { return false }
        return await registerPushTokenForAccount(userId: uid, bearer: access, token: token, deviceLabel: deviceLabel)
    }

    private func registerPushTokenForAccount(userId: String, bearer: String, token: String, deviceLabel: String) async -> Bool {
        let iso = ISO8601DateFormatter().string(from: Date())
        let body: [String: Any] = [
            "user_id": userId,
            "token": token,
            "platform": "ios",
            "device_label": deviceLabel,
            "updated_at": iso,
        ]
        guard let req = buildRequest(
            method: "POST",
            urlString: "\(supabaseURL)/rest/v1/device_push_tokens?on_conflict=user_id,token",
            body: body,
            bearer: bearer,
            extraHeaders: ["Prefer": "resolution=merge-duplicates,return=minimal"]
        ) else { return false }
        guard let (_, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse else { return false }
        return (200...299).contains(http.statusCode)
    }

    public func registerPushTokenForAllSavedAccounts(token: String, deviceLabel: String = "iPhone") async -> Int {
        UserDefaults.standard.set(token, forKey: apnsTokenKey)
        var okCount = 0
        var seen = Set<String>()
        if let uid = currentUserId, !uid.isEmpty, let tok = accessToken, !tok.isEmpty {
            seen.insert(uid)
            if await registerPushTokenForAccount(userId: uid, bearer: tok, token: token, deviceLabel: deviceLabel) {
                okCount += 1
            }
        }
        for acc in listSavedAccounts() where !seen.contains(acc.userId) && !acc.accessToken.isEmpty {
            seen.insert(acc.userId)
            if await registerPushTokenForAccount(userId: acc.userId, bearer: acc.accessToken, token: token, deviceLabel: deviceLabel) {
                okCount += 1
            }
        }
        return okCount
    }

    public func unregisterPushTokenForCurrentUser() async {
        guard let uid = currentUserId, !uid.isEmpty,
              let tok = accessToken, !tok.isEmpty,
              let apns = UserDefaults.standard.string(forKey: apnsTokenKey), !apns.isEmpty,
              let encApns = apns.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let req = buildRequest(
                method: "DELETE",
                urlString: "\(supabaseURL)/rest/v1/device_push_tokens?user_id=eq.\(uid)&token=eq.\(encApns)",
                body: nil,
                bearer: tok
              ) else { return }
        _ = try? await URLSession.shared.data(for: req)
    }

    public func inviteOrgAffiliate(handle: String) async -> Bool {
        await callRPC("invite_org_affiliate", body: ["p_handle": handle.replacingOccurrences(of: "@", with: "")]) != nil
    }

    public func removeOrgAffiliate(handle: String) async -> Bool {
        await callRPC("remove_org_affiliate", body: ["p_handle": handle.replacingOccurrences(of: "@", with: "")]) != nil
    }

    public func respondOrgAffiliateInvite(orgId: String, accept: Bool) async -> Bool {
        await callRPC("respond_org_affiliate_invite", body: ["p_org_id": orgId, "p_accept": accept]) != nil
    }

    public func listOrgAffiliates() async -> [[String: Any]] {
        await callRPCArray("list_org_affiliates")
    }

    public func listProfileOrgAffiliates(orgHandle: String) async -> [[String: Any]] {
        let clean = orgHandle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
        guard !clean.isEmpty else { return [] }
        return await callRPCArray("list_profile_org_affiliates", body: ["p_org_handle": clean])
    }

    // MARK: - Active Device Sessions & Instant Login Security Alerts

    private let deviceKeyStorage = "kruz_device_key_v1"

    public func getOrCreateDeviceKey() -> String {
        if let existing = UserDefaults.standard.string(forKey: deviceKeyStorage), existing.count >= 8 {
            return existing
        }
        let created = "ios-\(UUID().uuidString.lowercased())"
        UserDefaults.standard.set(created, forKey: deviceKeyStorage)
        return created
    }

    private func iosDeviceMetadata() -> (platform: String, deviceName: String, osName: String, osVersion: String, appOrBrowser: String) {
        #if canImport(UIKit)
        let dev = UIDevice.current
        let model = dev.model.isEmpty ? "iPhone" : dev.model
        let osVer = dev.systemVersion.isEmpty ? "17" : dev.systemVersion
        return ("ios", model, "iOS", osVer, "Kruz iOS")
        #else
        return ("ios", "Apple Device", "iOS", "17", "Kruz iOS")
        #endif
    }

    @discardableResult
    public func registerLoginSession(isNewLogin: Bool = true) async -> [String: Any]? {
        let key = getOrCreateDeviceKey()
        let meta = iosDeviceMetadata()
        let appVersion = (Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String) ?? "1.0"
        let payload: [String: Any] = [
            "device_key": key,
            "platform": meta.platform,
            "device_name": meta.deviceName,
            "os_name": meta.osName,
            "os_version": meta.osVersion,
            "browser_or_app": meta.appOrBrowser,
            "app_version": appVersion,
            "is_new_login": isNewLogin,
        ]
        if case .success(let obj) = await railwayRequest(method: "POST", path: "/v1/auth/register-session", body: payload) {
            return (obj["session"] as? [String: Any]) ?? obj
        }
        return await callRPC("register_login_session", body: [
            "p_device_key": key,
            "p_platform": meta.platform,
            "p_device_name": meta.deviceName,
            "p_os_name": meta.osName,
            "p_os_version": meta.osVersion,
            "p_browser_or_app": meta.appOrBrowser,
            "p_app_version": appVersion,
            "p_is_new_login": isNewLogin,
        ])
    }

    public func listMyDeviceSessions() async -> [KruzDeviceSessionItem] {
        let key = getOrCreateDeviceKey()
        var rows: [[String: Any]] = []
        if let res = await callRPC("list_my_device_sessions", body: ["p_current_device_key": key]) {
            if let act = res["active"] as? [[String: Any]] { rows.append(contentsOf: act) }
            if let rev = res["recent_revoked"] as? [[String: Any]] { rows.append(contentsOf: rev) }
        } else {
            rows = await callRPCArray("list_my_device_sessions", body: ["p_current_device_key": key])
        }
        return rows.compactMap { o -> KruzDeviceSessionItem? in
            guard let id = o["id"] as? String, !id.isEmpty else { return nil }
            let browserOrApp = (o["browser_or_app"] as? String) ?? (o["app_or_browser"] as? String) ?? ""
            let lastSeen = (o["last_active_at"] as? String) ?? (o["last_seen_at"] as? String) ?? ""
            return KruzDeviceSessionItem(
                id: id,
                deviceKey: (o["device_key"] as? String) ?? "",
                platform: (o["platform"] as? String) ?? "ios",
                deviceName: (o["device_name"] as? String) ?? "Device",
                osName: (o["os_name"] as? String) ?? "",
                osVersion: (o["os_version"] as? String) ?? "",
                appOrBrowser: browserOrApp,
                ipAddress: (o["ip_address"] as? String) ?? "",
                locationLabel: (o["location_label"] as? String) ?? "",
                status: (o["status"] as? String) ?? "active",
                verifiedByUser: (o["verified_by_user"] as? Bool) ?? false,
                isCurrent: (o["is_current"] as? Bool) ?? false,
                createdAt: (o["created_at"] as? String) ?? "",
                lastSeenAt: lastSeen,
                revokedAt: o["revoked_at"] as? String
            )
        }
    }

    public func checkMyDeviceSessionRevoked() async -> Bool {
        let key = getOrCreateDeviceKey()
        guard let res = await callRPC("check_my_device_session", body: ["p_device_key": key]) else { return false }
        if (res["revoked"] as? Bool) == true { return true }
        return ((res["status"] as? String) ?? "").lowercased() == "revoked"
    }

    public func confirmLoginSession(sessionId: String) async -> Bool {
        await callRPC("confirm_login_session", body: ["p_session_id": sessionId]) != nil
    }

    public func revokeDeviceSession(sessionId: String) async -> Bool {
        await callRPC("revoke_device_session", body: ["p_session_id": sessionId]) != nil
    }

    public func revokeAllOtherDeviceSessions(includeCurrent: Bool = false) async -> Bool {
        await callRPC("revoke_all_other_device_sessions", body: [
            "p_keep_device_key": getOrCreateDeviceKey(),
            "p_include_current": includeCurrent,
        ]) != nil
    }

    public func submitVerificationRequest(requestedTier: String, orgName: String, category: String, officialEmail: String, websiteUrl: String, campus: String, proofUrl: String, notes: String, billingCycle: String) async -> Result<[String: Any], Error> {
        await callRPCResult("submit_verification_request", body: [
            "p_requested_tier": requestedTier,
            "p_org_name": orgName,
            "p_category": category,
            "p_official_email": officialEmail,
            "p_website_url": websiteUrl,
            "p_campus": campus,
            "p_proof_url": proofUrl,
            "p_notes": notes,
            "p_billing_cycle": billingCycle,
        ])
    }

    public func fetchMyVerificationRequests() async -> [[String: Any]] {
        await callRPCArray("my_verification_requests")
    }

    // MARK: - Wallet, Paystack, Payouts, Post Market & KZ

    public func fetchMonetizationStatus() async -> [String: Any]? {
        await callRPC("get_my_monetization_status")
    }

    public func enrollCreatorProgram(_ program: String) async -> Result<[String: Any], Error> {
        await railwayRequest(method: "POST", path: "/v1/monetization/enroll", body: ["program": program])
    }

    public func initializePaystackCheckout(kind: String, billingCycle: String = "monthly", verificationRequestId: String? = nil, amountKobo: Int64? = nil, recipientId: String? = nil) async -> Result<[String: Any], Error> {
        var body: [String: Any] = [
            "kind": kind,
            "billingCycle": billingCycle,
            "source": "ios",
            "callbackUrl": "kruz://payment/callback",
        ]
        if let vId = verificationRequestId, !vId.isEmpty { body["verificationRequestId"] = vId }
        if let amountKobo, amountKobo > 0 { body["amountKobo"] = amountKobo }
        if let recipientId, !recipientId.isEmpty { body["recipientId"] = recipientId }
        return await railwayRequest(method: "POST", path: "/v1/payments/paystack/initialize", body: body)
    }

    public func verifyPaystackPayment(reference: String) async -> [String: Any]? {
        let enc = reference.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? reference
        let res = await railwayRequest(method: "GET", path: "/v1/payments/paystack/verify?reference=\(enc)")
        if case .success(let obj) = res { return obj }
        return nil
    }

    public func initializeWalletDeposit(amountKobo: Int64) async -> Result<[String: Any], Error> {
        await railwayRequest(method: "POST", path: "/v1/wallet/deposit/initialize", body: [
            "amountKobo": amountKobo,
            "source": "ios",
            "callbackUrl": "kruz://payment/callback",
        ])
    }

    public func chargeWalletDeposit(amountKobo: Int64, channel: String, ussdType: String? = nil) async -> Result<[String: Any], Error> {
        var body: [String: Any] = [
            "amountKobo": amountKobo,
            "channel": channel,
            "source": "ios",
        ]
        if let ussdType, !ussdType.isEmpty { body["ussdType"] = ussdType }
        return await railwayRequest(method: "POST", path: "/v1/wallet/deposit/charge", body: body)
    }

    public func startDirectCharge(kind: String, channel: String, billingCycle: String = "monthly", amountKobo: Int64? = nil, recipientId: String? = nil, verificationRequestId: String? = nil, ussdType: String? = nil) async -> Result<[String: Any], Error> {
        var body: [String: Any] = [
            "kind": kind,
            "channel": channel,
            "billingCycle": billingCycle,
            "source": "ios",
        ]
        if let amountKobo, amountKobo > 0 { body["amountKobo"] = amountKobo }
        if let recipientId, !recipientId.isEmpty { body["recipientId"] = recipientId }
        if let verificationRequestId, !verificationRequestId.isEmpty { body["verificationRequestId"] = verificationRequestId }
        if let ussdType, !ussdType.isEmpty { body["ussdType"] = ussdType }
        return await railwayRequest(method: "POST", path: "/v1/payments/direct-charge", body: body)
    }

    public func requestVirtualAccount(firstName: String, lastName: String, phone: String) async -> Result<[String: Any], Error> {
        await railwayRequest(method: "POST", path: "/v1/wallet/virtual-account/request", body: [
            "firstName": firstName,
            "lastName": lastName,
            "phone": phone,
        ])
    }

    public func listNigerianBanks() async -> Result<[[String: Any]], Error> {
        let res = await railwayRequest(method: "GET", path: "/v1/payouts/banks")
        switch res {
        case .success(let obj):
            return .success((obj["data"] as? [[String: Any]]) ?? [])
        case .failure(let err):
            return .failure(err)
        }
    }

    public func resolveBankAccount(accountNumber: String, bankCode: String) async -> Result<String, Error> {
        let res = await railwayRequest(method: "POST", path: "/v1/payouts/resolve-account", body: [
            "accountNumber": accountNumber,
            "bankCode": bankCode,
        ])
        switch res {
        case .success(let obj):
            let data = obj["data"] as? [String: Any]
            return .success((data?["account_name"] as? String) ?? "")
        case .failure(let err):
            return .failure(err)
        }
    }

    public func saveBankAccount(bankCode: String, bankName: String, accountNumber: String) async -> Result<[String: Any], Error> {
        await railwayRequest(method: "POST", path: "/v1/payouts/bank-account", body: [
            "bankCode": bankCode,
            "bankName": bankName,
            "accountNumber": accountNumber,
        ])
    }

    public func submitWithdrawal(payoutAccountId: String, amountKobo: Int64) async -> Result<[String: Any], Error> {
        await railwayRequest(method: "POST", path: "/v1/payouts/withdraw", body: [
            "payoutAccountId": payoutAccountId,
            "amountKobo": amountKobo,
        ])
    }

    public func sendWalletP2P(recipientHandle: String, amountKobo: Int64, note: String, pin: String, conversationId: String? = nil) async -> Result<[String: Any], Error> {
        await callRPCResult("send_wallet_p2p", body: [
            "p_recipient_handle": recipientHandle,
            "p_amount_kobo": amountKobo,
            "p_note": note,
            "p_pin": pin,
            "p_conversation_id": conversationId ?? NSNull(),
        ])
    }

    public func setWalletPin(pin: String, currentPin: String? = nil) async -> Result<[String: Any], Error> {
        var payload: [String: Any] = ["p_pin": pin]
        if let currentPin, !currentPin.isEmpty { payload["p_current_pin"] = currentPin }
        return await callRPCResult("set_wallet_pin", body: payload)
    }

    public func tipCreatorFromWallet(creatorId: String, amountKobo: Int64, note: String, postId: String? = nil, pin: String) async -> Result<[String: Any], Error> {
        await callRPCResult("tip_creator_from_wallet", body: [
            "p_creator_id": creatorId,
            "p_amount_kobo": amountKobo,
            "p_note": note,
            "p_post_id": postId ?? NSNull(),
            "p_pin": pin,
        ])
    }

    public func getCreatorMonetizationPublic(handle: String) async -> [String: Any]? {
        await callRPC("get_creator_monetization_public", body: ["p_handle": handle])
    }

    public func upsertMyCreatorSubPlan(enabled: Bool, title: String, description: String, monthlyPriceKobo: Int64, perks: [String]) async -> Result<[String: Any], Error> {
        await callRPCResult("upsert_my_creator_subscription_plan", body: [
            "p_enabled": enabled,
            "p_title": title,
            "p_description": description,
            "p_monthly_price_kobo": monthlyPriceKobo,
            "p_perks": perks,
        ])
    }

    public func subscribeToCreatorFromWallet(creatorId: String, pin: String) async -> Result<[String: Any], Error> {
        await callRPCResult("subscribe_to_creator_from_wallet", body: [
            "p_creator_id": creatorId,
            "p_pin": pin,
        ])
    }

    public func payKruzPremiumFromWallet(planId: String, billingCycle: String, pin: String) async -> Result<[String: Any], Error> {
        await callRPCResult("pay_kruz_premium_from_wallet", body: [
            "p_plan_id": planId,
            "p_billing_cycle": billingCycle,
            "p_pin": pin,
        ])
    }

    public func claimDailyKzReward() async -> Result<[String: Any], Error> {
        await callRPCResult("claim_daily_kz_reward")
    }

    public func fetchPostMarket(postId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("fetch_post_market", body: ["p_post_id": postId])
    }

    public func getPostMarketActivity(postId: String) async -> Result<[String: Any], Error> {
        await callRPCResult("get_post_market_activity", body: ["p_post_id": postId])
    }

    public func executeKzTradeV2(postId: String, side: String, amountKz: Double?, sharesToSell: Double?, idempotencyKey: String) async -> Result<[String: Any], Error> {
        await callRPCResult("execute_kz_trade_v2", body: [
            "p_post_id": postId,
            "p_side": side,
            "p_amount_kz": amountKz ?? NSNull(),
            "p_shares_to_sell": sharesToSell ?? NSNull(),
            "p_idempotency_key": idempotencyKey,
        ])
    }
}

// MARK: - v101-v104 Expansion RPCs (Live Space Presence, Campus Spark, Games, Stories+)

public extension KruzBackendClient {
    // v101: Live in a Space presence on Profile
    func fetchUserActiveSpace(userId: String) async -> [String: Any]? {
        guard !userId.isEmpty else { return nil }
        return await callRPC("get_user_active_space", body: ["p_user_id": userId])
    }

    // v102: Campus Spark (low-key opt-in 18+ dating) & Secret Crush
    func upsertDatingProfile(
        enabled: Bool,
        intent: String,
        gender: String,
        interestedIn: String,
        campusOnly: Bool,
        hideFollowing: Bool,
        bioSpark: String
    ) async -> [String: Any]? {
        return await callRPC("upsert_dating_profile", body: [
            "p_enabled": enabled,
            "p_intent": intent,
            "p_gender": gender,
            "p_interested_in": interestedIn,
            "p_campus_only": campusOnly,
            "p_hide_following": hideFollowing,
            "p_bio_spark": bioSpark,
        ])
    }

    func fetchSparkDeck(limit: Int = 20) async -> [String: Any]? {
        return await callRPC("get_spark_deck", body: ["p_limit": limit])
    }

    func submitSparkAction(targetId: String, action: String) async -> [String: Any]? {
        return await callRPC("submit_spark_action", body: [
            "p_target_id": targetId,
            "p_action": action,
        ])
    }

    func getSecretCrushStatus(targetId: String) async -> [String: Any]? {
        return await callRPC("get_secret_crush_status", body: ["p_target_id": targetId])
    }

    func listSparkMatches() async -> [[String: Any]] {
        return await callRPCArray("list_spark_matches", body: [:])
    }

    // v103: Real-time Multiplayer Games
    func createGameSession(
        gameType: String,
        guestId: String? = nil,
        conversationId: String? = nil,
        timeControlSec: Int = 300,
        initialBoard: [String: Any]
    ) async -> [String: Any]? {
        var body: [String: Any] = [
            "p_game_type": gameType,
            "p_time_control_sec": timeControlSec,
            "p_initial_board": initialBoard,
        ]
        if let guestId, !guestId.isEmpty { body["p_guest_id"] = guestId }
        if let conversationId, !conversationId.isEmpty { body["p_conversation_id"] = conversationId }
        return await callRPC("create_game_session", body: body)
    }

    func acceptGameSession(sessionId: String) async -> [String: Any]? {
        return await callRPC("accept_game_session", body: ["p_session_id": sessionId])
    }

    func submitGameMove(
        sessionId: String,
        moveJson: [String: Any],
        nextBoard: [String: Any],
        nextTurnUserId: String?,
        winnerId: String?,
        resultReason: String?,
        isDraw: Bool
    ) async -> [String: Any]? {
        var body: [String: Any] = [
            "p_session_id": sessionId,
            "p_move_json": moveJson,
            "p_next_board": nextBoard,
            "p_is_draw": isDraw,
        ]
        if let nextTurnUserId { body["p_next_turn_user_id"] = nextTurnUserId }
        if let winnerId { body["p_winner_id"] = winnerId }
        if let resultReason { body["p_result_reason"] = resultReason }
        return await callRPC("submit_game_move", body: body)
    }

    func resignGameSession(sessionId: String) async -> [String: Any]? {
        return await callRPC("resign_game_session", body: ["p_session_id": sessionId])
    }

    func listMyGames(limit: Int = 30) async -> [[String: Any]] {
        return await callRPCArray("list_my_games", body: ["p_limit": limit])
    }

    func listOpenCampusGames(gameType: String? = nil, campus: String? = nil) async -> [[String: Any]] {
        var body: [String: Any] = [:]
        if let gameType, !gameType.isEmpty { body["p_game_type"] = gameType }
        if let campus, !campus.isEmpty, campus != "ALL" { body["p_campus"] = campus }
        return await callRPCArray("list_open_campus_games", body: body)
    }

    func listLiveCampusGames(gameType: String? = nil, campus: String? = nil) async -> [[String: Any]] {
        var body: [String: Any] = [:]
        if let gameType, !gameType.isEmpty { body["p_game_type"] = gameType }
        if let campus, !campus.isEmpty, campus != "ALL" { body["p_campus"] = campus }
        return await callRPCArray("list_live_campus_games", body: body)
    }

    func listGameLeaderboard(gameType: String = "all", campus: String? = nil, limit: Int = 50) async -> [[String: Any]] {
        var body: [String: Any] = ["p_game_type": gameType.isEmpty ? "all" : gameType, "p_limit": limit]
        if let campus, !campus.isEmpty, campus != "ALL" { body["p_campus"] = campus }
        return await callRPCArray("list_game_leaderboard", body: body)
    }

    func getMyGameStats() async -> [String: Any]? {
        return await callRPC("get_my_game_stats", body: [:])
    }

    func getGameSessionDetail(sessionId: String) async -> [String: Any]? {
        return await callRPC("get_game_session_detail", body: ["p_session_id": sessionId])
    }

    // v104: Stories+ Interactive Stickers, Highlights & Close Friends
    func submitStoryStickerResponse(storyId: String, stickerId: String, responseJson: [String: Any]) async -> [String: Any]? {
        return await callRPC("submit_story_sticker_response", body: [
            "p_story_id": storyId,
            "p_sticker_id": stickerId,
            "p_response_json": responseJson,
        ])
    }

    func listProfileHighlights(userId: String) async -> [[String: Any]] {
        return await callRPCArray("list_profile_highlights", body: ["p_user_id": userId])
    }

    func createOrAddStoryHighlight(title: String, storyId: String?, coverUrl: String?, mediaUrl: String?, filterId: String?) async -> [String: Any]? {
        var body: [String: Any] = ["p_title": title]
        if let storyId { body["p_story_id"] = storyId }
        if let coverUrl { body["p_cover_url"] = coverUrl }
        if let mediaUrl { body["p_media_url"] = mediaUrl }
        if let filterId { body["p_filter_id"] = filterId }
        return await callRPC("create_or_add_story_highlight", body: body)
    }

    func toggleCloseFriend(friendId: String) async -> [String: Any]? {
        return await callRPC("toggle_close_friend", body: ["p_friend_id": friendId])
    }

    // MARK: - v109: DM Typing Push, Post Markets Hub, GIFs & Custom Emojis

    func triggerDmTypingPush(conversationId: String) async {
        guard !conversationId.isEmpty,
              let req = buildRequest(
                method: "POST",
                urlString: "\(railwayBaseURL)/v1/chat/typing-push",
                body: ["conversationId": conversationId]
              ) else { return }
        _ = try? await performWithRefresh(req)
    }

    func fetchPostMarketsHub(limit: Int = 40) async -> [[String: Any]] {
        return await callRPCArray("list_post_markets_hub", body: ["p_limit": limit])
    }

    func fetchConversationMessages(conversationId: String, limit: Int = 120) async -> [[String: Any]] {
        guard !conversationId.isEmpty else { return [] }
        let rows = await fetchTable(
            "messages",
            query: "select=id,conversation_id,sender_id,body,media_url,media_type,is_voice_note,voice_duration,attachment,story_reply,reply_to_id,edited_at,unsent_at,status,created_at&conversation_id=eq.\(conversationId)&order=created_at.desc&limit=\(limit)"
        )
        return rows.reversed()
    }

    func fetchGifs(query: String = "", category: String = "trending", pos: String = "") async -> [KruzGifItem] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let posPart = pos.isEmpty ? "" : "&pos=\(pos.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "")"
        let path: String
        if !q.isEmpty {
            let enc = q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? ""
            path = "/v1/gifs/search?q=\(enc)&limit=32\(posPart)"
        } else {
            let enc = category.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "trending"
            path = "/v1/gifs/trending?category=\(enc)&limit=32\(posPart)"
        }
        guard let url = URL(string: "\(railwayBaseURL)\(path)") else { return [] }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        if let tok = accessToken, !tok.isEmpty {
            req.setValue("Bearer \(tok)", forHTTPHeaderField: "Authorization")
        }
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let arr = (json["items"] as? [[String: Any]]) ?? (json["gifs"] as? [[String: Any]]) else { return [] }
        return arr.compactMap { row in
            guard let id = row["id"] as? String, let u = row["url"] as? String, !u.isEmpty else { return nil }
            return KruzGifItem(
                id: id,
                title: (row["title"] as? String) ?? "GIF",
                url: u,
                previewUrl: (row["previewUrl"] as? String) ?? (row["preview_url"] as? String) ?? u,
                width: (row["width"] as? Int) ?? 240,
                height: (row["height"] as? Int) ?? 180,
                category: (row["category"] as? String) ?? category
            )
        }
    }

    func fetchGiphyEmojis(query: String = "", limit: Int = 24) async -> [KruzGifItem] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        let qPart = q.isEmpty ? "" : "&q=\(q.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "")"
        guard let url = URL(string: "\(railwayBaseURL)/v1/gifs/emoji?limit=\(limit)\(qPart)") else { return [] }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        if let tok = accessToken, !tok.isEmpty {
            req.setValue("Bearer \(tok)", forHTTPHeaderField: "Authorization")
        }
        guard let (data, resp) = try? await URLSession.shared.data(for: req),
              let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let arr = (json["items"] as? [[String: Any]]) ?? (json["gifs"] as? [[String: Any]]) else { return [] }
        return arr.compactMap { row in
            guard let id = row["id"] as? String, let u = row["url"] as? String, !u.isEmpty else { return nil }
            return KruzGifItem(
                id: id,
                title: (row["title"] as? String) ?? "Emoji",
                url: u,
                previewUrl: (row["previewUrl"] as? String) ?? (row["preview_url"] as? String) ?? u,
                width: (row["width"] as? Int) ?? 120,
                height: (row["height"] as? Int) ?? 120,
                category: "emoji"
            )
        }
    }

    private func parseCustomEmoji(_ row: [String: Any]) -> CustomEmojiItem? {
        guard let id = row["id"] as? String,
              let sc = row["shortcode"] as? String,
              let url = row["image_url"] as? String, !url.isEmpty else { return nil }
        let vis = (row["visibility"] as? String)?.lowercased()
        let isGlobal = (row["is_global"] as? Bool) ?? (vis == "public" || vis == "global")
        return CustomEmojiItem(
            id: id,
            shortcode: sc,
            imageUrl: url,
            isAnimated: (row["is_animated"] as? Bool) ?? false,
            creatorId: row["creator_id"] as? String,
            isGlobal: isGlobal,
            usageCount: (row["usage_count"] as? Int) ?? 0
        )
    }

    func listCustomEmojis(query: String = "", limit: Int = 60, dmPeerUserId: String? = nil) async -> (isPremium: Bool, mine: [CustomEmojiItem], saved: [CustomEmojiItem], dmPeer: [CustomEmojiItem]) {
        var payload: [String: Any] = ["p_query": query, "p_limit": limit]
        if let peer = dmPeerUserId, !peer.isEmpty {
            payload["p_dm_peer_id"] = peer
        }
        guard let res = await callRPC("list_custom_emojis", body: payload) else {
            return (false, [], [], [])
        }
        let isPremium = (res["is_premium"] as? Bool) ?? false
        let mine = ((res["mine"] as? [[String: Any]]) ?? []).compactMap(parseCustomEmoji)
        let saved = ((res["saved"] as? [[String: Any]]) ?? []).compactMap(parseCustomEmoji)
        let dmPeer = ((res["dm_peer"] as? [[String: Any]]) ?? []).compactMap(parseCustomEmoji)
        return (isPremium, mine, saved, dmPeer)
    }

    func renameCustomEmoji(emojiId: String, shortcode: String) async -> CustomEmojiItem? {
        let clean = shortcode.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .filter { $0.isLetter || $0.isNumber || $0 == "_" }
        guard clean.count >= 2 else { return nil }
        guard let res = await callRPC("rename_custom_emoji", body: ["p_emoji_id": emojiId, "p_shortcode": String(clean.prefix(32))]) else {
            return nil
        }
        return parseCustomEmoji(res)
    }

    func deleteCustomEmoji(emojiId: String) async -> Bool {
        return await callRPC("delete_custom_emoji", body: ["p_emoji_id": emojiId]) != nil
    }

    func toggleSaveCustomEmoji(emojiId: String) async -> Bool {
        guard let res = await callRPC("toggle_save_custom_emoji", body: ["p_emoji_id": emojiId]) else { return false }
        return (res["saved"] as? Bool) ?? false
    }

    func incrementCustomEmojiUsage(emojiId: String) async -> Bool {
        return await callRPC("increment_custom_emoji_usage", body: ["p_emoji_ids": [emojiId]]) != nil
    }

    func getCustomEmojisByIds(_ ids: [String]) async -> [CustomEmojiItem] {
        guard !ids.isEmpty else { return [] }
        let rows = await callRPCArray("get_custom_emojis_by_ids", body: ["p_ids": ids])
        return rows.compactMap(parseCustomEmoji)
    }

    // MARK: - Persistent Per-User Search History RPCs

    func getUserSearchHistory(scope: String = "global", limit: Int = 20) async -> [[String: Any]] {
        return await callRPCArray("get_user_search_history", body: ["p_scope": scope, "p_limit": limit])
    }

    func recordUserSearch(
        scope: String = "global",
        query: String,
        resultType: String = "query",
        targetHandle: String? = nil,
        targetLabel: String? = nil,
        targetAvatarUrl: String? = nil
    ) async -> [String: Any]? {
        var payload: [String: Any] = [
            "p_scope": scope,
            "p_query": query,
            "p_result_type": resultType,
        ]
        if let h = targetHandle { payload["p_target_handle"] = h }
        if let l = targetLabel { payload["p_target_label"] = l }
        if let a = targetAvatarUrl { payload["p_target_avatar_url"] = a }
        return await callRPC("record_user_search", body: payload)
    }

    func deleteUserSearchItem(id: String) async -> Bool {
        return await callRPC("delete_user_search_item", body: ["p_id": id]) != nil
    }

    func clearUserSearchHistory(scope: String = "global") async -> Bool {
        return await callRPC("clear_user_search_history", body: ["p_scope": scope]) != nil
    }
}
