import Foundation
#if canImport(Photos)
import Photos
#endif

/// Saves photos and videos from Pulse/Squad posts and Reels to the user's Photos library.
public enum KruzMediaDownloader {
    public static func resolveExtension(url: URL, mimeType: String?, isVideoHint: Bool) -> String {
        let ct = (mimeType ?? "").split(separator: ";").first.map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() } ?? ""
        let pathExt = url.pathExtension.lowercased()
        switch ct {
        case "video/mp4": return "mp4"
        case "video/quicktime": return "mov"
        case "video/webm": return "webm"
        case "image/png": return "png"
        case "image/webp": return "webp"
        case "image/gif": return "gif"
        case "image/jpeg", "image/jpg": return "jpg"
        default: break
        }
        switch pathExt {
        case "mp4", "m4v": return "mp4"
        case "mov": return "mov"
        case "webm": return "webm"
        case "png", "webp", "gif": return pathExt
        case "jpg", "jpeg": return "jpg"
        default: return isVideoHint ? "mp4" : "jpg"
        }
    }

    public static func saveMediaToPhotos(urlString: String, isVideo: Bool) async -> (ok: Bool, message: String) {
        let trimmed = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URL(string: trimmed),
              let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https" else {
            return (false, "Unsupported media URL")
        }

        let hintVideo = isVideo || ["mp4", "mov", "webm", "m4v", "mkv"].contains(url.pathExtension.lowercased())

        do {
            let (tempDownloadURL, response) = try await URLSession.shared.download(from: url)
            if let http = response as? HTTPURLResponse, !(200...299).contains(http.statusCode) {
                return (false, "Download failed (HTTP \(http.statusCode))")
            }

            let ext = resolveExtension(url: url, mimeType: response.mimeType, isVideoHint: hintVideo)
            let destURL = FileManager.default.temporaryDirectory.appendingPathComponent("kruz-\(UUID().uuidString).\(ext)")
            defer {
                try? FileManager.default.removeItem(at: destURL)
            }
            if FileManager.default.fileExists(atPath: destURL.path) {
                try? FileManager.default.removeItem(at: destURL)
            }
            try FileManager.default.moveItem(at: tempDownloadURL, to: destURL)

            #if canImport(Photos)
            let auth = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
            guard auth == .authorized || auth == .limited else {
                return (false, "Allow Photos access in Settings to save media")
            }

            try await PHPhotoLibrary.shared().performChanges {
                if hintVideo {
                    PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: destURL)
                } else {
                    PHAssetChangeRequest.creationRequestForAssetFromImage(atFileURL: destURL)
                }
            }
            return (true, hintVideo ? "Saved video to Photos" : "Saved photo to Photos")
            #else
            return (false, "Saving to Photos is unavailable on this platform")
            #endif
        } catch {
            return (false, "Could not save media: \(error.localizedDescription)")
        }
    }

    public static func saveMediaBatch(_ items: [(url: String, isVideo: Bool)]) async -> (saved: Int, total: Int, message: String) {
        let valid = items.filter {
            let s = $0.url.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            return s.hasPrefix("http://") || s.hasPrefix("https://")
        }
        guard !valid.isEmpty else {
            return (0, 0, "No downloadable media found")
        }
        if valid.count == 1 {
            let res = await saveMediaToPhotos(urlString: valid[0].url, isVideo: valid[0].isVideo)
            return (res.ok ? 1 : 0, 1, res.message)
        }
        var savedCount = 0
        for item in valid {
            let res = await saveMediaToPhotos(urlString: item.url, isVideo: item.isVideo)
            if res.ok { savedCount += 1 }
        }
        if savedCount == 0 {
            return (0, valid.count, "Could not save media")
        }
        return (savedCount, valid.count, "Saved \(savedCount) of \(valid.count) items to Photos")
    }
}
