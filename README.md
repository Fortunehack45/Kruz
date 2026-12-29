<div align="center">

<img src="./design-system/kruz-logo-transparent.png" alt="Kruz" width="96" />

# kruz.

**Cross-Platform Social, Messaging, Live Audio, Reels & Creator-Economy Super-App**

Built natively for **Android**, **iOS**, and **Web** — powered by a shared **Rust** core engine, **PostgreSQL (Supabase)** data layer, **Node.js** real-time push & payments backend, and **Lean 4** formal economic proofs.

<p>
  <a href="./LEGAL.md"><img src="https://img.shields.io/badge/License-Proprietary%20%7C%20All%20Rights%20Reserved-DC2626?style=for-the-badge" alt="Proprietary License" /></a>
  <img src="https://img.shields.io/badge/Android-API%2024%E2%80%9336-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android" />
  <img src="https://img.shields.io/badge/iOS-17%2B%20%7C%20Dynamic%20Island-000000?style=for-the-badge&logo=apple&logoColor=white" alt="iOS" />
  <img src="https://img.shields.io/badge/Web-React%2019%20%2B%20Vite%206-111827?style=for-the-badge&logo=react&logoColor=61DAFB" alt="Web" />
</p>

<p>
  <a href="#core-capabilities">Capabilities</a> &nbsp;·&nbsp;
  <a href="#system-architecture">Architecture</a> &nbsp;·&nbsp;
  <a href="#technology-stack">Tech Stack</a> &nbsp;·&nbsp;
  <a href="#repository-structure">Structure</a> &nbsp;·&nbsp;
  <a href="#local-development">Development</a> &nbsp;·&nbsp;
  <a href="#verification--testing">Verification</a> &nbsp;·&nbsp;
  <a href="./LEGAL.md">Legal Notice</a>
</p>

</div>

---

> [!CAUTION]
> **Proprietary Software — All Rights Reserved.**  
> This codebase is closed-source intellectual property owned exclusively by **Kruz**. Unauthorized copying, cloning, modification, redistribution, or commercial use is strictly prohibited and will be prosecuted in court. See **[LEGAL.md](./LEGAL.md)** for full terms.

---

## Core Capabilities

| Module | Highlights |
|---|---|
| **Pulse & Threads** | *For You*, *Campus*, *Following*, and *Live* feeds; linked multi-post threads; polls; quote posts; reposts with commentary notes; deep-linked comment reposts; bookmarks; HD media viewer. |
| **Squads** | Campus and interest communities (`k/...`), upvote/downvote karma, **Mask Mode** anonymous posting, moderation roles, and nested collapsible discussions. |
| **Reels** | Full-screen 9:16 vertical video stream with drag scrubbing, double-tap likes, share-to-story, 1080p HD uploads, Picture-in-Picture (PiP), and system MediaSession controls. |
| **Kruz Spaces** | Instant and scheduled live audio rooms via WebRTC with host/co-host/speaker moderation, live chat, reactions, and X-style recorded **Space Replays** with background playback. |
| **Calls & VibeMatch** | 1-on-1 voice/video calls, group calls, multi-user calls, scheduled call invites, native device ringtone delivery, Dynamic Island / Live Capsules, and campus video/voice matching. |
| **Chat Hub** | 1-on-1 DMs, group chats, message requests & DM privacy controls, reply jump-to-message, story replies, HD media with captions, voice notes, read receipts, and tier-scaled pinned chats/messages. |
| **Dual Wallet & Monetization** | Real **NGN Cash Wallet** (Paystack deposits, P2P transfers, creator tips, subscriptions, bank resolution, withdrawals, downloadable PDF/image receipts, PIN protection, **Hide Balance** privacy toggle) + non-cash **Kruz Points (KZ)** streaks and the **Post Market** bonding curve. |
| **3D Achievements & Identity** | Milled 3D collectible achievement coins with color-matched Kruz mascot reverse plates, verified/organization/affiliate badges, and a **10-account vault** with automatic account-switching push notifications. |
| **Adaptive Cross-Platform UX** | True OLED Black (`#000000`), Dim, and Light themes; unified Phosphor iconography; phone, tablet, iPad, foldable, and desktop layouts; adaptive low-RAM budget targeting **3%–5% on 2 GB devices**. |

---

## System Architecture

```mermaid
flowchart TB
    subgraph Clients["Native & Web Clients"]
        AND["Android App<br/>Kotlin · Jetpack Compose · R8"]
        IOS["iOS App & Live Activities<br/>Swift · SwiftUI · ActivityKit"]
        WEB["Web & Desktop App<br/>React 19 · TypeScript · Vite"]
        ADM["Admin Console<br/>React 18 · TypeScript · Vite"]
    end

    subgraph Core["Shared Native Engine & Formal Proofs"]
        RUST["kruz_core (Rust)<br/>Bonding Curve · Batch Ranker<br/>WASM / JNI / C-FFI"]
        LEAN["Lean 4 Formal Spec<br/>Exact Ledger Invariants"]
    end

    subgraph Cloud["Backend, Realtime & Data Infrastructure"]
        SUPA["Supabase (PostgreSQL 15+)<br/>RLS · RPCs · Auth · Realtime · Storage"]
        NODE["Railway Backend (Node.js 22)<br/>FCM HTTP v1 · APNs · Paystack · RTC · Resvg"]
        PUSH["Firebase Cloud Messaging & APNs<br/>Multi-Account Data Pushes"]
        PAY["Paystack NGN Gateway<br/>Charges · Transfers · DVA · Webhooks"]
    end

    AND & IOS & WEB --> RUST
    LEAN -. verifies .-> RUST
    AND & IOS & WEB & ADM --> SUPA
    AND & IOS & WEB & ADM --> NODE
    SUPA -->|push_outbox & webhooks| NODE
    NODE --> PUSH
    NODE --> PAY
    PUSH --> AND & IOS
```

---

## Technology Stack

### Programming Languages
<p>
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Swift-5.9%2B-F05138?style=flat-square&logo=swift&logoColor=white" alt="Swift" />
  <img src="https://img.shields.io/badge/TypeScript-5.8-3178C6?style=flat-square&logo=typescript&logoColor=white" alt="TypeScript" />
  <img src="https://img.shields.io/badge/Rust-2021-000000?style=flat-square&logo=rust&logoColor=white" alt="Rust" />
  <img src="https://img.shields.io/badge/JavaScript-Node.js%2022-F7DF1E?style=flat-square&logo=javascript&logoColor=black" alt="JavaScript" />
  <img src="https://img.shields.io/badge/PostgreSQL-PL%2FpgSQL-4169E1?style=flat-square&logo=postgresql&logoColor=white" alt="PostgreSQL" />
  <img src="https://img.shields.io/badge/Lean%204-Formal%20Proofs-2B3137?style=flat-square" alt="Lean 4" />
  <img src="https://img.shields.io/badge/HTML5%20%2F%20CSS3%20%2F%20XML-UI%20%26%20Resources-E34F26?style=flat-square&logo=html5&logoColor=white" alt="HTML5 CSS3 XML" />
</p>

### Frameworks, SDKs & Infrastructure
<p>
  <img src="https://img.shields.io/badge/Jetpack%20Compose-BOM%202024.10.01-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/SwiftUI-iOS%2017%2B-007AFF?style=flat-square&logo=swift&logoColor=white" alt="SwiftUI" />
  <img src="https://img.shields.io/badge/React-19.1-20232A?style=flat-square&logo=react&logoColor=61DAFB" alt="React" />
  <img src="https://img.shields.io/badge/Vite-6.3-646CFF?style=flat-square&logo=vite&logoColor=white" alt="Vite" />
  <img src="https://img.shields.io/badge/Supabase-Postgres%20%2B%20RLS-3FCF8E?style=flat-square&logo=supabase&logoColor=white" alt="Supabase" />
  <img src="https://img.shields.io/badge/Firebase-FCM%20HTTP%20v1-FFCA28?style=flat-square&logo=firebase&logoColor=black" alt="Firebase" />
  <img src="https://img.shields.io/badge/WebRTC-Audio%20%26%20Video-333333?style=flat-square&logo=webrtc&logoColor=white" alt="WebRTC" />
  <img src="https://img.shields.io/badge/Paystack-NGN%20Payments-00C3F7?style=flat-square" alt="Paystack" />
  <img src="https://img.shields.io/badge/Railway-Backend-0B0D0E?style=flat-square&logo=railway&logoColor=white" alt="Railway" />
  <img src="https://img.shields.io/badge/Vercel-Web%20%26%20Admin-000000?style=flat-square&logo=vercel&logoColor=white" alt="Vercel" />
  <img src="https://img.shields.io/badge/Docker-Containers-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Docker" />
  <img src="https://img.shields.io/badge/GitHub%20Actions-CI%2FCD-2088FF?style=flat-square&logo=githubactions&logoColor=white" alt="GitHub Actions" />
</p>

### Full Stack Matrix

| Layer | Languages & Runtimes | Frameworks, Libraries & Tools |
|---|---|---|
| **Android Client** | Kotlin `2.0.21`, JVM `17`, XML | Jetpack Compose (`BOM 2024.10.01`), Material 3, Adaptive `WindowSizeClass`, Jetpack WindowManager `1.3.0`, AndroidX Core KTX `1.15.0`, Activity Compose `1.9.3`, OkHttp `4.12.0`, Firebase Messaging `24.1.0`, MediaSession / PiP, WebRTC Bridge, Gradle `8.14.3`, AGP `8.7.2`, R8 Minification |
| **iOS Client** | Swift `5.9+` (iOS `17+`) | SwiftUI, Swift Package Manager, ActivityKit & WidgetKit (Dynamic Island), AVFoundation, UserNotifications (APNs), CryptoKit, Security (Keychain), ImageIO |
| **Web Client** | TypeScript `5.8.3`, HTML5, CSS3 | React `19.1`, Vite `6.3`, `@supabase/supabase-js` `2.121`, `@phosphor-icons/react` `2.1`, WebAssembly (`kruz_core.wasm`), MediaSession API |
| **Admin Console** | TypeScript `5.6.3`, HTML5, CSS3 | React `18.3`, Vite `6.0`, `@phosphor-icons/react` `2.1` |
| **Backend API** | Node.js `>= 22` (ESM JavaScript) | Native Node HTTP/Fetch server, RS256 OAuth2 JWT signer for FCM HTTP v1, `@resvg/resvg-js` `2.6.2` (SVG→PNG rendering), Paystack REST & Webhook integration, Docker |
| **Core Engine** | Rust (`edition = 2021`), Lean `4` | Zero-dependency `kruz_core` (`cdylib` / `rlib` / `staticlib`, `opt-level = 3`, `lto = "fat"`), Newton-Raphson Post Market bonding curve, 1024-slot batch ranker, Lean 4 exact integer conservation proofs |
| **Database & Cloud** | SQL, PL/pgSQL | Supabase (PostgreSQL, Row-Level Security, Auth, Realtime, Storage, transactional RPCs, `push_outbox` triggers), Railway, Vercel, Firebase, GitHub Actions |
| **Testing & QA** | Kotlin, JavaScript, Swift | JUnit 4, Robolectric `4.14.1`, Jetpack Compose UI Test, Node.js `node:test`, custom cross-platform iOS/Web parity scripts |

---

## Engineering Highlights

- **Adaptive 2 GB RAM Optimization:** Dedicated memory budget controllers (`KruzMemoryBudget.kt` on Android, `KruzMemoryManager.swift` on iOS) enforce strict byte-bounded LRU image/artwork/gallery caches, `RGB_565` / `ImageIO` downsampling, streaming downloads, and release R8 shrinking (`~84.5%` DEX reduction) to keep footprint within **3%–5% on 2 GB RAM devices**.
- **Multi-Account Push & Deep-Linking:** `device_push_tokens` supports `UNIQUE (user_id, token)` so up to **10 saved accounts per device** stay reachable simultaneously. Tapping any notification automatically switches to the recipient account (cold or warm start, refreshing rotated JWTs) and opens the exact chat, post/comment, reel, wallet section, Space, or call.
- **Zero-Allocation 3D Medal Renderer:** Collectible achievement coins render with physical milled metallic edges, grounded studio shadows, and angle-reactive lighting inside a single Compose `Canvas` with pre-allocated reusable paths (`0 B/frame` allocations), matched 1:1 on iOS SwiftUI and Web CSS 3D.
- **Formally Verified Economy:** Post Market bonding-curve pricing and fee conservation are mathematically proven in Lean 4 (`formal/KruzEconomy.lean`) using exact integer minor units with zero `sorry` axioms.

---

## Repository Structure

```text
kruz/
├── android/                # Native Android client (Kotlin · Jetpack Compose · Gradle)
├── ios/                    # Native iOS package & Dynamic Island Live Activities (Swift · SwiftUI)
├── web/                    # Responsive Web & Desktop client (React 19 · TypeScript · Vite)
├── admin/                  # Operations, moderation & payout admin dashboard (React 18 · Vite)
├── backend/                # Push dispatcher (FCM/APNs), Paystack & API gateway (Node.js 22)
├── rust/kruz-core/         # Zero-dependency Rust pricing & ranking core (WASM / JNI / C-FFI)
├── formal/                 # Lean 4 formal proofs for Post Market economy & ledger invariants
├── supabase/               # PostgreSQL migrations, RLS policies, RPCs & notification triggers
├── design-system/          # Shared design tokens (colors, spacing, radii, typography)
├── scripts/                # Cross-platform parity audits, Phosphor icon sync & campus tooling
├── docs/                   # Architecture, algorithm & UX research specifications
├── .github/workflows/      # CI/CD workflows (Android Debug APK & signed Play Store AAB)
├── README.md               # Project documentation
└── LEGAL.md                # Proprietary copyright & legal enforcement notice
```

---

## Local Development

<details>
<summary><strong>Web & Admin Console (Node.js 22+)</strong></summary>

```bash
# Web application (http://127.0.0.1:5173)
cd web
npm install
npm run dev -- --host 127.0.0.1 --port 5173

# Admin console (http://127.0.0.1:5175)
cd admin
npm install
npm run dev
```

</details>

<details>
<summary><strong>Backend API & Push Worker (Node.js 22+)</strong></summary>

```bash
cd backend
npm install
npm start
```

</details>

<details>
<summary><strong>Android Application (JDK 17 · Gradle 8.14.3 · SDK 36)</strong></summary>

```bash
cd android
gradle :app:assembleDirectDebug
gradle :app:bundlePlayRelease
```

</details>

<details>
<summary><strong>iOS Package (Xcode 15+ · Swift 5.9+ · iOS 17+)</strong></summary>

```bash
cd ios
swift build
swift test
```

</details>

<details>
<summary><strong>Rust Core Engine (Cargo · Rust 2021)</strong></summary>

```bash
cd rust/kruz-core
cargo build --release
```

</details>

---

## Verification & Testing

| Target | Command |
|---|---|
| **Backend Push & Routes** | `cd backend && node --test test/fcmPush.test.mjs test/fcmPush.regression.test.mjs test/serverRoutes.test.mjs` |
| **Android Unit & UI Tests** | `cd android && gradle :app:testDirectDebugUnitTest` |
| **iOS Syntax & 1:1 Parity** | `node scripts/verify_ios_parity.mjs` |
| **Web Parity & Prod Build** | `cd web && node --test tests/kruzWebParity.test.mjs && npm run build` |

---

<div align="center">

**Copyright © 2026 Kruz. All Rights Reserved.**  
Unauthorized reproduction, distribution, or reverse engineering is strictly prohibited. See **[LEGAL.md](./LEGAL.md)**.

</div>
