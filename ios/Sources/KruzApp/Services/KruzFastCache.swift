import Foundation

/// Thread-safe <10ms L1 in-memory cache + L2 Caches directory snapshot for instant Kruz iOS loads.
public final class KruzFastCache {
    public static let shared = KruzFastCache()

    private let lock = NSLock()
    private let ttl: TimeInterval = 300
    private var profiles: [String: (profile: KruzUserProfile, ts: TimeInterval)] = [:]
    private var rels: [String: (data: [String: Any], ts: TimeInterval)] = [:]
    private var achievementSummaries: [String: (summary: KruzProfileAchievementsSummary, ts: TimeInterval)] = [:]
    private var followingSet: Set<String> = []

    private init() {}

    private func norm(_ handle: String) -> String {
        handle.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).lowercased()
    }

    private func evictOldestIfNeeded<T>(_ dict: inout [String: (T, ts: TimeInterval)]) {
        let cap = max(16, KruzMemoryManager.shared.config.fastCacheMaxEntries)
        guard dict.count >= cap else { return }
        let sorted = dict.sorted { $0.value.ts < $1.value.ts }
        let overflow = dict.count - cap + 1
        for (k, _) in sorted.prefix(overflow) {
            dict.removeValue(forKey: k)
        }
    }

    public func trimMemory(aggressive: Bool = true) {
        lock.lock()
        defer { lock.unlock() }
        if aggressive {
            profiles.removeAll()
            rels.removeAll()
            achievementSummaries.removeAll()
        } else {
            let half = max(16, KruzMemoryManager.shared.config.fastCacheMaxEntries / 2)
            if profiles.count > half {
                let drop = profiles.count - half
                for (k, _) in profiles.sorted(by: { $0.value.ts < $1.value.ts }).prefix(drop) {
                    profiles.removeValue(forKey: k)
                }
            }
            if rels.count > half {
                let drop = rels.count - half
                for (k, _) in rels.sorted(by: { $0.value.ts < $1.value.ts }).prefix(drop) {
                    rels.removeValue(forKey: k)
                }
            }
            if achievementSummaries.count > half {
                let drop = achievementSummaries.count - half
                for (k, _) in achievementSummaries.sorted(by: { $0.value.ts < $1.value.ts }).prefix(drop) {
                    achievementSummaries.removeValue(forKey: k)
                }
            }
        }
    }

    public func approxEntryCount() -> Int {
        lock.lock()
        defer { lock.unlock() }
        return profiles.count + rels.count + achievementSummaries.count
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
        evictOldestIfNeeded(&profiles)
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
        evictOldestIfNeeded(&rels)
        rels[key] = (relationship, Date().timeIntervalSince1970)
        lock.unlock()
    }

    public func achievementsSummary(for handle: String) -> KruzProfileAchievementsSummary? {
        let key = norm(handle)
        guard !key.isEmpty else { return nil }
        lock.lock()
        defer { lock.unlock() }
        guard let hit = achievementSummaries[key] else { return nil }
        if Date().timeIntervalSince1970 - hit.ts > ttl {
            achievementSummaries.removeValue(forKey: key)
            return nil
        }
        return hit.summary
    }

    public func store(achievementsSummary: KruzProfileAchievementsSummary, for handle: String) {
        let key = norm(handle)
        guard !key.isEmpty else { return }
        lock.lock()
        evictOldestIfNeeded(&achievementSummaries)
        achievementSummaries[key] = (achievementsSummary, Date().timeIntervalSince1970)
        lock.unlock()
    }

    public func isFollowing(_ handle: String) -> Bool {
        let key = norm(handle)
        guard !key.isEmpty else { return false }
        lock.lock()
        defer { lock.unlock() }
        return followingSet.contains(key)
    }

    public func followingHandles() -> Set<String> {
        lock.lock()
        defer { lock.unlock() }
        return followingSet
    }

    public func setFollowingHandles(_ handles: [String]) {
        let normalized = Set(handles.map { norm($0) }.filter { !$0.isEmpty })
        lock.lock()
        followingSet = normalized
        lock.unlock()
    }

    public func setFollowState(handle: String, following: Bool, followersCount: Int? = nil) {
        let key = norm(handle)
        guard !key.isEmpty else { return }
        lock.lock()
        if following { followingSet.insert(key) } else { followingSet.remove(key) }
        var rel = rels[key]?.data ?? [:]
        rel["following"] = following
        if let count = followersCount, count >= 0 { rel["followers_count"] = count }
        rels[key] = (rel, Date().timeIntervalSince1970)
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
        achievementSummaries.removeAll()
        followingSet.removeAll()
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
