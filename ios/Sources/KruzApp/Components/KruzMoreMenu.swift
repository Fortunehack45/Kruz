import SwiftUI

struct KruzMenuAction: Identifiable {
    let id = UUID()
    let title: String
    let systemIcon: String
    var destructive: Bool = false
    let action: () -> Void
}

/// Clean Kruz More Menu using native SwiftUI Menu (zero Liquid Glass / zero blur pills).
struct KruzMoreMenu: View {
    let palette: KruzPalette
    var iconSize: CGFloat = 16
    let items: [KruzMenuAction]

    var body: some View {
        Menu {
            ForEach(items) { item in
                Button(role: item.destructive ? .destructive : nil, action: item.action) {
                    Label(item.title, systemImage: item.systemIcon)
                }
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: iconSize, weight: .semibold))
                .foregroundColor(palette.inkSecondary)
                .frame(width: 30, height: 30)
                .contentShape(Rectangle())
        }
    }
}
