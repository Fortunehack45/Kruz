import SwiftUI

public enum KruzLayoutMode: Equatable {
    case compact   // < 640pt (iPhone, iPad Slide Over, 1/3 Split View)
    case medium    // 640..<960pt (iPad Portrait, 1/2 Split View)
    case expanded  // >= 960pt (iPad Landscape, Stage Manager wide)

    public var isTabletOrWide: Bool { self != .compact }
}

private struct KruzLayoutModeKey: EnvironmentKey {
    static let defaultValue: KruzLayoutMode = .compact
}

public extension EnvironmentValues {
    var kruzLayoutMode: KruzLayoutMode {
        get { self[KruzLayoutModeKey.self] }
        set { self[KruzLayoutModeKey.self] = newValue }
    }
}

public func resolveKruzLayoutMode(
    width: CGFloat,
    horizontalSizeClass: UserInterfaceSizeClass?,
    verticalSizeClass: UserInterfaceSizeClass? = nil
) -> KruzLayoutMode {
    if verticalSizeClass == .compact { return .compact }
    if width <= 1 && horizontalSizeClass == .regular { return .medium }
    if width >= 960 { return .expanded }
    if width >= 640 { return .medium }
    if horizontalSizeClass == .regular && width >= 600 { return .medium }
    return .compact
}

/// Persistent iPad navigation rail (76pt icon rail on .medium, 236pt sidebar on .expanded).
struct KruzAdaptiveNavigationRail: View {
    let palette: KruzPalette
    let mode: KruzLayoutMode
    @Binding var activeTab: KruzTab
    let userName: String
    let userHandle: String
    let userAvatarUrl: String?
    let isSquareAvatar: Bool
    let campus: String
    let unreadChats: Int
    let unreadNotifs: Int
    var draftsCount: Int = 0
    let kzBalance: Double
    var activeDestination: String = ""
    var onOpenSpaces: (() -> Void)? = nil
    let onSelectTab: (KruzTab) -> Void
    let onCompose: () -> Void
    let onOpenSearch: () -> Void
    let onOpenNotifications: () -> Void
    let onOpenCalls: () -> Void
    let onOpenWallet: () -> Void
    let onOpenBookmarks: () -> Void
    var onOpenDraftsScheduled: () -> Void = {}
    let onOpenCreatorStudio: () -> Void
    let onOpenPremium: () -> Void
    let onOpenPostMarket: () -> Void
    let onOpenProfile: () -> Void
    let onOpenSettings: () -> Void
    let onOpenCampusPicker: () -> Void

    private var isExpanded: Bool { mode == .expanded }

    var body: some View {
        VStack(alignment: isExpanded ? .leading : .center, spacing: 0) {
            // Brand header
            HStack(spacing: 8) {
                KruzLogoMark(size: 24)
                if isExpanded {
                    (Text("kruz").foregroundColor(palette.inkPrimary)
                     + Text(".").foregroundColor(palette.brand))
                        .font(.system(size: 22, weight: .heavy))
                        .tracking(-0.9)
                    Spacer()
                    Button(action: onOpenCampusPicker) {
                        Text(campus)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundColor(palette.inkSecondary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(Capsule().fill(palette.bgCard))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, isExpanded ? 16 : 0)
            .frame(height: 58)

            if !isExpanded {
                Button(action: onOpenCampusPicker) {
                    Text(String(campus.prefix(4)))
                        .font(.system(size: 9.5, weight: .bold))
                        .foregroundColor(palette.inkSecondary)
                        .lineLimit(1)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(Capsule().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                .padding(.bottom, 6)
            }

            ScrollView(showsIndicators: false) {
                VStack(alignment: isExpanded ? .leading : .center, spacing: 4) {
                    ForEach(KruzTab.allCases) { tab in
                        let isTabActive = activeDestination.isEmpty && activeTab == tab
                        railItem(
                            icon: isTabActive ? "\(tab.systemIcon).fill" : tab.systemIcon,
                            title: tab.label,
                            active: isTabActive,
                            badge: tab == .chat ? unreadChats : 0
                        ) {
                            onSelectTab(tab)
                        }
                    }

                    Divider().overlay(palette.borderHairline).padding(.vertical, 6)

                    railItem(icon: "magnifyingglass", title: "Explore", active: activeDestination == "explore") { onOpenSearch() }
                    railItem(icon: "bell", title: "Notifications", active: activeDestination == "notifications", badge: unreadNotifs) { onOpenNotifications() }
                    railItem(icon: "phone", title: "Calls", active: activeDestination == "calls") { onOpenCalls() }
                    if let onOpenSpaces {
                        railItem(icon: "dot.radiowaves.left.and.right", title: "Live Spaces", active: activeDestination == "spaces") { onOpenSpaces() }
                    }
                    railItem(icon: "wallet.pass", title: "Wallet", active: activeDestination == "wallet") { onOpenWallet() }
                    railItem(icon: "chart.line.uptrend.xyaxis", title: "Creator Studio", active: activeDestination == "creator_studio") { onOpenCreatorStudio() }
                    railItem(icon: "chart.bar", title: "Post Market", active: activeDestination == "post_market") { onOpenPostMarket() }
                    railItem(icon: "doc.text", title: "Drafts & Scheduled", active: activeDestination == "drafts", badge: draftsCount) { onOpenDraftsScheduled() }
                    railItem(icon: "bookmark", title: "Bookmarks", active: activeDestination == "bookmarks") { onOpenBookmarks() }
                    railItem(icon: "checkmark.seal", title: "Premium", active: activeDestination == "premium") { onOpenPremium() }
                    railItem(icon: "gearshape", title: "Settings", active: activeDestination == "settings") { onOpenSettings() }
                }
                .padding(.horizontal, isExpanded ? 10 : 8)
            }

            // Compose CTA
            Button(action: onCompose) {
                HStack(spacing: 8) {
                    Image(systemName: "plus")
                        .font(.system(size: 15, weight: .bold))
                    if isExpanded {
                        Text("Post")
                            .font(.system(size: 14.5, weight: .heavy))
                    }
                }
                .foregroundColor(.white)
                .frame(maxWidth: isExpanded ? .infinity : 46)
                .frame(height: 44)
                .background(Capsule().fill(palette.brand))
            }
            .buttonStyle(.plain)
            .padding(.horizontal, isExpanded ? 14 : 0)
            .padding(.vertical, 10)

            // Account Footer
            Button(action: onOpenProfile) {
                HStack(spacing: 10) {
                    KruzAvatar(
                        initials: String((userName.isEmpty ? "K" : userName).prefix(2)).uppercased(),
                        colorHex: 0x2E323B,
                        avatarUrl: userAvatarUrl,
                        size: 36,
                        isSquare: isSquareAvatar
                    )
                    if isExpanded {
                        VStack(alignment: .leading, spacing: 1) {
                            Text(userName.isEmpty ? "Kruz User" : userName)
                                .font(.system(size: 13.5, weight: .bold))
                                .foregroundColor(palette.inkPrimary)
                                .lineLimit(1)
                            Text(userHandle.isEmpty ? campus : "@\(userHandle)")
                                .font(.system(size: 11.5))
                                .foregroundColor(palette.inkMuted)
                                .lineLimit(1)
                        }
                        Spacer()
                    }
                }
                .padding(.horizontal, isExpanded ? 14 : 0)
                .padding(.vertical, 10)
            }
            .buttonStyle(.plain)
        }
        .frame(width: isExpanded ? 236 : 76)
        .frame(maxHeight: .infinity)
        .background(palette.railBg)
        .overlay(alignment: .trailing) {
            Rectangle().fill(palette.borderHairline).frame(width: 1)
        }
    }

    private func railItem(icon: String, title: String, active: Bool, badge: Int = 0, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                ZStack(alignment: .topTrailing) {
                    Image(systemName: icon)
                        .font(.system(size: 18, weight: active ? .bold : .regular))
                        .foregroundColor(active ? palette.inkPrimary : palette.inkSecondary)
                        .frame(width: 24, height: 24)
                    if badge > 0 {
                        Text(badge > 99 ? "99+" : "\(badge)")
                            .font(.system(size: 8.5, weight: .bold))
                            .foregroundColor(.white)
                            .padding(.horizontal, 4)
                            .padding(.vertical, 1)
                            .background(Capsule().fill(palette.brand))
                            .offset(x: 6, y: -4)
                    }
                }
                if isExpanded {
                    Text(title)
                        .font(.system(size: 14, weight: active ? .bold : .medium))
                        .foregroundColor(active ? palette.inkPrimary : palette.inkSecondary)
                        .lineLimit(1)
                    Spacer()
                }
            }
            .padding(.horizontal, isExpanded ? 12 : 0)
            .frame(maxWidth: isExpanded ? .infinity : 48)
            .frame(height: 40)
            .background(
                RoundedRectangle(cornerRadius: 12)
                    .fill(active ? palette.bgCard : Color.clear)
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
    }
}

/// Constrains modal/overlay content on iPad to maxWidth 580pt while remaining full-width on iPhone.
struct KruzAdaptiveModalContainer<Content: View>: View {
    @Environment(\.kruzLayoutMode) private var layoutMode
    let palette: KruzPalette
    var maxWidth: CGFloat = 580
    @ViewBuilder let content: () -> Content

    var body: some View {
        if layoutMode.isTabletOrWide {
            ZStack {
                palette.bgCanvas.ignoresSafeArea()
                content()
                    .frame(maxWidth: maxWidth)
                    .frame(maxHeight: .infinity)
                    .background(palette.bgCanvas)
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.borderHairline, lineWidth: 1))
                    .padding(.vertical, 18)
            }
        } else {
            content()
        }
    }
}

/// Centers single-column feeds on iPad to maxWidth 660pt cleanly.
struct KruzCenteredFeedContainer<Content: View>: View {
    @Environment(\.kruzLayoutMode) private var layoutMode
    var maxWidth: CGFloat = 660
    @ViewBuilder let content: () -> Content

    var body: some View {
        if layoutMode.isTabletOrWide {
            HStack(spacing: 0) {
                Spacer(minLength: 0)
                content()
                    .frame(maxWidth: maxWidth)
                    .frame(maxHeight: .infinity)
                Spacer(minLength: 0)
            }
        } else {
            content()
        }
    }
}
