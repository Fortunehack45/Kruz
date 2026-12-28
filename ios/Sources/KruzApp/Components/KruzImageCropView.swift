import SwiftUI
import UIKit

enum KruzCropAspect {
    case avatarCircle
    case avatarSquare
    case banner3to1
}

/// Reusable X-style interactive crop & adjust editor for Profile, Community, and Group Chat media.
struct KruzImageCropView: View {
    let image: UIImage
    let aspect: KruzCropAspect
    var title: String = "Move and scale"
    let onCancel: () -> Void
    let onApply: (UIImage) -> Void

    @State private var zoom: CGFloat = 1
    @State private var lastZoom: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero
    @State private var stageSize: CGSize = .zero

    private var cropSize: CGSize {
        let pad: CGFloat = 24
        switch aspect {
        case .avatarCircle, .avatarSquare:
            let side = max(140, min(stageSize.width, stageSize.height) - pad * 2)
            return CGSize(width: side, height: side)
        case .banner3to1:
            let w = max(180, stageSize.width - pad * 2)
            return CGSize(width: w, height: w / 3)
        }
    }

    private func clampOffset(_ raw: CGSize, zoom z: CGFloat) -> CGSize {
        guard image.size.width > 0, image.size.height > 0 else { return .zero }
        let base = max(cropSize.width / image.size.width, cropSize.height / image.size.height)
        let s = base * z
        let maxX = max(0, (image.size.width * s - cropSize.width) / 2)
        let maxY = max(0, (image.size.height * s - cropSize.height) / 2)
        return CGSize(width: min(maxX, max(-maxX, raw.width)), height: min(maxY, max(-maxY, raw.height)))
    }

    private func renderCrop() -> UIImage {
        let outSize = aspect == .banner3to1 ? CGSize(width: 1200, height: 400) : CGSize(width: 512, height: 512)
        let base = max(cropSize.width / image.size.width, cropSize.height / image.size.height)
        let s = base * zoom
        let drawSize = CGSize(width: image.size.width * s, height: image.size.height * s)
        let scaleOutX = outSize.width / max(cropSize.width, 1)
        let scaleOutY = outSize.height / max(cropSize.height, 1)
        let renderer = UIGraphicsImageRenderer(size: outSize)
        return renderer.image { _ in
            let rect = CGRect(
                x: (outSize.width - drawSize.width * scaleOutX) / 2 + offset.width * scaleOutX,
                y: (outSize.height - drawSize.height * scaleOutY) / 2 + offset.height * scaleOutY,
                width: drawSize.width * scaleOutX,
                height: drawSize.height * scaleOutY
            )
            image.draw(in: rect)
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Button("Cancel", action: onCancel)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundColor(.white)
                Spacer()
                Text(title)
                    .font(.system(size: 16, weight: .bold))
                    .foregroundColor(.white)
                Spacer()
                Button("Apply") { onApply(renderCrop()) }
                    .font(.system(size: 13.5, weight: .bold))
                    .foregroundColor(.black)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 7)
                    .background(Capsule().fill(.white))
            }
            .padding(.horizontal, 16)
            .frame(height: 56)
            .background(Color.black.opacity(0.92))

            GeometryReader { geo in
                let base = max(cropSize.width / max(image.size.width, 1), cropSize.height / max(image.size.height, 1))
                ZStack {
                    Color.black
                    Image(uiImage: image)
                        .resizable()
                        .frame(width: image.size.width * base * zoom, height: image.size.height * base * zoom)
                        .offset(offset)
                        .gesture(
                            DragGesture()
                                .onChanged { val in
                                    let next = CGSize(width: lastOffset.width + val.translation.width, height: lastOffset.height + val.translation.height)
                                    offset = clampOffset(next, zoom: zoom)
                                }
                                .onEnded { _ in lastOffset = offset }
                        )
                        .simultaneousGesture(
                            MagnificationGesture()
                                .onChanged { mag in
                                    let nextZ = min(4, max(1, lastZoom * mag))
                                    zoom = nextZ
                                    offset = clampOffset(offset, zoom: nextZ)
                                }
                                .onEnded { _ in lastZoom = zoom }
                        )

                    Group {
                        if aspect == .avatarCircle {
                            Circle().stroke(Color.white, lineWidth: 1.5)
                        } else if aspect == .avatarSquare {
                            RoundedRectangle(cornerRadius: 28).stroke(Color.white, lineWidth: 1.5)
                        } else {
                            Rectangle().stroke(Color.white, lineWidth: 1.5)
                        }
                    }
                    .frame(width: cropSize.width, height: cropSize.height)
                    .allowsHitTesting(false)
                }
                .onAppear { stageSize = geo.size }
                .onChange(of: geo.size) { stageSize = $0 }
            }

            VStack(spacing: 12) {
                Text(aspect == .banner3to1 ? "Drag and pinch to frame banner" : "Drag and pinch to frame photo")
                    .font(.system(size: 12.5))
                    .foregroundColor(Color(white: 0.7))
                Slider(value: $zoom, in: 1...4)
                    .tint(Color(red: 1.0, green: 0.31, blue: 0.016))
                    .onChange(of: zoom) { z in
                        lastZoom = z
                        offset = clampOffset(offset, zoom: z)
                        lastOffset = offset
                    }
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 18)
            .background(Color.black.opacity(0.92))
        }
        .background(Color.black.ignoresSafeArea())
    }
}
