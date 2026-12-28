package com.kruz.app

import com.kruz.app.model.*

/**
 * Deterministic test-only fixtures for Robolectric Compose screenshot tests.
 * Lives strictly under src/test/ so zero demo personas or mock data ever ship in Kruz-debug.apk.
 */
object TestFixtures {
    val spaces = listOf(
        SpaceItem(
            id = "sp1",
            title = "UNILAG Night Cruise",
            campus = "UNILAG",
            topic = "Tech & Vibes",
            listeners = 342,
            avatarOneRes = R.drawable.avatar_ada,
            avatarOneInitials = "AO",
            avatarOneColor = 0xFF3730A3,
            avatarTwoRes = R.drawable.avatar_tobi,
            avatarTwoInitials = "TA",
            avatarTwoColor = 0xFF2E323B,
            speakers = listOf(
                SpaceSpeakerItem("Adaeze", "Host", "AO", 0xFF3730A3, R.drawable.avatar_ada, speaking = true),
                SpaceSpeakerItem("Tobi", "Co-host", "TA", 0xFF2E323B, R.drawable.avatar_tobi),
                SpaceSpeakerItem("Chidi", "Speaker", "CE", 0xFF0369A1, R.drawable.avatar_chidi, speaking = true),
                SpaceSpeakerItem("Zainab", "Speaker", "ZB", 0xFF86198F, R.drawable.avatar_zainab),
            ),
        ),
        SpaceItem(
            id = "sp2",
            title = "Campus Side Hustles",
            campus = "All Naija",
            topic = "Money",
            listeners = 518,
            avatarOneRes = null,
            avatarOneInitials = "DK",
            avatarOneColor = 0xFF3F4450,
            avatarTwoRes = R.drawable.avatar_zainab,
            avatarTwoInitials = "ZB",
            avatarTwoColor = 0xFF86198F,
            speakers = listOf(
                SpaceSpeakerItem("Daramola", "Host", "DK", 0xFF3F4450, null, speaking = true),
                SpaceSpeakerItem("Zainab", "Speaker", "ZB", 0xFF86198F, R.drawable.avatar_zainab),
            ),
        ),
        SpaceItem(
            id = "sp3",
            title = "UI vs OAU Banter",
            campus = "OAU",
            topic = "Sports",
            listeners = 204,
            avatarOneRes = R.drawable.avatar_chidi,
            avatarOneInitials = "CE",
            avatarOneColor = 0xFF0369A1,
            avatarTwoRes = R.drawable.avatar_ada,
            avatarTwoInitials = "AO",
            avatarTwoColor = 0xFF3730A3,
            speakers = listOf(
                SpaceSpeakerItem("Chidi", "Host", "CE", 0xFF0369A1, R.drawable.avatar_chidi, speaking = true),
            ),
        ),
    )

    val pulsePosts = listOf(
        PulsePostItem(
            id = "p0", authorName = "Zainab Bello", handle = "zee_abj", campus = "ABU",
            initials = "ZB", accentHex = 0xFF86198F, avatarRes = R.drawable.avatar_zainab,
            isSquareAvatar = false, verified = false, affiliatedOrg = null,
            timeAgo = "4m", timestampFull = "4:12 PM · Dec 25, 2026", category = "for-you",
            body = "Campus Wi-Fi hits 100Mbps everywhere except the exact lecture hall where you have a CBT test.",
            views = 19200, likes = 842, reposts = 214, quotes = 38, bookmarks = 94,
            replies = listOf(
                PulseReplyItem(
                    id = "r0a", authorName = "Adaeze Okafor", handle = "ada_creates", initials = "AO",
                    accentHex = 0xFF3730A3, avatarRes = R.drawable.avatar_ada, verified = true,
                    affiliatedOrg = "Campus Plug", timeAgo = "3m",
                    body = "Always right when you hit Submit on question 49.",
                    likes = 64, reposts = 5, views = 1420,
                    replies = listOf(
                        PulseReplyItem(
                            id = "r0a1", authorName = "Zainab Bello", handle = "zee_abj", initials = "ZB",
                            accentHex = 0xFF86198F, avatarRes = R.drawable.avatar_zainab, verified = false, timeAgo = "2m",
                            body = "And then the timer keeps counting while the spinner mocks you.",
                            likes = 39, reposts = 2, views = 680,
                        ),
                    ),
                ),
                PulseReplyItem(
                    id = "r0b", authorName = "Chidi Eze", handle = "chidi_yaba", initials = "CE",
                    accentHex = 0xFF0369A1, avatarRes = R.drawable.avatar_chidi, isSquareAvatar = true,
                    verified = true, affiliatedOrg = "NACOS", timeAgo = "1m",
                    body = "My MTN hotspot literally carries my entire CGPA.",
                    likes = 41, reposts = 3, views = 910,
                ),
            ),
        ),
        PulsePostItem(
            id = "p1", authorName = "Adaeze Okafor", handle = "ada_creates", campus = "UNILAG",
            initials = "AO", accentHex = 0xFF3730A3, avatarRes = R.drawable.avatar_ada,
            isSquareAvatar = false, verified = true, affiliatedOrg = "Campus Plug",
            timeAgo = "12m", timestampFull = "4:04 PM · Dec 25, 2026", category = "campus",
            body = "Moremi walkway right before 7pm night class.",
            imageRes = R.drawable.post_campus,
            views = 14800, likes = 486, reposts = 92, quotes = 17, bookmarks = 63, bookmarked = true,
            replies = listOf(
                PulseReplyItem(
                    id = "r1", authorName = "Daramola K.", handle = "dara_ui", initials = "DK",
                    accentHex = 0xFF3F4450, isSquareAvatar = true, verified = true, timeAgo = "6m",
                    body = "Dusk walks hit different before exam week.",
                    likes = 34, reposts = 1, views = 840,
                ),
            ),
        ),
        PulsePostItem(
            id = "p2", authorName = "Daramola K.", handle = "dara_ui", campus = "UI",
            initials = "DK", accentHex = 0xFF3F4450, isSquareAvatar = true, verified = true,
            affiliatedOrg = "UI Debate", timeAgo = "26m", timestampFull = "3:50 PM · Dec 25, 2026",
            category = "for-you",
            body = "NEPA takes light at 11pm, power bank on 12%. What stays open?",
            poll = PollData(
                totalVotes = 1248,
                endsIn = "18h left",
                options = listOf(
                    PollOptionData("opt1", "VibeMatch (Voice)", 512),
                    PollOptionData("opt2", "Pulse Cruise", 492),
                    PollOptionData("opt3", "Squads Confessions", 244),
                ),
            ),
            views = 21400, likes = 312, reposts = 54, quotes = 11, bookmarks = 29,
        ),
        PulsePostItem(
            id = "p3", authorName = "Chidi Eze", handle = "chidi_yaba", campus = "OAU",
            initials = "CE", accentHex = 0xFF0369A1, avatarRes = R.drawable.avatar_chidi,
            isSquareAvatar = true, verified = true, affiliatedOrg = "NACOS",
            timeAgo = "41m", timestampFull = "3:35 PM · Dec 25, 2026", category = "for-you",
            body = "Shipping clean dark-mode builds tonight. Desk setup + evening walk around campus.",
            imageRes = R.drawable.post_tech_desk,
            mediaItems = listOf(
                PostMediaItem(resId = R.drawable.post_tech_desk, altText = "Night coding desk setup"),
                PostMediaItem(resId = R.drawable.post_campus, altText = "Evening campus walkway"),
            ),
            views = 28400, likes = 731, reposts = 168, quotes = 22, bookmarks = 88,
        ),
        PulsePostItem(
            id = "p4", authorName = "Tobi Adeyemi", handle = "tobi_codes", campus = "UNILAG",
            initials = "TA", accentHex = 0xFF2E323B, avatarRes = R.drawable.avatar_tobi,
            isSquareAvatar = false, verified = true, affiliatedOrg = "GDG UNILAG",
            timeAgo = "1h", timestampFull = "3:15 PM · Dec 25, 2026", category = "following",
            body = "Quick clip from our sprint down Moremi before the gate locked.",
            imageRes = R.drawable.reel_campus_skit,
            mediaItems = listOf(
                PostMediaItem(resId = R.drawable.reel_campus_skit, isVideo = true, durationLabel = "0:18", altText = "Campus sprint clip"),
            ),
            views = 9600, likes = 289, reposts = 61, quotes = 9, bookmarks = 42,
        ),
        PulsePostItem(
            id = "p5", authorName = "Tobi Adeyemi", handle = "tobi_codes", campus = "UNILAG",
            initials = "TA", accentHex = 0xFF2E323B, avatarRes = R.drawable.avatar_tobi,
            isSquareAvatar = false, verified = true, affiliatedOrg = "GDG UNILAG",
            timeAgo = "3h", timestampFull = "1:10 PM · Dec 25, 2026", category = "campus",
            body = "Late night debugging session in Jaja Hall before tomorrow's demo.",
            imageRes = R.drawable.post_tech_desk,
            views = 6400, likes = 194, reposts = 28, quotes = 4, bookmarks = 19,
        ),
        PulsePostItem(
            id = "p6", authorName = "Tobi Adeyemi", handle = "tobi_codes", campus = "UNILAG",
            initials = "TA", accentHex = 0xFF2E323B, avatarRes = R.drawable.avatar_tobi,
            isSquareAvatar = false, verified = true, affiliatedOrg = "GDG UNILAG",
            timeAgo = "1d", timestampFull = "Dec 24, 2026", category = "following",
            body = "Hot take: true black dark mode + audio-only fallback beats flashy blur animations on every phone in Lagos.",
            views = 11200, likes = 518, reposts = 87, quotes = 14, bookmarks = 55,
        ),
    )

    val squadThreads = listOf(
        SquadThreadItem(
            id = "sq1", community = "k/tech-ng", communityMono = "TN", communityBg = 0xFF1D4ED8,
            communityAvatarRes = R.drawable.post_tech_desk,
            author = "chidi_yaba", campus = "OAU", timeAgo = "1h", flair = "Stack",
            anonymousMask = false,
            title = "2026 Student Dev Stack: Surviving 3G on Nigerian campuses",
            body = "Kill heavy blur shaders, ship true black dark mode by default, and add audio-only call fallback.",
            imageRes = R.drawable.post_tech_desk,
            score = 529, userVote = 1, joined = true, bookmarked = true, reposts = 68, commentCount = 141,
            comments = listOf(
                SquadCommentItem(
                    id = "sc3", author = "dara_ui", campus = "UI", timeAgo = "42m",
                    body = "Killing blur alone saves massive frame drops on mid-range phones.",
                    score = 141,
                    children = listOf(
                        SquadCommentItem(
                            id = "sc3a", author = "chidi_yaba", campus = "OAU", timeAgo = "30m",
                            body = "100%. Measured 60fps steady on a 4GB RAM Infinix once blur was removed.",
                            score = 76, isOp = true,
                        ),
                    ),
                ),
            ),
        ),
        SquadThreadItem(
            id = "sq2", community = "k/confessions", communityMono = "CF", communityBg = 0xFF2C2C32,
            author = "Masked Owl #482", campus = "UNILAG", timeAgo = "19m", flair = "Anonymous",
            anonymousMask = true,
            title = "Accidentally matched with my coursemate on VibeMatch at 2am",
            body = "We talked about our strict lecturer for 20 minutes before he spotted my faculty lanyard.",
            score = 842, joined = false, reposts = 112, commentCount = 80,
            comments = listOf(
                SquadCommentItem(
                    id = "sc1", author = "Masked Hawk #119", campus = "OAU", timeAgo = "14m",
                    body = "You just made a permanent study partner. Own it before the gist spreads.",
                    score = 214, anonymousMask = true,
                    children = listOf(
                        SquadCommentItem(
                            id = "sc1a", author = "tobi_codes", campus = "UNILAG", timeAgo = "11m",
                            body = "Plot twist: you are sitting three rows apart tomorrow morning.",
                            score = 97,
                        ),
                        SquadCommentItem(
                            id = "sc1b", author = "Masked Owl #482", campus = "UNILAG", timeAgo = "7m",
                            body = "Please stop manifesting this, I have attendance at 8am.",
                            score = 143, isOp = true, anonymousMask = true,
                        ),
                    ),
                ),
                SquadCommentItem(
                    id = "sc2", author = "ada_creates", campus = "UNILAG", timeAgo = "10m",
                    body = "This is literally why I keep Privacy Blur ON until I recognize the vibe.",
                    score = 89,
                ),
            ),
        ),
    )

    val vibePeers = listOf(
        VibePeerItem(
            id = "v1", name = "Amaka", campus = "UNILAG", course = "Architecture", level = "300L",
            initials = "AN", accentHex = 0xFF3F4450,
            posterRes = R.drawable.vibe_amaka, avatarRes = R.drawable.avatar_ada,
            interest = "Afrobeats", icebreaker = "Best food spot around Akoka?",
            verified = true, affiliatedOrg = "Campus Plug",
        ),
        VibePeerItem(
            id = "v2", name = "Seyi", campus = "OAU", course = "Software Eng", level = "400L",
            initials = "SB", accentHex = 0xFF3F4450,
            posterRes = R.drawable.vibe_seyi, avatarRes = R.drawable.avatar_chidi,
            interest = "Tech & Startups", icebreaker = "What are you building right now?",
            verified = true, affiliatedOrg = "NACOS",
        ),
    )

    val stories = listOf(
        StoryUserGroup(
            id = "st-ada", authorName = "Adaeze Okafor", handle = "ada_creates", campus = "UNILAG",
            initials = "AO", accentHex = 0xFF3730A3, avatarRes = R.drawable.avatar_ada,
            verified = true, affiliatedOrg = "Campus Plug", seen = false,
            slides = listOf(
                StorySlideItem(
                    id = "s-ada-1", type = "photo", mediaRes = R.drawable.post_campus,
                    caption = "Golden hour walk down Moremi before 7pm class",
                    musicTag = "Lagos Speedrun · Original", campusSticker = "UNILAG · Akoka", timeAgo = "12m",
                    viewers = listOf("Tobi Adeyemi", "Chidi Eze", "Zainab Bello"),
                ),
            ),
        ),
        StoryUserGroup(
            id = "st-chidi", authorName = "Chidi Eze", handle = "chidi_yaba", campus = "OAU",
            initials = "CE", accentHex = 0xFF0369A1, avatarRes = R.drawable.avatar_chidi,
            verified = true, affiliatedOrg = "NACOS", seen = false,
            slides = listOf(
                StorySlideItem(
                    id = "s-chidi-1", type = "photo", mediaRes = R.drawable.post_tech_desk,
                    caption = "Rust core v1.4 running fast on 3G",
                    musicTag = "Yaba Nights · Lo-Fi Beat", campusSticker = "OAU · Builders", timeAgo = "24m",
                ),
            ),
        ),
        StoryUserGroup(
            id = "st-zee", authorName = "Zainab Bello", handle = "zee_abj", campus = "ABU",
            initials = "ZB", accentHex = 0xFF86198F, avatarRes = R.drawable.avatar_zainab,
            verified = false, isCloseFriends = true, seen = false,
            slides = listOf(
                StorySlideItem(
                    id = "s-zee-1", type = "text",
                    caption = "Close friends check: who actually revised notes?",
                    bgHexStart = 0xFF0E291D, bgHexEnd = 0xFF0C1414,
                    campusSticker = "ABU · Close Friends", timeAgo = "38m",
                ),
            ),
        ),
    )

    val reels = listOf(
        ReelCardItem(
            id = "r1", creatorHandle = "ada_creates", creatorInitials = "AO", creatorColor = 0xFF3730A3,
            creatorAvatarRes = R.drawable.avatar_ada, affiliatedOrg = "Campus Plug", campus = "UNILAG", badge = "TRENDING",
            caption = "Walking from Moremi Hostel to Faculty in 7 minutes before the door locks.",
            soundTitle = "Original Sound · Lagos Speedrun", backdropHex = 0xFF131A26,
            posterRes = R.drawable.reel_campus_skit, isLivePk = false,
            likes = 18400, shares = 4310, commentCount = 1248,
            comments = listOf(
                ReelCommentItem(
                    id = "rc1", user = "dara_ui", initials = "DK", accentHex = 0xFF3F4450,
                    text = "That sprint past New Hall deserves a medal.", timeAgo = "4m", likes = 412, likedByCreator = true,
                ),
            ),
        ),
        ReelCardItem(
            id = "r2", creatorHandle = "dara_ui", creatorInitials = "DK", creatorColor = 0xFF3F4450,
            creatorAvatarRes = R.drawable.avatar_ada, campus = "UI", badge = "LIVE PK",
            caption = "UI vs OAU, better night-class snacks.",
            soundTitle = "Live Arena Audio", backdropHex = 0xFF1D1426,
            posterRes = R.drawable.vibe_amaka, opponentPosterRes = R.drawable.vibe_seyi,
            isLivePk = true, hostScore = 6420, opponentCampus = "OAU", opponentScore = 5890,
            likes = 9320, shares = 1200, commentCount = 418,
            friendRepostAuthor = "Adaeze",
            friendRepostInitials = "AO",
            friendRepostColor = 0xFF3730A3,
            friendRepostAvatarRes = R.drawable.avatar_ada,
            friendRepostNote = "UI vs OAU banter never misses",
        ),
    )

    val chats = listOf(
        ChatThreadItem(
            id = "c1", type = "dm", name = "Adaeze Okafor", subtitle = "See you at the Space by 10pm",
            initials = "AO", accentHex = 0xFF3730A3, avatarRes = R.drawable.avatar_ada,
            verified = true, affiliatedOrg = "Campus Plug", online = true, encrypted = true, unread = 2, lastTime = "20:45",
            messages = listOf(
                ChatMessageItem("m1", "them", text = "Yo Tobi, hosting tonight?", time = "20:41"),
                ChatMessageItem("m2", "me", text = "100%, ready for 10pm.", time = "20:42", status = "seen"),
                ChatMessageItem("m3", "them", text = "Voice intro ready", time = "20:44", isVoiceNote = true, voiceDuration = "0:18"),
                ChatMessageItem("m4", "them", text = "See you at the Space by 10pm", time = "20:45"),
            ),
        ),
        ChatThreadItem(
            id = "c2", type = "dm", name = "Chidi Eze", subtitle = "Matched on VibeMatch · OAU",
            initials = "CE", accentHex = 0xFF0369A1, avatarRes = R.drawable.avatar_chidi,
            isSquareAvatar = true, verified = true, affiliatedOrg = "NACOS", online = true, encrypted = true, unread = 0, lastTime = "14:12",
            messages = listOf(
                ChatMessageItem("m5", "system", text = "Added from VibeMatch.", time = "Yesterday"),
                ChatMessageItem("m6", "them", text = "Sending the hackathon starter repo.", time = "14:12"),
            ),
        ),
    )

    val postMarket = listOf(
        PostMarketAssetItem(
            id = "pm1", ticker = "MORE",
            postSnippet = "Moremi walkway right before 7pm night class.",
            authorName = "Adaeze Okafor", authorHandle = "ada_creates", authorInitials = "AO",
            authorAvatarRes = R.drawable.avatar_ada, authorColorHex = 0xFF3730A3,
            authorTier = SubscriptionTier.PREMIUM_PRO, affiliatedOrg = "Campus Plug", campus = "UNILAG",
            sharesSupply = 18.4, heatScore = 92, ageHours = 2.5, priceFloorKz = 0.10,
            change24hPct = 42.6, volumeKz = 1420.5, holders = 96, ownedShares = 4.2, avgEntryKz = 2.15,
            sparkline = listOf(1.82f, 2.04f, 1.96f, 2.38f, 2.25f, 2.74f, 2.61f, 3.12f, 3.45f, 3.28f, 3.68f, 3.89f),
            views = 48_200, category = "trending",
            mediaRes = R.drawable.post_campus, mediaCount = 1,
        ),
        PostMarketAssetItem(
            id = "pm3", ticker = "RUST",
            postSnippet = "Zero-dep Rust WASM curve engine running at 1.7us per quote on 3G.",
            authorName = "Tobi Adeyemi", authorHandle = "tobi_codes", authorInitials = "TA",
            authorAvatarRes = R.drawable.avatar_tobi, authorColorHex = 0xFF2E323B,
            authorTier = SubscriptionTier.PREMIUM, affiliatedOrg = "GDG UNILAG", campus = "UNILAG",
            sharesSupply = 6.2, heatScore = 41, ageHours = 1.5, priceFloorKz = 0.10,
            change24hPct = 86.2, volumeKz = 318.4, holders = 27, ownedShares = 5.5, avgEntryKz = 1.62,
            sparkline = listOf(1.12f, 1.24f, 1.18f, 1.46f, 1.39f, 1.72f, 1.64f, 1.95f, 2.08f, 2.29f),
            views = 9_600, category = "early",
            mediaRes = R.drawable.post_tech_desk, mediaCount = 2,
        ),
    )

    val walletTxs = listOf(
        WalletTransactionItem("wt1", "Daily Streak Reward (Day 3)", "Non-cash Kruz Points bonus", 35.0, "claims", "Yesterday"),
        WalletTransactionItem("wt2", "Creator Royalty · RUST", "3% curve fee · 14 trades", 18.4, "royalties", "6h"),
        WalletTransactionItem("wt3", "Bought MORE · 4.20 sh", "Post Market · Avg 2.15 KZ", -10.0, "market", "1d"),
    )

    val notifications = listOf(
        NotificationItem(
            id = "n1", type = "vibe", category = "vibe",
            actorName = "Chidi Eze", actorHandle = "chidi_yaba", actorInitials = "CE",
            accentHex = 0xFF0369A1, avatarRes = R.drawable.avatar_chidi,
            title = "accepted your VibeMatch",
            body = "You can now send encrypted DMs or hop on a call anytime.",
            timeAgo = "6m", read = false, targetTab = "chat",
        ),
        NotificationItem(
            id = "n2", type = "reply", category = "reply",
            actorName = "Adaeze Okafor", actorHandle = "ada_creates", actorInitials = "AO",
            accentHex = 0xFF3730A3, avatarRes = R.drawable.avatar_ada,
            title = "replied to your thread",
            body = "\"Always right when you hit Submit on question 49.\"",
            timeAgo = "14m", read = false, targetTab = "pulse", targetPostId = "p0",
        ),
    )

    val discordServers = listOf(
        DiscordServerItem(
            id = "srv-unilag", name = "UNILAG Hub", initials = "UL", colorHex = 0xFF2B303A,
            avatarRes = R.drawable.post_campus, onlineCount = 342, memberCount = 4820, verifiedOrg = true,
            channels = listOf(
                DiscordChannelItem(
                    id = "ch-general", name = "general", type = "text",
                    topic = "Campus gist, study links & night class updates", unread = 3,
                    messages = listOf(
                        ChatMessageItem("dm1", "them", senderName = "Adaeze Okafor", text = "Anyone crossing Moremi walkway before 7pm?", time = "20:38"),
                    ),
                ),
            ),
        ),
    )

    val communities = listOf(
        CommunityItem(slug = "k/tech-ng", name = "Tech NG", description = "Builders & devs", campus = "ALL", accentHex = 0xFF1D4ED8, membersCount = 12400, joined = true),
        CommunityItem(slug = "k/unilag", name = "UNILAG", description = "University of Lagos", campus = "UNILAG", accentHex = 0xFFB45309, membersCount = 24600, joined = true),
        CommunityItem(slug = "k/confessions", name = "Confessions", description = "Anonymous stories", campus = "ALL", accentHex = 0xFF2C2C32, membersCount = 18400, joined = true),
    )

    fun samplePreviewData(
        composeInitialMediaRes: Int? = null,
        composeInitialThreadDrafts: List<com.kruz.app.ui.screens.ComposeThreadEntry>? = null,
    ): KruzPreviewData = KruzPreviewData(
        userName = "Tobi Adeyemi",
        userHandle = "tobi_codes",
        userBio = "Building stuff for Naija Gen Z. CS 400L.",
        userDept = "Computer Science",
        userLevel = "400L",
        userLocation = "Lagos, Nigeria",
        userWebsite = "kruz.ng/tobi",
        userAvatarRes = R.drawable.avatar_tobi,
        userBannerRes = R.drawable.post_campus,
        subscriptionTier = SubscriptionTier.PREMIUM,
        affiliatedOrg = "Kruz Campus",
        followingCount = 412,
        followersCount = 2840,
        karmaCount = 1900,
        composeInitialMediaRes = composeInitialMediaRes,
        composeInitialThreadDrafts = composeInitialThreadDrafts,
        posts = pulsePosts,
        threads = squadThreads,
        communities = communities,
        reels = reels,
        stories = stories,
        spaces = spaces,
        vibePeers = vibePeers,
        chats = chats,
        discordServers = discordServers,
        marketAssets = postMarket,
        walletTxs = walletTxs,
        notifications = notifications,
        kzBalance = 485.0,
        lifetimeEarnedKz = 640.0,
        streakCount = 3,
    )
}
