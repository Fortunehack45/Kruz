import Foundation
import CryptoKit

#if canImport(Contacts)
import Contacts
#endif

public struct KruzCountryDialCode: Identifiable, Hashable {
    public let id: String
    public let code: String
    public let dial: String
    public let label: String

    public init(code: String, dial: String, label: String) {
        self.id = "\(code)-\(dial)"
        self.code = code
        self.dial = dial
        self.label = label
    }
}

public struct KruzHashedContactEntry: Hashable {
    public let phoneHash: String
    public let contactName: String
}

/// Privacy-preserving E.164 normalization, SHA-256 contact hashing (`kruz_phone_v1:` salt
/// matching Postgres, Node, Kotlin & Web), and Contacts framework reader for iOS.
public enum KruzContactsManager {
    private static let hashPrefix = "kruz_phone_v1:"
    private static let syncEnabledKey = "kruz_contacts_sync_enabled"
    private static let lastSyncKey = "kruz_contacts_last_sync_ms"

    public static var isContactsSyncEnabled: Bool {
        if UserDefaults.standard.object(forKey: syncEnabledKey) == nil {
            return true
        }
        return UserDefaults.standard.bool(forKey: syncEnabledKey)
    }

    public static func setContactsSyncEnabled(_ enabled: Bool) {
        UserDefaults.standard.set(enabled, forKey: syncEnabledKey)
    }

    public static func markSyncedNow() {
        UserDefaults.standard.set(Date().timeIntervalSince1970 * 1000.0, forKey: lastSyncKey)
    }

    public static func syncIfAuthorizedAndEnabled(defaultDialCode: String = "+234", minIntervalMs: Double = 12 * 60 * 60 * 1000) async {
        guard isContactsSyncEnabled else { return }
        let last = UserDefaults.standard.double(forKey: lastSyncKey)
        guard (Date().timeIntervalSince1970 * 1000.0) - last >= minIntervalMs else { return }
        #if canImport(Contacts)
        guard CNContactStore.authorizationStatus(for: .contacts) == .authorized else { return }
        let res = await requestAccessAndReadContacts(defaultDialCode: defaultDialCode)
        if res.granted && !res.entries.isEmpty {
            let synced = await KruzBackendClient.shared.syncUserContacts(res.entries)
            if synced.ok { markSyncedNow() }
        }
        #endif
    }

    public static let countryDialCodes: [KruzCountryDialCode] = [
        .init(code: "NG", dial: "+234", label: "NG +234"),
        .init(code: "GH", dial: "+233", label: "GH +233"),
        .init(code: "KE", dial: "+254", label: "KE +254"),
        .init(code: "ZA", dial: "+27", label: "ZA +27"),
        .init(code: "GB", dial: "+44", label: "UK +44"),
        .init(code: "US", dial: "+1", label: "US +1"),
        .init(code: "CA", dial: "+1", label: "CA +1"),
        .init(code: "IN", dial: "+91", label: "IN +91"),
        .init(code: "DE", dial: "+49", label: "DE +49"),
        .init(code: "FR", dial: "+33", label: "FR +33"),
    ]

    public static func normalizePhoneE164(_ raw: String, defaultDialCode: String = "+234") -> String? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let cleaned = trimmed.filter { $0.isNumber || $0 == "+" }
        let candidate: String
        if cleaned.hasPrefix("00") {
            candidate = "+" + String(cleaned.dropFirst(2)).filter(\.isNumber)
        } else if cleaned.hasPrefix("+") {
            candidate = "+" + String(cleaned.dropFirst()).filter(\.isNumber)
        } else {
            let dialDigits = defaultDialCode.filter(\.isNumber)
            let dial = dialDigits.isEmpty ? "234" : dialDigits
            var local = cleaned.filter(\.isNumber)
            if local.hasPrefix("0") { local = String(local.dropFirst()) }
            if local.hasPrefix(dial) && local.count > dial.count + 6 {
                candidate = "+\(local)"
            } else {
                candidate = "+\(dial)\(local)"
            }
        }
        guard candidate.range(of: #"^\+[1-9][0-9]{6,14}$"#, options: .regularExpression) != nil else {
            return nil
        }
        return candidate
    }

    public static func hashPhoneE164(_ e164: String) -> String {
        let digest = SHA256.hash(data: Data("\(hashPrefix)\(e164)".utf8))
        return digest.map { String(format: "%02x", $0) }.joined()
    }

    public static func looksLikePhoneNumber(_ input: String) -> Bool {
        let t = input.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !t.isEmpty, !t.contains("@") else { return false }
        let digits = t.filter(\.isNumber)
        let allowed = CharacterSet(charactersIn: "0123456789+ -()")
        return digits.count >= 7 && digits.count <= 15 && t.unicodeScalars.allSatisfy { allowed.contains($0) }
    }

    public static func requestAccessAndReadContacts(
        defaultDialCode: String = "+234",
        limit: Int = 2000
    ) async -> (granted: Bool, entries: [KruzHashedContactEntry]) {
        #if canImport(Contacts)
        let store = CNContactStore()
        let granted = (try? await store.requestAccess(for: .contacts)) ?? false
        guard granted else { return (false, []) }

        var dedup: [String: String] = [:]
        let keys: [CNKeyDescriptor] = [
            CNContactGivenNameKey as CNKeyDescriptor,
            CNContactFamilyNameKey as CNKeyDescriptor,
            CNContactPhoneNumbersKey as CNKeyDescriptor,
        ]
        let request = CNContactFetchRequest(keysToFetch: keys)
        try? store.enumerateContacts(with: request) { contact, stop in
            if dedup.count >= limit {
                stop.pointee = true
                return
            }
            let name = "\(contact.givenName) \(contact.familyName)".trimmingCharacters(in: .whitespacesAndNewlines)
            guard !name.isEmpty else { return }
            let shortName = String(name.prefix(80))
            for num in contact.phoneNumbers {
                guard let e164 = normalizePhoneE164(num.value.stringValue, defaultDialCode: defaultDialCode) else { continue }
                let hash = hashPhoneE164(e164)
                if dedup[hash] == nil {
                    dedup[hash] = shortName
                }
            }
        }
        return (true, dedup.map { KruzHashedContactEntry(phoneHash: $0.key, contactName: $0.value) })
        #else
        return (false, [])
        #endif
    }
}
