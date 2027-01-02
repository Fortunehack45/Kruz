import Foundation
import SwiftUI

public struct KruzHydrationBundle {
    public var profile: KruzUserProfile?
    public var posts: [PulsePostItem] = []
    public var threads: [SquadThreadItem] = []
    public var reels: [ReelCardItem] = []
    public var stories: [StoryUserGroup] = []
    public var selfStory: StoryUserGroup? = nil
    public var spaces: [SpaceItem] = []
    public var communities: [CommunityItem] = []
    public var chats: [ChatThreadItem] = []
    public var notifications: [NotificationItem] = []
    public var calls: [KruzCallItem] = []
    public var mutuals: [MutualFriendEntry] = []
    public var walletTransactions: [WalletTransactionItem] = []
    public var monetizationStatus: MonetizationStatusModel = MonetizationStatusModel()
    public var marketAssets: [PostMarketAssetItem] = []
    public var notifPrefs: NotificationPrefs = NotificationPrefs()
    public var aiSwitches: [AiAgentSwitchItem] = KruzConfig.defaultAiSwitches
    public var bookmarkedComments: [BookmarkedCommentItem] = []
    public var moderationStatus: KruzAccountModerationModel? = nil
    public var drafts: [PostDraftItem] = []
    public var scheduledPosts: [ScheduledPostItem] = []
    public var repostedReelNotes: [String: String] = [:]
}

public enum KruzSupabaseDataService {
    private static func optStr(_ dict: [String: Any]?, _ key: String) -> String? {
        guard let d = dict, let val = d[key] else { return nil }
        if val is NSNull { return nil }
        let s = "\(val)".trimmingCharacters(in: .whitespacesAndNewlines)
        if s.isEmpty || s.caseInsensitiveCompare("null") == .orderedSame { return nil }
        return s
    }

    private static func optInt(_ dict: [String: Any]?, _ key: String, fallback: Int = 0) -> Int {
        guard let d = dict, let val = d[key] else { return fallback }
        if let n = val as? Int { return n }
        if let n = val as? Int64 { return Int(n) }
        if let n = val as? Double { return Int(n) }
        if let s = val as? String, let n = Int(s) { return n }
        return fallback
    }

    private static func optInt64(_ dict: [String: Any]?, _ key: String, fallback: Int64 = 0) -> Int64 {
        guard let d = dict, let val = d[key] else { return fallback }
        if let n = val as? Int64 { return n }
        if let n = val as? Int { return Int64(n) }
        if let n = val as? Double { return Int64(n) }
        if let s = val as? String, let n = Int64(s) { return n }
        return fallback
    }

    private static func optDouble(_ dict: [String: Any]?, _ key: String, fallback: Double = 0) -> Double {
        guard let d = dict, let val = d[key] else { return fallback }
        if let n = val as? Double { return n }
        if let n = val as? Int { return Double(n) }
        if let n = val as? Int64 { return Double(n) }
        if let s = val as? String, let n = Double(s) { return n }
        return fallback
    }

    private static func optBool(_ dict: [String: Any]?, _ key: String, fallback: Bool = false) -> Bool {
        guard let d = dict, let val = d[key] else { return fallback }
        if let b = val as? Bool { return b }
        if let n = val as? Int { return n != 0 }
        if let s = val as? String { return s.lowercased() == "true" || s == "1" }
        return fallback
    }

    public static func initials(from name: String) -> String {
        let parts = name.split(separator: " ").compactMap { $0.first }
        let s = parts.prefix(2).map(String.init).joined().uppercased()
        if !s.isEmpty { return s }
        let fb = String(name.trimmingCharacters(in: CharacterSet(charactersIn: "@ ")).prefix(2)).uppercased()
        return fb.isEmpty ? "K" : fb
    }

    public static func relativeTime(from iso: String?) -> String {
        guard let iso = iso?.trimmingCharacters(in: .whitespacesAndNewlines), !iso.isEmpty else { return "now" }
        let f1 = ISO8601DateFormatter()
        f1.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let f2 = ISO8601DateFormatter()
        f2.formatOptions = [.withInternetDateTime]
        guard let d = f1.date(from: iso) ?? f2.date(from: iso) else { return "now" }
        let sec = max(0, Int(Date().timeIntervalSince(d)))
        if sec < 60 { return "now" }
        if sec < 3600 { return "\(sec / 60)m" }
        if sec < 86400 { return "\(sec / 3600)h" }
        if sec < 604800 { return "\(sec / 86400)d" }
        let df = DateFormatter()
        df.dateFormat = "MMM d"
        return df.string(from: d)
    }

    public static func parseHexUInt32(_ raw: String?, fallback: UInt32 = 0x2E323B) -> UInt32 {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return fallback }
        let clean = raw.hasPrefix("#") ? String(raw.dropFirst()) : (raw.hasPrefix("0x") ? String(raw.dropFirst(2)) : raw)
        return UInt32(clean.suffix(6), radix: 16) ?? fallback
    }

    // MARK: - Full Parallel Hydration

    public static func hydrateAll() async -> KruzHydrationBundle {
        let client = KruzBackendClient.shared
        guard client.isSignedIn, let uid = client.currentUserId else {
            return KruzHydrationBundle()
        }

        async let profRows = client.fetchTable("profiles", query: "select=*&id=eq.\(uid)&limit=1")
        async let postsRows = client.fetchTable("posts", query: "select=*,author:profiles!posts_author_id_fkey(*)&status=eq.published&deleted_at=is.null&order=published_at.desc.nullslast,created_at.desc&limit=80")
        async let myEngRows = client.fetchTable("post_engagements", query: "select=post_id,kind,note&user_id=eq.\(uid)")
        async let squadVoteRows = client.fetchTable("squad_votes", query: "select=post_id,vote&user_id=eq.\(uid)")
        async let pollVoteRows = client.fetchTable("poll_votes", query: "select=post_id,option_id&user_id=eq.\(uid)")
        async let storiesRows = client.fetchTable("v_active_stories", query: "select=*&order=created_at.asc")
        async let myStoryViewRows = client.fetchTable("story_views", query: "select=story_id,liked,viewed_at&viewer_id=eq.\(uid)")
        async let spacesRows = client.fetchTable("audio_spaces", query: "select=*,host:profiles!audio_spaces_host_id_fkey(*)&order=started_at.desc&limit=40")
        async let spaceRemRows = client.fetchTable("space_reminders", query: "select=space_id&user_id=eq.\(uid)")
        async let commRows = client.fetchTable("communities", query: "select=slug,name,description,campus,accent_color,icon_url,banner_url,rules,is_private,require_post_flair,creator_id,members_count&order=members_count.desc&limit=60")
        async let joinedCommRows = client.fetchTable("community_members", query: "select=community_slug,role&user_id=eq.\(uid)")
        async let notifRows = client.fetchTable("notifications", query: "select=*,actor:profiles!notifications_actor_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url),target_post:posts!notifications_target_post_id_fkey(media_json)&user_id=eq.\(uid)&order=created_at.desc&limit=60")
        async let callsRows = client.listMyCalls()
        async let mutualRows = client.listMutualFriends()
        async let txRows = client.fetchTable("wallet_transactions", query: "select=id,title,subtitle,amount_kz,category,status,created_at&user_id=eq.\(uid)&order=created_at.desc&limit=40")
        async let monObj = client.fetchMonetizationStatus()
        async let chatsHydrated = hydrateChats(uid: uid)
        async let bookmarkedCommentRows = client.callRPCArray("list_bookmarked_comments", body: ["p_limit": 50])
        async let marketPosRows = client.fetchTable("market_positions", query: "select=market_id,shares,avg_entry_kz,post_markets(post_id)&user_id=eq.\(uid)")
        async let modStatus = client.getMyModerationStatus()
        async let draftsList = client.fetchMyDrafts()
        async let scheduledList = client.fetchMyScheduledPosts()

        let (pArr, postsArr, engArr, svArr, pvArr, stArr, stViewArr, spArr, spRemArr, cArr, jcArr, nArr, callsArr, mutArr, txArr, monRes, chatsList, bcArr, mpArr, modRes) = await (
            profRows, postsRows, myEngRows, squadVoteRows, pollVoteRows, storiesRows, myStoryViewRows, spacesRows, spaceRemRows, commRows, joinedCommRows, notifRows, callsRows, mutualRows, txRows, monObj, chatsHydrated, bookmarkedCommentRows, marketPosRows, modStatus
        )
        let (hydratedDrafts, hydratedScheduled) = await (draftsList, scheduledList)
        var bundle = KruzHydrationBundle()
        bundle.moderationStatus = modRes
        bundle.drafts = hydratedDrafts
        bundle.scheduledPosts = hydratedScheduled
        if let pRow = pArr.first {
            bundle.profile = parseProfile(pRow)
            if let np = pRow["notification_preferences"] as? [String: Any] {
                bundle.notifPrefs = NotificationPrefs.fromDictionary(np)
            }
            if let aiDict = pRow["ai_preferences"] as? [String: Any] {
                bundle.aiSwitches = KruzConfig.defaultAiSwitches.map { sw in
                    var copy = sw
                    copy.enabled = optBool(aiDict, sw.key, fallback: sw.enabled)
                    return copy
                }
            }
        }

        // Engagement maps
        var likedIds = Set<String>()
        var repostedIds = Set<String>()
        var repostNotesByPostId: [String: String] = [:]
        var bookmarkedIds = Set<String>()
        var hiddenIds = Set<String>()
        for row in engArr {
            guard let pid = optStr(row, "post_id"), let kind = optStr(row, "kind")?.lowercased() else { continue }
            if kind == "like" { likedIds.insert(pid) }
            else if kind == "repost" {
                repostedIds.insert(pid)
                repostNotesByPostId[pid] = optStr(row, "note") ?? ""
            }
            else if kind == "bookmark" { bookmarkedIds.insert(pid) }
            else if kind == "hide" { hiddenIds.insert(pid) }
        }
        var squadVotes: [String: Int] = [:]
        for row in svArr {
            if let pid = optStr(row, "post_id") { squadVotes[pid] = optInt(row, "vote") }
        }
        var pollVotes: [String: String] = [:]
        for row in pvArr {
            if let pid = optStr(row, "post_id"), let oid = optStr(row, "option_id") { pollVotes[pid] = oid }
        }

        let spaceRemSet = Set(spRemArr.compactMap { optStr($0, "space_id") })
        bundle.spaces = spArr.map { parseSpaceItem($0, reminderIds: spaceRemSet) }
        let spacesByPostId = Dictionary(grouping: bundle.spaces.filter { !($0.postId ?? "").isEmpty }, by: { $0.postId ?? "" }).compactMapValues { $0.first }

        var joinedSlugs = Set<String>()
        var commRoles: [String: String] = [:]
        for row in jcArr {
            if let slug = optStr(row, "community_slug") {
                joinedSlugs.insert(slug.lowercased())
                commRoles[slug.lowercased()] = (optStr(row, "role") ?? "member").lowercased()
            }
        }
        bundle.communities = cArr.map { parseCommunity($0, joinedSlugs: joinedSlugs, roles: commRoles, myId: uid) }

        // Hydrate missing thread roots/children so 3+ post threads load completely in one wave
        var threadChildRows: [[String: Any]] = []
        var pulseRootIds = postsArr
            .filter { (optStr($0, "kind") ?? "pulse").lowercased() == "pulse" && optStr($0, "thread_root_id") == nil }
            .compactMap { optStr($0, "id") }
        let fetchedIdsSet = Set(postsArr.compactMap { optStr($0, "id") })
        let missingRootIds = Array(Set(postsArr.compactMap { optStr($0, "thread_root_id") ?? optStr($0, "parent_post_id") }.filter { !fetchedIdsSet.contains($0) }))
        var mergedPostsArr = postsArr
        if !missingRootIds.isEmpty {
            let rootIn = missingRootIds.prefix(50).joined(separator: ",")
            let extraRoots = await client.fetchTable(
                "posts",
                query: "select=*,author:profiles!posts_author_id_fkey(*)&status=eq.published&deleted_at=is.null&id=in.(\(rootIn))"
            )
            mergedPostsArr.append(contentsOf: extraRoots)
            pulseRootIds.append(contentsOf: extraRoots.compactMap { optStr($0, "id") })
        }
        let uniqueRootIds = Array(Set(pulseRootIds)).prefix(50)
        if !uniqueRootIds.isEmpty {
            let childIn = uniqueRootIds.joined(separator: ",")
            threadChildRows = await client.fetchTable(
                "posts",
                query: "select=*,author:profiles!posts_author_id_fkey(*)&status=eq.published&deleted_at=is.null&thread_root_id=in.(\(childIn))&order=thread_position.asc,created_at.asc"
            )
            let knownIds = Set(mergedPostsArr.compactMap { optStr($0, "id") })
            for child in threadChildRows {
                if let cid = optStr(child, "id"), !knownIds.contains(cid) {
                    mergedPostsArr.append(child)
                }
            }
        }

        // Hydrate quoted comments with parent post kind & community_slug
        let missingQuotedCommentIds = Array(Set(mergedPostsArr.compactMap { optStr($0, "quoted_comment_id") }))
        var quotedCommentsById: [String: [String: Any]] = [:]
        if !missingQuotedCommentIds.isEmpty {
            let qcIn = missingQuotedCommentIds.prefix(60).joined(separator: ",")
            let qcRows = await client.fetchTable(
                "post_comments",
                query: "select=id,post_id,parent_comment_id,author_id,body,media_url,created_at,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url),post:posts!post_comments_post_id_fkey(id,kind,community_slug)&id=in.(\(qcIn))"
            )
            for qc in qcRows {
                if let qid = optStr(qc, "id") { quotedCommentsById[qid] = qc }
            }
        }

        // Hydrate comments for visible posts (including thread children)
        let postIds = Array(Set(mergedPostsArr.compactMap { optStr($0, "id") })).prefix(100)
        var commentsByPostId: [String: [[String: Any]]] = [:]
        if !postIds.isEmpty {
            let inList = postIds.joined(separator: ",")
            let cRows = await client.fetchTable(
                "post_comments",
                query: "select=id,post_id,parent_comment_id,author_id,body,media_url,link_preview_json,anonymous_mask,likes_count,reposts_count,bookmarks_count,quotes_count,upvotes_count,downvotes_count,liked_by_creator,created_at,author:profiles!post_comments_author_id_fkey(id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url)&post_id=in.(\(inList))&order=created_at.asc"
            )
            commentsByPostId = Dictionary(grouping: cRows, by: { optStr($0, "post_id") ?? "" })
        }

        let pinnedId = bundle.profile?.pinnedPostId
        var pulseList: [PulsePostItem] = []
        var squadList: [SquadThreadItem] = []
        var reelList: [ReelCardItem] = []
        for row in mergedPostsArr {
            let pid = optStr(row, "id") ?? ""
            if hiddenIds.contains(pid) { continue }
            if let authorDict = row["author"] as? [String: Any] {
                if resolveEffectiveAccountStatus(authorDict) == "suspended" { continue }
                let parsedAuthor = parseProfile(authorDict)
                if !parsedAuthor.handle.isEmpty { KruzFastCache.shared.store(profile: parsedAuthor) }
            }
            let kind = (optStr(row, "kind") ?? "pulse").lowercased()
            let cRows = commentsByPostId[pid] ?? []
            if kind == "squad" {
                squadList.append(parseSquadThread(row, comments: cRows, squadVotes: squadVotes, bookmarkedIds: bookmarkedIds, repostedIds: repostedIds, joinedSlugs: joinedSlugs))
            } else if kind == "reel" {
                reelList.append(parseReel(row, comments: cRows, likedIds: likedIds, bookmarkedIds: bookmarkedIds))
            } else {
                pulseList.append(parsePulsePost(row, comments: cRows, likedIds: likedIds, repostedIds: repostedIds, bookmarkedIds: bookmarkedIds, pollVotes: pollVotes, pinnedPostId: pinnedId, linkedSpace: spacesByPostId[pid], quotedCommentsById: quotedCommentsById, spacesByPostId: spacesByPostId))
            }
        }
        bundle.posts = Self.assemblePulseThreads(pulseList)
        bundle.threads = squadList
        let reelIds = Set(reelList.map { $0.id })
        bundle.repostedReelNotes = repostNotesByPostId.filter { reelIds.contains($0.key) }
        if !reelList.isEmpty {
            let friendRepostRows = await client.listReelFriendReposts(postIds: reelList.map { $0.id })
            var friendRepostByPostId: [String: [String: Any]] = [:]
            for fr in friendRepostRows {
                if let pid = optStr(fr, "post_id"), friendRepostByPostId[pid] == nil {
                    friendRepostByPostId[pid] = fr
                }
            }
            for i in reelList.indices {
                if let fr = friendRepostByPostId[reelList[i].id] {
                    let fHandle = optStr(fr, "reposter_handle") ?? optStr(fr, "handle") ?? ""
                    let fName = optStr(fr, "reposter_name") ?? optStr(fr, "display_name") ?? (fHandle.isEmpty ? "" : "@\(fHandle)")
                    if !fName.isEmpty {
                        reelList[i].friendRepostAuthor = fName
                        reelList[i].friendRepostNote = optStr(fr, "note") ?? optStr(fr, "repost_note")
                    }
                }
            }
        }
        bundle.reels = reelList

        let (otherStories, myStory) = parseStories(stArr, viewRows: stViewArr, myUserId: uid, myProfile: bundle.profile)
        bundle.stories = otherStories
        bundle.selfStory = myStory

        bundle.chats = chatsList
        bundle.notifications = parseNotifications(nArr)
        bundle.calls = parseCalls(callsArr)
        bundle.mutuals = parseMutualFriends(mutArr)
        bundle.walletTransactions = txArr.map { parseWalletTx($0) }
        if let monRes { bundle.monetizationStatus = parseMonetizationStatus(monRes) }
        bundle.bookmarkedComments = bcArr.map { parseBookmarkedComment($0) }

        var posMap: [String: (shares: Double, avg: Double)] = [:]
        for row in mpArr {
            let pm = row["post_markets"] as? [String: Any]
            if let pid = optStr(pm, "post_id") ?? optStr(row, "post_id") {
                posMap[pid] = (
                    optDouble(row, "shares", fallback: optDouble(row, "shares_owned")),
                    optDouble(row, "avg_entry_kz")
                )
            }
        }
        bundle.marketAssets = buildMarketAssets(from: postsArr, positions: posMap)
        return bundle
    }

    // MARK: - Profile & Notifications Parsers

    public static func resolveEffectiveAccountStatus(_ row: [String: Any]?) -> String {
        guard let row else { return "active" }
        let raw = (optStr(row, "account_status") ?? "active").lowercased()
        if optBool(row, "is_banned") || raw == "suspended" { return "suspended" }
        if raw == "restricted" {
            if let until = optStr(row, "restricted_until") {
                let f1 = ISO8601DateFormatter()
                f1.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
                let f2 = ISO8601DateFormatter()
                f2.formatOptions = [.withInternetDateTime]
                if let dt = f1.date(from: until) ?? f2.date(from: until), dt <= Date() {
                    return "active"
                }
            }
            return "restricted"
        }
        return "active"
    }

    public static func parseProfile(_ row: [String: Any]) -> KruzUserProfile {
        let tier = SubscriptionTier.parse(optStr(row, "account_tier"))
        let shape = (optStr(row, "avatar_shape") ?? (tier.isOrg ? "square" : "circle")).lowercased()
        let effStatus = resolveEffectiveAccountStatus(row)
        let isSusp = effStatus == "suspended"
        let rf = (row["restricted_features"] as? [String]) ?? []
        let prof = KruzUserProfile(
            id: optStr(row, "id") ?? "",
            handle: optStr(row, "handle") ?? "",
            displayName: optStr(row, "display_name") ?? (optStr(row, "handle") ?? "Kruz User"),
            bio: isSusp ? "" : (optStr(row, "bio") ?? ""),
            campus: optStr(row, "campus") ?? DesignTokens.defaultCampus,
            homeHub: optStr(row, "home_hub") ?? "Lagos",
            department: optStr(row, "department") ?? "",
            academicLevel: optStr(row, "academic_level") ?? "",
            location: optStr(row, "location") ?? "",
            website: optStr(row, "website") ?? "",
            avatarUrl: isSusp ? nil : optStr(row, "avatar_url"),
            bannerUrl: isSusp ? nil : optStr(row, "banner_url"),
            isSquareAvatar: !isSusp && tier.isOrg && shape == "square",
            tier: isSusp ? .free : tier,
            affiliatedOrg: (isSusp || tier == .free) ? nil : optStr(row, "affiliated_org"),
            affiliatedOrgAvatarUrl: (isSusp || tier == .free) ? nil : optStr(row, "affiliated_org_avatar_url"),
            followersCount: isSusp ? 0 : optInt(row, "followers_count"),
            followingCount: isSusp ? 0 : optInt(row, "following_count"),
            karmaCount: isSusp ? 0 : optInt(row, "karma_count"),
            kzBalance: optDouble(row, "kz_balance"),
            lifetimeEarnedKz: optDouble(row, "lifetime_earned_kz"),
            streakCount: optInt(row, "streak_count"),
            lastKzClaimDate: optStr(row, "last_daily_claim_date") ?? optStr(row, "last_kz_claim_date"),
            pinnedPostId: optStr(row, "pinned_post_id"),
            joinedAt: optStr(row, "created_at") ?? "2026",
            verifiedSince: optStr(row, "verified_since") ?? "",
            isOnline: optBool(row, "is_online"),
            accountStatus: effStatus,
            isBanned: isSusp,
            banReason: optStr(row, "ban_reason"),
            restrictedUntil: optStr(row, "restricted_until"),
            restrictionReason: optStr(row, "restriction_reason"),
            restrictedFeatures: rf,
            suspendedAt: optStr(row, "suspended_at"),
            passFinish: (optStr(row, "pass_finish") ?? "flame").lowercased()
        )
        if !prof.handle.isEmpty { KruzFastCache.shared.store(profile: prof) }
        return prof
    }

    public static func parseNotifications(_ rows: [[String: Any]]) -> [NotificationItem] {
        rows.compactMap { row in
            guard let id = optStr(row, "id") else { return nil }
            let kind = (optStr(row, "kind") ?? "social").lowercased()
            let actor = row["actor"] as? [String: Any]
            let aHandle = optStr(actor, "handle") ?? ""
            let aName = optStr(actor, "display_name") ?? (aHandle.isEmpty ? "Kruz" : aHandle)
            let tier = SubscriptionTier.parse(optStr(actor, "account_tier"))
            let shape = (optStr(actor, "avatar_shape") ?? (tier.isOrg ? "square" : "circle")).lowercased()
            let extra = row["extra"] as? [String: Any]
            let category: String = {
                switch kind {
                case "profile_visit": return "visit"
                case "mention", "quote": return "mention"
                case "reply", "comment", "comment_reply": return "reply"
                case "follow": return "follow"
                case "space", "live": return "space"
                case "post", "suggested_post", "suggested", "community_post", "campus", "community_join", "scheduled_published": return "campus"
                case "tip", "transfer", "subscribe", "market_trade", "withdrawal", "kz_reward": return "wallet"
                case "verification", "affiliate", "account", "system", "draft_reminder": return "account"
                case "message", "message_reaction", "pinned_message", "group_join", "call", "vibe": return "chat"
                default: return "social"
                }
            }()
            return NotificationItem(
                id: id,
                type: kind,
                category: category,
                actorName: aName,
                actorHandle: aHandle,
                actorInitials: initials(from: aName),
                accentHex: (kind == "verification" || kind == "affiliate" || kind == "system") ? 0xFF4F04 : 0x2E323B,
                actorAvatarUrl: optStr(actor, "avatar_url"),
                actorIsSquare: tier.isOrg && shape == "square",
                actorVerified: tier.isVerified,
                actorIsGov: tier.isGov,
                affiliatedOrg: optStr(actor, "affiliated_org"),
                affiliatedOrgAvatarUrl: optStr(actor, "affiliated_org_avatar_url"),
                title: optStr(row, "title") ?? "Notification",
                body: optStr(row, "body") ?? "",
                timeAgo: relativeTime(from: optStr(row, "created_at")),
                read: optStr(row, "read_at") != nil,
                actorId: optStr(actor, "id") ?? optStr(row, "actor_id"),
                targetTab: optStr(row, "target_tab")?.lowercased(),
                targetPostId: optStr(row, "target_post_id"),
                targetCommentId: optStr(row["metadata"] as? [String: Any], "comment_id") ?? optStr(extra, "comment_id"),
                targetConversationId: optStr(row, "target_conversation_id"),
                targetCommunitySlug: optStr(row, "target_community_slug"),
                targetDraftId: optStr(row["metadata"] as? [String: Any], "draft_id") ?? optStr(extra, "draft_id"),
                txType: optStr(extra, "tx_type") ?? optStr(row, "tx_type"),
                loginSessionId: optStr(row["metadata"] as? [String: Any], "session_id"),
                loginDeviceName: optStr(row["metadata"] as? [String: Any], "device_name"),
                loginOsLabel: {
                    let m = row["metadata"] as? [String: Any]
                    return [optStr(m, "os_name"), optStr(m, "os_version")].compactMap { $0 }.joined(separator: " ")
                }(),
                loginAppBrowser: optStr(row["metadata"] as? [String: Any], "app_or_browser"),
                loginLocation: optStr(row["metadata"] as? [String: Any], "location_label"),
                loginIp: optStr(row["metadata"] as? [String: Any], "ip_address"),
                loginVerifiedByUser: optBool(row["metadata"] as? [String: Any], "verified_by_user"),
                loginResolvedStatus: optStr(row["metadata"] as? [String: Any], "resolved_status"),
                postMediaUrl: {
                    let meta = row["metadata"] as? [String: Any]
                    if let u = optStr(meta, "post_media_url"), !u.isEmpty { return u }
                    if let tp = row["target_post"] as? [String: Any],
                       let arr = tp["media_json"] as? [[String: Any]],
                       let first = arr.first {
                        return optStr(first, "thumbnail_url") ?? optStr(first, "url")
                    }
                    return nil
                }(),
                postMediaCount: {
                    let meta = row["metadata"] as? [String: Any]
                    if let c = meta?["post_media_count"] as? Int, c > 0 { return c }
                    if let tp = row["target_post"] as? [String: Any],
                       let arr = tp["media_json"] as? [[String: Any]] {
                        return arr.count
                    }
                    return 0
                }(),
                postMediaIsVideo: {
                    let meta = row["metadata"] as? [String: Any]
                    if let b = meta?["post_media_is_video"] as? Bool { return b }
                    if let tp = row["target_post"] as? [String: Any],
                       let arr = tp["media_json"] as? [[String: Any]],
                       let first = arr.first {
                        return (optStr(first, "type") ?? "").lowercased() == "video"
                    }
                    return false
                }(),
                stickerUrl: {
                    let meta = row["metadata"] as? [String: Any]
                    if let u = optStr(meta, "sticker_url"), !u.isEmpty { return u }
                    if (optStr(meta, "media_type") ?? "").lowercased() == "sticker" {
                        return optStr(meta, "media_url")
                    }
                    return nil
                }(),
                mediaType: optStr(row["metadata"] as? [String: Any], "media_type"),
                customEmojiUrl: optStr(row["metadata"] as? [String: Any], "custom_emoji_url")
            )
        }
    }

    // MARK: - Posts, Squads, Reels Parsers

    public static func parsePulsePost(
        _ row: [String: Any],
        comments: [[String: Any]],
        likedIds: Set<String> = [],
        repostedIds: Set<String> = [],
        bookmarkedIds: Set<String> = [],
        pollVotes: [String: String] = [:],
        pinnedPostId: String? = nil,
        linkedSpace: SpaceItem? = nil,
        quotedCommentsById: [String: [String: Any]] = [:],
        spacesByPostId: [String: SpaceItem] = [:]
    ) -> PulsePostItem {
        let id = optStr(row, "id") ?? UUID().uuidString
        let author = row["author"] as? [String: Any]
        let handle = optStr(author, "handle") ?? "kruz_user"
        let name = optStr(author, "display_name") ?? handle
        let tier = SubscriptionTier.parse(optStr(author, "account_tier"))
        let shape = (optStr(author, "avatar_shape") ?? (tier.isOrg ? "square" : "circle")).lowercased()
        let createdAt = optStr(row, "created_at") ?? ""
        let mediaItems = parseMediaArray(row)

        var poll: PulsePoll? = nil
        if let pj = row["poll_json"] as? [String: Any],
           let pollArr = pj["options"] as? [[String: Any]], !pollArr.isEmpty {
            let opts = pollArr.enumerated().map { idx, o in
                PulsePollOption(
                    id: optStr(o, "id") ?? "opt_\(idx)",
                    label: optStr(o, "label") ?? "Option \(idx + 1)",
                    votes: optInt(o, "votes")
                )
            }
            poll = PulsePoll(
                id: id,
                options: opts,
                endsIn: optStr(pj, "ends_in") ?? optStr(row, "poll_ends_in") ?? "24h left",
                selectedId: pollVotes[id]
            )
        } else if let pollArr = row["poll_options"] as? [[String: Any]], !pollArr.isEmpty {
            let opts = pollArr.enumerated().map { idx, o in
                PulsePollOption(
                    id: optStr(o, "id") ?? "opt_\(idx)",
                    label: optStr(o, "label") ?? "Option \(idx + 1)",
                    votes: optInt(o, "votes")
                )
            }
            poll = PulsePoll(
                id: id,
                options: opts,
                endsIn: optStr(row, "poll_ends_in") ?? "24h left",
                selectedId: pollVotes[id]
            )
        }

        var cashtag: PulseCashtag? = nil
        let ticker = optStr(row, "cashtag")
        if let ticker, !ticker.isEmpty {
            let price = KruzRustEngine.kzSpotPrice(
                sharesSupply: optDouble(row, "shares_supply", fallback: 0),
                heatScore: optDouble(row, "likes_count"),
                ageHours: 1
            )
            let changePct = optDouble(row, "change_24h_pct", fallback: 0.0)
            let rawSpark = (row["sparkline_json"] as? [Any])?.compactMap { ($0 as? NSNumber)?.doubleValue } ?? []
            cashtag = PulseCashtag(
                symbol: ticker,
                label: ticker,
                priceNgn: Int(price * 100),
                price: String(format: "%.2f KZ", price),
                change: String(format: "%@%.1f%%", changePct >= 0 ? "+" : "", changePct),
                changePct: changePct,
                positive: changePct >= 0,
                points: rawSpark
            )
        }

        var quotedPost: QuotedPostSnapshot? = nil
        if let qCommentId = optStr(row, "quoted_comment_id"), let qc = quotedCommentsById[qCommentId] {
            let qAuth = qc["author"] as? [String: Any]
            let qHandle = optStr(qAuth, "handle") ?? "kruz_user"
            let qName = optStr(qAuth, "display_name") ?? qHandle
            let qTier = SubscriptionTier.parse(optStr(qAuth, "account_tier"))
            let pObj = qc["post"] as? [String: Any]
            let mediaUrl = optStr(qc, "media_url")
            quotedPost = QuotedPostSnapshot(
                id: qCommentId,
                authorName: qName,
                handle: qHandle,
                campus: optStr(row, "campus") ?? "ALL",
                initials: initials(from: qName),
                accentHex: 0x2E323B,
                avatarUrl: optStr(qAuth, "avatar_url"),
                isSquareAvatar: qTier.isOrg && (optStr(qAuth, "avatar_shape") ?? "square").lowercased() == "square",
                verified: qTier.isVerified,
                isOrg: qTier.isOrg,
                isGov: qTier.isGov,
                affiliatedOrg: optStr(qAuth, "affiliated_org"),
                affiliatedOrgAvatarUrl: optStr(qAuth, "affiliated_org_avatar_url"),
                timeAgo: relativeTime(from: optStr(qc, "created_at")),
                body: optStr(qc, "body") ?? "",
                mediaItems: mediaUrl.map { [PostMediaItem(url: $0)] } ?? [],
                isComment: true,
                parentPostId: optStr(qc, "post_id"),
                parentPostKind: optStr(pObj, "kind")?.lowercased(),
                parentCommunitySlug: optStr(pObj, "community_slug")
            )
        } else if let qObj = row["quoted_post"] as? [String: Any], let qId = optStr(qObj, "id") {
            let qAuth = qObj["author"] as? [String: Any]
            let qHandle = optStr(qAuth, "handle") ?? (optStr(qObj, "author_handle") ?? "kruz_user")
            let qName = optStr(qAuth, "display_name") ?? (optStr(qObj, "author_name") ?? qHandle)
            let qTier = SubscriptionTier.parse(optStr(qAuth, "account_tier"))
            quotedPost = QuotedPostSnapshot(
                id: qId,
                authorName: qName,
                handle: qHandle,
                campus: optStr(qObj, "campus") ?? "ALL",
                initials: initials(from: qName),
                accentHex: 0x2E323B,
                avatarUrl: optStr(qAuth, "avatar_url"),
                isSquareAvatar: qTier.isOrg && (optStr(qAuth, "avatar_shape") ?? "square").lowercased() == "square",
                verified: qTier.isVerified,
                isOrg: qTier.isOrg,
                isGov: qTier.isGov,
                affiliatedOrg: optStr(qAuth, "affiliated_org"),
                affiliatedOrgAvatarUrl: optStr(qAuth, "affiliated_org_avatar_url"),
                timeAgo: relativeTime(from: optStr(qObj, "created_at")),
                body: optStr(qObj, "body") ?? "",
                mediaItems: parseMediaArray(qObj),
                space: spacesByPostId[qId]
            )
        }

        return PulsePostItem(
            id: id,
            authorId: optStr(row, "author_id") ?? (optStr(author, "id") ?? ""),
            authorName: name,
            handle: handle,
            campus: optStr(row, "campus") ?? DesignTokens.defaultCampus,
            initials: initials(from: name),
            avatarUrl: optStr(author, "avatar_url"),
            mediaItems: mediaItems,
            accentHex: tier.isOrg ? 0x1F2430 : 0x2E323B,
            isSquareAvatar: tier.isOrg && shape == "square",
            verified: tier.isVerified,
            isOrg: tier.isOrg,
            isGov: tier.isGov,
            affiliatedOrg: optStr(author, "affiliated_org"),
            affiliatedOrgAvatarUrl: optStr(author, "affiliated_org_avatar_url"),
            timeAgo: relativeTime(from: createdAt),
            timestampFull: createdAt,
            createdAtIso: createdAt,
            category: optStr(row, "category") ?? "for-you",
            body: optStr(row, "body") ?? "",
            poll: poll,
            cashtag: cashtag,
            quotedPost: quotedPost,
            space: linkedSpace,
            replyPolicy: optStr(row, "reply_policy") ?? "everyone",
            isSubscriberOnly: optBool(row, "subscriber_only"),
            unlockedForViewer: !optBool(row, "subscriber_only") || optBool(row, "unlocked_for_viewer", fallback: true),
            isPinned: pinnedPostId == id,
            edited: optStr(row, "edited_at") != nil,
            linkPreviewUrl: (row["link_preview_json"] as? [String: Any]).flatMap { optStr($0, "url") } ?? optStr(row, "link_url"),
            linkPreviewTitle: (row["link_preview_json"] as? [String: Any]).flatMap { optStr($0, "title") } ?? optStr(row, "link_title"),
            linkPreviewDescription: (row["link_preview_json"] as? [String: Any]).flatMap { optStr($0, "description") },
            linkPreviewImage: (row["link_preview_json"] as? [String: Any]).flatMap { optStr($0, "image") },
            views: max(1, optInt(row, "views_count", fallback: 1)),
            likes: optInt(row, "likes_count"),
            liked: likedIds.contains(id),
            reposts: optInt(row, "reposts_count"),
            reposted: repostedIds.contains(id),
            quotes: optInt(row, "quotes_count"),
            bookmarks: optInt(row, "bookmarks_count"),
            bookmarked: bookmarkedIds.contains(id),
            replies: buildPulseReplyTree(comments),
            parentPostId: optStr(row, "parent_post_id"),
            threadRootId: optStr(row, "thread_root_id"),
            threadPosition: optInt(row, "thread_position"),
            editedAt: optStr(row, "edited_at"),
            editCount: optInt(row, "edit_count"),
            topic: optStr(row, "topic"),
            avgDwellMs: optInt(row, "avg_dwell_ms"),
            watchCompletions: optInt(row, "watch_completions_count"),
            rewatches: optInt(row, "rewatches_count"),
            skips: optInt(row, "skips_count"),
            editedAt: optStr(row, "edited_at"),
            editCount: optInt(row, "edit_count")
        )
    }

    public static func assemblePulseThreads(_ rawPosts: [PulsePostItem]) -> [PulsePostItem] {
        guard !rawPosts.isEmpty else { return [] }
        var byId: [String: PulsePostItem] = [:]
        for post in rawPosts { byId[post.id] = post }

        var childrenByRoot: [String: [(pos: Int, idx: Int, item: PulsePostItem)]] = [:]
        var attachedChildIds = Set<String>()

        for (revIdx, post) in rawPosts.reversed().enumerated() {
            let rootKeyRaw = (post.threadRootId?.isEmpty == false ? post.threadRootId : nil)
                ?? (post.parentPostId?.isEmpty == false ? post.parentPostId : nil)
            guard let rootKey = rootKeyRaw, rootKey != post.id, let root = byId[rootKey] else { continue }
            guard root.handle.caseInsensitiveCompare(post.handle) == .orderedSame else { continue }
            childrenByRoot[rootKey, default: []].append((post.threadPosition, revIdx, post))
            attachedChildIds.insert(post.id)
        }

        var result: [PulsePostItem] = []
        for var post in rawPosts where !attachedChildIds.contains(post.id) {
            if let kids = childrenByRoot[post.id], !kids.isEmpty {
                let sorted = kids.sorted { a, b in
                    a.pos != b.pos ? a.pos < b.pos : a.idx < b.idx
                }.map { tuple -> PulsePostItem in
                    var copy = tuple.item
                    copy.threadChildren = []
                    return copy
                }
                post.threadChildren = sorted
            } else {
                post.threadChildren = []
            }
            result.append(post)
        }
        return result
    }

    private static func buildPulseReplyTree(_ rows: [[String: Any]]) -> [PulseReplyItem] {
        let myUid = KruzBackendClient.shared.currentUserId ?? ""
        let flat: [(parentId: String?, item: PulseReplyItem)] = rows.compactMap { row in
            guard let cid = optStr(row, "id") else { return nil }
            let cAnon = optBool(row, "anonymous_mask")
            let rawAuthorId = optStr(row, "author_id") ?? ""
            let author = row["author"] as? [String: Any]
            let handle = cAnon ? "anonymous" : (optStr(author, "handle") ?? "user")
            let name = cAnon ? "Anonymous" : (optStr(author, "display_name") ?? handle)
            let tier = cAnon ? SubscriptionTier.free : SubscriptionTier.parse(optStr(author, "account_tier"))
            let item = PulseReplyItem(
                id: cid,
                authorId: (!cAnon || (!myUid.isEmpty && rawAuthorId == myUid)) ? rawAuthorId : "",
                authorName: name,
                handle: handle,
                initials: cAnon ? "?" : initials(from: name),
                avatarUrl: cAnon ? nil : optStr(author, "avatar_url"),
                isSquareAvatar: !cAnon && tier.isOrg && (optStr(author, "avatar_shape") ?? "square").lowercased() == "square",
                accentHex: cAnon ? 0x2C2C32 : 0x2E323B,
                verified: !cAnon && tier.isVerified,
                isOrg: !cAnon && tier.isOrg,
                isGov: !cAnon && tier.isGov,
                affiliatedOrg: cAnon ? nil : optStr(author, "affiliated_org"),
                affiliatedOrgAvatarUrl: cAnon ? nil : optStr(author, "affiliated_org_avatar_url"),
                timeAgo: relativeTime(from: optStr(row, "created_at")),
                body: optStr(row, "body") ?? "",
                likes: optInt(row, "likes_count"),
                reposts: optInt(row, "reposts_count"),
                quotes: optInt(row, "quotes_count"),
                bookmarks: optInt(row, "bookmarks_count"),
                linkPreview: KruzLinkPreviewData.fromJSON(row["link_preview_json"] as? [String: Any]),
                anonymousMask: cAnon
            )
            return (optStr(row, "parent_comment_id"), item)
        }
        var byId: [String: PulseReplyItem] = [:]
        var childrenByParent: [String: [String]] = [:]
        var roots: [String] = []
        for entry in flat {
            byId[entry.item.id] = entry.item
        }
        for entry in flat {
            if let pid = entry.parentId?.trimmingCharacters(in: .whitespacesAndNewlines),
               !pid.isEmpty, pid != entry.item.id, byId[pid] != nil {
                childrenByParent[pid, default: []].append(entry.item.id)
            } else {
                roots.append(entry.item.id)
            }
        }
        var visited = Set<String>()
        func attach(_ id: String) -> PulseReplyItem? {
            guard !visited.contains(id), var copy = byId[id] else { return nil }
            visited.insert(id)
            copy.replies = (childrenByParent[id] ?? []).compactMap(attach)
            return copy
        }
        var result = roots.compactMap(attach)
        for entry in flat where !visited.contains(entry.item.id) {
            if let node = attach(entry.item.id) { result.append(node) }
        }
        return result
    }

    private static func buildSquadCommentTree(
        _ rows: [[String: Any]],
        postCampus: String,
        opId: String
    ) -> [SquadCommentItem] {
        let myUid = KruzBackendClient.shared.currentUserId ?? ""
        let flat: [(parentId: String?, item: SquadCommentItem)] = rows.compactMap { c in
            guard let cid = optStr(c, "id") else { return nil }
            let ca = c["author"] as? [String: Any]
            let cAnon = optBool(c, "anonymous_mask")
            let cHandle = cAnon ? "Anonymous" : (optStr(ca, "handle") ?? "user")
            let cTier = SubscriptionTier.parse(optStr(ca, "account_tier"))
            let cAuthorId = optStr(c, "author_id") ?? ""
            let safeAuthorId = (!cAnon || (!myUid.isEmpty && cAuthorId == myUid)) ? cAuthorId : ""
            let item = SquadCommentItem(
                id: cid,
                authorId: safeAuthorId,
                author: cHandle,
                campus: postCampus,
                timeAgo: relativeTime(from: optStr(c, "created_at")),
                body: optStr(c, "body") ?? "",
                mediaUrl: optStr(c, "media_url"),
                linkPreview: KruzLinkPreviewData.fromJSON(c["link_preview_json"] as? [String: Any]),
                score: optInt(c, "likes_count"),
                reposts: optInt(c, "reposts_count"),
                quotes: optInt(c, "quotes_count"),
                isOp: !opId.isEmpty && cAuthorId == opId,
                anonymousMask: cAnon,
                authorAvatarUrl: cAnon ? nil : optStr(ca, "avatar_url"),
                authorIsSquare: !cAnon && cTier.isOrg && (optStr(ca, "avatar_shape") ?? "square").lowercased() == "square",
                authorVerified: !cAnon && cTier.isVerified,
                authorIsOrg: !cAnon && cTier.isOrg,
                authorIsGov: !cAnon && cTier.isGov,
                affiliatedOrg: cAnon ? nil : optStr(ca, "affiliated_org"),
                affiliatedOrgAvatarUrl: cAnon ? nil : optStr(ca, "affiliated_org_avatar_url")
            )
            return (optStr(c, "parent_comment_id"), item)
        }
        var byId: [String: SquadCommentItem] = [:]
        var childrenByParent: [String: [String]] = [:]
        var roots: [String] = []
        for entry in flat { byId[entry.item.id] = entry.item }
        for entry in flat {
            if let pid = entry.parentId?.trimmingCharacters(in: .whitespacesAndNewlines),
               !pid.isEmpty, pid != entry.item.id, byId[pid] != nil {
                childrenByParent[pid, default: []].append(entry.item.id)
            } else {
                roots.append(entry.item.id)
            }
        }
        var visited = Set<String>()
        func attach(_ id: String) -> SquadCommentItem? {
            guard !visited.contains(id), var copy = byId[id] else { return nil }
            visited.insert(id)
            copy.children = (childrenByParent[id] ?? []).compactMap(attach)
            return copy
        }
        var result = roots.compactMap(attach)
        for entry in flat where !visited.contains(entry.item.id) {
            if let node = attach(entry.item.id) { result.append(node) }
        }
        return result
    }

    private static func buildReelCommentTree(
        _ rows: [[String: Any]],
        postAuthorId: String
    ) -> [ReelCommentItem] {
        let myUid = KruzBackendClient.shared.currentUserId ?? ""
        let flat: [(parentId: String?, item: ReelCommentItem)] = rows.compactMap { c in
            guard let cid = optStr(c, "id") else { return nil }
            let cAnon = optBool(c, "anonymous_mask")
            let ca = c["author"] as? [String: Any]
            let ch = cAnon ? "Anonymous" : (optStr(ca, "handle") ?? "user")
            let cTier = cAnon ? SubscriptionTier.free : SubscriptionTier.parse(optStr(ca, "account_tier"))
            let rawAuthorId = optStr(c, "author_id") ?? ""
            let cAuthorId = (!cAnon || (!myUid.isEmpty && rawAuthorId == myUid)) ? rawAuthorId : ""
            let item = ReelCommentItem(
                id: cid,
                authorId: cAuthorId,
                user: ch,
                initials: cAnon ? "?" : initials(from: ch),
                avatarUrl: cAnon ? nil : optStr(ca, "avatar_url"),
                isSquareAvatar: !cAnon && cTier.isOrg && (optStr(ca, "avatar_shape") ?? "square").lowercased() == "square",
                accentHex: cAnon ? 0x2C2C32 : 0x2E323B,
                text: optStr(c, "body") ?? "",
                mediaUrl: optStr(c, "media_url"),
                timeAgo: relativeTime(from: optStr(c, "created_at")),
                likes: optInt(c, "likes_count"),
                reposts: optInt(c, "reposts_count"),
                quotes: optInt(c, "quotes_count"),
                verified: !cAnon && cTier.isVerified,
                isOrg: !cAnon && cTier.isOrg,
                isGov: !cAnon && cTier.isGov,
                affiliatedOrg: cAnon ? nil : optStr(ca, "affiliated_org"),
                affiliatedOrgAvatarUrl: cAnon ? nil : optStr(ca, "affiliated_org_avatar_url"),
                isCreator: !cAnon && !postAuthorId.isEmpty && cAuthorId == postAuthorId,
                likedByCreator: optBool(c, "liked_by_creator"),
                anonymousMask: cAnon
            )
            return (optStr(c, "parent_comment_id"), item)
        }
        var byId: [String: ReelCommentItem] = [:]
        var parentById: [String: String] = [:]
        for entry in flat {
            byId[entry.item.id] = entry.item
            if let pid = entry.parentId?.trimmingCharacters(in: .whitespacesAndNewlines), !pid.isEmpty {
                parentById[entry.item.id] = pid
            }
        }
        func resolveRoot(_ id: String) -> String {
            var cur = id
            var seen = Set<String>()
            while !seen.contains(cur) {
                seen.insert(cur)
                guard let pid = parentById[cur], pid != cur, byId[pid] != nil else { return cur }
                cur = pid
            }
            return cur
        }
        var topIds: [String] = []
        var repliesByRoot: [String: [ReelCommentItem]] = [:]
        for entry in flat {
            let rootId = resolveRoot(entry.item.id)
            if rootId == entry.item.id {
                topIds.append(entry.item.id)
            } else {
                var r = entry.item
                r.replies = []
                repliesByRoot[rootId, default: []].append(r)
            }
        }
        return topIds.compactMap { id in
            guard var top = byId[id] else { return nil }
            top.replies = repliesByRoot[id] ?? []
            return top
        }
    }

    public static func parseSquadThread(
        _ row: [String: Any],
        comments: [[String: Any]],
        squadVotes: [String: Int],
        bookmarkedIds: Set<String>,
        repostedIds: Set<String>,
        joinedSlugs: Set<String>
    ) -> SquadThreadItem {
        let id = optStr(row, "id") ?? UUID().uuidString
        let author = row["author"] as? [String: Any]
        let anon = optBool(row, "anonymous_mask")
        let handle = anon ? "Anonymous" : (optStr(author, "handle") ?? "kruz_user")
        let tier = SubscriptionTier.parse(optStr(author, "account_tier"))
        let commSlug = optStr(row, "community_slug") ?? "k/general"
        let normComm = commSlug.hasPrefix("k/") ? commSlug : "k/\(commSlug)"
        let opId = optStr(row, "author_id") ?? ""

        let commentItems = buildSquadCommentTree(comments, postCampus: optStr(row, "campus") ?? "ALL", opId: opId)

        return SquadThreadItem(
            id: id,
            authorId: opId,
            community: normComm,
            communityMono: String(normComm.dropFirst(2).prefix(2)).uppercased(),
            communityBg: 0x1E293B,
            author: handle,
            authorAvatarUrl: anon ? nil : optStr(author, "avatar_url"),
            authorIsSquare: !anon && tier.isOrg && (optStr(author, "avatar_shape") ?? "square").lowercased() == "square",
            authorVerified: !anon && tier.isVerified,
            authorIsOrg: !anon && tier.isOrg,
            authorIsGov: !anon && tier.isGov,
            campus: optStr(row, "campus") ?? DesignTokens.defaultCampus,
            timeAgo: relativeTime(from: optStr(row, "created_at")),
            flair: optStr(row, "flair") ?? (anon ? "Anonymous" : ""),
            flairId: optStr(row, "flair_id"),
            flairColor: optStr(row, "flair_color"),
            flairTextColor: optStr(row, "flair_text_color"),
            anonymousMask: anon,
            affiliatedOrg: anon ? nil : optStr(author, "affiliated_org"),
            affiliatedOrgAvatarUrl: anon ? nil : optStr(author, "affiliated_org_avatar_url"),
            title: optStr(row, "title") ?? "",
            body: optStr(row, "body") ?? "",
            mediaItems: parseMediaArray(row),
            score: optInt(row, "upvotes_count"),
            downvotes: optInt(row, "downvotes_count"),
            userVote: squadVotes[id] ?? 0,
            joined: joinedSlugs.contains(normComm.lowercased()),
            bookmarked: bookmarkedIds.contains(id),
            reposts: optInt(row, "reposts_count"),
            reposted: repostedIds.contains(id),
            commentCount: max(comments.count, optInt(row, "replies_count")),
            comments: commentItems,
            crosspostSourceId: optStr(row, "crosspost_source_id"),
            crosspostOriginCommunity: optStr(row, "crosspost_origin_community"),
            crosspostOriginAuthor: optStr(row, "crosspost_origin_author"),
            views: optInt(row, "views_count"),
            avgDwellMs: optInt(row, "avg_dwell_ms"),
            skips: optInt(row, "skips_count"),
            editedAt: optStr(row, "edited_at"),
            editCount: optInt(row, "edit_count")
        )
    }

    public static func parseReel(
        _ row: [String: Any],
        comments: [[String: Any]],
        likedIds: Set<String>,
        bookmarkedIds: Set<String>
    ) -> ReelCardItem {
        let id = optStr(row, "id") ?? UUID().uuidString
        let author = row["author"] as? [String: Any]
        let handle = optStr(author, "handle") ?? "creator"
        let name = optStr(author, "display_name") ?? handle
        let tier = SubscriptionTier.parse(optStr(author, "account_tier"))
        let media = parseMediaArray(row)
        let firstVid = media.first(where: { $0.isVideo })?.url ?? optStr(row, "video_url") ?? optStr(row, "media_url")
        let thumb = media.first?.thumbnailUrl ?? optStr(row, "thumbnail_url") ?? media.first?.url

        let reelComments = buildReelCommentTree(comments, postAuthorId: optStr(row, "author_id") ?? "")

        return ReelCardItem(
            id: id,
            creatorId: optStr(row, "author_id") ?? "",
            creatorName: name,
            creatorHandle: handle,
            creatorInitials: initials(from: name),
            campus: optStr(row, "campus") ?? DesignTokens.defaultCampus,
            badge: optBool(row, "is_live_pk") ? "LIVE PK" : "Reel",
            caption: optStr(row, "body") ?? "",
            soundTitle: optStr(row, "sound_title") ?? "Original audio",
            backdropHex: 0x101218,
            creatorAvatarUrl: optStr(author, "avatar_url"),
            creatorVerified: tier.isVerified,
            creatorIsOrg: tier.isOrg,
            creatorIsGov: tier.isGov,
            creatorIsSquare: tier.isOrg && (optStr(author, "avatar_shape") ?? "square").lowercased() == "square",
            affiliatedOrg: optStr(author, "affiliated_org"),
            affiliatedOrgAvatarUrl: optStr(author, "affiliated_org_avatar_url"),
            posterUrl: thumb,
            thumbnailUrl: thumb,
            videoUrl: firstVid,
            isLivePk: optBool(row, "is_live_pk"),
            hostScore: optInt(row, "pk_host_score"),
            opponentCampus: optStr(row, "pk_opponent_campus") ?? "",
            opponentScore: optInt(row, "pk_opponent_score"),
            likes: optInt(row, "likes_count"),
            liked: likedIds.contains(id),
            bookmarked: bookmarkedIds.contains(id),
            shares: optInt(row, "reposts_count"),
            commentCount: max(comments.count, optInt(row, "replies_count")),
            timeAgo: relativeTime(from: optStr(row, "created_at")),
            comments: reelComments,
            views: optInt(row, "views_count"),
            avgDwellMs: optInt(row, "avg_dwell_ms"),
            watchCompletions: optInt(row, "watch_completions_count"),
            rewatches: optInt(row, "rewatches_count"),
            skips: optInt(row, "skips_count"),
            editedAt: optStr(row, "edited_at"),
            editCount: optInt(row, "edit_count")
        )
    }

    private static func parseMediaArray(_ row: [String: Any]) -> [PostMediaItem] {
        var out: [PostMediaItem] = []
        if let arr = (row["media_json"] as? [[String: Any]]) ?? (row["media_items"] as? [[String: Any]]) {
            for m in arr {
                let u = optStr(m, "url")
                let thumb = optStr(m, "thumbnail_url") ?? optStr(m, "thumbnailUrl")
                let isVid = optBool(m, "is_video") || optStr(m, "type") == "video"
                out.append(PostMediaItem(
                    url: u,
                    thumbnailUrl: thumb,
                    type: isVid ? "video" : "image",
                    durationLabel: optStr(m, "duration_label"),
                    altText: optStr(m, "alt_text") ?? ""
                ))
            }
        } else if let mediaUrl = optStr(row, "media_url") {
            let isVid = mediaUrl.lowercased().contains(".mp4") || mediaUrl.lowercased().contains(".mov") || mediaUrl.lowercased().contains(".webm")
            out.append(PostMediaItem(url: mediaUrl, thumbnailUrl: optStr(row, "thumbnail_url"), type: isVid ? "video" : "image"))
        }
        return out
    }

    // MARK: - Stories, Spaces, Communities

    public static func parseStories(
        _ rows: [[String: Any]],
        viewRows: [[String: Any]],
        myUserId: String,
        myProfile: KruzUserProfile?
    ) -> ([StoryUserGroup], StoryUserGroup?) {
        var viewedMap: [String: Bool] = [:]
        for v in viewRows {
            if let sid = optStr(v, "story_id") {
                viewedMap[sid] = optBool(v, "liked")
            }
        }

        var byUser: [String: (meta: [String: Any], slides: [StorySlideItem])] = [:]
        for r in rows {
            if resolveEffectiveAccountStatus(r) == "suspended" { continue }
            guard let sid = optStr(r, "id"), let uid = optStr(r, "author_id") ?? optStr(r, "user_id") else { continue }
            let slide = StorySlideItem(
                id: sid,
                type: optStr(r, "slide_type") ?? "photo",
                mediaUrl: optStr(r, "media_url"),
                mediaFit: optStr(r, "media_fit") ?? "fit",
                caption: optStr(r, "caption") ?? "",
                bgHexStart: parseHexUInt32(optStr(r, "bg_hex_start"), fallback: 0x141720),
                bgHexEnd: parseHexUInt32(optStr(r, "bg_hex_end"), fallback: 0x281816),
                musicTag: optStr(r, "music_tag"),
                campusSticker: optStr(r, "campus_sticker"),
                locationStyle: optInt(r, "location_style"),
                locationOffsetX: optDouble(r, "location_offset_x"),
                locationOffsetY: optDouble(r, "location_offset_y"),
                textOverlay: optStr(r, "text_overlay") ?? "",
                textStyle: optInt(r, "text_style"),
                timeAgo: relativeTime(from: optStr(r, "created_at")),
                durationMs: optInt(r, "duration_ms", fallback: 5500),
                liked: viewedMap[sid] ?? false,
                viewsCount: optInt(r, "views_count")
            )
            var entry = byUser[uid] ?? (r, [])
            entry.slides.append(slide)
            byUser[uid] = entry
        }

        var others: [StoryUserGroup] = []
        var mine: StoryUserGroup? = nil

        for (uid, pair) in byUser {
            let meta = pair.meta
            let name = optStr(meta, "author_name") ?? optStr(meta, "display_name") ?? "Kruz User"
            let handle = optStr(meta, "author_handle") ?? optStr(meta, "handle") ?? "kruz_user"
            let tier = SubscriptionTier.parse(optStr(meta, "author_tier") ?? optStr(meta, "account_tier"))
            let shape = (optStr(meta, "avatar_shape") ?? optStr(meta, "author_avatar_shape") ?? (tier.isOrg ? "square" : "circle")).lowercased()
            let seenAll = pair.slides.allSatisfy { viewedMap.keys.contains($0.id) }
            let group = StoryUserGroup(
                id: uid,
                authorName: name,
                handle: handle,
                campus: optStr(meta, "campus") ?? DesignTokens.defaultCampus,
                initials: initials(from: name),
                accentHex: 0x2E323B,
                avatarUrl: optStr(meta, "author_avatar_url") ?? optStr(meta, "avatar_url"),
                isSquareAvatar: tier.isOrg && shape == "square",
                verified: tier.isVerified,
                isGov: tier.isGov,
                affiliatedOrg: optStr(meta, "affiliated_org"),
                affiliatedOrgAvatarUrl: optStr(meta, "affiliated_org_avatar_url"),
                isCloseFriends: optBool(meta, "is_close_friends", fallback: optBool(meta, "close_friends")),
                isSelf: uid == myUserId,
                seen: seenAll,
                slides: pair.slides
            )
            if uid == myUserId {
                mine = group
            } else {
                others.append(group)
            }
        }

        if mine == nil, let mp = myProfile {
            mine = StoryUserGroup(
                id: mp.id,
                authorName: mp.displayName,
                handle: mp.handle,
                campus: mp.campus,
                initials: initials(from: mp.displayName),
                accentHex: 0x2E323B,
                avatarUrl: mp.avatarUrl,
                isSquareAvatar: mp.isSquareAvatar,
                verified: mp.tier.isVerified,
                isGov: mp.tier.isGov,
                affiliatedOrg: mp.affiliatedOrg,
                affiliatedOrgAvatarUrl: mp.affiliatedOrgAvatarUrl,
                isSelf: true,
                seen: true,
                slides: []
            )
        }
        return (others, mine)
    }

    public static func parseSpaceItem(_ sp: [String: Any], reminderIds: Set<String> = []) -> SpaceItem {
        let host = sp["host"] as? [String: Any]
        let hHandle = optStr(host, "handle") ?? ""
        let hName = optStr(host, "display_name") ?? (hHandle.isEmpty ? "Host" : hHandle)
        let tier = SubscriptionTier.parse(optStr(host, "account_tier"))
        let hAvatar = optStr(host, "avatar_url")
        let rawStatus = (optStr(sp, "status") ?? (optBool(sp, "is_live") ? "live" : (optStr(sp, "ended_at") != nil ? "ended" : "scheduled"))).lowercased()
        let sid = optStr(sp, "id") ?? UUID().uuidString
        let hInit = initials(from: hName)
        let hostIsSquare = tier.isOrg && (optStr(host, "avatar_shape") ?? "square").lowercased() == "square"
        return SpaceItem(
            id: sid,
            title: optStr(sp, "title") ?? "Kruz Space",
            campus: optStr(sp, "campus") ?? "ALL",
            topic: optStr(sp, "topic") ?? "General",
            listeners: optInt(sp, "listeners_count", fallback: rawStatus == "live" ? 1 : 0),
            avatarOneInitials: hInit,
            avatarOneColor: tier.isOrg ? 0x1F2430 : 0x2E323B,
            hostId: optStr(sp, "host_id") ?? (optStr(host, "id") ?? ""),
            hostName: hName,
            hostHandle: hHandle,
            hostAvatarUrl: hAvatar,
            hostIsSquare: hostIsSquare,
            hostVerified: tier.isVerified,
            hostIsGov: tier.isGov,
            hostAffiliatedOrg: optStr(host, "affiliated_org"),
            hostAffiliatedOrgAvatarUrl: optStr(host, "affiliated_org_avatar_url"),
            status: rawStatus,
            scheduledForIso: optStr(sp, "scheduled_for"),
            startedAtIso: optStr(sp, "started_at"),
            endedAtIso: optStr(sp, "ended_at"),
            recordSpace: optBool(sp, "record_space"),
            peakListeners: max(1, optInt(sp, "peak_listeners", fallback: 1)),
            remindersCount: optInt(sp, "reminders_count"),
            reminded: reminderIds.contains(sid),
            postId: optStr(sp, "post_id"),
            audioUrl: optStr(sp, "audio_url"),
            durationSec: sp["duration_sec"] as? Int,
            speakers: [
                SpaceSpeakerItem(
                    name: hName,
                    role: "Host",
                    initials: hInit,
                    colorHex: 0x2E323B,
                    avatarUrl: hAvatar,
                    isSquare: hostIsSquare,
                    speaking: rawStatus == "live"
                ),
            ]
        )
    }

    public static func parseCommunity(_ row: [String: Any], joinedSlugs: Set<String>, roles: [String: String], myId: String) -> CommunityItem {
        let slug = optStr(row, "slug") ?? "k/general"
        let norm = slug.hasPrefix("k/") ? slug : "k/\(slug)"
        let creatorId = optStr(row, "creator_id")
        let role = roles[norm.lowercased()]
        return CommunityItem(
            slug: norm,
            name: optStr(row, "name") ?? String(norm.dropFirst(2)),
            description: optStr(row, "description") ?? "",
            rules: (row["rules"] as? [String]) ?? [],
            campus: optStr(row, "campus") ?? "ALL",
            accentHex: parseHexUInt32(optStr(row, "accent_color"), fallback: 0xFF4F04),
            avatarUrl: optStr(row, "icon_url"),
            bannerUrl: optStr(row, "banner_url"),
            creatorId: creatorId,
            membersCount: optInt(row, "members_count"),
            joined: joinedSlugs.contains(norm.lowercased()),
            isAdmin: creatorId == myId || role == "owner" || role == "admin" || role == "moderator" || role == "mod",
            isPrivate: optBool(row, "is_private"),
            requirePostFlair: optBool(row, "require_post_flair")
        )
    }

    // MARK: - v80 Parsers (Flairs, Profile Replies, Post Analytics)

    public static func parseCommunityFlair(_ row: [String: Any]) -> CommunityFlairItem? {
        guard let id = optStr(row, "id"), let name = optStr(row, "name") else { return nil }
        return CommunityFlairItem(
            id: id,
            communitySlug: optStr(row, "community_slug") ?? "",
            name: name,
            bgColor: optStr(row, "bg_color") ?? "#FF4F04",
            textColor: optStr(row, "text_color") ?? "#FFFFFF",
            emoji: optStr(row, "emoji"),
            modOnly: optBool(row, "mod_only"),
            sortOrder: optInt(row, "sort_order")
        )
    }

    public static func parseProfileReplyAuthor(_ dict: [String: Any]?) -> ProfileReplyAuthor? {
        guard let dict else { return nil }
        let handle = optStr(dict, "handle") ?? "kruz_user"
        let tier = optStr(dict, "account_tier") ?? "free"
        return ProfileReplyAuthor(
            id: optStr(dict, "id"),
            handle: handle,
            displayName: optStr(dict, "display_name") ?? handle,
            avatarUrl: optStr(dict, "avatar_url"),
            avatarShape: optStr(dict, "avatar_shape") ?? (tier.lowercased().hasPrefix("org_") ? "square" : "circle"),
            accountTier: tier,
            affiliatedOrg: optStr(dict, "affiliated_org"),
            affiliatedOrgAvatarUrl: optStr(dict, "affiliated_org_avatar_url")
        )
    }

    public static func parseProfileReplyThread(_ row: [String: Any]) -> ProfileReplyThreadItem? {
        guard let replyId = optStr(row, "reply_id"),
              let postId = optStr(row, "post_id") else { return nil }
        let author = parseProfileReplyAuthor(row["author"] as? [String: Any])
            ?? ProfileReplyAuthor(handle: "kruz_user", displayName: "Kruz User")
        let pp = row["parent_post"] as? [String: Any]
        let mediaArr = pp?["media_json"] as? [[String: Any]]
        let firstMedia = mediaArr?.first
        let parentMediaUrl = optStr(firstMedia, "thumbnail_url") ?? optStr(firstMedia, "url")
        let pc = row["parent_comment"] as? [String: Any]
        return ProfileReplyThreadItem(
            replyId: replyId,
            postId: postId,
            parentCommentId: optStr(row, "parent_comment_id"),
            createdAt: optStr(row, "created_at") ?? "",
            body: optStr(row, "body") ?? "",
            mediaUrl: optStr(row, "media_url"),
            likesCount: optInt(row, "likes_count"),
            repostsCount: optInt(row, "reposts_count"),
            bookmarksCount: optInt(row, "bookmarks_count"),
            quotesCount: optInt(row, "quotes_count"),
            author: author,
            parentPostKind: optStr(pp, "kind") ?? "pulse",
            parentCommunitySlug: optStr(pp, "community_slug"),
            parentPostTitle: optStr(pp, "title"),
            parentPostBody: optStr(pp, "body") ?? "",
            parentMediaUrl: parentMediaUrl,
            parentCreatedAt: optStr(pp, "created_at") ?? "",
            parentDeleted: optBool(pp, "deleted"),
            parentAuthor: parseProfileReplyAuthor(pp?["author"] as? [String: Any]),
            parentCommentBody: optStr(pc, "body"),
            parentCommentAuthor: parseProfileReplyAuthor(pc?["author"] as? [String: Any]),
            parentCommentDeleted: optBool(pc, "deleted"),
            hiddenRepliesCount: optInt(row, "hidden_replies_count"),
            parentCommentReplyToHandle: optStr(row, "parent_comment_reply_to_handle"),
            hiddenReplyAuthors: ((row["hidden_reply_authors"] as? [[String: Any]]) ?? []).compactMap { parseProfileReplyAuthor($0) }
        )
    }

    public static func parsePostAnalytics(_ dict: [String: Any]) -> PostAnalyticsModel? {
        guard optBool(dict, "ok", fallback: true) else { return nil }
        guard let post = dict["post"] as? [String: Any],
              let postId = optStr(post, "id") else { return nil }
        let author = parseProfileReplyAuthor(post["author"] as? [String: Any])
            ?? ProfileReplyAuthor(handle: "kruz_user", displayName: "Kruz User")
        let rawSeries = (dict["series"] as? [[String: Any]]) ?? []
        let series = rawSeries.map { pt in
            PostAnalyticsPoint(
                label: optStr(pt, "label") ?? "",
                views: optInt(pt, "views"),
                impressions: optInt(pt, "impressions", fallback: optInt(pt, "views"))
            )
        }
        let imp = optInt(dict, "impressions", fallback: optInt(dict, "views"))
        let er: Double = {
            if let d = dict["engagement_rate"] as? Double { return d }
            if let n = dict["engagement_rate"] as? NSNumber { return n.doubleValue }
            return 0
        }()
        let dwell: Double = {
            if let d = dict["avg_dwell_sec"] as? Double { return d }
            if let n = dict["avg_dwell_sec"] as? NSNumber { return n.doubleValue }
            return 0
        }()
        return PostAnalyticsModel(
            postId: postId,
            kind: optStr(post, "kind") ?? "pulse",
            title: optStr(post, "title"),
            body: optStr(post, "body") ?? "",
            communitySlug: optStr(post, "community_slug"),
            flair: optStr(post, "flair"),
            flairColor: optStr(post, "flair_color"),
            flairTextColor: optStr(post, "flair_text_color"),
            createdAt: optStr(post, "created_at") ?? "",
            publishedAt: optStr(post, "published_at") ?? "",
            author: author,
            impressions: imp,
            views: optInt(dict, "views", fallback: imp),
            engagements: optInt(dict, "engagements"),
            engagementRate: er,
            likes: optInt(dict, "likes"),
            upvotes: optInt(dict, "upvotes"),
            downvotes: optInt(dict, "downvotes"),
            score: optInt(dict, "score"),
            replies: optInt(dict, "replies"),
            reposts: optInt(dict, "reposts"),
            quotes: optInt(dict, "quotes"),
            bookmarks: optInt(dict, "bookmarks"),
            detailExpands: optInt(dict, "detail_expands"),
            profileVisits: optInt(dict, "profile_visits"),
            linkClicks: optInt(dict, "link_clicks"),
            newFollowers: optInt(dict, "new_followers"),
            avgDwellSec: dwell,
            watchCompletions: optInt(dict, "watch_completions"),
            series: series,
            soundTitle: optStr(post, "sound_title"),
            campus: optStr(post, "campus"),
            anonymousMask: optBool(post, "anonymous_mask"),
            communityIconUrl: optStr(post, "community_icon_url"),
            mediaUrl: {
                if let mArr = post["media_json"] as? [[String: Any]], let first = mArr.first {
                    return optStr(first, "thumbnail_url") ?? optStr(first, "url")
                }
                return nil
            }()
        )
    }

    // MARK: - Chats Hydration & Parsing

    private static func parseIsoMillis(_ raw: String?) -> Int64 {
        guard let raw, !raw.isEmpty else { return 0 }
        let f1 = ISO8601DateFormatter()
        f1.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = f1.date(from: raw) { return Int64(d.timeIntervalSince1970 * 1000.0) }
        let f2 = ISO8601DateFormatter()
        f2.formatOptions = [.withInternetDateTime]
        if let d = f2.date(from: raw) { return Int64(d.timeIntervalSince1970 * 1000.0) }
        return 0
    }

    public static func hydrateChats(uid: String) async -> [ChatThreadItem] {
        let client = KruzBackendClient.shared
        _ = await client.ensureTheSquareMembership()
        let memberships = await client.fetchTable("conversation_members", query: "select=conversation_id,unread_count,role,pinned,pinned_at,muted,snoozed_until,muted_until,notify_member_joins&user_id=eq.\(uid)")
        let convIds = memberships.compactMap { optStr($0, "conversation_id") }
        guard !convIds.isEmpty else { return [] }
        let inList = convIds.joined(separator: ",")
        async let convsReq = client.fetchTable("conversations", query: "select=id,kind,title,description,rules,avatar_url,banner_url,accent_color,invite_code,is_public,is_global_square,slow_mode_seconds,is_read_only,members_count,created_by,last_message_at,updated_at,created_at&id=in.(\(inList))")
        async let membersReq = client.fetchTable("conversation_members", query: "select=conversation_id,user_id,role&conversation_id=in.(\(inList))")
        async let msgsReq = client.fetchTable("messages", query: "select=id,conversation_id,sender_id,body,media_url,media_type,is_voice_note,voice_duration,attachment,story_reply,reply_to_id,edited_at,unsent_at,status,created_at&conversation_id=in.(\(inList))&order=created_at.desc&limit=500")
        async let pinsReq = client.fetchTable("pinned_messages", query: "select=conversation_id,message_id&conversation_id=in.(\(inList))&order=pinned_at.desc")

        let (convs, allMembers, msgs, pins) = await (convsReq, membersReq, msgsReq, pinsReq)

        var peerIds = Set<String>()
        var peerByConv: [String: String] = [:]
        for m in allMembers {
            guard let cid = optStr(m, "conversation_id"), let muid = optStr(m, "user_id") else { continue }
            if muid != uid {
                if peerByConv[cid] == nil { peerByConv[cid] = muid }
                peerIds.insert(muid)
            }
        }
        for m in msgs {
            if let sid = optStr(m, "sender_id") { peerIds.insert(sid) }
        }
        var profileById: [String: [String: Any]] = [:]
        if !peerIds.isEmpty {
            let pIn = Array(peerIds).prefix(60).joined(separator: ",")
            let pArr = await client.fetchTable("profiles", query: "select=id,handle,display_name,avatar_url,avatar_shape,account_tier,affiliated_org,affiliated_org_avatar_url,is_online&id=in.(\(pIn))")
            for p in pArr {
                if let pid = optStr(p, "id") { profileById[pid] = p }
            }
        }

        let memByConv = Dictionary(grouping: memberships, by: { optStr($0, "conversation_id") ?? "" }).compactMapValues { $0.first }
        let msgsByConv = Dictionary(grouping: msgs, by: { optStr($0, "conversation_id") ?? "" }).mapValues { Array($0.reversed()) }
        var pinsByConv: [String: [String]] = [:]
        for p in pins {
            if let cid = optStr(p, "conversation_id"), let mid = optStr(p, "message_id") {
                pinsByConv[cid, default: []].append(mid)
            }
        }

        return convs.compactMap { c in
            guard let cid = optStr(c, "id") else { return nil }
            let kind = (optStr(c, "kind") ?? "dm").lowercased()
            let mem = memByConv[cid]
            let peer = peerByConv[cid].flatMap { profileById[$0] }
            let peerTier = SubscriptionTier.parse(optStr(peer, "account_tier"))
            let name = kind == "group" ? (optStr(c, "title") ?? "Group Chat") : (optStr(peer, "display_name") ?? optStr(peer, "handle") ?? "Direct Message")
            let rawMsgs = msgsByConv[cid] ?? []
            let msgById = Dictionary(uniqueKeysWithValues: rawMsgs.compactMap { m -> (String, [String: Any])? in
                guard let mid = optStr(m, "id") else { return nil }
                return (mid, m)
            })
            let parsedMsgs: [ChatMessageItem] = rawMsgs.compactMap { m in
                parseChatMessage(m, myUid: uid, profiles: profileById, msgById: msgById)
            }
            let lastBody: String = {
                guard let lm = parsedMsgs.last else {
                    return kind == "group" ? "Group conversation" : "Say hello"
                }
                if lm.unsent { return "Message unsent" }
                if lm.mediaType == "sticker" || lm.attachment?.kind == "sticker" { return "Sticker" }
                if lm.mediaType == "gif" { return "GIF" }
                let trimmed = lm.text.trimmingCharacters(in: .whitespacesAndNewlines)
                if trimmed.hasPrefix("[KRUZ_GAME:") && trimmed.hasSuffix("]") {
                    let parts = trimmed.dropFirst().dropLast().split(separator: ":")
                    if parts.count >= 3 {
                        switch parts[2].lowercased() {
                        case "chess": return "Challenged you to a 3D Chess match"
                        case "checkers": return "Challenged you to Checkers"
                        case "connect4": return "Challenged you to Connect 4"
                        case "tictactoe": return "Challenged you to Tic-Tac-Toe"
                        default: return "Sent a Campus Game challenge"
                        }
                    }
                }
                return lm.text.isEmpty ? (kind == "group" ? "Group conversation" : "Say hello") : lm.text
            }()
            return ChatThreadItem(
                id: cid,
                type: kind,
                name: name,
                subtitle: lastBody,
                initials: initials(from: name),
                avatarUrl: kind == "group" ? optStr(c, "avatar_url") : optStr(peer, "avatar_url"),
                bannerUrl: optStr(c, "banner_url"),
                peerUserId: kind == "dm" ? peerByConv[cid] : nil,
                peerHandle: kind == "dm" ? optStr(peer, "handle") : nil,
                affiliatedOrg: optStr(peer, "affiliated_org"),
                affiliatedOrgAvatarUrl: optStr(peer, "affiliated_org_avatar_url"),
                description: optStr(c, "description") ?? "",
                rules: (c["rules"] as? [String]) ?? [],
                inviteCode: optStr(c, "invite_code"),
                isPublic: optBool(c, "is_public", fallback: true),
                isAdmin: optStr(c, "created_by") == uid || ["owner", "admin"].contains((optStr(mem, "role") ?? "").lowercased()),
                creatorId: optStr(c, "created_by"),
                accentHex: parseHexUInt32(optStr(c, "accent_color"), fallback: 0x2E323B),
                lastTime: parsedMsgs.last?.time ?? "now",
                verified: kind == "dm" && peerTier.isVerified,
                isOrg: kind == "dm" && peerTier.isOrg,
                isGov: kind == "dm" && peerTier.isGov,
                online: kind == "dm" && optBool(peer, "is_online"),
                isSquareAvatar: kind == "group" || (peerTier.isOrg && (optStr(peer, "avatar_shape") ?? "square").lowercased() == "square"),
                encrypted: true,
                unread: optInt(mem, "unread_count"),
                memberCount: optInt(c, "members_count"),
                pinned: optBool(mem, "pinned"),
                lastActivityAtMs: parseIsoMillis(optStr(c, "last_message_at") ?? optStr(c, "updated_at") ?? optStr(c, "created_at")),
                pinnedAtMs: parseIsoMillis(optStr(mem, "pinned_at")),
                muted: optBool(mem, "muted"),
                pinnedMessageIds: pinsByConv[cid] ?? [],
                isGlobalSquare: optBool(c, "is_global_square"),
                slowModeSeconds: optInt(c, "slow_mode_seconds"),
                isReadOnly: optBool(c, "is_read_only"),
                myRole: (optStr(mem, "role") ?? "member").lowercased(),
                mutedUntilIso: optStr(mem, "muted_until"),
                notifyMemberJoins: optBool(mem, "notify_member_joins", fallback: true),
                messages: parsedMsgs
            )
        }
    }

    public static func parseChatMessage(
        _ m: [String: Any],
        myUid: String,
        profiles: [String: [String: Any]],
        msgById: [String: [String: Any]] = [:]
    ) -> ChatMessageItem? {
        guard let mid = optStr(m, "id") else { return nil }
        let sid = optStr(m, "sender_id") ?? ""
        let isMe = sid == myUid
        let sp = profiles[sid]
        let sTier = SubscriptionTier.parse(optStr(sp, "account_tier"))
        let sName = optStr(sp, "display_name") ?? optStr(sp, "handle") ?? (isMe ? "You" : "Member")
        let mediaType = optStr(m, "media_type")
        let body = optStr(m, "body") ?? ""

        var replyRef: ReplyRef? = nil
        if let rid = optStr(m, "reply_to_id"), let rm = msgById[rid] {
            let rSenderId = optStr(rm, "sender_id") ?? ""
            let rp = profiles[rSenderId]
            let rTier = SubscriptionTier.parse(optStr(rp, "account_tier"))
            replyRef = ReplyRef(
                author: rSenderId == myUid ? "You" : (optStr(rp, "display_name") ?? "Member"),
                text: optStr(rm, "body") ?? "",
                messageId: rid,
                authorVerified: rTier.isVerified,
                authorIsOrg: rTier.isOrg,
                authorIsGov: rTier.isGov,
                authorAffiliatedOrg: optStr(rp, "affiliated_org"),
                authorAffiliatedOrgAvatarUrl: optStr(rp, "affiliated_org_avatar_url")
            )
        }

        var storyReply: StoryReplyAttachment? = nil
        if let sr = m["story_reply"] as? [String: Any] {
            storyReply = StoryReplyAttachment(
                storyId: optStr(sr, "story_id") ?? "",
                authorName: optStr(sr, "author_name") ?? "",
                authorHandle: optStr(sr, "author_handle") ?? "",
                slideType: optStr(sr, "slide_type") ?? "photo",
                mediaUrl: optStr(sr, "media_url"),
                caption: optStr(sr, "caption") ?? "",
                textOverlay: optStr(sr, "text_overlay") ?? "",
                bgHexStart: optStr(sr, "bg_hex_start") ?? "#141720",
                bgHexEnd: optStr(sr, "bg_hex_end") ?? "#281816"
            )
        }

        var att: ChatAttachment? = nil
        if let a = m["attachment"] as? [String: Any], let ak = optStr(a, "kind") {
            att = ChatAttachment(
                kind: ak,
                thumbnailUrl: optStr(a, "thumbnail_url"),
                durationLabel: optStr(a, "duration_label"),
                label: optStr(a, "label"),
                address: optStr(a, "address"),
                lat: a["lat"] as? Double,
                lng: a["lng"] as? Double,
                postId: optStr(a, "post_id"),
                postKind: optStr(a, "post_kind"),
                authorName: optStr(a, "author_name"),
                authorHandle: optStr(a, "author_handle"),
                authorAvatarUrl: optStr(a, "author_avatar_url"),
                authorIsSquare: optBool(a, "author_is_square"),
                authorVerified: optBool(a, "author_verified"),
                authorIsGov: optBool(a, "author_is_gov"),
                authorAffiliatedOrg: optStr(a, "author_affiliated_org"),
                authorAffiliatedOrgAvatarUrl: optStr(a, "author_affiliated_org_avatar_url"),
                body: optStr(a, "body"),
                mediaUrl: optStr(a, "media_url"),
                isVideo: optBool(a, "is_video"),
                amountKobo: optInt64(a, "amount_kobo"),
                reference: optStr(a, "reference"),
                note: optStr(a, "note"),
                senderHandle: optStr(a, "sender_handle"),
                recipientHandle: optStr(a, "recipient_handle")
            )
        }

        return ChatMessageItem(
            id: mid,
            sender: isMe ? "me" : sName,
            senderId: sid,
            senderName: sName,
            senderAvatarUrl: optStr(sp, "avatar_url"),
            senderIsSquare: sTier.isOrg && (optStr(sp, "avatar_shape") ?? "square").lowercased() == "square",
            senderVerified: sTier.isVerified,
            senderIsOrg: sTier.isOrg,
            senderIsGov: sTier.isGov,
            senderAffiliatedOrg: optStr(sp, "affiliated_org"),
            senderAffiliatedOrgAvatarUrl: optStr(sp, "affiliated_org_avatar_url"),
            text: body,
            time: relativeTime(from: optStr(m, "created_at")),
            isMe: isMe,
            isSystem: mediaType == "system",
            isVoiceNote: optBool(m, "is_voice_note") || ["audio", "voice"].contains((mediaType ?? "").lowercased()),
            voiceDuration: optStr(m, "voice_duration"),
            mediaUrl: optStr(m, "media_url"),
            mediaType: mediaType,
            linkPreview: mediaType == "system" || optStr(m, "unsent_at") != nil ? nil : KruzLinkPreviewData.fromJSON(m["link_preview_json"] as? [String: Any]),
            attachment: att,
            replyTo: replyRef,
            storyReply: storyReply,
            edited: optStr(m, "edited_at") != nil,
            unsent: optStr(m, "unsent_at") != nil,
            status: optStr(m, "status") ?? "sent",
            createdAtIso: optStr(m, "created_at") ?? ""
        )
    }

    // MARK: - Calls, Mutuals, Wallet, Monetization & Market

    public static func parseCalls(_ rows: [[String: Any]]) -> [KruzCallItem] {
        rows.compactMap { o in
            guard let id = optStr(o, "id") else { return nil }
            let pArr = (o["participants"] as? [[String: Any]]) ?? []
            let participants = pArr.compactMap { po -> KruzCallParticipantItem? in
                guard let pid = optStr(po, "user_id") else { return nil }
                let pTier = SubscriptionTier.parse(optStr(po, "account_tier"))
                let pShape = (optStr(po, "avatar_shape") ?? (pTier.isOrg ? "square" : "circle")).lowercased()
                return KruzCallParticipantItem(
                    id: pid,
                    displayName: optStr(po, "display_name") ?? optStr(po, "handle") ?? "User",
                    handle: optStr(po, "handle") ?? "user",
                    avatarUrl: optStr(po, "avatar_url"),
                    role: optStr(po, "role") ?? "participant",
                    status: optStr(po, "status") ?? "invited",
                    isSquareAvatar: pTier.isOrg && pShape == "square"
                )
            }
            return KruzCallItem(
                id: id,
                hostId: optStr(o, "host_id") ?? "",
                callType: optStr(o, "call_type") ?? "voice",
                mode: optStr(o, "mode") ?? "direct",
                title: optStr(o, "title") ?? "Kruz Call",
                status: optStr(o, "status") ?? "ended",
                inviteCode: optStr(o, "invite_code") ?? "",
                scheduledFor: optStr(o, "scheduled_for"),
                myStatus: optStr(o, "my_status") ?? "invited",
                participants: participants,
                groupName: optStr(o, "group_name"),
                groupAvatarUrl: optStr(o, "group_avatar_url"),
                conversationId: optStr(o, "conversation_id")
            )
        }
    }

    public static func parseMutualFriends(_ rows: [[String: Any]]) -> [MutualFriendEntry] {
        rows.compactMap { o in
            guard let id = optStr(o, "id") else { return nil }
            let tier = SubscriptionTier.parse(optStr(o, "account_tier"))
            let shape = (optStr(o, "avatar_shape") ?? (tier.isOrg ? "square" : "circle")).lowercased()
            return MutualFriendEntry(
                id: id,
                displayName: optStr(o, "display_name") ?? optStr(o, "handle") ?? "Friend",
                handle: optStr(o, "handle") ?? "friend",
                avatarUrl: optStr(o, "avatar_url"),
                campus: optStr(o, "campus") ?? "ALL",
                isSquareAvatar: tier.isOrg && shape == "square"
            )
        }
    }

    public static func parseWalletTx(_ row: [String: Any]) -> WalletTransactionItem {
        WalletTransactionItem(
            id: optStr(row, "id") ?? UUID().uuidString,
            title: optStr(row, "title") ?? "KZ Activity",
            subtitle: optStr(row, "subtitle") ?? "",
            amountKz: optDouble(row, "amount_kz"),
            category: optStr(row, "category") ?? "claims",
            timeAgo: relativeTime(from: optStr(row, "created_at")),
            pending: (optStr(row, "status") ?? "") == "pending"
        )
    }

    public static func parseMonetizationStatus(_ obj: [String: Any]) -> MonetizationStatusModel {
        let bal = obj["balances"] as? [String: Any]
        let enr = obj["enrollment"] as? [String: Any]
        let cfg = obj["config"] as? [String: Any]

        func parseGates(_ arr: [[String: Any]]?) -> [MonetizationGateItem] {
            (arr ?? []).map { g in
                MonetizationGateItem(
                    key: optStr(g, "key") ?? UUID().uuidString,
                    label: optStr(g, "label") ?? "",
                    current: optInt64(g, "current"),
                    target: max(1, optInt64(g, "target", fallback: 1)),
                    met: optBool(g, "met")
                )
            }
        }

        let accounts: [PayoutAccountItem] = ((obj["accounts"] as? [[String: Any]]) ?? []).compactMap { a in
            guard let id = optStr(a, "id") else { return nil }
            return PayoutAccountItem(
                id: id,
                bankCode: optStr(a, "bank_code") ?? "",
                bankName: optStr(a, "bank_name") ?? "",
                accountNumber: optStr(a, "account_number") ?? "",
                accountName: optStr(a, "account_name") ?? "",
                isDefault: optBool(a, "is_default")
            )
        }

        let ledger: [CashLedgerEntryItem] = ((obj["ledger"] as? [[String: Any]]) ?? []).compactMap { l in
            guard let id = optStr(l, "id") else { return nil }
            let meta = l["metadata"] as? [String: Any]
            let srcRef = optStr(l, "source_ref") ?? ""
            let parsedRef = optStr(meta, "reference") ?? (srcRef.contains(":") ? String(srcRef.split(separator: ":").last ?? "") : srcRef)
            return CashLedgerEntryItem(
                id: id,
                entryType: optStr(l, "entry_type") ?? "",
                amountKobo: optInt64(l, "amount_kobo"),
                status: optStr(l, "status") ?? "available",
                title: optStr(l, "title") ?? "Entry",
                subtitle: optStr(l, "subtitle") ?? "",
                sourceRef: srcRef,
                createdAt: optStr(l, "created_at") ?? "",
                availableAt: optStr(l, "available_at") ?? "",
                reference: parsedRef,
                note: optStr(meta, "note") ?? ""
            )
        }

        var virtualAcc: VirtualAccountModel? = nil
        if let va = obj["virtual_account"] as? [String: Any], let num = optStr(va, "account_number") {
            virtualAcc = VirtualAccountModel(
                bankName: optStr(va, "bank_name") ?? "",
                accountNumber: num,
                accountName: optStr(va, "account_name") ?? ""
            )
        }

        var subPlan: CreatorSubPlanModel? = nil
        if let sp = obj["subscription_plan"] as? [String: Any] {
            let perks = (sp["perks"] as? [String])?.filter { !$0.isEmpty } ?? ["Subscriber-only posts", "Supporter badge on replies", "Priority DM attention"]
            subPlan = CreatorSubPlanModel(
                enabled: optBool(sp, "enabled"),
                title: optStr(sp, "title") ?? "Supporter Tier",
                description: optStr(sp, "description") ?? "",
                monthlyPriceKobo: optInt64(sp, "monthly_price_kobo", fallback: 150_000),
                perks: perks,
                subscribersCount: optInt(sp, "subscribers_count")
            )
        }

        let payouts: [PayoutRequestModel] = ((obj["payout_requests"] as? [[String: Any]]) ?? []).compactMap { r in
            guard let id = optStr(r, "id") else { return nil }
            return PayoutRequestModel(
                id: id,
                reference: optStr(r, "reference") ?? "",
                amountKobo: optInt64(r, "amount_kobo"),
                transferFeeKobo: optInt64(r, "transfer_fee_kobo"),
                stampDutyKobo: optInt64(r, "stamp_duty_kobo"),
                netKobo: optInt64(r, "net_kobo"),
                status: optStr(r, "status") ?? "pending_review",
                failureReason: optStr(r, "failure_reason") ?? "",
                createdAt: optStr(r, "created_at") ?? ""
            )
        }

        return MonetizationStatusModel(
            hasPin: optBool(obj, "has_pin"),
            virtualAccount: virtualAcc,
            subscriptionPlan: subPlan,
            availableKobo: optInt64(bal, "available_kobo"),
            pendingKobo: optInt64(bal, "pending_kobo"),
            lifetimeEarnedKobo: optInt64(bal, "lifetime_earned_kobo"),
            estimatedCycleKobo: optInt64(bal, "estimated_cycle_kobo"),
            currentCycleQualityScore: optInt64(bal, "current_cycle_quality_score"),
            currentCycleQualifiedViews: optInt(bal, "current_cycle_qualified_views"),
            tierMultiplierBps: optInt(bal, "tier_multiplier_bps", fallback: 10000),
            tipsEnabled: optBool(enr, "tips_enabled"),
            rewardsEnabled: optBool(enr, "rewards_enabled"),
            tier1Eligible: optBool(enr, "tier1_eligible", fallback: optBool(obj, "tier1_eligible")),
            tier2Eligible: optBool(enr, "tier2_eligible", fallback: optBool(obj, "tier2_eligible")),
            minWithdrawalKobo: optInt64(cfg, "min_withdrawal_kobo", fallback: 200_000),
            tier1Gates: parseGates(obj["tier1_gates"] as? [[String: Any]]),
            tier2Gates: parseGates(obj["tier2_gates"] as? [[String: Any]]),
            accounts: accounts,
            payoutRequests: payouts,
            ledger: ledger
        )
    }

    public static func parseBookmarkedComment(_ c: [String: Any]) -> BookmarkedCommentItem {
        let tier = SubscriptionTier.parse(optStr(c, "account_tier"))
        return BookmarkedCommentItem(
            id: optStr(c, "id") ?? UUID().uuidString,
            postId: optStr(c, "post_id") ?? "",
            postKind: optStr(c, "post_kind") ?? "pulse",
            postBody: optStr(c, "post_body") ?? "",
            postAuthorHandle: optStr(c, "post_author_handle") ?? "",
            authorName: optStr(c, "author_name") ?? optStr(c, "handle") ?? "User",
            handle: optStr(c, "handle") ?? "user",
            avatarUrl: optStr(c, "avatar_url"),
            isSquareAvatar: tier.isOrg && (optStr(c, "avatar_shape") ?? "square").lowercased() == "square",
            verified: tier.isVerified,
            isOrg: tier.isOrg,
            isGov: tier.isGov,
            affiliatedOrg: optStr(c, "affiliated_org"),
            affiliatedOrgAvatarUrl: optStr(c, "affiliated_org_avatar_url"),
            body: optStr(c, "body") ?? "",
            likes: optInt(c, "likes_count"),
            reposts: optInt(c, "reposts_count"),
            quotes: optInt(c, "quotes_count"),
            viewerLiked: optBool(c, "viewer_liked"),
            viewerReposted: optBool(c, "viewer_reposted"),
            timeAgo: relativeTime(from: optStr(c, "created_at"))
        )
    }

    public static func parseRepostedComment(_ o: [String: Any]) -> RepostedCommentItem? {
        guard let cid = optStr(o, "id"), let pid = optStr(o, "post_id") else { return nil }
        let tier = SubscriptionTier.parse(optStr(o, "account_tier"))
        let isAnon = optBool(o, "anonymous_mask")
        let rHandle = optStr(o, "reposter_handle") ?? ""
        let repAt = optStr(o, "reposted_at") ?? ""
        let handle = isAnon ? "anonymous" : (optStr(o, "handle") ?? "")
        let name = isAnon ? "Anonymous" : (optStr(o, "display_name") ?? handle)
        return RepostedCommentItem(
            id: cid,
            repostKey: "\(rHandle):\(cid):\(repAt)",
            reposterHandle: rHandle,
            reposterName: optStr(o, "reposter_name") ?? rHandle,
            repostedAt: repAt,
            parentPostId: pid,
            parentPostKind: optStr(o, "post_kind") ?? "pulse",
            parentCommunitySlug: optStr(o, "community_slug"),
            parentPostSnippet: optStr(o, "post_body") ?? "",
            parentPostAuthorHandle: optStr(o, "post_author_handle") ?? "",
            authorName: name.isEmpty ? "Member" : name,
            handle: handle,
            avatarUrl: isAnon ? nil : optStr(o, "avatar_url"),
            isSquareAvatar: !isAnon && tier.isOrg && (optStr(o, "avatar_shape") ?? "square").lowercased() == "square",
            verified: !isAnon && tier.isVerified,
            isOrg: !isAnon && tier.isOrg,
            isGov: !isAnon && tier.isGov,
            affiliatedOrg: isAnon ? nil : optStr(o, "affiliated_org"),
            affiliatedOrgAvatarUrl: isAnon ? nil : optStr(o, "affiliated_org_avatar_url"),
            body: optStr(o, "body") ?? "",
            mediaUrl: optStr(o, "media_url"),
            timeAgo: relativeTime(from: optStr(o, "created_at")),
            likes: optInt(o, "likes_count"),
            reposts: optInt(o, "reposts_count"),
            quotes: optInt(o, "quotes_count"),
            liked: optBool(o, "viewer_liked"),
            reposted: optBool(o, "viewer_reposted"),
            bookmarked: optBool(o, "viewer_bookmarked")
        )
    }

    public static func parsePostDraft(_ row: [String: Any]) -> PostDraftItem? {
        guard let id = optStr(row, "id") else { return nil }
        var threadItems: [DraftThreadItem] = []
        if let rawItems = row["thread_items_json"] as? [[String: Any]] {
            threadItems = rawItems.map { item in
                let mediaArr = ((item["media_items"] as? [[String: Any]]) ?? []).compactMap { m -> DraftMediaRef? in
                    guard let u = optStr(m, "url") else { return nil }
                    return DraftMediaRef(
                        url: u,
                        type: optStr(m, "type") ?? "image",
                        altText: optStr(m, "alt_text") ?? "",
                        thumbnailUrl: optStr(m, "thumbnail_url")
                    )
                }
                return DraftThreadItem(
                    id: optStr(item, "id") ?? UUID().uuidString,
                    text: optStr(item, "text") ?? "",
                    mediaItems: mediaArr
                )
            }
        }
        let mediaRefs: [DraftMediaRef] = ((row["media_json"] as? [[String: Any]]) ?? []).compactMap { m in
            guard let u = optStr(m, "url") else { return nil }
            return DraftMediaRef(
                url: u,
                type: optStr(m, "type") ?? "image",
                altText: optStr(m, "alt_text") ?? "",
                thumbnailUrl: optStr(m, "thumbnail_url")
            )
        }
        var pollOpts: [String] = []
        var pollDays = 1
        if let pj = row["poll_json"] as? [String: Any] {
            pollOpts = (pj["options"] as? [String]) ?? []
            pollDays = optInt(pj, "days", fallback: 1)
        }
        return PostDraftItem(
            id: id,
            userId: optStr(row, "user_id") ?? "",
            kind: (optStr(row, "kind") ?? "pulse").lowercased(),
            threadItems: threadItems,
            title: optStr(row, "title"),
            communitySlug: optStr(row, "community_slug"),
            flair: optStr(row, "flair"),
            flairId: optStr(row, "flair_id"),
            anonymousMask: optBool(row, "anonymous_mask"),
            pollOptions: pollOpts,
            pollDays: pollDays,
            replyPolicy: optStr(row, "reply_policy") ?? "everyone",
            locationTag: optStr(row, "location_tag"),
            quotedPostId: optStr(row, "quoted_post_id"),
            quotedCommentId: optStr(row, "quoted_comment_id"),
            subscriberOnly: optBool(row, "subscriber_only"),
            soundTitle: optStr(row, "sound_title"),
            durationSec: optInt(row, "duration_sec"),
            isLivePk: optBool(row, "is_live_pk"),
            mediaItems: mediaRefs,
            linkPreview: KruzLinkPreviewData.fromJSON(row["link_preview_json"] as? [String: Any]),
            scheduledForIso: optStr(row, "scheduled_for"),
            reminderAtIso: optStr(row, "reminder_at"),
            lastRemindedAtIso: optStr(row, "last_reminded_at"),
            reminderCount: optInt(row, "reminder_count"),
            createdAtIso: optStr(row, "created_at") ?? "",
            updatedAtIso: optStr(row, "updated_at") ?? ""
        )
    }

    public static func parseScheduledPost(_ row: [String: Any]) -> ScheduledPostItem? {
        guard let id = optStr(row, "id") else { return nil }
        var pollOpts: [String] = []
        if let pj = row["poll_json"] as? [String: Any] {
            if let objArr = pj["options"] as? [[String: Any]] {
                pollOpts = objArr.compactMap { optStr($0, "label") }
            } else if let strArr = pj["options"] as? [String] {
                pollOpts = strArr
            }
        } else if let arr = row["poll_options"] as? [[String: Any]] {
            pollOpts = arr.compactMap { optStr($0, "label") }
        }
        return ScheduledPostItem(
            id: id,
            kind: (optStr(row, "kind") ?? "pulse").lowercased(),
            title: optStr(row, "title"),
            body: optStr(row, "body") ?? "",
            campus: optStr(row, "campus") ?? DesignTokens.defaultCampus,
            communitySlug: optStr(row, "community_slug"),
            flair: optStr(row, "flair"),
            flairId: optStr(row, "flair_id"),
            anonymousMask: optBool(row, "anonymous_mask"),
            replyPolicy: optStr(row, "reply_policy") ?? "everyone",
            subscriberOnly: optBool(row, "subscriber_only"),
            mediaItems: parseMediaArray(row),
            linkPreview: KruzLinkPreviewData.fromJSON(row["link_preview_json"] as? [String: Any]),
            pollOptions: pollOpts,
            pollDays: 1,
            soundTitle: optStr(row, "sound_title"),
            scheduledForIso: optStr(row, "scheduled_for") ?? "",
            createdAtIso: optStr(row, "created_at") ?? "",
            threadItemsCount: 1
        )
    }

    public static func buildMarketAssets(from posts: [[String: Any]], positions: [String: (shares: Double, avg: Double)]) -> [PostMarketAssetItem] {
        posts.compactMap { row in
            guard let id = optStr(row, "id") else { return nil }
            let rawKind = (optStr(row, "kind") ?? "pulse").lowercased()
            let parsedKind = (rawKind == "squad" || rawKind == "reel") ? rawKind : "pulse"
            let author = row["author"] as? [String: Any]
            let handle = optStr(author, "handle") ?? "creator"
            let name = optStr(author, "display_name") ?? handle
            let tier = SubscriptionTier.parse(optStr(author, "account_tier"))
            let ticker = (optStr(row, "cashtag") ?? "\(handle.prefix(6).uppercased())").replacingOccurrences(of: "$", with: "")
            let pos = positions[id]
            let media = parseMediaArray(row)
            let titleText = optStr(row, "title") ?? ""
            let bodyText = optStr(row, "body") ?? ""
            let snippet = parsedKind == "squad" && !titleText.isEmpty
                ? (bodyText.isEmpty ? titleText : "\(titleText)\n\(bodyText)")
                : bodyText
            return PostMarketAssetItem(
                id: "pm-\(id)",
                ticker: ticker,
                postSnippet: snippet,
                authorName: name,
                authorHandle: handle,
                authorInitials: initials(from: name),
                authorAvatarUrl: optStr(author, "avatar_url"),
                authorIsSquare: tier.isOrg && (optStr(author, "avatar_shape") ?? "square").lowercased() == "square",
                authorColorHex: 0x2E323B,
                authorTier: tier,
                affiliatedOrg: optStr(author, "affiliated_org"),
                affiliatedOrgAvatarUrl: optStr(author, "affiliated_org_avatar_url"),
                campus: optStr(row, "campus") ?? DesignTokens.defaultCampus,
                sharesSupply: max(1.0, optDouble(row, "shares_supply", fallback: 1.0)),
                heatScore: optInt(row, "likes_count") + optInt(row, "reposts_count") * 2,
                ageHours: 2.0,
                change24hPct: optDouble(row, "change_24h_pct", fallback: 0.0),
                volumeKz: optDouble(row, "volume_kz"),
                holders: max(1, optInt(row, "holders_count", fallback: 1)),
                ownedShares: pos?.shares ?? 0.0,
                avgEntryKz: pos?.avg ?? 0.0,
                sparkline: [0.35, 0.44, 0.48, 0.53, 0.62, 0.72],
                views: max(1, optInt(row, "views_count", fallback: 1)),
                category: optInt(row, "views_count") > 500 ? "trending" : "early",
                mediaUrl: media.first?.url,
                mediaItems: media,
                thumbnailUrl: media.first?.thumbnailUrl,
                mediaCount: media.count,
                isVideo: media.first?.isVideo ?? (parsedKind == "reel"),
                videoDurationLabel: media.first?.durationLabel ?? "",
                postKind: parsedKind
            )
        }
    }
}
