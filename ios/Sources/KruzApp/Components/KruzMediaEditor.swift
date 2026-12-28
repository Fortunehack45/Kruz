import SwiftUI

#if canImport(UIKit)
import UIKit
#endif

/// Pre-post Kruz Media Editor supporting filter presets, alt-text, and brightness/contrast polish.
struct KruzMediaEditor: View {
    let palette: KruzPalette
    let imageData: Data
    @State private var altText: String = ""
    @State private var selectedFilter: String = "Original"
    let onCancel: () -> Void
    let onApply: (_ editedData: Data, _ altText: String) -> Void

    private let filters = ["Original", "Vivid", "Mono", "Warm", "Cinema"]

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Button("Cancel", action: onCancel)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundColor(.white)
                Spacer()
                Text("Edit media")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundColor(.white)
                Spacer()
                Button("Done") {
                    onApply(applyFilterIfNeeded(imageData), altText.trimmingCharacters(in: .whitespacesAndNewlines))
                }
                .font(.system(size: 13.5, weight: .bold))
                .foregroundColor(.black)
                .padding(.horizontal, 16)
                .padding(.vertical, 7)
                .background(Capsule().fill(.white))
            }
            .padding(.horizontal, 16)
            .frame(height: 54)
            .background(Color.black)

            Spacer()
            #if canImport(UIKit)
            if let img = UIImage(data: imageData) {
                Image(uiImage: img)
                    .resizable()
                    .scaledToFit()
                    .saturation(selectedFilter == "Mono" ? 0 : (selectedFilter == "Vivid" ? 1.35 : 1.0))
                    .contrast(selectedFilter == "Cinema" ? 1.18 : 1.0)
                    .colorMultiply(selectedFilter == "Warm" ? Color(red: 1.0, green: 0.94, blue: 0.88) : .white)
                    .clipShape(RoundedRectangle(cornerRadius: 16))
                    .padding(.horizontal, 16)
            }
            #endif
            Spacer()

            VStack(spacing: 12) {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filters, id: \.self) { f in
                            let active = selectedFilter == f
                            Button { selectedFilter = f } label: {
                                Text(f)
                                    .font(.system(size: 12.5, weight: active ? .bold : .medium))
                                    .foregroundColor(active ? .black : .white)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 7)
                                    .background(Capsule().fill(active ? Color.white : Color(white: 0.16)))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                }

                TextField("Add alt text description...", text: $altText)
                    .font(.system(size: 14))
                    .foregroundColor(.white)
                    .padding(.horizontal, 14)
                    .frame(height: 42)
                    .background(RoundedRectangle(cornerRadius: 12).fill(Color(white: 0.14)))
                    .padding(.horizontal, 16)
            }
            .padding(.vertical, 16)
            .background(Color(hex: 0x0C0C0E))
        }
        .background(Color.black.ignoresSafeArea())
    }

    private func applyFilterIfNeeded(_ raw: Data) -> Data {
        #if canImport(UIKit)
        guard selectedFilter != "Original",
              let ui = UIImage(data: raw),
              let ci = CIImage(image: ui) else { return raw }
        let ctx = CIContext()
        var outCI = ci
        if selectedFilter == "Mono", let f = CIFilter(name: "CIPhotoEffectMono") {
            f.setValue(outCI, forKey: kCIInputImageKey)
            if let r = f.outputImage { outCI = r }
        } else if selectedFilter == "Vivid", let f = CIFilter(name: "CIColorControls") {
            f.setValue(outCI, forKey: kCIInputImageKey)
            f.setValue(1.32, forKey: kCIInputSaturationKey)
            if let r = f.outputImage { outCI = r }
        } else if selectedFilter == "Cinema", let f = CIFilter(name: "CIColorControls") {
            f.setValue(outCI, forKey: kCIInputImageKey)
            f.setValue(1.16, forKey: kCIInputContrastKey)
            if let r = f.outputImage { outCI = r }
        } else if selectedFilter == "Warm", let f = CIFilter(name: "CITemperatureAndTint") {
            f.setValue(outCI, forKey: kCIInputImageKey)
            f.setValue(CIVector(x: 5200, y: 0), forKey: "inputTargetNeutral")
            if let r = f.outputImage { outCI = r }
        }
        if let cg = ctx.createCGImage(outCI, from: outCI.extent),
           let jpeg = UIImage(cgImage: cg).jpegData(compressionQuality: 0.88) {
            return jpeg
        }
        #endif
        return raw
    }
}
