import SwiftUI

#if canImport(UIKit)
import UIKit
#endif

/// Loads bundled JPEG assets or remote URLs with clean initials fallback.
struct KruzAvatar: View {
    let initials: String
    let colorHex: UInt32
    var imageName: String? = nil
    var avatarUrl: String? = nil
    var size: CGFloat = 38
    var isSquare: Bool = false

    var body: some View {
        Group {
            if let raw = avatarUrl, !raw.isEmpty, let url = URL(string: raw) {
                AsyncImage(url: url) { phase in
                    switch phase {
                    case .success(let img):
                        img.resizable().scaledToFill()
                    default:
                        fallbackView
                    }
                }
            } else if let name = imageName, !name.isEmpty, let img = loadBundleImage(named: name) {
                img.resizable().scaledToFill()
            } else {
                fallbackView
            }
        }
        .frame(width: size, height: size)
        .clipShape(isSquare ? AnyShape(RoundedRectangle(cornerRadius: max(6, size * 0.24))) : AnyShape(Circle()))
    }

    private var fallbackView: some View {
        ZStack {
            Color(hex: colorHex)
            Text(String(initials.prefix(2)).uppercased())
                .font(.system(size: max(9, size * 0.34), weight: .bold))
                .foregroundColor(.white)
        }
    }

    private func loadBundleImage(named: String) -> Image? {
        #if canImport(UIKit)
        guard let url = Bundle.module.url(forResource: named, withExtension: "jpg"),
              let ui = UIImage(contentsOfFile: url.path) else { return nil }
        return Image(uiImage: ui)
        #else
        return nil
        #endif
    }
}

struct KruzBannerImage: View {
    var name: String? = nil
    var urlString: String? = nil

    var body: some View {
        if let raw = urlString, !raw.isEmpty, let url = URL(string: raw) {
            AsyncImage(url: url) { phase in
                switch phase {
                case .success(let img):
                    img.resizable().scaledToFill()
                default:
                    Color(hex: 0x161618)
                }
            }
        } else if let name, !name.isEmpty {
            #if canImport(UIKit)
            if let url = Bundle.module.url(forResource: name, withExtension: "jpg"),
               let ui = UIImage(contentsOfFile: url.path) {
                Image(uiImage: ui).resizable().scaledToFill()
            } else {
                Color(hex: 0x161618)
            }
            #else
            Color(hex: 0x161618)
            #endif
        } else {
            Color(hex: 0x161618)
        }
    }
}

struct KruzMediaFrame: View {
    var imageName: String? = nil
    var urlString: String? = nil
    var isVideo: Bool = false
    var durationLabel: String? = nil
    var cornerRadius: CGFloat = 12
    var aspectRatio: CGFloat = 16.0 / 9.0

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            Color.clear
                .aspectRatio(aspectRatio, contentMode: .fit)
                .overlay(KruzBannerImage(name: imageName, urlString: urlString))
                .clipShape(RoundedRectangle(cornerRadius: cornerRadius))
                .overlay(RoundedRectangle(cornerRadius: cornerRadius).stroke(Color.white.opacity(0.08), lineWidth: 1))

            if isVideo {
                HStack(spacing: 4) {
                    Image(systemName: "play.fill").font(.system(size: 10, weight: .bold))
                    if let d = durationLabel, !d.isEmpty {
                        Text(d).font(.system(size: 10.5, weight: .bold))
                    }
                }
                .foregroundColor(.white)
                .padding(.horizontal, 8)
                .padding(.vertical, 4)
                .background(Capsule().fill(Color.black.opacity(0.74)))
                .padding(8)
            }
        }
    }
}

struct KruzVerifiedBadge: View {
    var size: CGFloat = 13
    var isOrg: Bool = false
    var isGov: Bool = false
    let palette: KruzPalette

    private var tint: Color {
        if isOrg { return Color(hex: 0xFF4F04) }
        if isGov { return Color(hex: 0x9E8278) }
        return palette.brand
    }

    var body: some View {
        Image(systemName: "checkmark.seal.fill")
            .font(.system(size: size))
            .foregroundColor(tint)
    }
}
