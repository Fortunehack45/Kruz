# Kruz Android App (Kotlin / Jetpack Compose)

100% UI/UX parity with `web/` and `ios/` using exact design tokens from [`design-system/tokens.json`](../design-system/tokens.json).

## Surface Policy
- **Zero Liquid Glass / zero RenderEffect blur / zero translucent floating pills.**
- Crisp solid flat tonal surfaces (`bgCanvas`, `bgSubtle`, `bgHover`) + `1.dp` `borderHairline` dividers — tuned for smooth 60fps performance and battery preservation on mid-range Tecno, Infinix, and Samsung A-series Android devices across Nigerian campuses.
- Supports **Dark** (default), **True OLED Black**, and **Light** modes.

## Running in Android Studio
1. Open `android/` in Android Studio Ladybug+ (JDK 17).
2. Sync Gradle and run on an emulator or Android 7.0+ (API 24+) device.
3. Wire LiveKit Android SDK (`io.livekit:livekit-android`) inside `VibeMatchScreen.kt` for real peer WebRTC streams.
