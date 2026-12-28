import XCTest
@testable import KruzApp

final class KruzMemoryBudgetTests: XCTestCase {
    func testTwoGbBudgetStaysWithinThreeToFivePercentTarget() {
        let twoGb: UInt64 = 2 * 1024 * 1024 * 1024
        let budget = KruzMemoryManager.budget(forPhysicalMemoryBytes: twoGb)

        XCTAssertEqual(budget.tierName, "low_2gb")
        XCTAssertEqual(budget.imageCacheBytes, 10 * 1024 * 1024)
        XCTAssertEqual(budget.urlCacheMemoryBytes, 4 * 1024 * 1024)
        XCTAssertEqual(budget.fastCacheMaxEntries, 64)
        XCTAssertEqual(budget.videoForwardBufferSeconds, 3.0)
        XCTAssertEqual(budget.maxFeedImagePx, 720)
        XCTAssertEqual(budget.maxLightboxImagePx, 1280)

        let baselineBytes = Double(48 * 1024 * 1024) // Typical UIKit/SwiftUI + Metal baseline on 2 GB iPhone
        let maxKruzCacheBytes = Double(budget.imageCacheBytes + budget.urlCacheMemoryBytes)
        let pct = ((baselineBytes + maxKruzCacheBytes) / Double(twoGb)) * 100.0
        XCTAssertLessThanOrEqual(pct, 5.0)
        XCTAssertGreaterThanOrEqual(pct, 2.5)
    }

    func testFastCacheTrimClearsEntries() {
        KruzFastCache.shared.trimMemory(aggressive: true)
        XCTAssertEqual(KruzFastCache.shared.approxEntryCount(), 0)
    }
}
