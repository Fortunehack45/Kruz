import Foundation

public struct ForYouRankInput {
    public let likes: Double
    public let replies: Double
    public let authorReplies: Double
    public let reposts: Double
    public let quotes: Double
    public let bookmarks: Double
    public let views: Double
    public let dwellSecs: Double
    public let kzVolume: Double
    public let ageHours: Double
    public let affinity: Double
    public let negSignals: Double

    public init(
        likes: Double,
        replies: Double,
        authorReplies: Double = 0,
        reposts: Double,
        quotes: Double = 0,
        bookmarks: Double = 0,
        views: Double,
        dwellSecs: Double = 6,
        kzVolume: Double = 0,
        ageHours: Double,
        affinity: Double = 1,
        negSignals: Double = 0
    ) {
        self.likes = likes
        self.replies = replies
        self.authorReplies = authorReplies
        self.reposts = reposts
        self.quotes = quotes
        self.bookmarks = bookmarks
        self.views = views
        self.dwellSecs = dwellSecs
        self.kzVolume = kzVolume
        self.ageHours = ageHours
        self.affinity = affinity
        self.negSignals = negSignals
    }
}

/// Exact Swift parity mirror of Kruz Core Engine v1.4 (`rust/kruz-core`).
public enum KruzRustEngine {
    private static let kzBase = 1.0
    private static let kzK = 0.045
    private static let kzKDiv21 = kzK / 2.10
    private static let kzFloor = 0.10
    private static let negLn2Div24 = -0.6931471805599453 / 24.0

    public static func version() -> Int { 140 }

    private static func curvePrice(_ s: Double) -> Double {
        kzBase + kzK * pow(max(0, s), 1.10)
    }

    private static func heatMult(heatScore: Double, ageHours: Double) -> Double {
        let decay = exp(max(0, ageHours) * negLn2Div24)
        return min(4.0, max(0.25, 1.0 + log(1.0 + max(0, heatScore)) * 0.20 * decay))
    }

    public static func kzSpotPrice(sharesSupply: Double, heatScore: Double, ageHours: Double) -> Double {
        let raw = max(kzFloor, curvePrice(sharesSupply) * heatMult(heatScore: heatScore, ageHours: ageHours))
        return (raw * 100.0).rounded() / 100.0
    }

    /// X Heavy Ranker inspired "For You" Pulse scorer.
    public static func rankForYouV14(_ x: ForYouRankInput) -> Double {
        let pos = max(0, x.likes) * 1.0
            + max(0, x.replies) * 6.5
            + max(0, x.authorReplies) * 15.0
            + max(0, x.reposts) * 4.5
            + max(0, x.quotes) * 6.0
            + max(0, x.bookmarks) * 5.0
            + min(8.0, max(0, x.dwellSecs) / 10.0) * 2.2
            + log(1.0 + max(0, x.kzVolume)) * 3.8
        let prior = log(1.0 + max(0, x.views)) * 0.9
        let negAtten = max(0.05, exp(-max(0, x.negSignals) * 0.45))
        let affinityMult = min(1.95, max(0.65, 0.65 + min(2.0, max(0, x.affinity)) * 0.65))
        let gravity = pow(max(0, x.ageHours) + 1.8, 1.32)
        return ((pos + prior) * affinityMult * negAtten) / gravity
    }

    /// Author diversity decay so one creator cannot flood consecutive feed slots.
    public static func applyAuthorDiversity<T>(
        items: [T],
        scores: [Double],
        decayFactor: Double = 0.62,
        floor: Double = 0.25,
        authorKey: (T) -> String
    ) -> [T] {
        var counts: [String: Int] = [:]
        var adjusted: [(index: Int, score: Double)] = []
        let order = items.indices.sorted { scores[$0] > scores[$1] }
        for idx in order {
            let key = authorKey(items[idx])
            let seen = counts[key, default: 0]
            counts[key] = seen + 1
            let mult = max(floor, pow(decayFactor, Double(seen)))
            adjusted.append((idx, scores[idx] * mult))
        }
        return adjusted.sorted { $0.score > $1.score || ($0.score == $1.score && $0.index < $1.index) }.map { items[$0.index] }
    }

    /// TikTok Monolith inspired Reel scorer.
    public static func rankReelV14(
        watchRatio: Double,
        rewatches: Double,
        likes: Double,
        comments: Double,
        shares: Double,
        saves: Double,
        skips: Double,
        ageHours: Double
    ) -> Double {
        let completion = min(3.0, max(0, watchRatio)) * 42.0 + max(0, rewatches) * 18.0
        let social = max(0, likes) * 1.1 + max(0, comments) * 4.5 + max(0, shares) * 7.5 + max(0, saves) * 5.8
        let base = max(0.05, completion + social - max(0, skips) * 9.0)
        return base / pow(max(0, ageHours) + 2.0, 1.18)
    }

    /// Instagram Stories closeness ranker.
    public static func rankStoryClosenessV14(
        dmRecencyHours: Double,
        mutualInteractions: Double,
        closeFriends: Bool,
        unseen: Bool,
        ageHours: Double
    ) -> Double {
        let unseenBoost = unseen ? 100.0 : 0.0
        let cfBoost = closeFriends ? 18.0 : 0.0
        let dmScore = 32.0 * exp(-max(0, dmRecencyHours) / 36.0)
        let mutualScore = log(1.0 + max(0, mutualInteractions)) * 9.0
        let freshness = 14.0 * exp(-max(0, ageHours) / 12.0)
        return unseenBoost + cfBoost + dmScore + mutualScore + freshness
    }

    /// Reddit Hot + Wilson 95% lower bound hybrid scorer.
    public static func rankSquadHotV14(upvotes: Double, downvotes: Double, comments: Double, ageHours: Double) -> Double {
        let net = upvotes - downvotes
        let order = log10(max(1.0, abs(net)))
        let sign = net > 0 ? 1.0 : (net < 0 ? -1.0 : 0.0)
        let n = max(0, upvotes) + max(0, downvotes)
        let wilson: Double
        if n > 0 {
            let z = 1.96
            let z2 = z * z
            let phat = max(0, upvotes) / n
            let num = phat + z2 / (2 * n) - z * sqrt((phat * (1 - phat) + z2 / (4 * n)) / n)
            let den = 1 + z2 / n
            wilson = min(1.0, max(0.0, num / den))
        } else {
            wilson = 0
        }
        return sign * order * 3.0 + wilson * 4.5 + log(1.0 + max(0, comments)) * 0.85 - (max(0, ageHours) / 12.5) * 2.2
    }
}
