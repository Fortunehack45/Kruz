import Foundation

/// Converts internal, server, network, or database error strings into clear,
/// everyday language meant for Kruz users — never exposing developer jargon.
public enum KruzErrorFormatter {
    private static let devLeakPattern =
        #"(rpc\s+\w+|pgrst|postgrest|supabase|paystack|railway|sqlstate|row[- ]level security|\brls\b|postgres|syntax error|null value in column|violates\s+\w+|relation\s+"|record\s+"|has no field|column\s+"|pl/pgsql|cannot coerce|trigger\s+|function\s+public\.|stack\s*trace|jsonobject|jsonarray|illegalstate|oauth session verifier|\bpkce\b|env\s+var|service_role|monetization_config|http\s*[45]\d\d|\([45]\d\d\)|undefined|nullpointer|classcast|socketexception|connectexception|unknownhost|sslexception|\buuid\b|0x[0-9a-f]{4,}|nsurlerrordomain|nslocalized)"#

    private static let devLeakRegex = try? NSRegularExpression(
        pattern: devLeakPattern,
        options: [.caseInsensitive]
    )

    public static func friendly(
        _ raw: String?,
        fallback: String = "Something went wrong. Please try again."
    ) -> String {
        let msg = (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if msg.isEmpty { return fallback }
        let lower = msg.lowercased()

        if lower.contains("unable to resolve host") ||
            lower.contains("no address associated") ||
            lower.contains("network is unreachable") ||
            lower.contains("failed to connect") ||
            lower.contains("connection refused") ||
            lower.contains("connection reset") ||
            lower.contains("internet connection appears to be offline") ||
            lower.contains("could not connect to the server") {
            return "Check your internet connection and try again."
        }
        if lower.contains("timed out") || lower.contains("timeout") {
            return "That took too long. Please try again."
        }
        if lower.contains("invalid login credentials") ||
            lower.contains("invalid_grant") ||
            lower.contains("wrong password") {
            return "Incorrect email or password."
        }
        if lower.contains("email not confirmed") {
            return "Unable to sign in right now. Please try again or reset your password."
        }
        if lower.contains("user already registered") ||
            lower.contains("email already") ||
            lower.contains("already exists") ||
            lower.contains("duplicate key") ||
            lower.contains("unique constraint") {
            return "That account or username is already taken."
        }
        if lower.contains("rate limit") ||
            lower.contains("too many requests") ||
            lower.contains("429") {
            return "Too many attempts. Please wait a moment and try again."
        }
        if lower.contains("jwt") ||
            lower.contains("token is expired") ||
            lower.contains("session expired") ||
            lower.contains("not authenticated") ||
            lower.contains("authentication required") ||
            lower.contains("invalid token") {
            return "Your session expired. Please sign in again."
        }
        if lower.contains("permission denied") || lower.contains("forbidden") {
            return "You don't have permission to do that."
        }
        if lower.contains("not found") && lower.contains("account") {
            return "We couldn't find that account."
        }
        if lower.contains("insufficient") {
            return "Your wallet balance is too low for this."
        }
        if lower.contains("incorrect pin") || lower.contains("invalid pin") {
            return "Incorrect wallet PIN. Please try again."
        }
        if lower.contains("dm_blocked") {
            return "You can't message this account."
        }
        if lower.contains("dm_closed") {
            return "This account isn't accepting new messages right now."
        }
        if lower.contains("dm_account_too_new") {
            return "This account only accepts messages from older accounts."
        }
        if lower.contains("dm_policy_following") {
            return "This person only accepts messages from people they follow."
        }
        if lower.contains("dm_policy_mutuals") {
            return "Only mutual followers can message this account."
        }
        if lower.contains("dm_policy_verified") {
            return "This person only accepts messages from verified accounts."
        }
        if lower.contains("dm_policy_campus") {
            return "This person only accepts messages from their campus."
        }
        if lower.contains("dm_policy_subscribers") {
            return "Only subscribers and people they follow can message this account."
        }
        if lower.contains("dm_request_media_disabled") {
            return "Wait for this person to accept your message request before sending media."
        }
        if lower.contains("account_unavailable") {
            return "This account isn't available right now."
        }
        if msg.count > 160 {
            return fallback
        }
        if let regex = devLeakRegex {
            let range = NSRange(msg.startIndex..<msg.endIndex, in: msg)
            if regex.firstMatch(in: msg, options: [], range: range) != nil {
                return fallback
            }
        }
        return msg
    }

    public static func friendly(
        error: Error?,
        fallback: String = "Something went wrong. Please try again."
    ) -> String {
        guard let error else { return fallback }
        let nsErr = error as NSError
        if nsErr.domain == NSURLErrorDomain {
            switch nsErr.code {
            case NSURLErrorTimedOut:
                return "That took too long. Please try again."
            case NSURLErrorNotConnectedToInternet,
                 NSURLErrorNetworkConnectionLost,
                 NSURLErrorCannotFindHost,
                 NSURLErrorCannotConnectToHost,
                 NSURLErrorDNSLookupFailed,
                 NSURLErrorSecureConnectionFailed:
                return "Check your internet connection and try again."
            default:
                break
            }
        }
        return friendly(error.localizedDescription, fallback: fallback)
    }
}
