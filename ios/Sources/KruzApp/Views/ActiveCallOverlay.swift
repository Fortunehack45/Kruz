import SwiftUI

/// Full-Screen Kruz Active Voice / Video / Group Call Overlay with WebRTC bridge,
/// mid-call Mutual Friend invite (excluding already-joined participants), CallKit & Dynamic Island.
struct ActiveCallOverlay: View {
    let call: KruzCallItem
    let friends: [MutualFriendEntry]
    let currentUserId: String
    let displayName: String
    @Binding var muted: Bool
    let onInviteFriend: (_ friendId: String) -> Void
    let onEndOrLeave: () -> Void
    let onToast: (String) -> Void

    @State private var camOn: Bool
    @State private var speakerOn: Bool
    @State private var showInviteSheet = false
    @State private var elapsedSec = 0
    @State private var rtcConnected = false
    @State private var rtcStatusText = "Connecting..."
    @State private var speakingIds: Set<String> = []
    @State private var startedAt = Date()
    @State private var callUUID = UUID()

    init(
        call: KruzCallItem,
        friends: [MutualFriendEntry],
        currentUserId: String,
        displayName: String,
        muted: Binding<Bool>,
        onInviteFriend: @escaping (_ friendId: String) -> Void,
        onEndOrLeave: @escaping () -> Void,
        onToast: @escaping (String) -> Void
    ) {
        self.call = call
        self.friends = friends
        self.currentUserId = currentUserId
        self.displayName = displayName
        self._muted = muted
        self.onInviteFriend = onInviteFriend
        self.onEndOrLeave = onEndOrLeave
        self.onToast = onToast
        _camOn = State(initialValue: call.callType == "video")
        _speakerOn = State(initialValue: call.callType == "video")
    }

    private var timerLabel: String {
        String(format: "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
    }

    private var headerTitle: String {
        if let gn = call.groupName, !gn.isEmpty { return gn }
        let others = call.participants.filter { $0.id != currentUserId }.map { $0.displayName }
        return others.isEmpty ? call.title : others.joined(separator: ", ")
    }

    private var invitableFriends: [MutualFriendEntry] {
        let joinedIds = Set(call.participants.map { $0.id })
        return friends.filter { !joinedIds.contains($0.id) }
    }

    var body: some View {
        ZStack {
            Color(hex: 0x0C0C0E).ignoresSafeArea()

            VStack(spacing: 0) {
                // Header card
                HStack(spacing: 12) {
                    callAvatarHeader
                    VStack(alignment: .leading, spacing: 2) {
                        Text(headerTitle)
                            .font(.system(size: 16.5, weight: .heavy))
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text("\(call.callType == "video" ? "Video" : "Voice") · \(timerLabel) · \(rtcStatusText)")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundColor(rtcConnected ? Color(hex: 0x22C55E) : Color(white: 0.62))
                            .lineLimit(1)
                    }
                    Spacer()
                    if !call.inviteCode.isEmpty {
                        Text(call.inviteCode)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(RoundedRectangle(cornerRadius: 8).fill(Color(hex: 0x222228)))
                    }
                }
                .padding(14)
                .background(RoundedRectangle(cornerRadius: 18).fill(Color(hex: 0x151518)))
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(Color.white.opacity(0.08), lineWidth: 1))
                .padding(.horizontal, 16)
                .padding(.top, 12)

                // Center WebRTC Stage
                ZStack {
                    KruzRtcBridgeView(
                        roomKey: "call:\(call.id)",
                        mode: "call",
                        role: "caller",
                        displayName: displayName.isEmpty ? "Kruz" : displayName,
                        muted: muted,
                        camOn: camOn,
                        speakerOn: speakerOn,
                        showVideoSurface: camOn,
                        onConnectionChange: { conn, _, status in
                            rtcConnected = conn
                            rtcStatusText = status
                            updateLiveActivity()
                        },
                        onSpeakingPeersChange: { ids in speakingIds = ids }
                    )
                    .opacity(camOn ? 1.0 : 0.01)
                    .frame(maxWidth: camOn ? .infinity : 1, maxHeight: camOn ? .infinity : 1)

                    if !camOn {
                        VStack(spacing: 22) {
                            LazyVGrid(columns: [GridItem(.adaptive(minimum: 110), spacing: 16)], spacing: 16) {
                                ForEach(call.participants) { part in
                                    let isSpeaking = speakingIds.contains(part.id)
                                    VStack(spacing: 8) {
                                        KruzAvatar(initials: String(part.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: part.avatarUrl, size: 74, isSquare: part.isSquareAvatar)
                                            .overlay(
                                                Group {
                                                    if part.isSquareAvatar {
                                                        RoundedRectangle(cornerRadius: 18).stroke(isSpeaking ? Color(hex: 0xFF5A36) : Color.white.opacity(0.16), lineWidth: isSpeaking ? 3 : 1.5)
                                                    } else {
                                                        Circle().stroke(isSpeaking ? Color(hex: 0xFF5A36) : Color.white.opacity(0.16), lineWidth: isSpeaking ? 3 : 1.5)
                                                    }
                                                }
                                            )
                                        Text(part.displayName)
                                            .font(.system(size: 13, weight: .bold))
                                            .foregroundColor(.white)
                                            .lineLimit(1)
                                        Text(part.status.capitalized)
                                            .font(.system(size: 11))
                                            .foregroundColor(Color(white: 0.58))
                                    }
                                }
                            }
                            .padding(.horizontal, 24)
                        }
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .padding(.vertical, 14)

                // Control Dock
                HStack(spacing: 14) {
                    controlBtn(icon: muted ? "mic.slash.fill" : "mic.fill", label: muted ? "Muted" : "Mute", active: muted) {
                        muted.toggle()
                        updateLiveActivity()
                    }
                    controlBtn(icon: camOn ? "video.fill" : "video.slash.fill", label: "Camera", active: camOn) {
                        camOn.toggle()
                        if camOn { speakerOn = true }
                        updateLiveActivity()
                    }
                    controlBtn(icon: speakerOn ? "speaker.wave.2.fill" : "speaker.fill", label: "Speaker", active: speakerOn) {
                        speakerOn.toggle()
                    }
                    controlBtn(icon: "person.badge.plus", label: "Add", active: false) {
                        showInviteSheet = true
                    }
                    Button {
                        KruzLiveActivityManager.shared.endCall(callId: call.id)
                        KruzCallSessionCoordinator.shared.endCallKitTransaction(callUUID: callUUID)
                        onEndOrLeave()
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: "phone.down.fill")
                                .font(.system(size: 20, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 54, height: 54)
                                .background(Circle().fill(Color.red))
                            Text("End")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundColor(.white.opacity(0.75))
                        }
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 22)
            }
        }
        .onAppear {
            startedAt = Date()
            updateLiveActivity()
            KruzCallSessionCoordinator.shared.startCallKitTransaction(
                callUUID: callUUID,
                handle: headerTitle,
                hasVideo: call.callType == "video"
            )
        }
        .onChange(of: muted) { _ in
            updateLiveActivity()
        }
        .onDisappear {
            KruzLiveActivityManager.shared.endCall(callId: call.id)
            KruzCallSessionCoordinator.shared.endCallKitTransaction(callUUID: callUUID)
        }
        .task(id: call.id) {
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                elapsedSec += 1
            }
        }
        .sheet(isPresented: $showInviteSheet) {
            NavigationStack {
                List {
                    if invitableFriends.isEmpty {
                        Text("All mutual friends are already in this call, or follow each other to invite directly.")
                            .foregroundColor(.secondary)
                    } else {
                        ForEach(invitableFriends) { fr in
                            Button {
                                onInviteFriend(fr.id)
                                showInviteSheet = false
                                onToast("Invited \(fr.displayName)")
                            } label: {
                                HStack(spacing: 10) {
                                    KruzAvatar(initials: String(fr.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: fr.avatarUrl, size: 36, isSquare: fr.isSquareAvatar)
                                    VStack(alignment: .leading) {
                                        Text(fr.displayName).font(.system(size: 14.5, weight: .bold))
                                        Text("@\(fr.handle)").font(.system(size: 12)).foregroundColor(.secondary)
                                    }
                                    Spacer()
                                    Text("Invite").font(.system(size: 12.5, weight: .bold)).foregroundColor(Color(hex: 0xFF5A36))
                                }
                            }
                        }
                    }
                }
                .navigationTitle("Add to Call")
                .toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Done") { showInviteSheet = false } } }
            }
            .presentationDetents([.medium])
        }
    }

    @ViewBuilder
    private var callAvatarHeader: some View {
        let kind = call.visualKind
        if kind == .group {
            KruzAvatar(initials: String(headerTitle.prefix(2)).uppercased(), colorHex: 0x23232A, avatarUrl: call.groupAvatarUrl, size: 40, isSquare: true)
        } else if kind == .multi && call.participants.count >= 2 {
            let p1 = call.participants[0]
            let p2 = call.participants[1]
            ZStack(alignment: .leading) {
                KruzAvatar(initials: String(p1.displayName.prefix(2)), colorHex: 0x2E323B, avatarUrl: p1.avatarUrl, size: 32, isSquare: p1.isSquareAvatar)
                KruzAvatar(initials: String(p2.displayName.prefix(2)), colorHex: 0x3F4450, avatarUrl: p2.avatarUrl, size: 32, isSquare: p2.isSquareAvatar)
                    .overlay(
                        Group {
                            if p2.isSquareAvatar {
                                RoundedRectangle(cornerRadius: 8).stroke(Color(hex: 0x151518), lineWidth: 2)
                            } else {
                                Circle().stroke(Color(hex: 0x151518), lineWidth: 2)
                            }
                        }
                    )
                    .offset(x: 20)
            }
            .frame(width: 54, height: 36, alignment: .leading)
        } else {
            let peer = call.participants.first(where: { $0.id != currentUserId }) ?? call.participants.first
            KruzAvatar(initials: String((peer?.displayName ?? headerTitle).prefix(2)).uppercased(), colorHex: 0x2E323B, avatarUrl: peer?.avatarUrl, size: 40, isSquare: peer?.isSquareAvatar ?? false)
        }
    }

    private func controlBtn(icon: String, label: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 4) {
                Image(systemName: icon)
                    .font(.system(size: 19, weight: .semibold))
                    .foregroundColor(active ? .black : .white)
                    .frame(width: 54, height: 54)
                    .background(Circle().fill(active ? Color.white : Color(hex: 0x1E1E23)))
                Text(label)
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundColor(.white.opacity(0.75))
            }
        }
        .buttonStyle(.plain)
    }

    private func updateLiveActivity() {
        let kindLabel = call.visualKind == .group ? "Group" : (camOn ? "Video" : "Voice")
        KruzLiveActivityManager.shared.startOrUpdateCall(
            callId: call.id,
            peerName: headerTitle,
            callKind: kindLabel,
            statusLabel: rtcConnected ? "Live" : "Connecting",
            isMuted: muted,
            isVideo: camOn,
            participantCount: max(2, call.participants.count),
            startedAt: startedAt
        )
    }
}
