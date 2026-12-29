import Foundation
import SwiftUI

#if canImport(UIKit)
import UIKit
import ImageIO
#endif

public struct KruzMemoryBudgetConfig: Equatable {
    public let tierName: String
    public let totalRamBytes: UInt64
    public let imageCacheBytes: Int
    public let urlCacheMemoryBytes: Int
    public let urlCacheDiskBytes: Int
    public let fastCacheMaxEntries: Int
    public let videoForwardBufferSeconds: Double
    public let maxFeedImagePx: Int
    public let maxLightboxImagePx: Int
}

/// Adaptive iOS memory budget targeting 3%–5% (~61–102 MB) total footprint on 2 GB devices
/// (e.g., iPhone 8 / SE 2) while scaling smoothly for newer high-RAM iPhones/iPads.
public final class KruzMemoryManager {
    public static let shared = KruzMemoryManager()
    public static let twoGbBytes: UInt64 = 2 * 1024 * 1024 * 1024

    public private(set) var config: KruzMemoryBudgetConfig
    private var configured = false

    #if canImport(UIKit)
    private let imageCache = NSCache<NSString, UIImage>()
    private var memObserver: NSObjectProtocol?
    private var bgObserver: NSObjectProtocol?
    #endif

    private init() {
        self.config = KruzMemoryManager.budget(forPhysicalMemoryBytes: ProcessInfo.processInfo.physicalMemory)
    }

    public static func budget(forPhysicalMemoryBytes bytes: UInt64) -> KruzMemoryBudgetConfig {
        let lowCeiling: UInt64 = 2_684_354_560   // 2.5 GB
        let midCeiling: UInt64 = 4_831_838_208   // 4.5 GB
        if bytes <= lowCeiling {
            return KruzMemoryBudgetConfig(
                tierName: "low_2gb",
                totalRamBytes: max(1, bytes),
                imageCacheBytes: 10 * 1024 * 1024,    // 10 MB
                urlCacheMemoryBytes: 4 * 1024 * 1024, // 4 MB
                urlCacheDiskBytes: 32 * 1024 * 1024,  // 32 MB
                fastCacheMaxEntries: 64,
                videoForwardBufferSeconds: 3.0,
                maxFeedImagePx: 720,
                maxLightboxImagePx: 1280
            )
        } else if bytes <= midCeiling {
            return KruzMemoryBudgetConfig(
                tierName: "mid_4gb",
                totalRamBytes: bytes,
                imageCacheBytes: 18 * 1024 * 1024,    // 18 MB
                urlCacheMemoryBytes: 6 * 1024 * 1024, // 6 MB
                urlCacheDiskBytes: 48 * 1024 * 1024,  // 48 MB
                fastCacheMaxEntries: 96,
                videoForwardBufferSeconds: 5.0,
                maxFeedImagePx: 960,
                maxLightboxImagePx: 1600
            )
        } else {
            return KruzMemoryBudgetConfig(
                tierName: "high_6gb_plus",
                totalRamBytes: bytes,
                imageCacheBytes: 28 * 1024 * 1024,    // 28 MB
                urlCacheMemoryBytes: 8 * 1024 * 1024, // 8 MB
                urlCacheDiskBytes: 64 * 1024 * 1024,  // 64 MB
                fastCacheMaxEntries: 140,
                videoForwardBufferSeconds: 8.0,
                maxFeedImagePx: 1080,
                maxLightboxImagePx: 2048
            )
        }
    }

    public func configure() {
        guard !configured else { return }
        configured = true
        let c = KruzMemoryManager.budget(forPhysicalMemoryBytes: ProcessInfo.processInfo.physicalMemory)
        config = c
        URLCache.shared = URLCache(
            memoryCapacity: c.urlCacheMemoryBytes,
            diskCapacity: c.urlCacheDiskBytes,
            diskPath: "kruz_url_cache"
        )
        #if canImport(UIKit)
        imageCache.totalCostLimit = c.imageCacheBytes
        imageCache.countLimit = c.fastCacheMaxEntries * 2
        memObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didReceiveMemoryWarningNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.trimMemory(aggressive: true)
        }
        bgObserver = NotificationCenter.default.addObserver(
            forName: UIApplication.didEnterBackgroundNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.trimMemory(aggressive: false)
        }
        #endif
    }

    public func trimMemory(aggressive: Bool) {
        #if canImport(UIKit)
        imageCache.removeAllObjects()
        #endif
        if aggressive {
            URLCache.shared.removeAllCachedResponses()
        }
        KruzFastCache.shared.trimMemory(aggressive: aggressive)
    }

    #if canImport(UIKit)
    public func cachedImage(url: URL, maxPixelSize: Int) -> UIImage? {
        let safeMax = max(64, min(maxPixelSize, config.maxLightboxImagePx))
        let key = "\(url.absoluteString)#\(safeMax)" as NSString
        return imageCache.object(forKey: key)
    }

    public func loadDownsampledImage(url: URL, maxPixelSize: Int) async -> UIImage? {
        let safeMax = max(64, min(maxPixelSize, config.maxLightboxImagePx))
        let key = "\(url.absoluteString)#\(safeMax)" as NSString
        if let hit = imageCache.object(forKey: key) {
            return hit
        }
        for attempt in 0..<2 {
            let policy: URLRequest.CachePolicy = attempt == 0 ? .returnCacheDataElseLoad : .reloadIgnoringLocalCacheData
            let req = URLRequest(url: url, cachePolicy: policy, timeoutInterval: 12)
            guard let (data, response) = try? await URLSession.shared.data(for: req) else {
                if attempt == 0 {
                    try? await Task.sleep(nanoseconds: 500_000_000)
                    continue
                }
                return nil
            }
            let statusOk = (response as? HTTPURLResponse).map { (200..<300).contains($0.statusCode) } ?? true
            let mimeOk = (response.mimeType?.lowercased()).map { !$0.hasPrefix("text/") && !$0.hasPrefix("application/json") } ?? true
            guard statusOk, mimeOk, !data.isEmpty else {
                URLCache.shared.removeCachedResponse(for: req)
                if attempt == 0 {
                    try? await Task.sleep(nanoseconds: 450_000_000)
                    continue
                }
                return nil
            }
            let image: UIImage? = await Task.detached(priority: .utility) {
                KruzMemoryManager.downsample(data: data, maxPixelSize: safeMax)
            }.value
            if let image {
                let pxW = Int(image.size.width * image.scale)
                let pxH = Int(image.size.height * image.scale)
                let cost = max(1, pxW * pxH * 4)
                imageCache.setObject(image, forKey: key, cost: cost)
                return image
            } else {
                URLCache.shared.removeCachedResponse(for: req)
                if attempt == 0 {
                    try? await Task.sleep(nanoseconds: 450_000_000)
                }
            }
        }
        return nil
    }

    private static func downsample(data: Data, maxPixelSize: Int) -> UIImage? {
        let sourceOpts = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let source = CGImageSourceCreateWithData(data as CFData, sourceOpts) else {
            return nil
        }
        let opts: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixelSize,
        ]
        guard let cg = CGImageSourceCreateThumbnailAtIndex(source, 0, opts as CFDictionary) else {
            return nil
        }
        return UIImage(cgImage: cg)
    }
    #endif
}

/// Memory-safe image loader using ImageIO downsampling + cost-bounded NSCache.
public struct KruzCachedAsyncImage<Placeholder: View>: View {
    public let url: URL
    public var maxPixelSize: Int = 720
    public var contentMode: ContentMode = .fill
    @ViewBuilder public let placeholder: () -> Placeholder

    #if canImport(UIKit)
    @State private var loadedKey: String = ""
    @State private var uiImage: UIImage? = nil
    #endif

    public init(
        url: URL,
        maxPixelSize: Int = 720,
        contentMode: ContentMode = .fill,
        @ViewBuilder placeholder: @escaping () -> Placeholder
    ) {
        self.url = url
        self.maxPixelSize = maxPixelSize
        self.contentMode = contentMode
        self.placeholder = placeholder
    }

    public var body: some View {
        #if canImport(UIKit)
        let currentKey = "\(url.absoluteString)#\(maxPixelSize)"
        let syncImage = KruzMemoryManager.shared.cachedImage(url: url, maxPixelSize: maxPixelSize)
            ?? (loadedKey == currentKey ? uiImage : nil)
        Group {
            if let img = syncImage {
                if contentMode == .fit {
                    Image(uiImage: img).resizable().scaledToFit()
                } else {
                    Image(uiImage: img).resizable().scaledToFill()
                }
            } else {
                placeholder()
            }
        }
        .task(id: currentKey) {
            if let hit = KruzMemoryManager.shared.cachedImage(url: url, maxPixelSize: maxPixelSize) {
                loadedKey = currentKey
                uiImage = hit
                return
            }
            let img = await KruzMemoryManager.shared.loadDownsampledImage(url: url, maxPixelSize: maxPixelSize)
            if !Task.isCancelled {
                loadedKey = currentKey
                uiImage = img
            }
        }
        #else
        placeholder()
        #endif
    }
}
