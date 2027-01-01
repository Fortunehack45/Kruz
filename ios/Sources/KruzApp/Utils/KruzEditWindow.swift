import Foundation

public enum KruzEditWindow {
    public static let durationSeconds: TimeInterval = 15 * 60

    private static let isoWithFrac: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let isoPlain: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime]
        return f
    }()

    public static func parseDate(_ raw: String?) -> Date? {
        guard let clean = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !clean.isEmpty else {
            return nil
        }
        return isoWithFrac.date(from: clean) ?? isoPlain.date(from: clean)
    }

    public static func isEditable(createdAt raw: String?, now: Date = Date()) -> Bool {
        guard let date = parseDate(raw) else { return false }
        let elapsed = now.timeIntervalSince(date)
        return elapsed >= -60 && elapsed < durationSeconds
    }

    public static func remainingSeconds(createdAt raw: String?, now: Date = Date()) -> Int {
        guard let date = parseDate(raw) else { return 0 }
        let left = durationSeconds - now.timeIntervalSince(date)
        return left > 0 ? Int(ceil(left)) : 0
    }
}
