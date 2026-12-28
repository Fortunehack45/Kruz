import SwiftUI

public enum KruzPostTombstoneReason: String {
    case deletedAuthor = "deleted_author"
    case deletedModerator = "deleted_moderator"
    case authorSuspended = "author_suspended"
    case unavailable = "unavailable"
    case notFound = "not_found"

    public static func fromServer(_ raw: String?) -> KruzPostTombstoneReason {
        switch (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "author", "deleted_author": return .deletedAuthor
        case "moderator", "deleted_moderator": return .deletedModerator
        case "suspended", "author_suspended": return .authorSuspended
        case "not_found": return .notFound
        default: return .unavailable
        }
    }

    public var message: String {
        switch self {
        case .deletedAuthor: return "This post was deleted by the post author."
        case .deletedModerator: return "This post is unavailable because it violated the Kruz Rules."
        case .authorSuspended: return "This post is from a suspended account."
        case .notFound: return "Hmm... this post doesn't exist."
        case .unavailable: return "This post is unavailable."
        }
    }
}

public struct KruzInlinePostTombstone: View {
    public let palette: KruzPalette
    public let reason: KruzPostTombstoneReason
    public var onLearnMore: (() -> Void)? = nil

    public var body: some View {
        HStack(spacing: 10) {
            Text(reason.message)
                .font(.system(size: 13.5))
                .foregroundColor(palette.inkMuted)
                .frame(maxWidth: .infinity, alignment: .leading)
            if let onLearnMore, reason == .deletedModerator {
                Button("Learn more", action: onLearnMore)
                    .font(.system(size: 12.5, weight: .bold))
                    .foregroundColor(palette.brand)
                    .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(RoundedRectangle(cornerRadius: 14).fill(palette.bgSubtle))
        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.borderHairline, lineWidth: 1))
    }
}

public struct KruzDeletedPostView: View {
    public let palette: KruzPalette
    public let reason: KruzPostTombstoneReason
    public let onBack: () -> Void
    public var onGoHome: (() -> Void)? = nil
    public var onSearch: (() -> Void)? = nil
    public var onLearnMore: (() -> Void)? = nil

    private var subtitle: String {
        switch reason {
        case .notFound: return "It may have been deleted, or the link is no longer valid."
        case .deletedModerator: return "Kruz removes posts that violate the Kruz Rules to keep campuses safe."
        case .authorSuspended: return "Kruz suspends accounts that violate the Kruz Rules."
        default: return "The author removed this post, so its content is no longer available."
        }
    }

    public var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Button(action: onBack) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundColor(palette.inkPrimary)
                        .frame(width: 34, height: 34)
                        .background(Circle().fill(palette.bgCard))
                }
                .buttonStyle(.plain)
                Text("Post")
                    .font(.system(size: 17, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                Spacer()
            }
            .padding(.horizontal, 14)
            .frame(height: 54)
            Rectangle().fill(palette.borderHairline).frame(height: 1)

            Spacer()
            VStack(spacing: 12) {
                ZStack {
                    Circle().fill(palette.bgSubtle).frame(width: 56, height: 56)
                    Circle().stroke(palette.borderHairline, lineWidth: 1).frame(width: 56, height: 56)
                    Image(systemName: reason == .deletedModerator ? "flag.fill" : "eye.slash")
                        .font(.system(size: 22))
                        .foregroundColor(palette.inkMuted)
                }
                Text(reason.message)
                    .font(.system(size: 20, weight: .heavy))
                    .foregroundColor(palette.inkPrimary)
                    .multilineTextAlignment(.center)
                Text(subtitle)
                    .font(.system(size: 14))
                    .foregroundColor(palette.inkMuted)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: 320)
                HStack(spacing: 10) {
                    if let onGoHome {
                        Button("Go home", action: onGoHome)
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.btnSolidInk)
                            .padding(.horizontal, 18)
                            .padding(.vertical, 10)
                            .background(Capsule().fill(palette.btnSolidBg))
                            .buttonStyle(.plain)
                    }
                    if let onSearch {
                        Button("Search posts", action: onSearch)
                            .font(.system(size: 13.5, weight: .bold))
                            .foregroundColor(palette.inkPrimary)
                            .padding(.horizontal, 18)
                            .padding(.vertical, 10)
                            .background(Capsule().fill(palette.bgSubtle))
                            .overlay(Capsule().stroke(palette.borderStrong, lineWidth: 1))
                            .buttonStyle(.plain)
                    }
                }
                .padding(.top, 8)
                if let onLearnMore, reason == .deletedModerator || reason == .authorSuspended {
                    Button("Learn more", action: onLearnMore)
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundColor(palette.brand)
                        .buttonStyle(.plain)
                        .padding(.top, 4)
                }
            }
            .padding(.horizontal, 28)
            Spacer()
        }
        .background(palette.bgCanvas)
    }
}
