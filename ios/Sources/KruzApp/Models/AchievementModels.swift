import Foundation
import SwiftUI

public struct KruzAchievementTier: Identifiable, Hashable {
    public var id: Int { tier }
    public let tier: Int
    public let label: String
    public let threshold: Int
    public let rim: String
    public let title: String

    public init(tier: Int, label: String, threshold: Int, rim: String, title: String) {
        self.tier = tier
        self.label = label
        self.threshold = threshold
        self.rim = rim
        self.title = title
    }
}

public struct KruzAchievementBadgeSummary: Identifiable, Hashable {
    public var id: String { slug }
    public let slug: String
    public let name: String
    public let difficulty: String
    public let difficultyRank: Int
    public let emblemKey: String
    public let enamelTopHex: UInt32
    public let enamelBottomHex: UInt32
    public let rim: String
    public let tierLevel: Int
    public let isPinned: Bool
}

public struct KruzProfileAchievementsSummary: Equatable {
    public let totalCatalog: Int
    public let unlockedCount: Int
    public let pinned: [KruzAchievementBadgeSummary]

    public init(totalCatalog: Int = 29, unlockedCount: Int = 0, pinned: [KruzAchievementBadgeSummary] = []) {
        self.totalCatalog = totalCatalog
        self.unlockedCount = unlockedCount
        self.pinned = pinned
    }
}

public struct KruzAchievementItem: Identifiable, Hashable {
    public var id: String { slug }
    public let slug: String
    public let name: String
    public let category: String
    public let difficulty: String
    public let difficultyRank: Int
    public let description: String
    public let emblemKey: String
    public let enamelTopHex: UInt32
    public let enamelBottomHex: UInt32
    public let baseRim: String
    public let isStacked: Bool
    public let tiers: [KruzAchievementTier]
    public let rewardKz: Double
    public let sortOrder: Int
    public let unlocked: Bool
    public let tierLevel: Int
    public let rim: String
    public let progress: Int
    public let target: Int
    public let unlockedAt: String?
    public var isPinned: Bool

    public var tierLabel: String? {
        guard unlocked && (isStacked || tierLevel >= 2) else { return nil }
        return tiers.first(where: { $0.tier == tierLevel })?.label ?? "x\(tierLevel)"
    }
}

public enum KruzAchievementParser {
    public static func hexValue(_ raw: String?, fallback: UInt32) -> UInt32 {
        guard let str = raw else { return fallback }
        let cleaned = str.trimmingCharacters(in: CharacterSet(charactersIn: "# ")).uppercased()
        guard cleaned.count == 6, let val = UInt32(cleaned, radix: 16) else { return fallback }
        return val
    }

    public static func formatDayMonthYear(_ iso: String?) -> String {
        guard let raw = iso?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return "" }
        let out = DateFormatter()
        out.locale = Locale(identifier: "en_US_POSIX")
        out.timeZone = TimeZone(secondsFromGMT: 0)
        out.dateFormat = "d MMM yyyy"

        let patterns = [
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd",
        ]
        let parser = DateFormatter()
        parser.locale = Locale(identifier: "en_US_POSIX")
        parser.timeZone = TimeZone(secondsFromGMT: 0)
        for pattern in patterns {
            let length = pattern.count > 10 ? 19 : 10
            guard raw.count >= length else { continue }
            let slice = String(raw.prefix(length))
            parser.dateFormat = pattern
            if let date = parser.date(from: slice) {
                return out.string(from: date)
            }
        }
        return raw
    }

    public static func parseSummary(_ obj: [String: Any]?) -> KruzProfileAchievementsSummary {
        guard let obj else { return KruzProfileAchievementsSummary() }
        let total = max(0, (obj["total_catalog"] as? Int) ?? 29)
        let unlocked = max(0, (obj["unlocked_count"] as? Int) ?? 0)
        let rawPinned = (obj["pinned"] as? [[String: Any]]) ?? []
        let pinned = rawPinned.compactMap { o -> KruzAchievementBadgeSummary? in
            guard let slug = o["slug"] as? String, !slug.isEmpty else { return nil }
            return KruzAchievementBadgeSummary(
                slug: slug,
                name: (o["name"] as? String) ?? slug,
                difficulty: (o["difficulty"] as? String) ?? "starter",
                difficultyRank: (o["difficulty_rank"] as? Int) ?? 1,
                emblemKey: (o["emblem_key"] as? String) ?? "star",
                enamelTopHex: hexValue(o["enamel_top"] as? String, fallback: 0x475569),
                enamelBottomHex: hexValue(o["enamel_bottom"] as? String, fallback: 0x1E293B),
                rim: (o["rim"] as? String) ?? "steel",
                tierLevel: (o["tier_level"] as? Int) ?? 1,
                isPinned: (o["is_pinned"] as? Bool) ?? false
            )
        }
        return KruzProfileAchievementsSummary(totalCatalog: total, unlockedCount: unlocked, pinned: pinned)
    }

    public static func parseProfileItems(_ obj: [String: Any]?) -> (isOwner: Bool, items: [KruzAchievementItem]) {
        guard let obj else { return (false, []) }
        let isOwner = (obj["is_owner"] as? Bool) ?? false
        let rawItems = (obj["items"] as? [[String: Any]]) ?? []
        let items = rawItems.compactMap { o -> KruzAchievementItem? in
            guard let slug = o["slug"] as? String, !slug.isEmpty else { return nil }
            let rawTiers = (o["tier_thresholds"] as? [[String: Any]]) ?? []
            let tiers = rawTiers.enumerated().map { idx, t in
                KruzAchievementTier(
                    tier: (t["tier"] as? Int) ?? (idx + 1),
                    label: (t["label"] as? String) ?? "x\(idx + 1)",
                    threshold: (t["threshold"] as? Int) ?? 1,
                    rim: (t["rim"] as? String) ?? "steel",
                    title: (t["title"] as? String) ?? ((o["name"] as? String) ?? slug)
                )
            }
            let rawUnlockedAt = o["unlocked_at"] as? String
            let unlockedAt = (rawUnlockedAt?.isEmpty == false && rawUnlockedAt != "null") ? rawUnlockedAt : nil
            return KruzAchievementItem(
                slug: slug,
                name: (o["name"] as? String) ?? slug,
                category: (o["category"] as? String) ?? "started",
                difficulty: (o["difficulty"] as? String) ?? "starter",
                difficultyRank: (o["difficulty_rank"] as? Int) ?? 1,
                description: (o["description"] as? String) ?? "",
                emblemKey: (o["emblem_key"] as? String) ?? "star",
                enamelTopHex: hexValue(o["enamel_top"] as? String, fallback: 0x475569),
                enamelBottomHex: hexValue(o["enamel_bottom"] as? String, fallback: 0x1E293B),
                baseRim: (o["base_rim"] as? String) ?? "steel",
                isStacked: (o["is_stacked"] as? Bool) ?? false,
                tiers: tiers,
                rewardKz: (o["reward_kz"] as? Double) ?? 0.0,
                sortOrder: (o["sort_order"] as? Int) ?? 100,
                unlocked: (o["unlocked"] as? Bool) ?? false,
                tierLevel: (o["tier_level"] as? Int) ?? 0,
                rim: (o["rim"] as? String) ?? "locked",
                progress: (o["progress"] as? Int) ?? 0,
                target: max(1, (o["target"] as? Int) ?? 1),
                unlockedAt: unlockedAt,
                isPinned: (o["is_pinned"] as? Bool) ?? false
            )
        }
        return (isOwner, items)
    }
}
