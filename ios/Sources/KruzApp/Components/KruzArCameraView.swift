import SwiftUI

public struct KruzArLens: Identifiable {
    public let id: String
    public let label: String
    public let isAr: Bool
    public let tint: Color
}

public let kruzArLenses: [KruzArLens] = [
    KruzArLens(id: "none", label: "Natural", isAr: false, tint: .clear),
    KruzArLens(id: "puppy", label: "Puppy", isAr: true, tint: .clear),
    KruzArLens(id: "y2k_shades", label: "Y2K Shades", isAr: true, tint: .clear),
    KruzArLens(id: "heart_crown", label: "Heart Crown", isAr: true, tint: .clear),
    KruzArLens(id: "sparkle_blush", label: "Sparkle Blush", isAr: true, tint: .clear),
    KruzArLens(id: "cyber_visor", label: "Cyber Visor", isAr: true, tint: .clear),
    KruzArLens(id: "kruz_flame", label: "Kruz Flame", isAr: true, tint: .clear),
    KruzArLens(id: "angel_halo", label: "Angel Halo", isAr: true, tint: .clear),
    KruzArLens(id: "butterfly_glow", label: "Butterfly", isAr: true, tint: .clear),
    KruzArLens(id: "golden_hour", label: "Golden Hour", isAr: false, tint: Color.orange.opacity(0.16)),
    KruzArLens(id: "lagos_neon", label: "Lagos Neon", isAr: false, tint: Color.pink.opacity(0.15)),
    KruzArLens(id: "vhs_90s", label: "90s VHS", isAr: false, tint: Color.green.opacity(0.12)),
    KruzArLens(id: "soft_glow", label: "Soft Glow", isAr: false, tint: Color.pink.opacity(0.10)),
    KruzArLens(id: "editorial_bw", label: "Noir B&W", isAr: false, tint: Color.black.opacity(0.28)),
    KruzArLens(id: "digicam_2005", label: "Digicam 05", isAr: false, tint: Color.blue.opacity(0.12)),
]

public struct KruzArCameraView: View {
    public var onSelectLensCapture: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var frontCamera = true
    @State private var activeLensId = "none"

    private var activeLens: KruzArLens {
        kruzArLenses.first(where: { $0.id == activeLensId }) ?? kruzArLenses[0]
    }

    public init(onSelectLensCapture: @escaping (String) -> Void) {
        self.onSelectLensCapture = onSelectLensCapture
    }

    public var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            KruzLiveCameraView(frontCamera: frontCamera)
                .ignoresSafeArea()
            activeLens.tint.ignoresSafeArea()

            if activeLens.isAr {
                GeometryReader { geo in
                    let cx = geo.size.width * 0.5
                    let cy = geo.size.height * 0.42
                    let ed = min(geo.size.width, geo.size.height) * 0.22
                    if activeLens.id == "angel_halo" {
                        Ellipse()
                            .stroke(Color.yellow, lineWidth: 5)
                            .frame(width: ed * 1.6, height: ed * 0.34)
                            .position(x: cx, y: cy - ed * 1.15)
                    } else if activeLens.id == "kruz_flame" {
                        Ellipse()
                            .stroke(Color(red: 1, green: 0.31, blue: 0.016), lineWidth: 5)
                            .frame(width: ed * 1.7, height: ed * 0.34)
                            .position(x: cx, y: cy - ed * 1.1)
                    } else if activeLens.id == "y2k_shades" {
                        HStack(spacing: ed * 0.12) {
                            RoundedRectangle(cornerRadius: ed * 0.14).fill(Color.black.opacity(0.86)).frame(width: ed * 0.68, height: ed * 0.36)
                            RoundedRectangle(cornerRadius: ed * 0.14).fill(Color.black.opacity(0.86)).frame(width: ed * 0.68, height: ed * 0.36)
                        }.position(x: cx, y: cy)
                    } else if activeLens.id == "cyber_visor" {
                        RoundedRectangle(cornerRadius: ed * 0.15)
                            .fill(LinearGradient(colors: [.purple.opacity(0.8), .orange.opacity(0.8), .cyan.opacity(0.8)], startPoint: .leading, endPoint: .trailing))
                            .frame(width: ed * 1.84, height: ed * 0.42)
                            .position(x: cx, y: cy)
                    }
                }.allowsHitTesting(false)
            }

            VStack {
                HStack {
                    Button { dismiss() } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 17, weight: .bold))
                            .foregroundColor(.white)
                            .frame(width: 40, height: 40)
                            .background(Color.black.opacity(0.55))
                            .clipShape(Circle())
                    }
                    Spacer()
                    Button { frontCamera.toggle() } label: {
                        Image(systemName: "arrow.triangle.2.circlepath.camera.fill")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundColor(.white)
                            .frame(width: 40, height: 40)
                            .background(Color.black.opacity(0.55))
                            .clipShape(Circle())
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 12)

                Spacer()

                VStack(spacing: 14) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(kruzArLenses) { lens in
                                let active = lens.id == activeLensId
                                Button { activeLensId = lens.id } label: {
                                    Text(lens.isAr ? "AR · \(lens.label)" : lens.label)
                                        .font(.system(size: 12, weight: active ? .heavy : .semibold))
                                        .foregroundColor(.white)
                                        .padding(.horizontal, 13)
                                        .padding(.vertical, 7)
                                        .background(active ? Color(red: 1, green: 0.31, blue: 0.016) : Color.white.opacity(0.14))
                                        .clipShape(Capsule())
                                }
                            }
                        }
                        .padding(.horizontal, 14)
                    }

                    Button {
                        onSelectLensCapture(activeLensId)
                        dismiss()
                    } label: {
                        Circle()
                            .fill(Color.white)
                            .frame(width: 72, height: 72)
                            .overlay(
                                Circle().stroke(activeLensId != "none" ? Color(red: 1, green: 0.31, blue: 0.016) : Color.white.opacity(0.4), lineWidth: 5)
                            )
                    }
                }
                .padding(.vertical, 16)
                .background(Color(red: 0.047, green: 0.047, blue: 0.055).opacity(0.88))
            }
        }
    }
}
