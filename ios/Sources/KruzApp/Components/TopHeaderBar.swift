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

    private var glassButtonFill: Color {
        palette.isDark ? Color.white.opacity(0.10) : Color.black.opacity(0.06)
    }

    private var glassEdgeColor: Color {
        palette.isDark ? Color.white.opacity(0.09) : Color.black.opacity(0.08)
    }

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
                                .background(Circle().fill(glassButtonFill))
                                .overlay(Circle().stroke(glassEdgeColor, lineWidth: 0.5))
                        }
                        .accessibilityLabel("Search Kruz")
                    }

                    Button(action: onCompose) {
                        Image(systemName: "plus")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .frame(width: 34, height: 34)
                            .background(Circle().fill(glassButtonFill))
                            .overlay(Circle().stroke(glassEdgeColor, lineWidth: 0.5))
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
                                            .overlay(Circle().stroke(palette.bgCanvas, lineWidth: 1.5))
                                            .offset(x: 2, y: -1)
                                    }
                                }
                        }
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(glassButtonFill))
                        .overlay(Circle().stroke(glassEdgeColor, lineWidth: 0.5))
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
        .background {
            ZStack {
                Rectangle().fill(.regularMaterial)
                palette.bgCanvas.opacity(palette.isDark ? 0.44 : 0.50)
            }
            .ignoresSafeArea(edges: .top)
        }
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(glassEdgeColor)
                .frame(height: 0.5)
        }
    }
}
