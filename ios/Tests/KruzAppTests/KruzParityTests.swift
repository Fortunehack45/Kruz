import XCTest
@testable import KruzApp
@testable import KruzLiveActivities

final class KruzParityTests: XCTestCase {
    func testDesignTokensParity() {
        XCTAssertEqual(DesignTokens.currencySymbol, "₦")
        XCTAssertEqual(DesignTokens.radiusMd, 12)
        XCTAssertEqual(DesignTokens.radiusLg, 16)
        XCTAssertTrue(DesignTokens.dark.isDark)
        XCTAssertTrue(DesignTokens.oled.isDark)
        XCTAssertFalse(DesignTokens.light.isDark)
    }

    func testErrorFormatterSanitizesTechnicalJargon() {
        XCTAssertEqual(
            KruzErrorFormatter.friendly("PGRST203: function public.join_vibe_queue failed"),
            "Something went wrong. Please try again."
        )
        XCTAssertEqual(
            KruzErrorFormatter.friendly("Paystack 500 error for 123e4567-e89b-12d3-a456-426614174000"),
            "Something went wrong. Please try again."
        )
        XCTAssertEqual(
            KruzErrorFormatter.friendly("Invalid login credentials"),
            "Incorrect email or password."
        )
        XCTAssertEqual(
            KruzErrorFormatter.friendly("Insufficient wallet balance"),
            "Your wallet balance is too low for this."
        )
    }

    func testNotificationPrefs16KeysAndTransactionRouting() {
        var prefs = NotificationPrefs()
        XCTAssertEqual(prefs.toDictionary().count, 16)
        XCTAssertTrue(prefs.allowsKind("withdrawal"))
        XCTAssertTrue(prefs.allowsKind("kz_reward"))
        XCTAssertTrue(prefs.allowsKind("draft_reminder"))
        XCTAssertTrue(prefs.allowsKind("scheduled_published"))
        XCTAssertTrue(prefs.allowsKind("contact_joined"))
        prefs.draftReminders = false
        XCTAssertFalse(prefs.allowsKind("draft_reminder"))
        prefs.contactJoined = false
        XCTAssertFalse(prefs.allowsKind("contact_joined"))
        XCTAssertTrue(prefs.allowsKind("follow"))
        prefs.posts = false
        XCTAssertFalse(prefs.allowsKind("scheduled_published"))
        prefs.walletMonetization = false
        XCTAssertFalse(prefs.allowsKind("withdrawal"))
        XCTAssertFalse(prefs.allowsKind("kz_reward"))
        XCTAssertFalse(prefs.allowsKind("market_trade"))
        XCTAssertFalse(prefs.allowsKind("tip"))
    }

    func testTransactionPushParsing() {
        let marketTarget = KruzPushManager.parseNotificationUserInfo([
            "kind": "market_trade",
            "target_post_id": "post-123",
        ])
        XCTAssertEqual(marketTarget.tab, .pulse)
        XCTAssertEqual(marketTarget.postId, "post-123")

        let kzTarget = KruzPushManager.parseNotificationUserInfo(["kind": "kz_reward"])
        XCTAssertTrue(kzTarget.openWallet)
        XCTAssertEqual(kzTarget.walletSection, "kz")

        let withdrawalTarget = KruzPushManager.parseNotificationUserInfo(["kind": "withdrawal"])
        XCTAssertTrue(withdrawalTarget.openWallet)
        XCTAssertEqual(withdrawalTarget.walletSection, "cash")
    }

    func testDeepLinkParsing() throws {
        let authUrl = try XCTUnwrap(URL(string: "kruz://auth/callback?code=pkce_123"))
        XCTAssertEqual(KruzPushManager.parseDeepLinkURL(authUrl).oauthCode, "pkce_123")

        let payUrl = try XCTUnwrap(URL(string: "kruz://payment/callback?paystack_ref=ref_999"))
        let payTarget = KruzPushManager.parseDeepLinkURL(payUrl)
        XCTAssertEqual(payTarget.paystackReference, "ref_999")
        XCTAssertTrue(payTarget.openWallet)

        let postUrl = try XCTUnwrap(URL(string: "https://app.kruzsocial.xyz/post/abc123"))
        let postTarget = KruzPushManager.parseDeepLinkURL(postUrl)
        XCTAssertEqual(postTarget.tab, .pulse)
        XCTAssertEqual(postTarget.postId, "abc123")
    }

    func testAdaptiveLayoutModeBreakpoints() {
        XCTAssertEqual(resolveKruzLayoutMode(width: 390, horizontalSizeClass: .compact), .compact)
        XCTAssertEqual(resolveKruzLayoutMode(width: 768, horizontalSizeClass: .regular), .medium)
        XCTAssertEqual(resolveKruzLayoutMode(width: 1194, horizontalSizeClass: .regular), .expanded)
    }

    func testCallVisualKindResolution() {
        let groupCall = KruzCallItem(
            id: "c1", hostId: "u1", callType: "voice", mode: "group", title: "Room",
            status: "active", inviteCode: "ABCD1234", groupName: "CSC 400L", conversationId: "conv1"
        )
        XCTAssertEqual(groupCall.visualKind, .group)
    }
}
