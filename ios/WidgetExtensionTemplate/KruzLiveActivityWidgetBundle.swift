import SwiftUI

#if canImport(WidgetKit) && canImport(ActivityKit)
import WidgetKit
import KruzLiveActivities

@available(iOS 16.2, *)
@main
struct KruzLiveActivityWidgetBundle: WidgetBundle {
    var body: some Widget {
        KruzCallLiveActivityWidget()
        KruzSpaceLiveActivityWidget()
        KruzUploadLiveActivityWidget()
    }
}
#endif
