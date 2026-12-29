# Kruz

**Kruz** is a cross-platform social, messaging, live audio, video, and creator-economy super-app built natively for **Android**, **iOS**, and **Web**, backed by a shared **Rust** core engine, **PostgreSQL (Supabase)** data layer, **Node.js** real-time push/payments backend, and **Lean 4** formal economic proofs.

> **Proprietary Software — All Rights Reserved.**  
> Unauthorized copying, cloning, redistribution, or derivative use of this software is strictly prohibited and subject to legal action. See [LEGAL.md](./LEGAL.md) for the full copyright and enforcement notice.

---

## Core Product Capabilities

- **Pulse & Threads** — Multi-feed social stream (*For You*, *Campus*, *Following*, *Live*), multi-post linked threads, polls, quote posts, reposts with notes, comment-repost deep links, bookmarks, and rich media viewers.
- **Squads (Communities)** — Campus and interest communities (`k/...`), upvote/downvote karma, anonymous Mask Mode posting, and nested collapsible comment threads.
- **Reels** — Full-screen vertical 9:16 video feed with gesture scrubbing, double-tap likes, share-to-story, HD/1080p uploads, Picture-in-Picture (PiP), and system media controls.
- **Kruz Spaces (Live Audio & Replays)** — Instant and scheduled live audio rooms with host/co-host/speaker moderation, live chat, emoji reactions, MediaSession controls, and X-style recorded Space Replays.
- **VibeMatch & Calls** — 1-on-1 voice/video calls, group calls, multi-user calls, scheduled call invites, native ringtone delivery, Dynamic Island / Live Capsules, and safe campus video/voice matching.
- **Chat Hub** — 1-on-1 DMs, group chats, message requests & privacy controls, reply jump-to-message, story replies, HD media with captions, voice notes, read receipts, and tier-scaled pinned chats/messages.
- **Dual Wallet & Creator Monetization** — Real NGN Cash Wallet powered by Paystack (deposits, P2P transfers, creator tips, subscriptions, bank account resolution, withdrawals, downloadable PDF/image receipts, PIN protection, Hide Balance privacy toggle) alongside non-cash **Kruz Points (KZ)** daily streaks and the **Post Market** bonding curve.
- **3D Achievements & Profiles** — Milled 3D collectible achievement coins with color-matched Kruz mascot reverse plates, pinned profile showcases, verified & organization/affiliate badges, and multi-account switching (up to 10 accounts per device) with automatic account-switching push notifications.
- **Adaptive Cross-Platform UX** — True OLED Black, Dim, and Light themes; unified Phosphor iconography; phone, tablet, iPad, foldable, and full desktop layouts; adaptive low-RAM budget targeting 3%–5% footprint on 2 GB devices.

---

## Architecture & Repository Layout

```text
kruz/
├── android/                # Native Android app (Kotlin, Jetpack Compose, Material 3, Gradle)
├── ios/                    # Native iOS app & Dynamic Island Live Activities (Swift, SwiftUI, SPM)
├── web/                    # Responsive Web & Desktop app (React 19, TypeScript, Vite)
├── admin/                  # Internal Operations & Moderation Console (React 18, TypeScript, Vite)
├── backend/                # Push (FCM/APNs), Paystack, Auth-fallback & Signaling API (Node.js 22)
├── rust/kruz-core/         # Zero-dependency Rust core engine (WASM / JNI / C-FFI)
├── supabase/               # PostgreSQL schema, RLS policies, RPCs, triggers & migrations
├── formal/                 # Lean 4 formal proofs for Post Market bonding curve & invariants
├── design-system/          # Shared cross-platform design tokens (tokens.json)
├── scripts/                # Parity verification, icon sync & campus data tooling
├── docs/                   # Architecture, algorithm & UX research blueprints
├── .github/workflows/      # CI/CD pipelines (Android Debug APK & signed Play Store AAB)
├── README.md               # Project overview & technical documentation
└── LEGAL.md                # Proprietary copyright, IP protection & legal enforcement notice
```

---

## Technology Stack

### Programming Languages
| Language | Version / Standard | Role in Kruz |
|---|---|---|
| **Kotlin** | `2.0.21` (JVM 17) | Native Android client, Compose UI, MediaSession, FCM push & multi-account engine |
| **Swift** | `5.9+` (iOS 17+) | Native iOS client, SwiftUI views, APNs, Keychain & Dynamic Island Live Activities |
| **TypeScript** | `5.8.3` / `5.6.3` | Web application (`web/`) and Admin Console (`admin/`) |
| **Rust** | Edition `2021` | `kruz_core` bonding-curve math, Newton-Raphson solver & 1024-slot feed ranker |
| **JavaScript (ESM)** | Node.js `>= 22.0` | Railway backend service (`backend/`), FCM HTTP v1 dispatcher & build/parity scripts |
| **SQL / PL/pgSQL** | PostgreSQL 15+ | Supabase tables, Row-Level Security policies, transactional RPCs & push outbox triggers |
| **Lean 4** | Lean 4 | Formal verification of exact minor-unit bonding-curve conservation (`formal/KruzEconomy.lean`) |
| **HTML5 / CSS3 / XML** | Modern Web & Android | Responsive web styling, WebRTC media bridge views & Android vector/manifest resources |

### Frameworks, SDKs & Libraries
| Layer | Frameworks & Libraries |
|---|---|
| **Android** | Jetpack Compose (`BOM 2024.10.01`), Material 3, `material3-window-size-class`, Jetpack WindowManager (`1.3.0`), AndroidX Core KTX (`1.15.0`), Activity Compose (`1.9.3`), OkHttp (`4.12.0`), Firebase Cloud Messaging (`24.1.0`), WebRTC / MediaPlayer / MediaSession, R8 Minifier & Resource Shrinker |
| **iOS** | SwiftUI, Swift Package Manager, ActivityKit & WidgetKit (Dynamic Island / Live Activities), AVFoundation, UserNotifications (APNs), CryptoKit, Security Framework (Keychain), ImageIO |
| **Web & Admin** | React `19.1` (`web/`) & React `18.3` (`admin/`), Vite `6`, `@supabase/supabase-js`, `@phosphor-icons/react` |
| **Backend** | Native Node.js HTTP/Fetch server, Google OAuth2 JWT signer for FCM HTTP v1, `@resvg/resvg-js` (SVG-to-PNG rendering), Paystack NGN API (charges, transfers, DVA, webhooks) |
| **Database & Cloud** | Supabase (PostgreSQL, Auth, Realtime, Storage, RLS), Railway (Docker backend deployment), Vercel (Web & Admin hosting), Firebase (FCM) |

### Build Tools, CI/CD & Testing
| Category | Tools |
|---|---|
| **Build Systems** | Gradle `8.14.3` + Android Gradle Plugin `8.7.2`, Swift Package Manager, Cargo (Rust `opt-level = 3`, `lto = "fat"`), Vite `6`, TypeScript Compiler (`tsc`), Docker |
| **CI/CD** | GitHub Actions (`android-debug-apk.yml`, `android-play-aab.yml`), Railway auto-deploy, Vercel deploy |
| **Testing & Quality** | JUnit 4, Robolectric `4.14.1`, Jetpack Compose UI Test, Node.js `node:test`, custom iOS syntax/parity verifier (`scripts/verify_ios_parity.mjs`), Lean 4 formal theorem checker |

---

## Local Development

### Web App
```bash
cd web
npm install
npm run dev -- --host 127.0.0.1 --port 5173
```

### Admin Console
```bash
cd admin
npm install
npm run dev
```

### Backend Service
```bash
cd backend
npm install
npm start
```

### Android App
Requires **JDK 17**, **Android SDK (compileSdk 36, minSdk 24, targetSdk 35)**, and **Gradle 8.14.3**:
```bash
cd android
gradle :app:assembleDirectDebug
gradle :app:bundlePlayRelease
```

### iOS Package
Requires **Xcode 15+ / Swift 5.9+** targeting **iOS 17+**:
```bash
cd ios
swift build
swift test
```

### Rust Core Engine
```bash
cd rust/kruz-core
cargo build --release
```

---

## Verification Suites

- **Backend tests:** `cd backend && node --test test/fcmPush.test.mjs test/fcmPush.regression.test.mjs test/serverRoutes.test.mjs`
- **Web parity & build:** `cd web && node --test tests/kruzWebParity.test.mjs && npm run build`
- **iOS parity & static audit:** `node scripts/verify_ios_parity.mjs`
- **Android unit & UI tests:** `cd android && gradle :app:testDirectDebugUnitTest`

---

## Legal & Intellectual Property

This repository and all associated source code, assets, designs, algorithms, databases, and binaries are the exclusive proprietary property of **Kruz**. **No license is granted.** Any unauthorized copying, distribution, or commercial exploitation will be enforced in court. Please read **[LEGAL.md](./LEGAL.md)** before accessing or handling any part of this codebase.
