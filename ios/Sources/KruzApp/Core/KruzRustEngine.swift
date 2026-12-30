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

public struct ForYouRankInputV16 {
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
    public let skips: Double
    public let isFreshExplore: Bool

    public init(
        likes: Double,
        replies: Double,
        authorReplies: Double = 0,
        reposts: Double,
        quotes: Double = 0,
        bookmarks: Double = 0,
        views: Double,
        dwellSecs: Double = 3,
        kzVolume: Double = 0,
        ageHours: Double,
        affinity: Double = 1,
        negSignals: Double = 0,
        skips: Double = 0,
        isFreshExplore: Bool = false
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
        self.skips = skips
        self.isFreshExplore = isFreshExplore
    }
}

public struct ReelRankInputV16 {
    public let watchRatio: Double
    public let rewatches: Double
    public let avgWatchSecs: Double
    public let likes: Double
    public let comments: Double
    public let shares: Double
    public let saves: Double
    public let skips: Double
    public let affinity: Double
    public let ageHours: Double

    public init(
        watchRatio: Double,
        rewatches: Double = 0,
        avgWatchSecs: Double = 0,
        likes: Double = 0,
        comments: Double = 0,
        shares: Double = 0,
        saves: Double = 0,
        skips: Double = 0,
        affinity: Double = 1,
        ageHours: Double = 1
    ) {
        self.watchRatio = watchRatio
        self.rewatches = rewatches
        self.avgWatchSecs = avgWatchSecs
        self.likes = likes
        self.comments = comments
        self.shares = shares
        self.saves = saves
        self.skips = skips
        self.affinity = affinity
        self.ageHours = ageHours
    }
}

public struct SquadRankInputV16 {
    public let upvotes: Double
    public let downvotes: Double
    public let comments: Double
    public let dwellSecs: Double
    public let interestMatch: Double
    public let ageHours: Double

    public init(
        upvotes: Double,
        downvotes: Double,
        comments: Double,
        dwellSecs: Double = 0,
        interestMatch: Double = 0,
        ageHours: Double = 1
    ) {
        self.upvotes = upvotes
        self.downvotes = downvotes
        self.comments = comments
        self.dwellSecs = dwellSecs
        self.interestMatch = interestMatch
        self.ageHours = ageHours
    }
}

/// Exact Swift parity mirror of Kruz Core Engine v1.6 (`rust/kruz-core`).
public enum KruzRustEngine {
    private static let kzBase = 1.0
    private static let kzK = 0.045
    private static let kzKDiv21 = kzK / 2.10
    private static let kzFloor = 0.10
    private static let negLn2Div24 = -0.6931471805599453 / 24.0

    public static func version() -> Int { 160 }

    private static func sanitizeFinite(_ v: Double) -> Double {
        v.isFinite ? v : 0.0
    }

    private static func sanitizeNonneg(_ v: Double) -> Double {
        v.isFinite ? max(0.0, v) : 0.0
    }

    private static func curvePrice(_ s: Double) -> Double {
        kzBase + kzK * pow(sanitizeNonneg(s), 1.10)
    }

    private static func heatMult(heatScore: Double, ageHours: Double) -> Double {
        let decay = exp(sanitizeNonneg(ageHours) * negLn2Div24)
        return min(4.0, max(0.25, 1.0 + log(1.0 + sanitizeNonneg(heatScore)) * 0.20 * decay))
    }

    public static func kzSpotPrice(sharesSupply: Double, heatScore: Double, ageHours: Double) -> Double {
        let raw = max(kzFloor, curvePrice(sharesSupply) * heatMult(heatScore: heatScore, ageHours: ageHours))
        return (sanitizeNonneg(raw) * 100.0).rounded() / 100.0
    }

    /// X Heavy Ranker inspired "For You" Pulse scorer.
    public static func rankForYouV14(_ x: ForYouRankInput) -> Double {
        let pos = sanitizeNonneg(x.likes) * 1.0
            + sanitizeNonneg(x.replies) * 6.5
            + sanitizeNonneg(x.authorReplies) * 15.0
            + sanitizeNonneg(x.reposts) * 4.5
            + sanitizeNonneg(x.quotes) * 6.0
            + sanitizeNonneg(x.bookmarks) * 5.0
            + min(8.0, sanitizeNonneg(x.dwellSecs) / 10.0) * 2.2
            + log(1.0 + sanitizeNonneg(x.kzVolume)) * 3.8
        let prior = log(1.0 + sanitizeNonneg(x.views)) * 0.9
        let negAtten = max(0.05, exp(-sanitizeNonneg(x.negSignals) * 0.45))
        let affinityMult = min(1.95, max(0.65, 0.65 + min(2.0, sanitizeNonneg(x.affinity)) * 0.65))
        let gravity = pow(sanitizeNonneg(x.ageHours) + 1.8, 1.32)
        return sanitizeNonneg(((pos + prior) * affinityMult * negAtten) / gravity)
    }

    /// Author diversity decay so one creator cannot flood consecutive feed slots.
    public static func applyAuthorDiversity<T>(
        items: [T],
        scores: [Double],
        decayFactor: Double = 0.62,
        floor: Double = 0.25,
        authorKey: (T) -> String
    ) -> [T] {
        let safeScores = scores.map { sanitizeFinite($0) }
        var counts: [String: Int] = [:]
        var adjusted: [(index: Int, score: Double)] = []
        let order = items.indices.sorted { safeScores[$0] > safeScores[$1] }
        for idx in order {
            let key = authorKey(items[idx])
            let seen = counts[key, default: 0]
            counts[key] = seen + 1
            let mult = max(floor, pow(decayFactor, Double(seen)))
            adjusted.append((idx, safeScores[idx] * mult))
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
        let completion = min(3.0, sanitizeNonneg(watchRatio)) * 42.0 + sanitizeNonneg(rewatches) * 18.0
        let social = sanitizeNonneg(likes) * 1.1 + sanitizeNonneg(comments) * 4.5 + sanitizeNonneg(shares) * 7.5 + sanitizeNonneg(saves) * 5.8
        let base = max(0.05, completion + social - sanitizeNonneg(skips) * 9.0)
        return sanitizeNonneg(base / pow(sanitizeNonneg(ageHours) + 2.0, 1.18))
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
        let dmScore = 32.0 * exp(-sanitizeNonneg(dmRecencyHours) / 36.0)
        let mutualScore = log(1.0 + sanitizeNonneg(mutualInteractions)) * 9.0
        let freshness = 14.0 * exp(-sanitizeNonneg(ageHours) / 12.0)
        return sanitizeNonneg(unseenBoost + cfBoost + dmScore + mutualScore + freshness)
    }

    /// Reddit Hot + Wilson 95% lower bound hybrid scorer.
    public static func rankSquadHotV14(upvotes: Double, downvotes: Double, comments: Double, ageHours: Double) -> Double {
        let up = sanitizeNonneg(upvotes)
        let down = sanitizeNonneg(downvotes)
        let net = up - down
        let order = log10(max(1.0, abs(net)))
        let sign = net > 0 ? 1.0 : (net < 0 ? -1.0 : 0.0)
        let n = up + down
        let wilson: Double
        if n > 0 {
            let z = 1.96
            let z2 = z * z
            let phat = up / n
            let num = phat + z2 / (2 * n) - z * sqrt((phat * (1 - phat) + z2 / (4 * n)) / n)
            let den = 1 + z2 / n
            wilson = min(1.0, max(0.0, num / den))
        } else {
            wilson = 0
        }
        return sanitizeFinite(sign * order * 3.0 + wilson * 4.5 + log(1.0 + sanitizeNonneg(comments)) * 0.85 - (sanitizeNonneg(ageHours) / 12.5) * 2.2)
    }

    /// v1.6 closed-loop affinity scorer combining follows, campus, onboarding interests, dwell, skips & topic weights.
    public static func computeAffinityV16(
        isFollowing: Bool,
        campusMatch: Bool,
        interestOverlap: Double,
        authorDwellSecs: Double,
        authorSkips: Double,
        authorEngagements: Double,
        topicWeight: Double
    ) -> Double {
        let f = isFollowing ? 1.0 : 0.0
        let c = campusMatch ? 1.0 : 0.0
        let ov = min(2.5, max(0.0, sanitizeFinite(interestOverlap)))
        let dw = sanitizeNonneg(authorDwellSecs)
        let sk = sanitizeNonneg(authorSkips)
        let eg = sanitizeNonneg(authorEngagements)
        let tw = min(2.5, max(-1.5, sanitizeFinite(topicWeight)))
        let raw = 0.70 + 0.45 * f + 0.25 * c + 0.36 * ov
            + log(1.0 + dw / 6.0) * 0.28
            + log(1.0 + eg) * 0.22
            + tw * 0.28
            - min(0.65, sk * 0.14)
        return min(2.20, max(0.15, raw.isFinite ? raw : 0.0))
    }

    /// v1.6 For You Pulse scorer (dwell boost vs fast-skip penalty, engagement rate, cold-start explore lift).
    public static func rankForYouV16(_ x: ForYouRankInputV16) -> Double {
        let l = sanitizeNonneg(x.likes)
        let rl = sanitizeNonneg(x.replies)
        let ar = sanitizeNonneg(x.authorReplies)
        let rp = sanitizeNonneg(x.reposts)
        let q = sanitizeNonneg(x.quotes)
        let bm = sanitizeNonneg(x.bookmarks)
        let v = sanitizeNonneg(x.views)
        let dw = sanitizeNonneg(x.dwellSecs)
        let kz = sanitizeNonneg(x.kzVolume)
        let age = sanitizeNonneg(x.ageHours)
        let aff = min(2.20, max(0.15, sanitizeFinite(x.affinity)))
        let neg = sanitizeNonneg(x.negSignals)
        let sk = sanitizeNonneg(x.skips)

        let pos = l + rl * 6.5 + ar * 15.0 + rp * 4.5 + q * 6.0 + bm * 5.0 + log(1.0 + kz) * 3.8
        let dwellBoost: Double
        if dw >= 1.5 {
            dwellBoost = min(10.0, (dw - 1.5) / 8.0) * 3.2
        } else if sk > 0.0 {
            dwellBoost = -min(6.0, sk * 2.2 * ((1.5 - dw) / 1.5))
        } else {
            dwellBoost = 0.0
        }
        let engRateBonus = min(0.45, (l + rl * 2.0 + rp * 2.0 + bm * 2.0) / max(25.0, v)) * 18.0
        let exploreLift = (x.isFreshExplore && v < 50.0 && age < 6.0) ? 4.5 * (1.0 - v / 50.0) : 0.0
        let prior = log(1.0 + v) * 0.85
        let affMult = min(2.15, max(0.35, 0.40 + aff * 0.78))
        let negAtten = max(0.04, exp(-(neg * 0.45 + sk * 0.22)))
        let gravity = pow(age + 1.6, 1.30)
        return sanitizeNonneg((max(0.01, pos + dwellBoost + engRateBonus + exploreLift + prior) * affMult * negAtten) / gravity)
    }

    /// v1.6 TikTok-style Reel scorer.
    public static func rankReelV16(_ x: ReelRankInputV16) -> Double {
        let wr = min(3.0, sanitizeNonneg(x.watchRatio))
        let rw = sanitizeNonneg(x.rewatches)
        let aw = sanitizeNonneg(x.avgWatchSecs)
        let l = sanitizeNonneg(x.likes)
        let c = sanitizeNonneg(x.comments)
        let sh = sanitizeNonneg(x.shares)
        let sv = sanitizeNonneg(x.saves)
        let sk = sanitizeNonneg(x.skips)
        let aff = min(2.20, max(0.15, sanitizeFinite(x.affinity)))
        let age = sanitizeNonneg(x.ageHours)
        let completion = wr * 44.0 + rw * 20.0 + log(1.0 + aw) * 6.5
        let social = l * 1.1 + c * 4.5 + sh * 8.0 + sv * 6.0
        let affMult = min(2.05, max(0.45, 0.45 + aff * 0.72))
        let base = max(0.05, completion + social - sk * 10.5)
        return sanitizeNonneg((base * affMult) / pow(age + 1.8, 1.16))
    }

    /// v1.6 Reddit-style Squad Hot scorer (+ dwell & interest match).
    public static func rankSquadHotV16(_ x: SquadRankInputV16) -> Double {
        let base = rankSquadHotV14(upvotes: x.upvotes, downvotes: x.downvotes, comments: x.comments, ageHours: x.ageHours)
        let dw = sanitizeNonneg(x.dwellSecs)
        let im = min(2.0, max(-1.0, sanitizeFinite(x.interestMatch)))
        return sanitizeFinite(base + min(4.0, dw / 12.0) * 0.75 + im * 1.45)
    }
}
