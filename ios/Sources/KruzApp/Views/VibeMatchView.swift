import SwiftUI

/// VibeMatch with TikTok LIVE style two-sides split stage (Peer Left | You Right),
/// live queue + 20s heartbeat, Realtime `vibe_sessions` pairing, `KruzRtcBridgeView`
/// WebRTC, verified & affiliate badges on both sides, ephemeral whispers, Add Friend, Report.
struct VibeMatchView: View {
    let palette: KruzPalette
    let campus: String
    let currentUserId: String
    let displayName: String
    var userHandle: String = ""
    var userAvatarUrl: String? = nil
    var isSelfSquare: Bool = false
    var userVerified: Bool = false
    var userIsOrg: Bool = false
    var userIsGov: Bool = false
    var userAffiliatedOrg: String? = nil
    var userAffiliatedOrgAvatarUrl: String? = nil
    @Binding var externalSession: VibeSessionModel?
    @Binding var externalWhispers: [VibeMessageItem]
    var onAddFriend: (VibePeerItem) -> Void = { _ in }
    var onToast: (String) -> Void = { _ in }

    @Environment(\.kruzLayoutMode) private var layoutMode
    @State private var phase: String = "lobby" // lobby | matching | connected
    @State private var matchMode: String = "vibe" // vibe | spark
    @State private var mode: String = "video"  // video | voice
    @State private var privacyVeil = false
    @State private var frontCamera = true
    @State private var activeTopic = "Any"
    @State private var filterRegion = "All Regions"
    @State private var verifiedOnly = true
    @State private var anonymousMode = false
    @State private var showFilterSheet = false

    @State private var micMuted = false
    @State private var camOff = false
    @State private var chatOpen = false
    @State private var draft = ""
    @State private var elapsedSec = 0
    @State private var addedIds: Set<String> = []
    @State private var rtcConnected = false
    @State private var rtcStatusText = "Connecting..."
    @State private var speakingIds: Set<String> = []
    @State private var remoteHasVideo = false
    @State private var localHasVideo = false
    @State private var heartbeatTask: Task<Void, Never>? = nil
    @State private var matchAttemptToken: Int = 0

    private let topics = KruzConfig.vibeTopics
    private let regions = KruzConfig.vibeRegions
    private let bgObsidian = Color(red: 0.043, green: 0.047, blue: 0.059)

    private var timerString: String {
        String(format: "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
    }

    private var selfInitials: String {
        String((displayName.isEmpty ? "K" : displayName).prefix(2)).uppercased()
    }

    private var cleanSelfHandle: String {
        userHandle.trimmingCharacters(in: CharacterSet(charactersIn: "@ "))
    }

    private func startMatching() {
        matchAttemptToken += 1
        let attemptToken = matchAttemptToken
        phase = "matching"
        elapsedSec = 0
        chatOpen = false
        externalWhispers = []
        let targetCampus = filterRegion == "All Regions" ? "ALL" : filterRegion
        Task {
            let res = await KruzBackendClient.shared.joinVibeQueue(
                mode: mode,
                campus: targetCampus,
                topic: activeTopic,
                verifiedOnly: verifiedOnly,
                anonymous: anonymousMode
            )
            await MainActor.run {
                guard attemptToken == matchAttemptToken, phase == "matching" else {
                    if case .success(let obj) = res,
                       (obj["matched"] as? Bool) == true,
                       let sid = obj["session_id"] as? String {
                        Task { _ = await KruzBackendClient.shared.endVibeSession(sessionId: sid, reason: "cancelled") }
                    } else {
                        Task { await KruzBackendClient.shared.leaveVibeQueue() }
                    }
                    return
                }
                switch res {
                case .success(let obj):
                    if let matched = obj["matched"] as? Bool, matched,
                       let sessionId = obj["session_id"] as? String,
                       let roomKey = obj["room_key"] as? String,
                       let peerDict = obj["peer"] as? [String: Any] {
                        let peer = parsePeer(peerDict)
                        let sess = VibeSessionModel(
                            id: sessionId,
                            roomKey: roomKey,
                            mode: mode,
                            campus: targetCampus,
                            topic: activeTopic,
                            status: "active",
                            peer: peer
                        )
                        externalSession = sess
                        phase = "connected"
                        stopHeartbeat()
                        KruzLiveActivityManager.shared.startOrUpdateCall(
                            callId: sessionId,
                            peerName: peer.name,
                            callKind: "VibeMatch",
                            statusLabel: "Live",
                            isMuted: micMuted,
                            isVideo: mode == "video",
                            participantCount: 2
                        )
                    } else {
                        startHeartbeat()
                    }
                case .failure(let err):
                    phase = "lobby"
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }

    private func startHeartbeat() {
        stopHeartbeat()
        heartbeatTask = Task {
            while !Task.isCancelled && phase == "matching" {
                try? await Task.sleep(nanoseconds: 20_000_000_000)
                guard !Task.isCancelled && phase == "matching" else { break }
                await KruzBackendClient.shared.heartbeatVibeQueue()
            }
        }
    }

    private func stopHeartbeat() {
        heartbeatTask?.cancel()
        heartbeatTask = nil
    }

    private func cancelMatching() {
        matchAttemptToken += 1
        stopHeartbeat()
        phase = "lobby"
        Task { await KruzBackendClient.shared.leaveVibeQueue() }
    }

    private func endSession(reason: String, requeue: Bool = false) {
        let sess = externalSession
        externalSession = nil
        externalWhispers = []
        remoteHasVideo = false
        localHasVideo = false
        if let sess {
            KruzLiveActivityManager.shared.endCall(callId: sess.id)
            Task { _ = await KruzBackendClient.shared.endVibeSession(sessionId: sess.id, reason: reason) }
        }
        if requeue {
            startMatching()
        } else {
            phase = "lobby"
        }
    }

    private func reportSession() {
        let sess = externalSession
        externalSession = nil
        externalWhispers = []
        remoteHasVideo = false
        localHasVideo = false
        phase = "lobby"
        if let sess {
            KruzLiveActivityManager.shared.endCall(callId: sess.id)
            Task { _ = await KruzBackendClient.shared.reportVibeSession(sessionId: sess.id, reason: "inappropriate") }
        }
        onToast("Reported and ended session.")
    }

    private func parsePeer(_ d: [String: Any]) -> VibePeerItem {
        let id = (d["id"] as? String) ?? UUID().uuidString
        let isAnon = (d["is_anonymous"] as? Bool) ?? false
        let handle = isAnon ? "anonymous" : ((d["handle"] as? String) ?? "kruz_user")
        let name = isAnon ? "Anonymous" : ((d["display_name"] as? String) ?? handle)
        let tier = isAnon ? SubscriptionTier.free : SubscriptionTier.parse(d["account_tier"] as? String)
        let shape = isAnon ? "circle" : (((d["avatar_shape"] as? String) ?? (tier.isOrg ? "square" : "circle")).lowercased())
        return VibePeerItem(
            id: id,
            name: name,
            handle: handle,
            campus: (d["campus"] as? String) ?? campus,
            course: isAnon ? "" : ((d["department"] as? String) ?? ""),
            level: isAnon ? "" : ((d["academic_level"] as? String) ?? ""),
            initials: isAnon ? "?" : KruzSupabaseDataService.initials(from: name),
            avatarUrl: isAnon ? nil : (d["avatar_url"] as? String),
            isSquareAvatar: !isAnon && tier.isOrg && shape == "square",
            accentHex: isAnon ? 0x2C2C32 : 0x2E323B,
            interest: activeTopic,
            icebreakers: ["What's the move on \(d["campus"] as? String ?? campus) today?"],
            verified: !isAnon && tier.isVerified,
            isOrg: !isAnon && tier.isOrg,
            isGov: !isAnon && tier.isGov,
            affiliatedOrg: isAnon ? nil : (d["affiliated_org"] as? String),
            affiliatedOrgAvatarUrl: isAnon ? nil : (d["affiliated_org_avatar_url"] as? String),
            isAnonymous: isAnon
        )
    }

    var body: some View {
        ZStack {
            bgObsidian.ignoresSafeArea()

            if phase == "connected", let sess = externalSession {
                connectedStage(sess: sess)
            } else if phase == "matching" {
                matchingStage
            } else {
                ZStack(alignment: .top) {
                    if matchMode == "spark" {
                        CampusSparkView(campus: campus, onToast: onToast)
                    } else {
                        lobbyStage
                    }
                    HStack(spacing: 2) {
                        Button(action: { matchMode = "vibe" }) {
                            Text("Live Vibe")
                                .font(.system(size: 12.5, weight: .heavy))
                                .foregroundColor(.white)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 6)
                                .background(matchMode == "vibe" ? Color(red: 1, green: 0.31, blue: 0.016) : Color.clear)
                                .clipShape(Capsule())
                        }
                        Button(action: { matchMode = "spark" }) {
                            Text("Spark")
                                .font(.system(size: 12.5, weight: .heavy))
                                .foregroundColor(.white)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 6)
                                .background(matchMode == "spark" ? Color(red: 1, green: 0.31, blue: 0.016) : Color.clear)
                                .clipShape(Capsule())
                        }
                    }
                    .padding(3)
                    .background(Color(red: 0.07, green: 0.08, blue: 0.1).opacity(0.84))
                    .overlay(Capsule().stroke(Color.white.opacity(0.14), lineWidth: 1))
                    .clipShape(Capsule())
                    .padding(.top, 10)
                }
            }
        }
        .onAppear {
            if let existing = externalSession, existing.status == "active" {
                mode = existing.mode
                phase = "connected"
            }
        }
        .onChange(of: externalSession) { nextSess in
            if let nextSess, nextSess.status == "active" {
                stopHeartbeat()
                mode = nextSess.mode
                elapsedSec = 0
                phase = "connected"
                KruzLiveActivityManager.shared.startOrUpdateCall(
                    callId: nextSess.id,
                    peerName: nextSess.peer.name,
                    callKind: "VibeMatch",
                    statusLabel: "Live",
                    isMuted: micMuted,
                    isVideo: nextSess.mode == "video",
                    participantCount: 2
                )
            } else if nextSess == nil && phase == "connected" {
                phase = "lobby"
                onToast("Partner ended the match.")
            }
        }
        .onDisappear {
            stopHeartbeat()
            if phase == "matching" && externalSession == nil {
                matchAttemptToken += 1
                Task { await KruzBackendClient.shared.leaveVibeQueue() }
            }
        }
        .sheet(isPresented: $showFilterSheet) {
            NavigationStack {
                Form {
                    Picker("Region / Campus", selection: $filterRegion) {
                        ForEach(regions, id: \.self) { r in Text(r).tag(r) }
                    }
                    Picker("Topic", selection: $activeTopic) {
                        ForEach(topics, id: \.self) { t in Text(t).tag(t) }
                    }
                    Toggle("Verified accounts only", isOn: $verifiedOnly)
                        .tint(palette.brand)
                    Toggle("Join Anonymously", isOn: $anonymousMode)
                        .tint(palette.brand)
                }
                .navigationTitle("Match Filters")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showFilterSheet = false } } }
            }
            .presentationDetents([.medium, .large])
        }
    }

    private var lobbyStage: some View {
        ZStack {
            if mode == "voice" {
                VStack(spacing: 14) {
                    KruzAvatar(initials: selfInitials, colorHex: 0x2E323B, avatarUrl: userAvatarUrl, size: 96, isSquare: isSelfSquare)
                        .padding(4)
                        .overlay(
                            Group {
                                if isSelfSquare {
                                    RoundedRectangle(cornerRadius: 27).stroke(Color.white.opacity(0.14), lineWidth: 1.5)
                                } else {
                                    Circle().stroke(Color.white.opacity(0.14), lineWidth: 1.5)
                                }
                            }
                        )
                    HStack(spacing: 4) {
                        Text(displayName.isEmpty ? "You" : displayName)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundColor(.white)
                        if userVerified || userIsOrg || userIsGov {
                            KruzVerifiedBadge(size: 13, isOrg: userIsOrg, isGov: userIsGov, palette: palette)
                        }
                        if let org = userAffiliatedOrg, !org.isEmpty {
                            KruzAffiliateBadge(orgName: org, avatarUrl: userAffiliatedOrgAvatarUrl, size: 13.5, palette: palette)
                        }
                    }
                    HStack(spacing: 4) {
                        ForEach([7, 13, 18, 11, 8], id: \.self) { h in
                            Capsule().fill(palette.brand).frame(width: 3, height: CGFloat(h))
                        }
                    }
                    .frame(height: 18)
                    VStack(spacing: 4) {
                        Text("Voice Match").font(.system(size: 20, weight: .heavy)).foregroundColor(.white)
                        Text("Audio only · Camera stays off").font(.system(size: 13)).foregroundColor(.white.opacity(0.60))
                    }
                }
                .padding(.bottom, 120)
            } else {
                KruzLiveCameraView(frontCamera: frontCamera)
                    .ignoresSafeArea()
                if privacyVeil {
                    Color(red: 0.047, green: 0.055, blue: 0.075).opacity(0.88).ignoresSafeArea()
                    VStack(spacing: 10) {
                        Image(systemName: "eye.slash.fill").font(.system(size: 26)).foregroundColor(.white.opacity(0.85))
                        Text("Camera hidden until match").font(.system(size: 14, weight: .semibold)).foregroundColor(.white)
                    }
                }
                VStack {
                    LinearGradient(colors: [.black.opacity(0.65), .clear], startPoint: .top, endPoint: .bottom)
                        .frame(height: 124)
                    Spacer()
                    LinearGradient(colors: [.clear, Color(red: 0.031, green: 0.035, blue: 0.047).opacity(0.94)], startPoint: .top, endPoint: .bottom)
                        .frame(height: 290)
                }
                .ignoresSafeArea()
            }

            VStack {
                HStack {
                    Button { showFilterSheet = true } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("VibeMatch").font(.system(size: 19, weight: .heavy)).foregroundColor(.white)
                            HStack(spacing: 5) {
                                Circle().fill(palette.emerald).frame(width: 6, height: 6)
                                Text("Live · \(filterRegion)").font(.system(size: 12, weight: .medium)).foregroundColor(.white.opacity(0.82))
                            }
                        }
                    }
                    .buttonStyle(.plain)
                    Spacer()
                    HStack(spacing: 8) {
                        if mode == "video" {
                            Button { frontCamera.toggle() } label: {
                                Image(systemName: "arrow.triangle.2.circlepath.camera.fill")
                                    .font(.system(size: 15))
                                    .foregroundColor(.white)
                                    .frame(width: 38, height: 38)
                                    .background(Color.black.opacity(0.55))
                                    .overlay(Circle().stroke(Color.white.opacity(0.12), lineWidth: 1))
                                    .clipShape(Circle())
                            }
                            .buttonStyle(.plain)

                            Button { privacyVeil.toggle() } label: {
                                Image(systemName: privacyVeil ? "eye.slash.fill" : "checkmark.shield.fill")
                                    .font(.system(size: 15))
                                    .foregroundColor(privacyVeil ? .black : .white)
                                    .frame(width: 38, height: 38)
                                    .background(privacyVeil ? Color.white : Color.black.opacity(0.55))
                                    .overlay(Circle().stroke(Color.white.opacity(0.12), lineWidth: 1))
                                    .clipShape(Circle())
                            }
                            .buttonStyle(.plain)
                        }
                        Button { showFilterSheet = true } label: {
                            Image(systemName: "slider.horizontal.3")
                                .font(.system(size: 15))
                                .foregroundColor(.white)
                                .frame(width: 38, height: 38)
                                .background(Color.black.opacity(0.55))
                                .overlay(Circle().stroke(Color.white.opacity(0.12), lineWidth: 1))
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 14)

                Spacer()

                VStack(spacing: 12) {
                    HStack(spacing: 4) {
                        ForEach(["video", "voice"], id: \.self) { m in
                            Button { mode = m } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: m == "video" ? "video.fill" : "waveform").font(.system(size: 12))
                                    Text(m == "video" ? "Video" : "Voice").font(.system(size: 12.5, weight: .bold))
                                }
                                .foregroundColor(mode == m ? .black : .white.opacity(0.75))
                                .frame(maxWidth: .infinity)
                                .frame(height: 32)
                                .background(mode == m ? Color.white : .clear)
                                .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(3)
                    .frame(width: 184, height: 38)
                    .background(Color.black.opacity(0.72))
                    .overlay(Capsule().stroke(Color.white.opacity(0.12), lineWidth: 1))
                    .clipShape(Capsule())

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 7) {
                            ForEach(topics, id: \.self) { t in
                                Button { activeTopic = t } label: {
                                    Text(t)
                                        .font(.system(size: 12.5, weight: activeTopic == t ? .bold : .medium))
                                        .foregroundColor(activeTopic == t ? .black : .white.opacity(0.84))
                                        .padding(.horizontal, 14).padding(.vertical, 7)
                                        .background(activeTopic == t ? Color.white : Color.black.opacity(0.58))
                                        .overlay(Capsule().stroke(Color.white.opacity(activeTopic == t ? 1 : 0.10), lineWidth: 1))
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, 18)
                    }

                    VStack(spacing: 7) {
                        Button(action: startMatching) {
                            HStack(spacing: 8) {
                                Text(mode == "voice" ? "Start voice match" : "Start video match")
                                    .font(.system(size: 15, weight: .heavy))
                                Image(systemName: "arrow.right").font(.system(size: 14, weight: .bold))
                            }
                            .foregroundColor(.black)
                            .frame(maxWidth: .infinity)
                            .frame(height: 52)
                            .background(Color.white)
                            .clipShape(Capsule())
                        }
                        Text("Verified accounts · Instant skip anytime")
                            .font(.system(size: 11.5))
                            .foregroundColor(.white.opacity(0.58))
                    }
                    .padding(.horizontal, 18)
                }
                .frame(maxWidth: layoutMode.isTabletOrWide ? 520 : .infinity)
                .padding(.bottom, layoutMode.isTabletOrWide ? 18 : DesignTokens.bottomBarHeight + 18)
            }
        }
    }

    private var matchingStage: some View {
        VStack(spacing: 14) {
            ZStack {
                if isSelfSquare {
                    RoundedRectangle(cornerRadius: 24).stroke(Color.white.opacity(0.10), lineWidth: 2).frame(width: 96, height: 96)
                } else {
                    Circle().stroke(Color.white.opacity(0.10), lineWidth: 2).frame(width: 96, height: 96)
                }
                ProgressView().tint(palette.brand).scaleEffect(1.15)
                KruzAvatar(initials: selfInitials, colorHex: 0x2E323B, avatarUrl: userAvatarUrl, size: 76, isSquare: isSelfSquare)
            }
            HStack(spacing: 4) {
                Text(displayName.isEmpty ? "You" : displayName)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundColor(.white)
                if userVerified || userIsOrg || userIsGov {
                    KruzVerifiedBadge(size: 13, isOrg: userIsOrg, isGov: userIsGov, palette: palette)
                }
                if let org = userAffiliatedOrg, !org.isEmpty {
                    KruzAffiliateBadge(orgName: org, avatarUrl: userAffiliatedOrgAvatarUrl, size: 13.5, palette: palette)
                }
            }
            Text("Finding someone...").font(.system(size: 17, weight: .heavy)).foregroundColor(.white)
            Text("\(filterRegion) · \(activeTopic)").font(.system(size: 13)).foregroundColor(.white.opacity(0.65))
            Button("Cancel", action: cancelMatching)
                .font(.system(size: 13.5, weight: .semibold))
                .foregroundColor(.white)
                .padding(.horizontal, 24).padding(.vertical, 10)
                .overlay(Capsule().stroke(Color.white.opacity(0.22), lineWidth: 1))
        }
    }

    private func connectedStage(sess: VibeSessionModel) -> some View {
        let peer = sess.peer
        let alreadyAdded = addedIds.contains(peer.id)
        let isVoice = mode == "voice"
        let selfSpeaking = !micMuted && speakingIds.contains { $0 == currentUserId || $0 == "__self__" }
        let peerSpeaking = speakingIds.contains { $0 != currentUserId && $0 != "__self__" }

        return VStack(spacing: 0) {
            // Dedicated non-overlapping top header bar
            HStack {
                HStack(spacing: 9) {
                    if peer.isAnonymous {
                        Image(systemName: "eye.slash.fill")
                            .font(.system(size: 14))
                            .foregroundColor(Color(hex: 0xA1A1AA))
                            .frame(width: 34, height: 34)
                            .background(Color(hex: 0x2C2C32))
                            .clipShape(Circle())
                    } else {
                        KruzAvatar(initials: peer.initials, colorHex: peer.accentHex, avatarUrl: peer.avatarUrl, size: 34, isSquare: peer.isSquareAvatar)
                    }
                    VStack(alignment: .leading, spacing: 1) {
                        HStack(spacing: 4) {
                            Text(peer.isAnonymous ? "Anonymous" : peer.name)
                                .font(.system(size: 14, weight: .heavy))
                                .foregroundColor(.white)
                                .lineLimit(1)
                            if !peer.isAnonymous && (peer.verified || peer.isOrg || peer.isGov) {
                                KruzVerifiedBadge(size: 12, isOrg: peer.isOrg, isGov: peer.isGov, palette: palette)
                            }
                            if !peer.isAnonymous, let org = peer.affiliatedOrg, !org.isEmpty {
                                KruzAffiliateBadge(orgName: org, avatarUrl: peer.affiliatedOrgAvatarUrl, size: 13, palette: palette)
                            }
                        }
                        HStack(spacing: 5) {
                            Circle().fill(rtcConnected ? palette.emerald : Color(hex: 0xF59E0B)).frame(width: 6, height: 6)
                            Text("\(peer.campus) · \(timerString) · \(rtcConnected ? "Live" : rtcStatusText)")
                                .font(.system(size: 11))
                                .foregroundColor(.white.opacity(0.78))
                                .lineLimit(1)
                        }
                    }
                }
                Spacer()
                HStack(spacing: 8) {
                    if !peer.isAnonymous {
                        Button {
                            if !alreadyAdded {
                                addedIds.insert(peer.id)
                                onAddFriend(peer)
                            }
                        } label: {
                            Text(alreadyAdded ? "Added" : "+ Add")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundColor(alreadyAdded ? .white : .black)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 6)
                                .background(Capsule().fill(alreadyAdded ? Color.white.opacity(0.14) : Color.white))
                        }
                    }
                    Button(action: reportSession) {
                        Image(systemName: "flag.fill")
                            .foregroundColor(.white)
                            .frame(width: 34, height: 34)
                            .background(Color.white.opacity(0.08))
                            .clipShape(Circle())
                    }
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(bgObsidian)

            Divider().background(Color.white.opacity(0.08))

            // TikTok LIVE Two-Sides Split Stage (Peer Left | You Right)
            ZStack {
                HStack(spacing: 1.5) {
                    // Left Half: Peer fallback
                    ZStack {
                        Color(hex: 0x11131A)
                        if isVoice || !remoteHasVideo {
                            VStack(spacing: 10) {
                                KruzAvatar(initials: peer.initials, colorHex: peer.accentHex, avatarUrl: peer.avatarUrl, size: 88, isSquare: peer.isSquareAvatar)
                                    .padding(4)
                                    .overlay(
                                        Group {
                                            if peer.isSquareAvatar {
                                                RoundedRectangle(cornerRadius: 24).stroke(peerSpeaking ? palette.brand : Color.white.opacity(0.14), lineWidth: peerSpeaking ? 2.5 : 1.5)
                                            } else {
                                                Circle().stroke(peerSpeaking ? palette.brand : Color.white.opacity(0.14), lineWidth: peerSpeaking ? 2.5 : 1.5)
                                            }
                                        }
                                    )
                                Text(isVoice ? "Voice live" : (rtcConnected ? "Camera off" : rtcStatusText))
                                    .font(.system(size: 11.5, weight: .semibold))
                                    .foregroundColor(.white.opacity(0.65))
                            }
                            .padding(.bottom, 24)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)

                    // Right Half: You fallback
                    ZStack {
                        Color(hex: 0x151822)
                        if isVoice || camOff || !localHasVideo {
                            VStack(spacing: 10) {
                                KruzAvatar(initials: selfInitials, colorHex: 0x2E323B, avatarUrl: userAvatarUrl, size: 88, isSquare: isSelfSquare)
                                    .padding(4)
                                    .overlay(
                                        Group {
                                            if isSelfSquare {
                                                RoundedRectangle(cornerRadius: 24).stroke(selfSpeaking ? palette.emerald : Color.white.opacity(0.14), lineWidth: selfSpeaking ? 2.5 : 1.5)
                                            } else {
                                                Circle().stroke(selfSpeaking ? palette.emerald : Color.white.opacity(0.14), lineWidth: selfSpeaking ? 2.5 : 1.5)
                                            }
                                        }
                                    )
                                Text(micMuted ? "Muted" : (isVoice ? "Voice live" : "Camera off"))
                                    .font(.system(size: 11.5, weight: .semibold))
                                    .foregroundColor(.white.opacity(0.65))
                            }
                            .padding(.bottom, 24)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }

                // Transparent Live WebRTC 2-Sides Video Layer
                KruzRtcBridgeView(
                    roomKey: sess.roomKey,
                    mode: "call",
                    role: "caller",
                    displayName: displayName.isEmpty ? "Kruz Vibe" : displayName,
                    muted: micMuted,
                    camOn: !isVoice && !camOff,
                    speakerOn: true,
                    showVideoSurface: !isVoice && (remoteHasVideo || !camOff),
                    layoutMode: "vibe-split",
                    facingMode: frontCamera ? "user" : "environment",
                    onConnectionChange: { conn, _, status in
                        rtcConnected = conn
                        rtcStatusText = status
                    },
                    onSpeakingPeersChange: { ids in speakingIds = ids },
                    onRemoteVideoChange: { hasVid in remoteHasVideo = hasVid },
                    onLocalVideoChange: { hasVid in localHasVideo = hasVid }
                )
                .opacity(isVoice ? 0.01 : 1.0)
                .frame(maxWidth: isVoice ? 1 : .infinity, maxHeight: isVoice ? 1 : .infinity)

                // Identity Pills Overlay on BOTH Halves
                HStack(spacing: 1.5) {
                    // Peer Identity Pill
                    ZStack(alignment: .bottomLeading) {
                        LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom)
                            .frame(height: 82)
                            .allowsHitTesting(false)
                        VStack(alignment: .leading, spacing: 1) {
                            HStack(spacing: 3.5) {
                                Text(peer.isAnonymous ? "Anonymous" : peer.name)
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .lineLimit(1)
                                if !peer.isAnonymous && (peer.verified || peer.isOrg || peer.isGov) {
                                    KruzVerifiedBadge(size: 11.5, isOrg: peer.isOrg, isGov: peer.isGov, palette: palette)
                                }
                                if !peer.isAnonymous, let org = peer.affiliatedOrg, !org.isEmpty {
                                    KruzAffiliateBadge(orgName: org, avatarUrl: peer.affiliatedOrgAvatarUrl, size: 12, palette: palette)
                                }
                            }
                            Text(peer.isAnonymous ? peer.campus : "\(peer.handle.isEmpty ? "" : "@\(peer.handle) · ")\(peer.campus)")
                                .font(.system(size: 10))
                                .foregroundColor(.white.opacity(0.72))
                                .lineLimit(1)
                        }
                        .padding(.horizontal, 9)
                        .padding(.vertical, 5)
                        .background(RoundedRectangle(cornerRadius: 12).fill(Color(hex: 0x0A0C10).opacity(0.72)))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.white.opacity(0.12), lineWidth: 1))
                        .padding(8)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)

                    // Self Identity Pill
                    ZStack {
                        if micMuted {
                            VStack {
                                HStack {
                                    Spacer()
                                    Image(systemName: "mic.slash.fill")
                                        .font(.system(size: 12))
                                        .foregroundColor(Color(hex: 0xF87171))
                                        .frame(width: 28, height: 28)
                                        .background(Circle().fill(Color(hex: 0x0C0E13).opacity(0.78)))
                                        .overlay(Circle().stroke(Color.white.opacity(0.16), lineWidth: 1))
                                }
                                Spacer()
                            }
                            .padding(10)
                        }
                        VStack {
                            Spacer()
                            LinearGradient(colors: [.clear, .black.opacity(0.75)], startPoint: .top, endPoint: .bottom)
                                .frame(height: 82)
                                .allowsHitTesting(false)
                        }
                        VStack(alignment: .leading, spacing: 1) {
                            HStack(spacing: 3.5) {
                                Text(displayName.isEmpty ? "You" : displayName)
                                    .font(.system(size: 12.5, weight: .bold))
                                    .foregroundColor(.white)
                                    .lineLimit(1)
                                if userVerified || userIsOrg || userIsGov {
                                    KruzVerifiedBadge(size: 11.5, isOrg: userIsOrg, isGov: userIsGov, palette: palette)
                                }
                                if let org = userAffiliatedOrg, !org.isEmpty {
                                    KruzAffiliateBadge(orgName: org, avatarUrl: userAffiliatedOrgAvatarUrl, size: 12, palette: palette)
                                }
                                Text("You")
                                    .font(.system(size: 9.5, weight: .bold))
                                    .foregroundColor(.white.opacity(0.85))
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 1)
                                    .background(Capsule().fill(Color.white.opacity(0.14)))
                            }
                            if !cleanSelfHandle.isEmpty {
                                Text("@\(cleanSelfHandle) · \(campus)")
                                    .font(.system(size: 10))
                                    .foregroundColor(.white.opacity(0.72))
                                    .lineLimit(1)
                            }
                        }
                        .padding(.horizontal, 9)
                        .padding(.vertical, 5)
                        .background(RoundedRectangle(cornerRadius: 12).fill(Color(hex: 0x0A0C10).opacity(0.72)))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.white.opacity(0.12), lineWidth: 1))
                        .padding(8)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .clipped()

            Divider().background(Color.white.opacity(0.08))

            // Dedicated Bottom Whispers + Dock
            VStack(spacing: 10) {
                if !externalWhispers.isEmpty {
                    VStack(alignment: .leading, spacing: 5) {
                        ForEach(externalWhispers.suffix(3)) { w in
                            HStack {
                                if w.isMe { Spacer() }
                                Text(w.body)
                                    .font(.system(size: 13))
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(RoundedRectangle(cornerRadius: 14).fill(w.isMe ? palette.brand : Color(hex: 0x151821)))
                                if !w.isMe { Spacer() }
                            }
                        }
                    }
                }

                if chatOpen {
                    HStack(spacing: 8) {
                        TextField("Send ephemeral message...", text: $draft)
                            .font(.system(size: 14))
                            .foregroundColor(.white)
                        Button {
                            let txt = draft.trimmingCharacters(in: .whitespacesAndNewlines)
                            guard !txt.isEmpty else { return }
                            externalWhispers.append(VibeMessageItem(id: UUID().uuidString, sessionId: sess.id, senderId: currentUserId, isMe: true, body: txt, createdAt: "now"))
                            draft = ""
                            Task { _ = await KruzBackendClient.shared.sendVibeMessage(sessionId: sess.id, body: txt) }
                        } label: {
                            Image(systemName: "paperplane.fill").foregroundColor(palette.brand)
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 44)
                    .background(Capsule().fill(Color(hex: 0x151822)))
                    .overlay(Capsule().stroke(Color.white.opacity(0.14), lineWidth: 1))
                }

                HStack(spacing: 8) {
                    Button { micMuted.toggle() } label: {
                        Image(systemName: micMuted ? "mic.slash.fill" : "mic.fill")
                            .foregroundColor(.white)
                            .frame(width: 42, height: 42)
                            .background(micMuted ? Color.white.opacity(0.24) : Color.white.opacity(0.08))
                            .clipShape(Circle())
                    }
                    if !isVoice {
                        Button { camOff.toggle() } label: {
                            Image(systemName: camOff ? "video.slash.fill" : "video.fill")
                                .foregroundColor(.white)
                                .frame(width: 42, height: 42)
                                .background(camOff ? Color.white.opacity(0.24) : Color.white.opacity(0.08))
                                .clipShape(Circle())
                        }
                        Button { frontCamera.toggle() } label: {
                            Image(systemName: "arrow.triangle.2.circlepath.camera.fill")
                                .foregroundColor(.white)
                                .frame(width: 42, height: 42)
                                .background(Color.white.opacity(0.08))
                                .clipShape(Circle())
                        }
                    }
                    Button { chatOpen.toggle() } label: {
                        Image(systemName: "bubble.left.fill")
                            .foregroundColor(chatOpen ? palette.brand : .white)
                            .frame(width: 42, height: 42)
                            .background(chatOpen ? palette.brand.opacity(0.22) : Color.white.opacity(0.08))
                            .clipShape(Circle())
                    }
                    Button { endSession(reason: "ended", requeue: false) } label: {
                        Image(systemName: "phone.down.fill")
                            .foregroundColor(.white)
                            .frame(width: 42, height: 42)
                            .background(palette.crimson)
                            .clipShape(Circle())
                    }
                    Button { endSession(reason: "skipped", requeue: true) } label: {
                        HStack(spacing: 5) {
                            Text("Next").font(.system(size: 13.5, weight: .heavy))
                            Image(systemName: "arrow.right").font(.system(size: 12.5, weight: .bold))
                        }
                        .foregroundColor(.black)
                        .frame(maxWidth: .infinity)
                        .frame(height: 42)
                        .background(Color.white)
                        .clipShape(Capsule())
                    }
                }
            }
            .frame(maxWidth: layoutMode.isTabletOrWide ? 520 : .infinity)
            .padding(.horizontal, 14)
            .padding(.top, 12)
            .padding(.bottom, layoutMode.isTabletOrWide ? 12 : DesignTokens.bottomBarHeight + 12)
            .frame(maxWidth: .infinity)
            .background(bgObsidian)
        }
        .task(id: sess.id) {
            while phase == "connected" && !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                elapsedSec += 1
            }
        }
    }
}
