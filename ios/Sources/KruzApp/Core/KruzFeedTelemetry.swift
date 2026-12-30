import Foundation

public struct AuthorAffinitySignal: Hashable {
    public var score: Double
    public var dwellMs: Int64
    public var views: Int
    public var skips: Int
    public var engagements: Int

    public init(score: Double = 0, dwellMs: Int64 = 0, views: Int = 0, skips: Int = 0, engagements: Int = 0) {
        self.score = score
        self.dwellMs = dwellMs
        self.views = views
        self.skips = skips
        self.engagements = engagements
    }
}

public struct KruzRankingSignals: Hashable {
    public var interests: [String]
    public var campus: String
    public var homeHub: String
    public var followingHandles: Set<String>
    public var joinedSquads: Set<String>
    public var blockedUserIds: Set<String>
    public var hiddenPostIds: Set<String>
    public var topicWeights: [String: Double]
    public var authorSignals: [String: AuthorAffinitySignal]

    public init(
        interests: [String] = [],
        campus: String = "",
        homeHub: String = "",
        followingHandles: Set<String> = [],
        joinedSquads: Set<String> = [],
        blockedUserIds: Set<String> = [],
        hiddenPostIds: Set<String> = [],
        topicWeights: [String: Double] = [:],
        authorSignals: [String: AuthorAffinitySignal] = [:]
    ) {
        self.interests = interests
        self.campus = campus
        self.homeHub = homeHub
        self.followingHandles = followingHandles
        self.joinedSquads = joinedSquads
        self.blockedUserIds = blockedUserIds
        self.hiddenPostIds = hiddenPostIds
        self.topicWeights = topicWeights
        self.authorSignals = authorSignals
    }
}

private let kruzInterestKeywords: [(String, [String])] = [
    ("trending ng", ["trending", "nigeria", "naija", "lagos", "abuja", "breaking", "gist", "news"]),
    ("campus life", ["campus", "lecture", "exam", "hostel", "futa", "unilag", "ui", "oau", "unn", "abu", "cbt", "school", "semester", "student"]),
    ("afrobeats", ["afrobeats", "music", "song", "album", "concert", "burna", "wizkid", "davido", "asake", "rema", "audio", "track", "beat"]),
    ("memes", ["meme", "funny", "lmao", "lol", "cruise", "bants", "comedy", "joke", "skit"]),
    ("nightlife", ["party", "club", "nightlife", "turnup", "event", "festival", "vibes", "weekend", "hangout"]),
    ("film & tv", ["movie", "film", "series", "netflix", "cinema", "nollywood", "show", "trailer", "episode"]),
    ("tech & ai", ["tech", "ai", "code", "coding", "app", "dev", "software", "rust", "react", "android", "ios", "gadget", "laptop", "phone", "build"]),
    ("startups", ["startup", "founder", "pitch", "launch", "product", "vc", "seed", "saas", "builder"]),
    ("business", ["business", "market", "money", "crypto", "finance", "trade", "deal", "invest", "sales", "naira", "kz"]),
    ("gaming", ["game", "gaming", "cod", "fc25", "fifa", "ps5", "xbox", "stream", "esports", "valorant"]),
    ("sports", ["football", "soccer", "match", "goal", "arsenal", "chelsea", "barca", "madrid", "premier", "nba", "sports"]),
    ("style", ["style", "fashion", "fit", "drip", "outfit", "sneakers", "brand", "wear", "drop"]),
    ("photography", ["photo", "photography", "camera", "shot", "lens", "edit", "frame", "portrait"]),
    ("food", ["food", "recipe", "cook", "spot", "restaurant", "suya", "jollof", "lunch", "dinner", "amala", "eat"]),
]

public func inferPostTopics(topic: String? = nil, community: String? = nil, body: String? = nil) -> [String] {
    var out: [String] = []
    var seen: Set<String> = []
    func add(_ raw: String?) {
        guard let clean = raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
              !clean.isEmpty, clean.count <= 64, !seen.contains(clean) else { return }
        seen.insert(clean)
        out.append(clean)
    }
    add(topic)
    if let comm = community {
        let stripped = comm.lowercased().hasPrefix("k/") ? String(comm.dropFirst(2)) : comm
        add(stripped)
    }
    let hay = "\(topic ?? "") \(community ?? "") \(body ?? "")".lowercased()
    if !hay.isEmpty {
        for (bucket, kws) in kruzInterestKeywords where kws.contains(where: { hay.contains($0) }) {
            add(bucket)
        }
    }
    return out
}

public func computeTopicAffinityInputs(signals: KruzRankingSignals, topics: [String]) -> (overlap: Double, weight: Double) {
    let interestSet = Set(signals.interests.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() })
    var overlap = 0.0
    var weightSum = 0.0
    var weightCount = 0
    for raw in topics {
        let k = raw.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !k.isEmpty else { continue }
        if interestSet.contains(k) { overlap += 0.85 }
        if let tw = signals.topicWeights[k] {
            weightSum += (tw - 1.0)
            weightCount += 1
        }
    }
    let avg = weightCount > 0 ? min(2.5, max(-1.5, weightSum / Double(weightCount))) : 0.0
    return (min(2.5, overlap), avg)
}

public func parseRelativeAgeHours(_ timeAgo: String) -> Double {
    let t = timeAgo.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    if t.isEmpty || t == "now" || t == "just now" { return 0.05 }
    let num = Double(t.dropLast()) ?? 0
    if t.hasSuffix("s") { return max(0.02, (num > 0 ? num : 30) / 3600.0) }
    if t.hasSuffix("m") { return max(0.05, (num > 0 ? num : 15) / 60.0) }
    if t.hasSuffix("h") { return max(0.5, num > 0 ? num : 2.0) }
    if t.hasSuffix("d") { return max(24.0, (num > 0 ? num : 1.0) * 24.0) }
    if t.hasSuffix("w") { return max(168.0, (num > 0 ? num : 1.0) * 168.0) }
    return 2.0
}

/// @MainActor closed-loop Feed Telemetry manager for iOS (1:1 parity with Android & Web).
@MainActor
public final class KruzFeedTelemetry {
    public static let shared = KruzFeedTelemetry()

    private struct VisibleEntry {
        let startMs: Double
        let authorHandle: String
        let topics: [String]
    }

    private struct ReelWatchEntry {
        let startMs: Double
        let authorHandle: String
        let topics: [String]
        var durationMs: Double
        var maxWatchMs: Double = 0
        var rewatches: Int = 0
    }

    private struct PendingEvent {
        let postId: String
        var dwellMs: Int = 0
        var watchRatio: Double = 0
        var completed: Bool = false
        var rewatches: Int = 0
        var skipped: Bool = false
        var detailOpened: Bool = false
    }

    private var visible: [String: VisibleEntry] = [:]
    private var details: [String: VisibleEntry] = [:]
    private var reels: [String: ReelWatchEntry] = [:]
    private var pending: [String: PendingEvent] = [:]
    private var countedThisSession: Set<String> = []
    private var flushTask: Task<Void, Never>? = nil

    private var flushHandler: (([[String: Any]]) async -> [String: Int])? = nil
    private var onViewCallback: ((String, Int?) -> Void)? = nil
    private var onLearnCallback: ((String, [String], Int64, Bool, Bool) -> Void)? = nil

    private init() {}

    private func nowMs() -> Double { Date().timeIntervalSince1970 * 1000.0 }
    private func isUuid(_ id: String) -> Bool { id.count == 36 && id.filter { $0 == "-" }.count == 4 }

    public func configure(
        flush: @escaping ([[String: Any]]) async -> [String: Int],
        onView: @escaping (String, Int?) -> Void,
        onLearn: @escaping (String, [String], Int64, Bool, Bool) -> Void
    ) {
        self.flushHandler = flush
        self.onViewCallback = onView
        self.onLearnCallback = onLearn
    }

    private func scheduleFlush() {
        guard flushTask == nil else { return }
        flushTask = Task { @MainActor [weak self] in
            try? await Task.sleep(nanoseconds: 4_500_000_000)
            self?.flushTask = nil
            await self?.flushNow()
        }
    }

    private func emitOptimisticView(_ postId: String) {
        guard !countedThisSession.contains(postId) else { return }
        countedThisSession.insert(postId)
        onViewCallback?(postId, nil)
    }

    private func queue(_ ev: PendingEvent) {
        guard isUuid(ev.postId) else { return }
        if var cur = pending[ev.postId] {
            cur.dwellMs = max(cur.dwellMs, ev.dwellMs)
            cur.watchRatio = max(cur.watchRatio, ev.watchRatio)
            cur.completed = cur.completed || ev.completed
            cur.rewatches = max(cur.rewatches, ev.rewatches)
            cur.detailOpened = cur.detailOpened || ev.detailOpened
            cur.skipped = (cur.detailOpened || cur.completed || cur.dwellMs >= 2000) ? false : (cur.skipped || ev.skipped)
            pending[ev.postId] = cur
        } else {
            pending[ev.postId] = ev
        }
        if pending.count >= 10 {
            flushTask?.cancel()
            flushTask = nil
            Task { await self.flushNow() }
        } else {
            scheduleFlush()
        }
    }

    public func onCardEnter(postId: String, authorHandle: String, topics: [String]) {
        guard !postId.isEmpty, visible[postId] == nil else { return }
        visible[postId] = VisibleEntry(startMs: nowMs(), authorHandle: authorHandle, topics: topics)
        scheduleFlush()
    }

    public func onCardExit(postId: String) {
        guard let entry = visible.removeValue(forKey: postId) else { return }
        let dwellMs = max(0, Int(nowMs() - entry.startMs))
        if dwellMs >= 900 { emitOptimisticView(postId) }
        if dwellMs >= 250 {
            let skipped = dwellMs < 1200
            onLearnCallback?(entry.authorHandle, entry.topics, Int64(dwellMs), skipped, dwellMs >= 6000)
            queue(PendingEvent(postId: postId, dwellMs: min(600_000, dwellMs), skipped: skipped))
        }
    }

    public func onDetailOpen(postId: String, authorHandle: String, topics: [String]) {
        guard !postId.isEmpty else { return }
        emitOptimisticView(postId)
        details[postId] = VisibleEntry(startMs: nowMs(), authorHandle: authorHandle, topics: topics)
        queue(PendingEvent(postId: postId, dwellMs: 1500, detailOpened: true))
    }

    public func onDetailClose(postId: String) {
        guard let entry = details.removeValue(forKey: postId) else { return }
        let dwellMs = max(1500, Int(nowMs() - entry.startMs))
        onLearnCallback?(entry.authorHandle, entry.topics, Int64(dwellMs), false, true)
        queue(PendingEvent(postId: postId, dwellMs: min(600_000, dwellMs), detailOpened: true))
    }

    public func onReelEnter(reelId: String, durationMs: Double = 15_000, authorHandle: String, topics: [String]) {
        guard !reelId.isEmpty, reels[reelId] == nil else { return }
        reels[reelId] = ReelWatchEntry(startMs: nowMs(), authorHandle: authorHandle, topics: topics, durationMs: max(3000, durationMs))
        scheduleFlush()
    }

    public func onReelProgress(reelId: String, currentMs: Double, durationMs: Double) {
        guard var st = reels[reelId] else { return }
        if durationMs > 500 { st.durationMs = durationMs }
        if currentMs >= 900 { emitOptimisticView(reelId) }
        if currentMs + 800 < st.maxWatchMs && st.maxWatchMs >= st.durationMs * 0.7 {
            st.rewatches += 1
        }
        st.maxWatchMs = max(st.maxWatchMs, currentMs)
        reels[reelId] = st
    }

    public func onReelExit(reelId: String) {
        guard let st = reels.removeValue(forKey: reelId) else { return }
        let wallMs = max(0, nowMs() - st.startMs)
        let dwellMs = Int(max(wallMs, st.maxWatchMs))
        if dwellMs >= 900 { emitOptimisticView(reelId) }
        let ratio = min(5.0, max(0.0, (Double(dwellMs) / max(1000.0, st.durationMs)) + Double(st.rewatches) * 0.85))
        let completed = ratio >= 0.85
        let skipped = dwellMs < 1500 && !completed
        onLearnCallback?(st.authorHandle, st.topics, Int64(dwellMs), skipped, completed || st.rewatches > 0)
        queue(PendingEvent(postId: reelId, dwellMs: min(600_000, dwellMs), watchRatio: ratio, completed: completed, rewatches: st.rewatches, skipped: skipped))
    }

    public func flushNow() async {
        guard let handler = flushHandler else { return }
        let now = nowMs()
        for (id, entry) in visible {
            let dwellMs = max(0, Int(now - entry.startMs))
            if dwellMs >= 900 { emitOptimisticView(id) }
            if dwellMs >= 1000 {
                queue(PendingEvent(postId: id, dwellMs: min(600_000, dwellMs)))
            }
        }
        guard !pending.isEmpty else { return }
        let keys = Array(pending.keys.prefix(50))
        var events: [[String: Any]] = []
        for k in keys {
            guard let ev = pending.removeValue(forKey: k) else { continue }
            events.append([
                "post_id": ev.postId,
                "dwell_ms": ev.dwellMs,
                "watch_ratio": ev.watchRatio,
                "completed": ev.completed,
                "rewatches": ev.rewatches,
                "skipped": ev.skipped,
                "detail_opened": ev.detailOpened,
            ])
        }
        guard !events.isEmpty else { return }
        let counts = await handler(events)
        for (postId, vc) in counts {
            onViewCallback?(postId, vc)
        }
    }
}
