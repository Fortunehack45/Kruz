# Kruz iOS App (Swift / SwiftUI)

100% UI/UX parity with `web/` and `android/` using exact design tokens from [`design-system/tokens.json`](../design-system/tokens.json).

## Surface Policy
- **Zero Liquid Glass / zero `.ultraThinMaterial` / zero blur shaders.**
- Solid flat tonal surfaces (`bgCanvas`, `bgSubtle`, `bgHover`) + crisp `1pt` `borderHairline` dividers.
- Supports **Dark** (default), **True OLED Black**, and **Light** modes.

## Running in Xcode
1. Open Xcode 15+ on macOS.
2. Create an iOS 17+ SwiftUI App target and add this directory as a local Swift Package (or drag `Sources/KruzApp/` directly into your app target).
3. Wire LiveKit Swift SDK (`livekit/client-sdk-swift`) inside `VibeMatchView` for real peer video/audio streams and `CallKit`/`PushKit` for incoming encrypted calls.
