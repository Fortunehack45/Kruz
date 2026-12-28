import SwiftUI

struct KruzMediaViewerItem: Identifiable {
    let id: String
    let imageName: String?
    let remoteURL: URL?
    let caption: String
}

/// Full-screen X/Reddit-style swipeable media lightbox with pinch zoom & tap-to-toggle chrome.
struct KruzMediaViewer: View {
    let items: [KruzMediaViewerItem]
    @State var currentIndex: Int
    let authorName: String
    let onDismiss: () -> Void

    @State private var showChrome = true
    @State private var zoomScale: CGFloat = 1.0
    @State private var dragY: CGFloat = 0

    var body: some View {
        ZStack {
            Color.black.opacity(max(0.25, 1.0 - Double(abs(dragY) / 380.0)))
                .ignoresSafeArea()

            TabView(selection: $currentIndex) {
                ForEach(Array(items.enumerated()), id: \.offset) { idx, item in
                    Group {
                        if let name = item.imageName {
                            Image(name)
                                .resizable()
                                .scaledToFit()
                        } else if let url = item.remoteURL {
                            KruzCachedAsyncImage(
                                url: url,
                                maxPixelSize: KruzMemoryManager.shared.config.maxLightboxImagePx,
                                contentMode: .fit
                            ) {
                                ProgressView().tint(.white)
                            }
                        } else {
                            Color.black
                        }
                    }
                    .scaleEffect(zoomScale)
                    .gesture(
                        MagnificationGesture()
                            .onChanged { val in zoomScale = min(3.5, max(1.0, val)) }
                            .onEnded { _ in if zoomScale < 1.15 { withAnimation { zoomScale = 1.0 } } }
                    )
                    .onTapGesture(count: 2) {
                        withAnimation(.spring()) { zoomScale = zoomScale > 1.2 ? 1.0 : 2.3 }
                    }
                    .onTapGesture {
                        withAnimation(.easeInOut(duration: 0.16)) { showChrome.toggle() }
                    }
                    .tag(idx)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: items.count > 1 ? .automatic : .never))
            .offset(y: dragY)
            .gesture(
                DragGesture()
                    .onChanged { val in
                        if zoomScale <= 1.05 && abs(val.translation.height) > abs(val.translation.width) {
                            dragY = val.translation.height
                        }
                    }
                    .onEnded { val in
                        if zoomScale <= 1.05 && abs(val.translation.height) > 130 {
                            onDismiss()
                        } else {
                            withAnimation(.spring()) { dragY = 0 }
                        }
                    }
            )

            if showChrome {
                VStack {
                    HStack {
                        Button(action: onDismiss) {
                            Image(systemName: "xmark")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundColor(.white)
                                .frame(width: 36, height: 36)
                                .background(Circle().fill(Color.black.opacity(0.6)))
                        }
                        Spacer()
                        if items.count > 1 {
                            Text("\(currentIndex + 1) / \(items.count)")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundColor(.white)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 5)
                                .background(Capsule().fill(Color.black.opacity(0.6)))
                        }
                        Spacer()
                        Color.clear.frame(width: 36, height: 36)
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 12)

                    Spacer()

                    if !authorName.isEmpty || !(items.indices.contains(currentIndex) ? items[currentIndex].caption : "").isEmpty {
                        VStack(alignment: .leading, spacing: 3) {
                            if !authorName.isEmpty {
                                Text(authorName).font(.system(size: 14, weight: .bold)).foregroundColor(.white)
                            }
                            if items.indices.contains(currentIndex) && !items[currentIndex].caption.isEmpty {
                                Text(items[currentIndex].caption).font(.system(size: 13)).foregroundColor(.white.opacity(0.88)).lineLimit(2)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(16)
                        .background(Color.black.opacity(0.65))
                    }
                }
            }
        }
    }
}
