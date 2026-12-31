import SwiftUI

#if canImport(SafariServices) && canImport(UIKit)
import SafariServices
import UIKit

private func kruzStripTrackingParams(_ url: URL) -> URL {
    guard var comps = URLComponents(url: url, resolvingAgainstBaseURL: false),
          let items = comps.queryItems, !items.isEmpty else {
        return url
    }
    let blocked: Set<String> = [
        "fbclid", "gclid", "gclsrc", "dclid", "msclkid", "twclid", "yclid", "igshid",
        "mc_cid", "mc_eid", "_hsenc", "_hsmi", "mkt_tok", "oly_anon_id", "oly_enc_id",
        "vero_id", "vero_conv", "wickedid", "spm", "si", "feature",
    ]
    let filtered = items.filter { item in
        let k = item.name.lowercased()
        return !k.hasPrefix("utm_") && !k.hasPrefix("ref_") && !blocked.contains(k)
    }
    if filtered.count == items.count { return url }
    comps.queryItems = filtered.isEmpty ? nil : filtered
    return comps.url ?? url
}

/// X-style in-app browser sheet backed by native SFSafariViewController,
/// synced with the active Kruz theme (Light, Dim, Black) and stripping tracking params.
struct KruzInAppBrowser: UIViewControllerRepresentable {
    let url: URL
    var palette: KruzPalette = .dark

    func makeUIViewController(context: Context) -> SFSafariViewController {
        let cfg = SFSafariViewController.Configuration()
        cfg.entersReaderIfAvailable = false
        cfg.barCollapsingEnabled = true
        let cleanUrl = kruzStripTrackingParams(url)
        let vc = SFSafariViewController(url: cleanUrl, configuration: cfg)
        vc.preferredBarTintColor = UIColor(palette.bgCanvas)
        vc.preferredControlTintColor = UIColor(palette.brand)
        vc.overrideUserInterfaceStyle = palette.isDark ? .dark : .light
        vc.dismissButtonStyle = .close
        return vc
    }

    func updateUIViewController(_ uiViewController: SFSafariViewController, context: Context) {
        uiViewController.preferredBarTintColor = UIColor(palette.bgCanvas)
        uiViewController.preferredControlTintColor = UIColor(palette.brand)
        uiViewController.overrideUserInterfaceStyle = palette.isDark ? .dark : .light
    }
}
#else
struct KruzInAppBrowser: View {
    let url: URL
    var palette: KruzPalette = .dark
    var body: some View {
        Link("Open in Browser", destination: url)
            .padding()
    }
}
#endif
