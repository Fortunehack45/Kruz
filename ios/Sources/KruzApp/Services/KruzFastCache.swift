import Foundation

/// Thread-safe <10ms L1 in-memory cache + L2 Caches directory snapshot for instant Kruz iOS loads.
public final class KruzFastCache {
    public static let shared = KruzFastCache()

    private let lock = NSLock()
    private let ttl: TimeInterval = 300
    private var profiles: [String: (profile: KruzUserProfile, ts: TimeInterval)] = [:]
    private var rels: [String: (data: [String: Any], ts: TimeInterval)] = [:]

    private init() {}

    private func norm(_ handle: String) -> String {
        handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
    }

    public func profile(for handle: String) -> KruzUserProfile? {
        let key = norm(handle)
        guard !key.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        guard let hit = profiles[key] else { return nil }
        if Date().timeIntervalSince1970 - hit.ts > ttl {
            profiles.removeValue(forKey: key)
            return nil
        }
        return hit.profile
    }

    public func store(profile: KruzUserProfile) {
        let key = norm(profile.handle)
        guard !key.isEmpty else { return }
        lock.lock()
        profiles[key] = (profile, Date().timeIntervalSince1970)
        lock.unlock()
    }

    public func relationship(for handle: String) -> [String: Any]? {
        let key = norm(handle)
        guard !key.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        guard let hit = rels[key] else { return nil }
        if Date().timeIntervalSince1970 - hit.ts > ttl {
            rels.removeValue(forKey: key)
            return nil
        }
        return hit.data
    }

    public func store(relationship: [String: Any], for handle: String) {
        let key = norm(handle)
        guard !key.isEmpty else { return }
        lock.lock()
        rels[key] = (relationship, Date().timeIntervalSince1970)
        lock.unlock()
    }

    public func saveSnapshotJSON(_ dict: [String: Any], for userId: String) {
        guard !userId.isEmpty else { return }
        let safe = userId.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
        guard let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first,
              let data = try? JSONSerialization.data(withJSONObject: dict) else { return }
        let url = dir.appendingPathComponent("kruz_snap_v2_\(safe).json")
        try? data.write(to: url, options: .atomic)
    }

    public func loadSnapshotJSON(for userId: String) -> [String: Any]? {
        guard !userId.isEmpty else { return nil }
        let safe = userId.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
        guard let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first else { return nil }
        let url = dir.appendingPathComponent("kruz_snap_v2_\(safe).json")
        guard let data = try? Data(contentsOf: url),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        return obj
    }

    public func clearAll(userId: String? = nil) {
        lock.lock()
        profiles.removeAll()
        rels.removeAll()
        lock.unlock()
        guard let dir = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first else { return }
        if let uid = userId, !uid.isEmpty {
            let safe = uid.filter { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
            try? FileManager.default.removeItem(at: dir.appendingPathComponent("kruz_snap_v2_\(safe).json"))
        } else if let files = try? FileManager.default.contentsOfDirectory(atPath: dir.path) {
            for f in files where f.hasPrefix("kruz_snap_v2_") {
                try? FileManager.default.removeItem(at: dir.appendingPathComponent(f))
            }
        }
    }
}
