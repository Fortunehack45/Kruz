import SwiftUI
import AVFoundation

#if canImport(MediaPlayer)
import MediaPlayer
#endif

/// Space Replay Audio Player using AVPlayer + MPNowPlayingInfoCenter lockscreen controls & Dynamic Island.
struct KruzSpaceReplaySheet: View {
    let palette: KruzPalette
    let space: SpaceItem
    @Environment(\.dismiss) private var dismiss

    @State private var player: AVPlayer? = nil
    @State private var isPlaying = false
    @State private var currentSec: Double = 0
    @State private var durationSec: Double = 1
    @State private var timer: Timer? = nil
    @State private var errorMessage: String? = nil

    var body: some View {
        VStack(spacing: 20) {
            HStack {
                Text("Space Replay")
                    .font(.system(size: 17, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
                Button { dismiss() } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 32, height: 32)
                        .background(Circle().fill(palette.bgCard))
                }
            }

            VStack(spacing: 10) {
                KruzAvatar(initials: space.avatarOneInitials, colorHex: space.avatarOneColor, avatarUrl: space.hostAvatarUrl, size: 72, isSquare: space.hostIsSquare)
                Text(space.title)
                    .font(.system(size: 20, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                    .multilineTextAlignment(.center)
                Text("Hosted by \(space.hostName) · \(space.campus)")
                    .font(.system(size: 13))
                    .foregroundColor(palette.inkMuted)
            }
            .padding(.top, 12)

            if let errorMessage {
                VStack(spacing: 10) {
                    Text(errorMessage)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(palette.brand)
                        .multilineTextAlignment(.center)
                    Button("Retry") {
                        cleanupAudio()
                        setupAudio()
                    }
                    .font(.system(size: 13, weight: .bold))
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Capsule().fill(palette.brand))
                }
            }

            VStack(spacing: 6) {
                Slider(value: $currentSec, in: 0...max(1, durationSec)) { editing in
                    if !editing {
                        player?.seek(to: CMTime(seconds: currentSec, preferredTimescale: 600))
                    }
                }
                .tint(palette.brand)

                HStack {
                    Text(formatSec(currentSec))
                    Spacer()
                    Text(formatSec(durationSec))
                }
                .font(.system(size: 12).monospacedDigit())
                .foregroundColor(palette.inkMuted)
            }

            HStack(spacing: 28) {
                Button {
                    let target = max(0, currentSec - 15)
                    player?.seek(to: CMTime(seconds: target, preferredTimescale: 600))
                    currentSec = target
                } label: {
                    Image(systemName: "gobackward.15").font(.system(size: 24))
                }

                Button {
                    togglePlayback()
                } label: {
                    Image(systemName: isPlaying ? "pause.circle.fill" : "play.circle.fill")
                        .font(.system(size: 56))
                        .foregroundColor(palette.brand)
                }

                Button {
                    let target = min(durationSec, currentSec + 30)
                    player?.seek(to: CMTime(seconds: target, preferredTimescale: 600))
                    currentSec = target
                } label: {
                    Image(systemName: "goforward.30").font(.system(size: 24))
                }
            }
            .foregroundColor(palette.inkPrimary)

            Spacer()
        }
        .padding(20)
        .background(palette.bgCanvas)
        .onAppear { setupAudio() }
        .onDisappear { cleanupAudio() }
        .onReceive(NotificationCenter.default.publisher(for: .kruzPauseBackgroundMedia)) { _ in
            if isPlaying {
                player?.pause()
                isPlaying = false
                updateNowPlaying()
            }
        }
        .presentationDetents([.medium])
    }

    private func setupAudio() {
        errorMessage = nil
        durationSec = Double(max(1, space.durationSec ?? 180))
        guard let raw = space.audioUrl, let url = URL(string: raw) else {
            errorMessage = "No recording available for this Space"
            return
        }
        KruzCallSessionCoordinator.shared.configureAudioSession(speakerOn: true)
        let p = AVPlayer(url: url)
        player = p
        p.play()
        isPlaying = true
        registerRemoteCommands()
        updateNowPlaying()
        KruzLiveActivityManager.shared.startOrUpdateSpace(
            spaceId: space.id,
            title: space.title,
            hostName: space.hostName,
            listenersCount: space.peakListeners,
            isPlaying: true,
            isReplay: true,
            progress: 0,
            speakerLabel: "Replay"
        )
        timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { _ in
            if p.currentItem?.status == .failed {
                isPlaying = false
                errorMessage = "Could not play Space recording"
                timer?.invalidate()
                timer = nil
                return
            }
            guard let cur = p.currentItem?.currentTime().seconds, cur.isFinite else { return }
            currentSec = cur
            if let total = p.currentItem?.duration.seconds, total.isFinite && total > 0 {
                durationSec = max(durationSec, total)
            }
            KruzLiveActivityManager.shared.startOrUpdateSpace(
                spaceId: space.id,
                title: space.title,
                hostName: space.hostName,
                listenersCount: space.peakListeners,
                isPlaying: isPlaying,
                isReplay: true,
                progress: currentSec / max(1, durationSec),
                speakerLabel: "Replay"
            )
        }
    }

    private func togglePlayback() {
        guard let p = player else { return }
        if isPlaying { p.pause() } else { p.play() }
        isPlaying.toggle()
        updateNowPlaying()
    }

    private func registerRemoteCommands() {
        #if canImport(MediaPlayer)
        let cc = MPRemoteCommandCenter.shared()
        cc.playCommand.removeTarget(nil)
        cc.pauseCommand.removeTarget(nil)
        cc.togglePlayPauseCommand.removeTarget(nil)
        cc.skipBackwardCommand.removeTarget(nil)
        cc.skipForwardCommand.removeTarget(nil)

        cc.playCommand.isEnabled = true
        cc.playCommand.addTarget { _ in
            guard let p = player, !isPlaying else { return .commandFailed }
            p.play()
            isPlaying = true
            updateNowPlaying()
            return .success
        }
        cc.pauseCommand.isEnabled = true
        cc.pauseCommand.addTarget { _ in
            guard let p = player, isPlaying else { return .commandFailed }
            p.pause()
            isPlaying = false
            updateNowPlaying()
            return .success
        }
        cc.togglePlayPauseCommand.isEnabled = true
        cc.togglePlayPauseCommand.addTarget { _ in
            togglePlayback()
            return .success
        }
        cc.skipBackwardCommand.isEnabled = true
        cc.skipBackwardCommand.preferredIntervals = [15]
        cc.skipBackwardCommand.addTarget { _ in
            let target = max(0, currentSec - 15)
            player?.seek(to: CMTime(seconds: target, preferredTimescale: 600))
            currentSec = target
            updateNowPlaying()
            return .success
        }
        cc.skipForwardCommand.isEnabled = true
        cc.skipForwardCommand.preferredIntervals = [30]
        cc.skipForwardCommand.addTarget { _ in
            let target = min(durationSec, currentSec + 30)
            player?.seek(to: CMTime(seconds: target, preferredTimescale: 600))
            currentSec = target
            updateNowPlaying()
            return .success
        }
        #endif
    }

    private func clearRemoteCommands() {
        #if canImport(MediaPlayer)
        let cc = MPRemoteCommandCenter.shared()
        cc.playCommand.removeTarget(nil)
        cc.pauseCommand.removeTarget(nil)
        cc.togglePlayPauseCommand.removeTarget(nil)
        cc.skipBackwardCommand.removeTarget(nil)
        cc.skipForwardCommand.removeTarget(nil)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        #endif
    }

    private func updateNowPlaying() {
        #if canImport(MediaPlayer)
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [
            MPMediaItemPropertyTitle: space.title,
            MPMediaItemPropertyArtist: space.hostName,
            MPMediaItemPropertyAlbumTitle: "Kruz Spaces",
            MPMediaItemPropertyPlaybackDuration: durationSec,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: currentSec,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? 1.0 : 0.0,
        ]
        #endif
    }

    private func cleanupAudio() {
        timer?.invalidate()
        timer = nil
        player?.pause()
        player?.replaceCurrentItem(with: nil)
        player = nil
        clearRemoteCommands()
        KruzLiveActivityManager.shared.endSpace(spaceId: space.id)
    }

    private func formatSec(_ s: Double) -> String {
        let total = max(0, Int(s))
        return String(format: "%d:%02d", total / 60, total % 60)
    }
}
