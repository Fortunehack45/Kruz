import SwiftUI

/// Kruz Breathe 56pt borderless editorial header (zero Liquid Glass, zero SOS dot).
struct TopHeaderBar: View {
    let palette: KruzPalette
    let activeTab: KruzTab
    var userName: String = "Kruz"
    var userAvatarUrl: String? = nil
    var isSquareAvatar: Bool = false
    var unreadNotifs: Int = 0
    var isScrolled: Bool = false
    let onOpenDrawer: () -> Void
    let onCompose: () -> Void
    var onSearch: (() -> Void)? = nil
    let onRightAction: () -> Void

    var body: some View {
        HStack {
            if activeTab == .pulse {
                HStack(spacing: 7) {
                    KruzLogoMark(size: 22)
                    (Text("kruz").foregroundColor(palette.inkPrimary)
                     + Text(".").foregroundColor(palette.brand))
                        .font(.system(size: 23, weight: .heavy))
                        .tracking(-1.1)
                }
            } else {
                Text(activeTab == .squads ? "Squads" : "Messages")
                    .font(.system(size: 21, weight: .heavy))
                    .tracking(-0.6)
                    .foregroundColor(palette.inkPrimary)
            }

            Spacer()

            HStack(spacing: 8) {
                if activeTab == .pulse || activeTab == .squads {
                    if activeTab == .pulse {
                        Button(action: { onSearch?() }) {
                            Image(systemName: "magnifyingglass")
                                .font(.system(size: 15, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .frame(width: 34, height: 34)
                                .background(Circle().fill(palette.bgCard))
                        }
                        .accessibilityLabel("Search Kruz")
                    }

                    Button(action: onCompose) {
                        Image(systemName: "plus")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(palette.bgCard))
                    }
                    .accessibilityLabel(activeTab == .squads ? "Create thread" : "Create post")

                    Button(action: onRightAction) {
                        ZStack {
                            Image(systemName: activeTab == .pulse ? "bell" : "magnifyingglass")
                                .font(.system(size: 16, weight: activeTab == .pulse ? .regular : .bold))
                                .foregroundColor(palette.inkPrimary)
                                .overlay(alignment: .topTrailing) {
                                    if activeTab == .pulse && unreadNotifs > 0 {
                                        Circle()
                                            .fill(palette.brand)
                                            .frame(width: 8, height: 8)
                                            .overlay(Circle().stroke(palette.bgCard, lineWidth: 1.5))
                                            .offset(x: 2, y: -1)
                                    }
                                }
                        }
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                    }
                    .accessibilityLabel(activeTab == .pulse ? "Notifications" : "Search")
                }

                Button(action: onOpenDrawer) {
                    KruzAvatar(
                        initials: String((userName.isEmpty ? "K" : userName).prefix(2)).uppercased(),
                        colorHex: 0x2E323B,
                        avatarUrl: userAvatarUrl,
                        size: 34,
                        isSquare: isSquareAvatar
                    )
                }
                .accessibilityLabel("Open menu")
            }
        }
        .padding(.horizontal, 16)
        .frame(height: DesignTokens.topBarHeight)
        .background(palette.bgCanvas)
        .overlay(alignment: .bottom) {
            LinearGradient(
                stops: [
                    .init(color: palette.bgCanvas, location: 0.000),
                    .init(color: palette.bgCanvas.opacity(0.738), location: 0.190),
                    .init(color: palette.bgCanvas.opacity(0.541), location: 0.340),
                    .init(color: palette.bgCanvas.opacity(0.382), location: 0.470),
                    .init(color: palette.bgCanvas.opacity(0.278), location: 0.565),
                    .init(color: palette.bgCanvas.opacity(0.194), location: 0.650),
                    .init(color: palette.bgCanvas.opacity(0.126), location: 0.730),
                    .init(color: palette.bgCanvas.opacity(0.075), location: 0.802),
                    .init(color: palette.bgCanvas.opacity(0.042), location: 0.861),
                    .init(color: palette.bgCanvas.opacity(0.021), location: 0.910),
                    .init(color: palette.bgCanvas.opacity(0.008), location: 0.952),
                    .init(color: palette.bgCanvas.opacity(0.002), location: 0.982),
                    .init(color: .clear, location: 1.000),
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(height: 22)
            .offset(y: 22)
            .opacity(isScrolled ? 1 : 0)
            .animation(.easeInOut(duration: 0.18), value: isScrolled)
            .allowsHitTesting(false)
        }
    }
}
