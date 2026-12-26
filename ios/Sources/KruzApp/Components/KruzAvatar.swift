import SwiftUI

#if canImport(UIKit)
import UIKit
#endif

/// Loads bundled JPEG assets from `Sources/KruzApp/Resources/` with clean initials fallback.
struct KruzAvatar: View {
    let initials: String
    let colorHex: UInt32
    var imageName: String? = nil
    var size: CGFloat = 38
    var isSquare: Bool = false

    var body: some View {
        Group {
            if let name = imageName, let img = loadBundleImage(named: name) {
                img
                    .resizable()
                    .scaledToFill()
            } else {
                ZStack {
                    Color(hex: colorHex)
                    Text(String(initials.prefix(2)).uppercased())
                        .font(.system(size: max(9, size * 0.34), weight: .bold))
                        .foregroundColor(.white)
                }
            }
        }
        .frame(width: size, height: size)
        .clipShape(isSquare ? AnyShape(RoundedRectangle(cornerRadius: size * 0.24)) : AnyShape(Circle()))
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
    let name: String
    var body: some View {
        #if canImport(UIKit)
        if let url = Bundle.module.url(forResource: name, withExtension: "jpg"),
           let ui = UIImage(contentsOfFile: url.path) {
            Image(uiImage: ui)
                .resizable()
                .scaledToFill()
        } else {
            Color(hex: 0x161618)
        }
        #else
        Color(hex: 0x161618)
        #endif
    }
}

struct KruzMediaFrame: View {
    let imageName: String
    var cornerRadius: CGFloat = 12
    var aspectRatio: CGFloat = 16.0 / 9.0

    var body: some View {
        Color.clear
            .aspectRatio(aspectRatio, contentMode: .fit)
            .overlay(KruzBannerImage(name: imageName))
            .clipShape(RoundedRectangle(cornerRadius: cornerRadius))
            .overlay(RoundedRectangle(cornerRadius: cornerRadius).stroke(Color.white.opacity(0.08), lineWidth: 1))
    }
}
