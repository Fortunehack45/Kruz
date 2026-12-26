import Foundation

/// Kruz iOS Backend & Supabase client pointing to the live Kruz Supabase project.
/// Uses the publishable key ONLY — never embed service_role secrets in client apps.
public final class KruzBackendClient {
    public static let shared = KruzBackendClient()

    public var supabaseURL: String = "https://zdtajtdueppkadhjqvgb.supabase.co"
    public var supabasePublishableKey: String = "sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy"
    public var railwayBaseURL: String = "https://kruz-production.up.railway.app"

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

    public func signUp(email: String, password: String) async -> Result<[String: Any], Error> {
        guard let url = URL(string: "\(supabaseURL)/auth/v1/signup") else {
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

    public func signOut() {
        accessToken = nil
        currentUserId = nil
    }
}
