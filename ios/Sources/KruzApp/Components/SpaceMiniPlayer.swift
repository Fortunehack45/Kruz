import SwiftUI

/// Persistent floating Space / Replay audio mini-player bar above BottomTabBar.
struct SpaceMiniPlayer: View {
    let palette: KruzPalette
    let space: SpaceItem
    let isPlaying: Bool
    let onTogglePlay: () -> Void
    let onOpen: () -> Void
    let onClose: () -> Void

    var body: some View {
        Button(action: onOpen) {
            HStack(spacing: 10) {
                Circle()
                    .fill(palette.brand)
                    .frame(width: 8, height: 8)
                KruzAvatar(
                    initials: space.avatarOneInitials,
                    colorHex: space.avatarOneColor,
                    avatarUrl: space.hostAvatarUrl,
                    size: 32,
                    isSquare: space.hostIsSquare
                )
                VStack(alignment: .leading, spacing: 1) {
                    Text(space.title)
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .lineLimit(1)
                    Text(space.status == "ended" ? "Replay · \(space.hostName)" : "\(space.listeners) listening · \(space.hostName)")
                        .font(.system(size: 11.5))
                        .foregroundColor(palette.inkMuted)
                        .lineLimit(1)
                }
                Spacer()
                Button(action: onTogglePlay) {
                    Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 32, height: 32)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                Button(action: onClose) {
                    Image(systemName: "xmark")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundColor(palette.inkMuted)
                        .frame(width: 28, height: 28)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(
                ZStack {
                    RoundedRectangle(cornerRadius: 16).fill(.regularMaterial)
                    RoundedRectangle(cornerRadius: 16)
                        .fill(palette.bgCanvas.opacity(palette.isDark ? 0.56 : 0.62))
                    RoundedRectangle(cornerRadius: 16)
                        .stroke(palette.isDark ? Color.white.opacity(0.10) : Color.black.opacity(0.08), lineWidth: 0.5)
                }
            )
            .padding(.horizontal, 12)
        }
        .buttonStyle(.plain)
    }
}
