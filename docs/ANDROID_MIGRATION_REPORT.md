# Kruz — Complete Web-to-Native Android Migration Report

> **Source of truth:** `web/` (Vite + React 19 + TypeScript)
> **Native target:** `android/` (Kotlin 2.0.21 + Jetpack Compose + Material 3 primitives only where appropriate — zero WebView, zero Capacitor/Ionic/Cordova/React Native, zero Liquid Glass/blur shaders)

## 1. Project Structure & Architecture

```text
android/app/src/main/
├── AndroidManifest.xml
├── java/com/kruz/app/
│   ├── MainActivity.kt              # Edge-to-edge host, KruzAppRoot state container, BackHandler, Toast, Drawer, route preview hook
│   ├── model/Models.kt              # Immutable data models & SampleData matching web/src/data/mockData.ts
│   └── ui/
│       ├── theme/DesignTokens.kt    # Dark (#000000), Dim (#15202B), Light (#FFFFFF) tokens + Inter KruzFontFamily
│       ├── components/
│       │   ├── TopHeaderBar.kt      # 50dp 3-column header (statusBarsPadding FIRST) + kruz wordmark + NotePencilIcon
│       │   ├── BottomTabBar.kt      # Icon-only 52dp bar + unread dot
│       │   ├── KruzMedia.kt         # KruzAvatar, KruzSwitch (#1D9BF0), VerifiedBadge, MediaFrame, MiniSparkline, NotePencilIcon
│       │   └── SpaceMiniPlayer.kt   # Docked Live Space bar + expandable speaker grid sheet
│       └── screens/
│           ├── PulseFeedScreen.kt   # X/Threads timeline, Live Spaces, Poll, $KRUZ Cashtag, 5-slot action bar, X Thread detail
│           ├── SquadsScreen.kt      # Search, underline community tabs, Hot/New/Top, 4 posts, Reddit collapsible nested comments
│           ├── VibeMatchScreen.kt   # Atmospheric self-preview, Video/Voice toggle, live peer photo, tappable PiP/split-screen, icebreakers
│           ├── ReelsScreen.kt       # VerticalPager full-bleed photos, Live PK 50/50 split + score bar, opaque 68% TikTok comment sheet
│           ├── ChatHubScreen.kt     # Search pill, DMs/Groups/World underline tabs, online dots, full encrypted Chat Room
│           ├── ComposeScreen.kt     # Post/Reel/Squad/Escrow studio, Recent photos tray, 280-char progress ring, Reel viewfinder
│           ├── ProfileScreen.kt     # Campus banner, overlapping avatar, Edit Profile sheet, Posts/Replies/Media/Saved tabs
│           ├── WalletEscrowSheet.kt # NGN balance, Escrow/Market/Coins tabs, atomic state buttons, MiniSparkline, Coin Store 2x2
│           ├── SafetySuiteSheet.kt  # 1.5s Hold-to-SOS pointerInput button, Meetup Check-In, Quick Hide, NIN HMAC badge, Duress PIN, contacts
│           ├── SettingsPrivacySheet.kt # Profile summary, Black/Dim/Light theme selector, Data Saver, Circle/Square avatar, Default-OFF AI switches
│           ├── NotificationsSheet.kt # Unread-cleared notifications bottom sheet
│           └── DiscreetCoverScreen.kt # Interactive 5.0 CGPA calculator (3-tap header unlock)
└── res/
    ├── drawable/ic_launcher.xml     # Crescent mark matching Canva logo (DAHex8mGKc8)
    ├── drawable-nodpi/*.jpg         # All 9 real JPEG media assets bundled natively
    └── font/inter_*.ttf             # Official Inter static TTF weights (400, 500, 600, 700, 800)
```

## 2. Design System Token Mapping (Web CSS → Kotlin)

| Token | Web (`web/src/styles/app.css`) | Android (`DesignTokens.kt`) |
|---|---|---|
| Dark Canvas | `#000000` | `Color(0xFF000000)` |
| Dim Canvas | `#15202B` | `Color(0xFF15202B)` |
| Light Canvas | `#FFFFFF` | `Color(0xFFFFFFFF)` |
| Subtle Surface | `#111113` | `Color(0xFF111113)` |
| Opaque Sheet | `#121214` (Dark) / `#15202B` (Dim) / `#FFFFFF` (Light) | `palette.sheetBg` |
| Brand Blue | `#1D9BF0` | `Color(0xFF1D9BF0)` (also custom `KruzSwitch` track) |
| Coral / Like | `#FF2D55` | `Color(0xFFFF2D55)` |
| Emerald / Repost | `#00BA7C` | `Color(0xFF00BA7C)` |
| Upvote / Downvote | `#FF4500` / `#7193FF` | `Color(0xFFFF4500)` / `Color(0xFF7193FF)` |
| Wordmark | `Inter`, 20px, weight 800, `-0.055em` | `KruzFontFamily`, `20.sp`, `FontWeight.ExtraBold`, `(-1.1).sp` |
| Header Height | `50px + env(safe-area-inset-top)` | `.statusBarsPadding().height(50.dp)` |
| Bottom Bar Height | `52px + env(safe-area-inset-bottom)` | `.height(52.dp)` + `.navigationBarsPadding()` |

## 3. Screen-by-Screen Migration & Verification Checklist

| # | Screen / Feature | Web Source | Native Compose | Robolectric Preview PNG | Status |
|---|---|---|---|---|---|
| 1 | Pulse Feed (For you / Campus / Following) | `PulseFeedView.tsx` | `PulseFeedScreen.kt` | `android_01_pulse.png` | Verified |
| 2 | X Thread Detail + Nested Replies | `PulseFeedView.tsx` | `PulseFeedScreen.kt` | `android_02_x_thread.png` | Verified |
| 3 | Squads Community Feed (4 posts + Search + Hot/New/Top) | `SquadsView.tsx` | `SquadsScreen.kt` | `android_03_squads.png` | Verified |
| 4 | Reddit Collapsible Nested Thread Tree | `SquadsView.tsx` | `SquadsScreen.kt` | `android_04_reddit_thread.png` | Verified |
| 5 | VibeMatch Lobby + Active Call + PiP/Split | `VibeMatchView.tsx` | `VibeMatchScreen.kt` | `android_05_vibe.png` | Verified |
| 6 | Reels VerticalPager + Live PK 50/50 | `ReelsView.tsx` | `ReelsScreen.kt` | `android_06_reels.png` | Verified |
| 7 | TikTok Opaque 68% Comment Sheet | `ReelsView.tsx` | `ReelsScreen.kt` | `android_07_tiktok_comments.png` | Verified |
| 8 | Chat Hub (DMs / Groups / World) + Chat Room | `ChatHubView.tsx` | `ChatHubScreen.kt` | `android_08_chat.png` | Verified |
| 9 | Profile Page + Edit Profile Sheet | `ProfilePage.tsx` | `ProfileScreen.kt` | `android_09_profile.png` | Verified |
| 10 | Left Slide-Out Drawer (8 rows + blue KruzSwitch) | `SideDrawer.tsx` | `MainActivity.kt` | `android_10_drawer.png` | Verified |
| 11 | Compose Studio — Post Mode + Recent Photos | `ComposeModal.tsx` | `ComposeScreen.kt` | `android_11_compose_post.png` | Verified |
| 12 | Compose Studio — Reel Viewfinder | `ComposeModal.tsx` | `ComposeScreen.kt` | `android_12_compose_reel.png` | Verified |
| 13 | Wallet & Escrow Sheet (Escrow / Market / Coins) | `WalletEscrowSheet.tsx` | `WalletEscrowSheet.kt` | `android_13_wallet.png` | Verified |
| 14 | Safety Suite Sheet (Hold-to-SOS / Check-In / KYC / Duress) | `SafetySuiteSheet.tsx` | `SafetySuiteSheet.kt` | `android_14_safety.png` | Verified |
| 15 | Settings & Privacy Sheet (Themes / Data Saver / AI OFF) | `ProfileAndHubSheet.tsx` | `SettingsPrivacySheet.kt` | `android_15_settings.png` | Verified |
| 16 | Notifications Sheet | `App.tsx` | `NotificationsSheet.kt` | Wired (opened via Bell) | Compiled |
| 17 | Live Space Mini-Player & Speaker Modal | `SpaceMiniPlayer.tsx` | `SpaceMiniPlayer.kt` | Wired (opened via Space pill) | Compiled |
| 18 | Discreet 5.0 CGPA Cover Calculator | `DiscreetCover.tsx` | `DiscreetCoverScreen.kt` | Wired (Quick Hide) | Compiled |

## 4. Visual Comparison Fixes Applied

1. **Inter TTF Font Bundling**: Replaced system Roboto fallback with exact bundled `Inter` static TTF weights (`400`–`800`), giving matching lowercase `kruz` wordmark geometry and crisp tabular numbers.
2. **Header Inset Clipping Fix**: Fixed Compose modifier ordering (`.statusBarsPadding().height(50.dp)` instead of `.height(50.dp).statusBarsPadding()`) on Profile, Thread detail, Compose, and Discreet Cover headers.
3. **Custom `KruzSwitch`**: Replaced Material 3 default lavender/purple `Switch` with `#1D9BF0` blue `KruzSwitch` across Drawer, Compose, Safety, and Settings.
4. **Top-Right Compose Icon (`NotePencilIcon`)**: Replaced clunky `Icons.Outlined.EditNote` horizontal-lines glyph with a custom `Canvas` rounded-square + diagonal pencil matching Phosphor `NotePencil` 1:1.
5. **Reels Comment Count Formatting**: Added locale comma formatting (`1,248 comments` instead of `1248 comments`).
6. **X Thread Reply Icons**: Replaced Unicode `↩ / ↻ / ♡` characters with vector Compose icons (`ChatBubbleOutline`, `Repeat`, `FavoriteBorder` / `Favorite`, `BarChart`).
7. **Anonymous Squad Comment Avatars**: Replaced duplicate `"MA"` initials on `Masked Hawk` / `Masked Owl` with clean `VisibilityOff` mask icon circles.
8. **Reel Viewfinder Overlay**: Replaced duplicate `"Post"` pill in top-right camera overlay with `Cameraswitch` flip icon.
9. **Zero Placeholder Dialogs**: Replaced earlier `AlertDialog` stubs with full opaque bottom sheets (`WalletEscrowSheet`, `SafetySuiteSheet`, `SettingsPrivacySheet`, `NotificationsSheet`) and interactive `DiscreetCoverScreen`.

## 5. Known Limitations & Honest Verification Notes

- **Visual Rendering Runtime**: This Windows host reports `VirtualizationFirmwareEnabled = False` (VT-x disabled in BIOS) and `7.9 GB RAM`, preventing hardware-accelerated x86_64 AVD emulator boot. All 15 native Android previews were rendered via **Robolectric 4.14.1 `@GraphicsMode(GraphicsMode.Mode.NATIVE)`** (real Android Skia native runtime on JVM) at `390dp × 844dp @ xhdpi` (`780×1688 px`), verifying actual compiled Jetpack Compose layouts, bundled JPEGs, and bundled Inter fonts. Minor device-specific status-bar/navigation-bar chrome height differences may still appear on physical OEM skins.
- **No Remote Backend Yet**: Both `web/` and `android/` run against matching in-memory `SampleData` state; payments, NIN/KYC, WebRTC video calls, live PK streams, and SMS/WhatsApp SOS dispatch are interactive local simulations awaiting backend wiring.
- **Release Signing**: `assembleRelease` builds an unsigned release APK to validate release compilation; production Play Store publishing requires configuring a keystore signingConfig.
- **Strict Zero-Blur Compliance**: Confirmed zero `RenderEffect`, zero `ultraThinMaterial`, zero `backdrop-filter`, and zero default Material 3 `Switch(` calls.
