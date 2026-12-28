# Kruz iOS & iPadOS App (Swift / SwiftUI)

100% UI/UX & Live Supabase parity with `android/` using exact Kruz Black/Dim/Light design tokens (`#0C0C0E` / `#12151C` / `#F5F5F7` + `#FF5A36` coral brand).

## Surface Policy
- **Zero Liquid Glass / zero `.ultraThinMaterial` / zero blur shaders.**
- Solid flat tonal surfaces (`bgCanvas`, `bgSubtle`, `bgCard`) + crisp `1pt` `borderHairline` dividers.
- Supports **Black** (default), **Dim** (OLED slate), and **Light** modes.
- Full iPadOS adaptive layouts (`KruzAdaptiveLayout.swift`): persistent navigation rail/sidebar on `.medium`/`.expanded` widths, 2-pane master-detail for Chat, Calls, Wallet, Creator Studio, and Notifications, centered `660pt` feed, adaptive `LazyVGrid`s, and `580pt` modal sizing.

## Running in Xcode
1. Open Xcode 15+ on macOS.
2. Create an iOS 17+ / iPadOS 17+ SwiftUI App target (`Kruz`) and add this `ios/` directory as a local Swift Package, linking `KruzApp` and `KruzLiveActivities`.
3. Configure **URL Types** (`CFBundleURLSchemes`: `kruz`) and **Associated Domains** (`applinks:app.kruzsocial.xyz`) so `kruz://auth/callback`, `kruz://payment/callback`, `kruz://shortcut/*`, and `/post/`, `/u/`, `/k/`, `/g/` route into `KruzRootView`.
4. Add permissions to the host app `Info.plist`:
   - `NSCameraUsageDescription`
   - `NSMicrophoneUsageDescription`
   - `NSPhotoLibraryUsageDescription`
   - `NSSupportsLiveActivities` = `YES`
   - `UIBackgroundModes`: `audio`, `remote-notification`, `voip`
5. Enable **Push Notifications** and **Background Modes** capabilities in Xcode so `KruzPushManager` registers APNs device tokens via `register_push_token(platform = "ios")`.

## Dynamic Island & Live Activities Setup
1. In Xcode, choose **File > New > Target > Widget Extension** (e.g., `KruzWidgets`), **check "Include Live Activity"**.
2. Link the shared `KruzLiveActivities` SwiftPM library product (`Sources/KruzLiveActivities/`) to **both** the main `Kruz` app target and the `KruzWidgets` extension target.
3. Replace the generated widget bundle file in `KruzWidgets` with `ios/WidgetExtensionTemplate/KruzLiveActivityWidgetBundle.swift` (which provides the `@main` `WidgetBundle` binding `KruzCallLiveActivityWidget`, `KruzSpaceLiveActivityWidget`, and `KruzUploadLiveActivityWidget`).
4. Ensure `NSSupportsLiveActivities = YES` is set in the main app's `Info.plist`.
