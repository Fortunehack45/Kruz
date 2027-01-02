import SwiftUI
#if canImport(MediaPlayer)
import MediaPlayer
#endif

/// X-style Create / Schedule Space Sheet + Live Audio Space Room (`KruzRtcBridgeView` + Dynamic Island).
struct KruzCreateSpaceSheet: View {
    let palette: KruzPalette
    let campus: String
    let onCreated: (_ space: SpaceItem?) -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var title = ""
    @State private var topic = "General"
    @State private var postBody = ""
    @State private var recordSpace = true
    @State private var isScheduled = false
    @State private var scheduledDate = Date().addingTimeInterval(3600)
    @State private var submitting = false

    private let topics = ["General", "Campus", "Tech", "Music", "Sports", "Crypto & KZ", "Night Talk", "Study"]

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Picker("Timing", selection: $isScheduled) {
                        Text("Start now").tag(false)
                        Text("Schedule").tag(true)
                    }
                    .pickerStyle(.segmented)

                    TextField("Name your Space...", text: $title)
                    Picker("Topic", selection: $topic) {
                        ForEach(topics, id: \.self) { t in Text(t).tag(t) }
                    }
                    if isScheduled {
                        DatePicker("Date & Time", selection: $scheduledDate, in: Date().addingTimeInterval(120)..., displayedComponents: [.date, .hourAndMinute])
                    }
                    Toggle("Record Space for Replay", isOn: $recordSpace)
                        .tint(palette.brand)
                }
                Section("Announce on Pulse (Optional)") {
                    TextField("Share a note to invite listeners...", text: $postBody, axis: .vertical)
                        .lineLimit(2...5)
                }
            }
            .navigationTitle("Kruz Space")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isScheduled ? "Schedule" : "Go Live") {
                        submit()
                    }
                    .disabled(title.trimmingCharacters(in: .whitespaces).count < 2 || submitting)
                }
            }
        }
    }

    private func submit() {
        let cleanTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleanTitle.count >= 2, !submitting else { return }
        submitting = true
        let iso = isScheduled ? ISO8601DateFormatter().string(from: scheduledDate) : nil
        let bodyText = postBody.trimmingCharacters(in: .whitespacesAndNewlines)
        Task {
            let res = await KruzBackendClient.shared.createSpace(
                title: cleanTitle,
                topic: topic,
                campus: campus,
                scheduledForIso: iso,
                recordSpace: recordSpace,
                postBody: bodyText.isEmpty ? nil : bodyText
            )
            await MainActor.run {
                submitting = false
                switch res {
                case .success(let obj):
                    let space = KruzSupabaseDataService.parseSpaceItem(obj)
                    onToast(isScheduled ? "Space scheduled" : "Space is live!")
                    onCreated(space)
                    dismiss()
                case .failure(let err):
                    onToast(KruzErrorFormatter.friendly(error: err))
                }
            }
        }
    }
}

struct KruzSpaceRoomSheet: View {
    let palette: KruzPalette
    @Binding var space: SpaceItem
    @Binding var muted: Bool
    let currentUserId: String
    let displayName: String
    let onEndOrLeave: () -> Void
    let onToast: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var handRaised = false
    @State private var chatDraft = ""
    @State private var messages: [(id: String, author: String, text: String)] = []
    @State private var rtcConnected = false
    @State private var rtcStatus = "Connecting audio..."
    @State private var speakingIds: Set<String> = []
    @State private var stopUploadNonce = 0
    @State private var isSavingReplay = false
    @State private var pendingEndAfterSave = false
    @State private var finishFallbackTask: Task<Void, Never>? = nil

    private var isHost: Bool { !currentUserId.isEmpty && space.hostId == currentUserId }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Circle().fill(palette.brand).frame(width: 8, height: 8)
                        Text("LIVE SPACE · \(space.topic.uppercased())")
                            .font(.system(size: 11, weight: .heavy))
                            .foregroundColor(palette.brand)
                    }
                    Text(space.title)
                        .font(.system(size: 18, weight: .heavy))
                        .foregroundColor(palette.inkPrimary)
                        .lineLimit(2)
                }
                Spacer()
                Button { dismiss() } label: {
                    Image(systemName: "chevron.down")
                        .font(.system(size: 15, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
            }
            .padding(16)

            // Hidden WebRTC audio bridge
            KruzRtcBridgeView(
                roomKey: "space:\(space.id)",
                mode: "space",
                role: isHost ? "speaker" : "listener",
                displayName: displayName.isEmpty ? "Kruz" : displayName,
                muted: muted,
                camOn: false,
                speakerOn: true,
                showVideoSurface: false,
                recordEnabled: space.recordSpace && isHost,
                spaceId: space.id,
                stopAndUploadNonce: stopUploadNonce,
                onConnectionChange: { conn, _, status in
                    rtcConnected = conn
                    rtcStatus = status
                },
                onSpeakingPeersChange: { ids in speakingIds = ids },
                onRecordingFinished: { url, dur in
                    finishFallbackTask?.cancel()
                    finishFallbackTask = nil
                    Task {
                        if let url, !url.isEmpty {
                            _ = await KruzBackendClient.shared.saveSpaceRecording(spaceId: space.id, audioUrl: url, durationSec: dur)
                            await MainActor.run { onToast("Space replay saved") }
                        } else if pendingEndAfterSave {
                            await MainActor.run { onToast("Space ended · No audio was captured") }
                        }
                        if pendingEndAfterSave {
                            _ = await KruzBackendClient.shared.endSpace(spaceId: space.id)
                            await MainActor.run {
                                isSavingReplay = false
                                pendingEndAfterSave = false
                                KruzLiveActivityManager.shared.endSpace(spaceId: space.id)
                                onEndOrLeave()
                                dismiss()
                            }
                        }
                    }
                }
            )
            .frame(width: 1, height: 1)
            .opacity(0.01)

            Text("\(space.listeners) listening · \(rtcStatus)")
                .font(.system(size: 12.5, weight: .semibold))
                .foregroundColor(rtcConnected ? palette.emerald : palette.inkMuted)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 16)

            // Speakers Grid
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 90), spacing: 14)], spacing: 14) {
                ForEach(space.speakers) { sp in
                    VStack(spacing: 6) {
                        KruzAvatar(initials: sp.initials, colorHex: sp.colorHex, avatarUrl: sp.avatarUrl, size: 58, isSquare: sp.isSquare)
                            .overlay(
                                Group {
                                    if sp.isSquare {
                                        RoundedRectangle(cornerRadius: 14).stroke(sp.speaking || !speakingIds.isEmpty ? palette.brand : Color.clear, lineWidth: 2.5)
                                    } else {
                                        Circle().stroke(sp.speaking || !speakingIds.isEmpty ? palette.brand : Color.clear, lineWidth: 2.5)
                                    }
                                }
                            )
                        Text(sp.name).font(.system(size: 13, weight: .bold)).foregroundColor(palette.inkPrimary).lineLimit(1)
                        Text(sp.role).font(.system(size: 11)).foregroundColor(palette.inkMuted)
                    }
                }
            }
            .padding(16)

            Divider().overlay(palette.borderHairline)

            // Live Chat
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 8) {
                    ForEach(messages, id: \.id) { m in
                        HStack(alignment: .top, spacing: 6) {
                            Text(m.author).font(.system(size: 12.5, weight: .bold)).foregroundColor(palette.brand)
                            Text(m.text).font(.system(size: 13)).foregroundColor(palette.inkPrimary)
                        }
                    }
                }
                .padding(14)
            }

            // Bottom Controls
            VStack(spacing: 10) {
                HStack(spacing: 8) {
                    TextField("Say something in this Space...", text: $chatDraft)
                        .font(.system(size: 14))
                        .padding(.horizontal, 14)
                        .frame(height: 40)
                        .background(Capsule().fill(palette.bgCard))
                    Button {
                        let txt = chatDraft.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !txt.isEmpty else { return }
                        messages.append((UUID().uuidString, "You", txt))
                        chatDraft = ""
                        Task { _ = await KruzBackendClient.shared.sendSpaceMessage(spaceId: space.id, body: txt) }
                    } label: {
                        Image(systemName: "arrow.up")
                            .font(.system(size: 14, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 36, height: 36)
                            .background(Circle().fill(palette.brand))
                    }
                }

                HStack(spacing: 10) {
                    if isHost {
                        Button {
                            muted.toggle()
                            Task { _ = await KruzBackendClient.shared.setSpaceMute(spaceId: space.id, muted: muted) }
                        } label: {
                            Label(muted ? "Muted" : "Mic On", systemImage: muted ? "mic.slash.fill" : "mic.fill")
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 44)
                                .background(Capsule().fill(muted ? palette.bgCard : palette.brand))
                        }
                    } else {
                        Button {
                            handRaised.toggle()
                            Task { _ = await KruzBackendClient.shared.toggleSpaceHand(spaceId: space.id, raised: handRaised) }
                        } label: {
                            Label(handRaised ? "Hand Raised" : "Request Mic", systemImage: "hand.raised.fill")
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(maxWidth: .infinity)
                                .frame(height: 44)
                                .background(Capsule().fill(handRaised ? palette.brand.opacity(0.2) : palette.bgCard))
                        }
                    }

                    Button {
                        Task { _ = await KruzBackendClient.shared.sendSpaceReaction(spaceId: space.id, emoji: "🔥") }
                        onToast("Reacted 🔥")
                    } label: {
                        Text("🔥")
                            .frame(width: 44, height: 44)
                            .background(Circle().fill(palette.bgCard))
                    }

                    Button {
                        if isSavingReplay { return }
                        if isHost && space.recordSpace {
                            isSavingReplay = true
                            pendingEndAfterSave = true
                            stopUploadNonce += 1
                            finishFallbackTask?.cancel()
                            finishFallbackTask = Task {
                                try? await Task.sleep(nanoseconds: 12_000_000_000)
                                guard !Task.isCancelled else { return }
                                await MainActor.run {
                                    guard pendingEndAfterSave else { return }
                                    pendingEndAfterSave = false
                                    isSavingReplay = false
                                    Task { _ = await KruzBackendClient.shared.endSpace(spaceId: space.id) }
                                    KruzLiveActivityManager.shared.endSpace(spaceId: space.id)
                                    clearSpaceNowPlaying()
                                    onEndOrLeave()
                                    dismiss()
                                }
                            }
                        } else {
                            if isHost {
                                Task { _ = await KruzBackendClient.shared.endSpace(spaceId: space.id) }
                            } else {
                                Task { _ = await KruzBackendClient.shared.leaveSpace(spaceId: space.id) }
                            }
                            KruzLiveActivityManager.shared.endSpace(spaceId: space.id)
                            clearSpaceNowPlaying()
                            onEndOrLeave()
                            dismiss()
                        }
                    } label: {
                        Text(isSavingReplay ? "Saving..." : (isHost ? "End Space" : "Leave"))
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 18)
                            .frame(height: 44)
                            .background(Capsule().fill(palette.crimson))
                    }
                    .disabled(isSavingReplay)
                }
            }
            .padding(14)
            .background(palette.bgSubtle)
        }
        .background(palette.bgCanvas)
        .onAppear {
            KruzCallSessionCoordinator.shared.configureAudioSession(speakerOn: true)
            registerSpaceRemoteCommands()
            updateSpaceNowPlaying(listeners: space.listeners, isMutedNow: muted)
            KruzLiveActivityManager.shared.startOrUpdateSpace(
                spaceId: space.id,
                title: space.title,
                hostName: space.hostName,
                listenersCount: space.listeners,
                isPlaying: true,
                isReplay: false,
                speakerLabel: isHost ? "Hosting" : "Listening",
                isMuted: muted,
                isHost: isHost
            )
            Task { _ = await KruzBackendClient.shared.joinSpace(spaceId: space.id) }
        }
        .onChange(of: muted) { newMuted in
            updateSpaceNowPlaying(listeners: space.listeners, isMutedNow: newMuted)
            KruzLiveActivityManager.shared.startOrUpdateSpace(
                spaceId: space.id,
                title: space.title,
                hostName: space.hostName,
                listenersCount: space.listeners,
                isPlaying: true,
                isReplay: false,
                speakerLabel: isHost ? "Hosting" : "Listening",
                isMuted: newMuted,
                isHost: isHost
            )
        }
        .onChange(of: space.listeners) { newCount in
            updateSpaceNowPlaying(listeners: newCount, isMutedNow: muted)
            KruzLiveActivityManager.shared.startOrUpdateSpace(
                spaceId: space.id,
                title: space.title,
                hostName: space.hostName,
                listenersCount: newCount,
                isPlaying: true,
                isReplay: false,
                speakerLabel: isHost ? "Hosting" : "Listening",
                isMuted: muted,
                isHost: isHost
            )
        }
    }

    private func updateSpaceNowPlaying(listeners: Int, isMutedNow: Bool) {
        #if canImport(MediaPlayer)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [
            MPMediaItemPropertyTitle: space.title,
            MPMediaItemPropertyArtist: "\(space.hostName) · \(listeners) listening\(isHost && isMutedNow ? " · Muted" : "")",
            MPMediaItemPropertyAlbumTitle: "Kruz Spaces",
            MPNowPlayingInfoPropertyIsLiveStream: true,
            MPNowPlayingInfoPropertyPlaybackRate: 1.0,
        ]
        #endif
    }

    private func registerSpaceRemoteCommands() {
        #if canImport(MediaPlayer)
        let cc = MPRemoteCommandCenter.shared()
        cc.togglePlayPauseCommand.removeTarget(nil)
        cc.togglePlayPauseCommand.isEnabled = true
        cc.togglePlayPauseCommand.addTarget { _ in
            if isHost {
                muted.toggle()
                let nextMuted = muted
                Task { _ = await KruzBackendClient.shared.setSpaceMute(spaceId: space.id, muted: nextMuted) }
                updateSpaceNowPlaying(listeners: space.listeners, isMutedNow: nextMuted)
            }
            return .success
        }
        #endif
    }

    private func clearSpaceNowPlaying() {
        #if canImport(MediaPlayer)
        MPRemoteCommandCenter.shared().togglePlayPauseCommand.removeTarget(nil)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        #endif
    }
}
