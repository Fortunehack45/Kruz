import SwiftUI
import AVFoundation
import AudioToolbox

/// Full-screen incoming call overlay with caller/group avatars, looping ringtone alert, and Accept / Decline actions.
struct IncomingCallOverlay: View {
    let call: KruzCallItem
    let currentUserId: String
    let onAccept: () -> Void
    let onDecline: () -> Void

    @State private var ringTimer: Timer? = nil

    private func startRinging() {
        stopRinging()
        #if os(iOS)
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetooth])
            try session.setActive(true)
        } catch {
            // Continue with system alert sound fallback
        }
        AudioServicesPlaySystemSound(1005)
        AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        ringTimer = Timer.scheduledTimer(withTimeInterval: 2.5, repeats: true) { _ in
            AudioServicesPlaySystemSound(1005)
            AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)
        }
        #endif
    }

    private func stopRinging() {
        ringTimer?.invalidate()
        ringTimer = nil
    }

    private var titleText: String {
        if let gn = call.groupName, !gn.isEmpty { return gn }
        let peer = call.participants.first(where: { $0.id != currentUserId }) ?? call.participants.first
        return peer?.displayName ?? call.title
    }

    private var avatarUrl: String? {
        if let ga = call.groupAvatarUrl, !ga.isEmpty { return ga }
        let peer = call.participants.first(where: { $0.id != currentUserId }) ?? call.participants.first
        return peer?.avatarUrl
    }

    var body: some View {
        ZStack {
            Color(hex: 0x0C0C0E).ignoresSafeArea()
            VStack(spacing: 24) {
                Spacer()
                let isSquareCall = call.visualKind == .group || ((call.participants.first(where: { $0.id != currentUserId }) ?? call.participants.first)?.isSquareAvatar ?? false)
                KruzAvatar(
                    initials: String(titleText.prefix(2)).uppercased(),
                    colorHex: 0x2E323B,
                    avatarUrl: avatarUrl,
                    size: 108,
                    isSquare: isSquareCall
                )
                .overlay(
                    RoundedRectangle(cornerRadius: isSquareCall ? 26 : 54)
                        .stroke(Color(hex: 0xFF5A36), lineWidth: 3)
                )

                VStack(spacing: 6) {
                    Text(titleText)
                        .font(.system(size: 26, weight: .heavy))
                        .foregroundColor(.white)
                    Text("Incoming Kruz \(call.callType == "video" ? "Video" : "Voice") Call")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundColor(.white.opacity(0.72))
                }

                Spacer()

                HStack(spacing: 48) {
                    Button(action: { stopRinging(); onDecline() }) {
                        VStack(spacing: 8) {
                            Image(systemName: "phone.down.fill")
                                .font(.system(size: 24, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 68, height: 68)
                                .background(Circle().fill(Color.red))
                            Text("Decline")
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(.white.opacity(0.85))
                        }
                    }
                    .buttonStyle(.plain)

                    Button(action: { stopRinging(); onAccept() }) {
                        VStack(spacing: 8) {
                            Image(systemName: call.callType == "video" ? "video.fill" : "phone.fill")
                                .font(.system(size: 24, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 68, height: 68)
                                .background(Circle().fill(Color(hex: 0x22C55E)))
                            Text("Accept")
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(.white.opacity(0.85))
                        }
                    }
                    .buttonStyle(.plain)
                }
                .padding(.bottom, 48)
            }
        }
        .onAppear { startRinging() }
        .onDisappear { stopRinging() }
    }
}
