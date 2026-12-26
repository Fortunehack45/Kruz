import SwiftUI

/// Full-bleed editorial VibeMatch v26 (ZERO Liquid Glass / ultraThinMaterial, ZERO radar rings, ZERO glowing shields).
struct VibeMatchView: View {
    let palette: KruzPalette
    let campus: String
    @State private var phase: String = "lobby" // lobby | matching | connected
    @State private var mode: String = "video"  // video | voice
    @State private var peerIndex = 0
    @State private var privacyVeil = false
    @State private var activeTopic = "Any"
    @State private var panicFrozen = false
    @State private var micMuted = false
    @State private var splitScreen = false
    @State private var elapsedSec = 0
    @State private var icebreakerMsg: String? = nil

    private let topics = ["Any", "Late Night", "Music", "Tech", "Study", "Banter"]
    private let bgObsidian = Color(red: 0.043, green: 0.047, blue: 0.059)

    private var peer: VibePeerItem? {
        guard !KruzConfig.vibePeers.isEmpty else { return nil }
        return KruzConfig.vibePeers[peerIndex % KruzConfig.vibePeers.count]
    }

    private func startMatching() {
        phase = "matching"
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.55) {
            if phase == "matching" {
                elapsedSec = 0
                panicFrozen = false
                icebreakerMsg = nil
                phase = "connected"
            }
        }
    }

    private var timerString: String {
        String(format: "%02d:%02d", elapsedSec / 60, elapsedSec % 60)
    }

    var body: some View {
        ZStack {
            bgObsidian.ignoresSafeArea()

            if phase == "lobby" {
                ZStack {
                    if mode == "voice" {
                        VStack(spacing: 16) {
                            KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 96)
                                .padding(4)
                                .overlay(Circle().stroke(Color.white.opacity(0.14), lineWidth: 1.5))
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
                        Color(red: 0.08, green: 0.09, blue: 0.12)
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
                        // Top bar
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("VibeMatch").font(.system(size: 19, weight: .heavy)).foregroundColor(.white)
                                HStack(spacing: 5) {
                                    Circle().fill(palette.emerald).frame(width: 6, height: 6)
                                    Text("Live · All Regions").font(.system(size: 12, weight: .medium)).foregroundColor(.white.opacity(0.82))
                                }
                            }
                            Spacer()
                            HStack(spacing: 8) {
                                if mode == "video" {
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
                                Image(systemName: "slider.horizontal.3")
                                    .font(.system(size: 15))
                                    .foregroundColor(.white)
                                    .frame(width: 38, height: 38)
                                    .background(Color.black.opacity(0.55))
                                    .overlay(Circle().stroke(Color.white.opacity(0.12), lineWidth: 1))
                                    .clipShape(Circle())
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.top, 14)

                        Spacer()

                        // Bottom controls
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
                        .padding(.bottom, 18)
                    }
                }
            } else if phase == "matching" {
                VStack(spacing: 16) {
                    ZStack {
                        Circle().stroke(Color.white.opacity(0.10), lineWidth: 2).frame(width: 96, height: 96)
                        ProgressView().tint(palette.brand).scaleEffect(1.15)
                        KruzAvatar(initials: "K", colorHex: 0x2E323B, imageName: nil, size: 76)
                    }
                    Text("Finding someone...").font(.system(size: 17, weight: .heavy)).foregroundColor(.white)
                    Text("All Regions · \(activeTopic)").font(.system(size: 13)).foregroundColor(.white.opacity(0.65))
                    Button("Cancel") { phase = "lobby" }
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundColor(.white)
                        .padding(.horizontal, 24).padding(.vertical, 10)
                        .overlay(Capsule().stroke(Color.white.opacity(0.22), lineWidth: 1))
                }
            } else {
                ZStack {
                    if panicFrozen {
                        VStack(spacing: 10) {
                            Image(systemName: "exclamationmark.shield.fill").font(.system(size: 42)).foregroundColor(palette.crimson)
                            Text("Feed Frozen").font(.system(size: 17, weight: .bold)).foregroundColor(.white)
                        }
                    } else if mode == "voice" {
                        VStack(spacing: 16) {
                            KruzAvatar(initials: peer.initials, colorHex: peer.accentHex, imageName: peer.avatarImage, size: 100)
                                .overlay(Circle().stroke(palette.brand, lineWidth: 2))
                            Text(peer.name).font(.system(size: 20, weight: .heavy)).foregroundColor(.white)
                            Text("\(peer.campus) · \(timerString)").font(.system(size: 13.5)).foregroundColor(.white.opacity(0.72))
                        }
                    } else if splitScreen {
                        VStack(spacing: 2) {
                            Group {
                                if let pImg = peer.posterImage { KruzBannerImage(name: pImg) } else { Color(red: 0.09, green: 0.10, blue: 0.13) }
                            }.frame(maxWidth: .infinity, maxHeight: .infinity).clipped()
                            Color(red: 0.08, green: 0.09, blue: 0.12).frame(maxWidth: .infinity, maxHeight: .infinity).clipped()
                        }
                        .ignoresSafeArea()
                        .onTapGesture { splitScreen = false }
                    } else {
                        Group {
                            if let pImg = peer.posterImage { KruzBannerImage(name: pImg) } else { Color(red: 0.09, green: 0.10, blue: 0.13) }
                        }.ignoresSafeArea()
                        LinearGradient(colors: [.black.opacity(0.55), .clear, .black.opacity(0.82)], startPoint: .top, endPoint: .bottom).ignoresSafeArea()
                    }

                    VStack {
                        HStack {
                            HStack(spacing: 9) {
                                KruzAvatar(initials: peer.initials, colorHex: peer.accentHex, imageName: peer.avatarImage, size: 34)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(peer.name).font(.system(size: 14, weight: .heavy)).foregroundColor(.white)
                                    Text("\(peer.campus) · \(timerString)").font(.system(size: 11.5)).foregroundColor(.white.opacity(0.80))
                                }
                            }
                            Spacer()
                            Button { panicFrozen = true; micMuted = true } label: {
                                Image(systemName: "flag.fill").foregroundColor(.white).frame(width: 34, height: 34).background(Color.black.opacity(0.6)).clipShape(Circle())
                            }
                        }
                        .padding(.horizontal, 14).padding(.top, 14)

                        if mode == "video" && !splitScreen && !panicFrozen {
                            HStack {
                                Spacer()
                                Button { splitScreen = true } label: {
                                    RoundedRectangle(cornerRadius: 16).fill(Color(red: 0.12, green: 0.13, blue: 0.16))
                                        .frame(width: 84, height: 116)
                                        .clipShape(RoundedRectangle(cornerRadius: 16))
                                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.white.opacity(0.8), lineWidth: 1.5))
                                }
                                .buttonStyle(.plain)
                            }
                            .padding(.trailing, 14).padding(.top, 8)
                        }

                        Spacer()

                        if !panicFrozen {
                            HStack {
                                Label("Prompt: \(icebreakerMsg ?? peer.icebreakers.first ?? "Say hi")", systemImage: "bubble.left")
                                    .font(.system(size: 12, weight: .medium)).foregroundColor(.white)
                                    .padding(.horizontal, 13).padding(.vertical, 7)
                                    .background(Color.black.opacity(0.76))
                                    .overlay(Capsule().stroke(Color.white.opacity(0.12), lineWidth: 1))
                                    .clipShape(Capsule())
                                Spacer()
                            }
                            .padding(.horizontal, 14).padding(.bottom, 10)
                        }

                        HStack(spacing: 10) {
                            Button { micMuted.toggle() } label: {
                                Image(systemName: micMuted ? "mic.slash.fill" : "mic.fill").foregroundColor(.white).frame(width: 44, height: 44).background(micMuted ? Color.white.opacity(0.24) : Color.black.opacity(0.68)).clipShape(Circle())
                            }
                            Button { phase = "lobby"; splitScreen = false } label: {
                                Image(systemName: "phone.down.fill").foregroundColor(.white).frame(width: 44, height: 44).background(palette.crimson).clipShape(Circle())
                            }
                            Button { peerIndex += 1; startMatching() } label: {
                                HStack(spacing: 6) {
                                    Text("Next").font(.system(size: 14, weight: .heavy))
                                    Image(systemName: "arrow.right").font(.system(size: 13, weight: .bold))
                                }
                                .foregroundColor(.black).frame(maxWidth: .infinity).frame(height: 44).background(Color.white).clipShape(Capsule())
                            }
                        }
                        .padding(.horizontal, 14).padding(.bottom, 18)
                    }
                }
                .task(id: phase) {
                    while phase == "connected" && !Task.isCancelled {
                        try? await Task.sleep(nanoseconds: 1_000_000_000)
                        elapsedSec += 1
                    }
                }
            }
        }
    }
}
