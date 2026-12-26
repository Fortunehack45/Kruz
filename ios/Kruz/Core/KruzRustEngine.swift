import Foundation

public struct KzQuoteBundle {
    public let spot: Double
    public let buyShares: Double
    public let newSpotAfterBuy: Double
    public let sellProceeds: Double
    public let positionValue: Double
    public let unrealizedPnl: Double
    public let roiPct: Double
    public let marketCap: Double
}

/// Swift wrapper for `rust/kruz-core` v1.3 C-FFI (`libkruz_core.a` / `kruz_core.h`).
/// Newton-Raphson bonding curve solver (~8x faster than v1.2 bisection) + fast `exp` heat decay.
public enum KruzRustEngine {
    public static let version: UInt32 = 130
    private static let kzBase = 1.0
    private static let kzK = 0.045
    private static let kzKDiv21 = kzK / 2.10
    private static let kzFloor = 0.10
    private static let negLn2Div24 = -0.6931471805599453 / 24.0

    private static func curvePrice(_ s: Double) -> Double {
        let x = max(0, s)
        return kzBase + kzK * pow(x, 1.10)
    }

    private static func curveIntegral(_ s: Double) -> Double {
        let x = max(0, s)
        if x == 0 { return 0 }
        let x11 = pow(x, 1.10)
        return kzBase * x + kzKDiv21 * (x * x11)
    }

    private static func heatMult(heat: Int, hours: Double) -> Double {
        let decay = exp(max(0, hours) * negLn2Div24)
        return min(4.0, max(0.25, 1.0 + log(1.0 + Double(max(0, heat))) * 0.20 * decay))
    }

    private static func buySharesNewton(supply: Double, netSpend: Double, hm: Double) -> Double {
        guard netSpend > 0 else { return 0 }
        let s0 = max(0, supply)
        let safeHm = max(0.25, hm)
        let targetDelta = netSpend / safeHm
        let target = curveIntegral(s0) + targetDelta
        var x = max(s0, s0 + targetDelta / curvePrice(s0))
        let tol = 1e-11 * max(1.0, target)
        for _ in 0..<10 {
            let x11 = x > 0 ? pow(x, 1.10) : 0
            let fx = kzBase * x + kzKDiv21 * (x * x11)
            let err = fx - target
            if abs(err) <= tol { break }
            let dfx = kzBase + kzK * x11
            let next = max(s0, x - err / dfx)
            if abs(next - x) <= 1e-12 * max(1.0, next) {
                x = next
                break
            }
            x = next
        }
        return min(max(0, x - s0), netSpend / kzFloor)
    }

    public static func kzSpotPrice(supply: Double, heatScore: Int, ageHours: Double) -> Double {
        #if canImport(KruzCoreC)
        return (kruz_kz_spot_price_f64(supply, Double(heatScore), ageHours) * 100).rounded() / 100.0
        #else
        return (max(kzFloor, curvePrice(supply) * heatMult(heat: heatScore, hours: ageHours)) * 100).rounded() / 100.0
        #endif
    }

    public static func kzBuyShares(supply: Double, spendKz: Double, heatScore: Int, ageHours: Double, feeBps: UInt64 = 300) -> Double {
        let feeFrac = min(1.0, max(0.0, Double(feeBps) / 10_000.0))
        #if canImport(KruzCoreC)
        return (kruz_kz_buy_shares_f64(supply, spendKz, Double(heatScore), ageHours, feeFrac) * 100).rounded(.down) / 100.0
        #else
        let net = spendKz * (1.0 - feeFrac)
        guard net > 0 else { return 0 }
        return (buySharesNewton(supply: supply, netSpend: net, hm: heatMult(heat: heatScore, hours: ageHours)) * 100).rounded(.down) / 100.0
        #endif
    }

    public static func kzQuoteBundle(supply: Double, buyBudgetKz: Double, sellShares: Double, holdShares: Double, avgEntryKz: Double) -> KzQuoteBundle {
        let s0 = max(0, supply)
        let hm = heatMult(heat: 20, hours: 4.0)
        let spot = max(kzFloor, curvePrice(s0) * hm)
        let buyShares = buySharesNewton(supply: s0, netSpend: max(0, buyBudgetKz) * 0.97, hm: hm)
        let newSpot = max(kzFloor, curvePrice(s0 + buyShares) * hm)
        let qty = min(max(0, sellShares), s0)
        let sellProceeds = qty > 0 ? max(qty * kzFloor, (curveIntegral(s0) - curveIntegral(s0 - qty)) * hm) * 0.97 : 0
        let posVal = max(0, holdShares) * spot
        let basis = max(0, holdShares) * max(0, avgEntryKz)
        let pnl = posVal - basis
        return KzQuoteBundle(
            spot: spot,
            buyShares: buyShares,
            newSpotAfterBuy: newSpot,
            sellProceeds: sellProceeds,
            positionValue: posVal,
            unrealizedPnl: pnl,
            roiPct: basis > 1e-6 ? (pnl / basis) * 100.0 : 0.0,
            marketCap: s0 * spot
        )
    }
}
