import SwiftUI

#if canImport(SafariServices) && canImport(UIKit)
import SafariServices
import UIKit

/// X-style in-app browser sheet backed by native SFSafariViewController.
struct KruzInAppBrowser: UIViewControllerRepresentable {
    let url: URL

    func makeUIViewController(context: Context) -> SFSafariViewController {
        let cfg = SFSafariViewController.Configuration()
        cfg.entersReaderIfAvailable = false
        let vc = SFSafariViewController(url: url, configuration: cfg)
        vc.preferredControlTintColor = UIColor(red: 1.0, green: 0.310, blue: 0.016, alpha: 1.0)
        vc.dismissButtonStyle = .close
        return vc
    }

    func updateUIViewController(_ uiViewController: SFSafariViewController, context: Context) {}
}
#else
struct KruzInAppBrowser: View {
    let url: URL
    var body: some View {
        Link("Open in Browser", destination: url)
            .padding()
    }
}
#endif
