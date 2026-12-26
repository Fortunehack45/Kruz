import SwiftUI

/// Kruz Breathe 60pt borderless bottom tab bar with soft pill indicator.
struct BottomTabBar: View {
    let palette: KruzPalette
    @Binding var activeTab: KruzTab
    let unreadMessages: Int
    var onSelectTab: ((KruzTab) -> Void)? = nil

    private var isFullBleedDark: Bool {
        activeTab == .reels || activeTab == .vibe
    }

    private var barBg: Color {
        isFullBleedDark ? .black : palette.bgCanvas
    }

    var body: some View {
        VStack(spacing: 0) {
            if isFullBleedDark {
                Rectangle()
                    .fill(Color.white.opacity(0.08))
                    .frame(height: 1)
            }

            HStack(spacing: 0) {
                ForEach(KruzTab.allCases) { tab in
                    let active = activeTab == tab
                    let tint: Color = active
                        ? (isFullBleedDark ? .white : palette.inkPrimary)
                        : (isFullBleedDark ? .white.opacity(0.60) : palette.inkMuted)

                    Button {
                        if let onSelectTab {
                            onSelectTab(tab)
                        } else {
                            activeTab = tab
                        }
                    } label: {
                        VStack(spacing: 2) {
                            ZStack(alignment: .topTrailing) {
                                Image(systemName: active ? "\(tab.systemIcon).fill" : tab.systemIcon)
                                    .font(.system(size: 19, weight: active ? .semibold : .regular))
                                    .foregroundColor(tint)
                                    .frame(width: 28, height: 26)

                                if tab == .chat && unreadMessages > 0 {
                                    Text(unreadMessages > 99 ? "99+" : "\(unreadMessages)")
                                        .font(.system(size: 8.5, weight: .bold))
                                        .foregroundColor(.white)
                                        .padding(.horizontal, 4)
                                        .padding(.vertical, 1)
                                        .background(Capsule().fill(palette.brand))
                                        .overlay(Capsule().stroke(barBg, lineWidth: 1.5))
                                        .offset(x: 2, y: -2)
                                }
                            }

                            Text(tab.label)
                                .font(.system(size: 10, weight: active ? .bold : .medium))
                                .foregroundColor(tint)
                        }
                        .accessibilityLabel(tab == .pulse ? "Home" : tab.label)
                        .frame(maxWidth: .infinity)
                        .frame(height: DesignTokens.bottomBarHeight)
                    }
                    .buttonStyle(.plain)
                }
            }
            .background(barBg)
        }
    }
}
