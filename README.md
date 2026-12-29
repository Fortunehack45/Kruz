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
  <img src="https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Swift-5.9%2B-F05138?style=for-the-badge&logo=swift&logoColor=white" alt="Swift" />
  <img src="https://img.shields.io/badge/TypeScript-5.8-3178C6?style=for-the-badge&logo=typescript&logoColor=white" alt="TypeScript" />
  <img src="https://img.shields.io/badge/Rust-Edition%202021-000000?style=for-the-badge&logo=rust&logoColor=white" alt="Rust" />
  <img src="https://img.shields.io/badge/JavaScript-ES%20Modules-F7DF1E?style=for-the-badge&logo=javascript&logoColor=black" alt="JavaScript" />
  <img src="https://img.shields.io/badge/SQL%20%2F%20PL%2FpgSQL-PostgreSQL%2017-4169E1?style=for-the-badge&logo=postgresql&logoColor=white" alt="PostgreSQL SQL" />
  <img src="https://img.shields.io/badge/WebAssembly-kruz__core.wasm-654FF0?style=for-the-badge&logo=webassembly&logoColor=white" alt="WebAssembly" />
  <img src="https://img.shields.io/badge/C%20FFI-iOS%20Header-A8B9CC?style=for-the-badge&logo=c&logoColor=black" alt="C FFI" />
  <img src="https://img.shields.io/badge/Lean%204-Formal%20Verification-2B3137?style=for-the-badge" alt="Lean 4" />
  <img src="https://img.shields.io/badge/HTML5-Web%20%26%20RTC-E34F26?style=for-the-badge&logo=html5&logoColor=white" alt="HTML5" />
  <img src="https://img.shields.io/badge/CSS3-Adaptive%20UI-1572B6?style=for-the-badge&logo=css3&logoColor=white" alt="CSS3" />
  <img src="https://img.shields.io/badge/XML%20%2F%20SVG-Vectors%20%26%20Manifests-FF6600?style=for-the-badge" alt="XML and SVG" />
</p>

### Frameworks & Client SDKs
<p>
  <img src="https://img.shields.io/badge/Jetpack%20Compose-BOM%202024.10.01-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
  <img src="https://img.shields.io/badge/Material%203-Adaptive%20UI-757575?style=for-the-badge&logo=materialdesign&logoColor=white" alt="Material 3" />
  <img src="https://img.shields.io/badge/SwiftUI-iOS%2017%2B-007AFF?style=for-the-badge&logo=swift&logoColor=white" alt="SwiftUI" />
  <img src="https://img.shields.io/badge/ActivityKit%20%26%20WidgetKit-Dynamic%20Island-111111?style=for-the-badge&logo=apple&logoColor=white" alt="ActivityKit and WidgetKit" />
  <img src="https://img.shields.io/badge/React-19.1%20%2F%2018.3-20232A?style=for-the-badge&logo=react&logoColor=61DAFB" alt="React" />
  <img src="https://img.shields.io/badge/Vite-6.3-646CFF?style=for-the-badge&logo=vite&logoColor=white" alt="Vite" />
  <img src="https://img.shields.io/badge/Node.js-22%20LTS-339933?style=for-the-badge&logo=nodedotjs&logoColor=white" alt="Node.js" />
  <img src="https://img.shields.io/badge/WebRTC-Spaces%20%26%20Calls-333333?style=for-the-badge&logo=webrtc&logoColor=white" alt="WebRTC" />
  <img src="https://img.shields.io/badge/OkHttp-4.12-000000?style=for-the-badge" alt="OkHttp" />
  <img src="https://img.shields.io/badge/Phosphor%20Icons-Unified%20Icon%20Set-111827?style=for-the-badge" alt="Phosphor Icons" />
</p>

### Cloud, Payments, Build & Testing Tools
<p>
  <img src="https://img.shields.io/badge/Supabase-Postgres%20%7C%20Auth%20%7C%20Realtime%20%7C%20Storage-3FCF8E?style=for-the-badge&logo=supabase&logoColor=white" alt="Supabase" />
  <img src="https://img.shields.io/badge/Firebase-FCM%20HTTP%20v1-FFCA28?style=for-the-badge&logo=firebase&logoColor=black" alt="Firebase FCM" />
  <img src="https://img.shields.io/badge/APNs-Apple%20Push-000000?style=for-the-badge&logo=apple&logoColor=white" alt="APNs" />
  <img src="https://img.shields.io/badge/Paystack-NGN%20Wallet%20%26%20Transfers-00C3F7?style=for-the-badge" alt="Paystack" />
  <img src="https://img.shields.io/badge/Railway-Docker%20Backend-0B0D0E?style=for-the-badge&logo=railway&logoColor=white" alt="Railway" />
  <img src="https://img.shields.io/badge/Vercel-Web%20%26%20Admin-000000?style=for-the-badge&logo=vercel&logoColor=white" alt="Vercel" />
  <img src="https://img.shields.io/badge/Gradle-8.14.3%20%7C%20AGP%208.7.2-02303A?style=for-the-badge&logo=gradle&logoColor=white" alt="Gradle" />
  <img src="https://img.shields.io/badge/Cargo-Rust%20LTO-DEA584?style=for-the-badge&logo=rust&logoColor=black" alt="Cargo" />
  <img src="https://img.shields.io/badge/SwiftPM-Package%20Manager-F05138?style=for-the-badge&logo=swift&logoColor=white" alt="SwiftPM" />
  <img src="https://img.shields.io/badge/Docker-node%3A22--slim-2496ED?style=for-the-badge&logo=docker&logoColor=white" alt="Docker" />
  <img src="https://img.shields.io/badge/GitHub%20Actions-CI%2FCD-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="GitHub Actions" />
  <img src="https://img.shields.io/badge/R8%20%2F%20ProGuard-Minification-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="R8" />
  <img src="https://img.shields.io/badge/JUnit%204%20%26%20Robolectric-4.14.1-25A162?style=for-the-badge&logo=junit5&logoColor=white" alt="JUnit and Robolectric" />
</p>

### Detailed Languages, Frameworks & Tooling Breakdown

| Category | Technologies & Exact Versions | Purpose in Kruz |
|---|---|---|
| **Languages** | **Kotlin** `2.0.21` (`.kt`, `.kts`), **Swift** `5.9+`, **TypeScript** `5.8.3` / `5.6.3`, **Rust** `2021`, **JavaScript** (Node `22` ESM), **SQL / PL/pgSQL** (PostgreSQL `17`), **WebAssembly** (`.wasm`), **C** (`.h` FFI), **Lean 4**, **HTML5**, **CSS3**, **XML**, **SVG**, **YAML**, **TOML**, **JSON** | End-to-end native mobile clients, desktop/web clients, zero-dependency math/ranking core, backend services, database logic, and formal economic proofs |
| **Android Stack** | **Jetpack Compose** (`BOM 2024.10.01`), **Material 3**, `material3-window-size-class`, **Jetpack WindowManager** `1.3.0`, **AndroidX Core KTX** `1.15.0`, **Activity Compose** `1.9.3`, **Kotlin Coroutines**, **OkHttp** `4.12.0`, **Firebase Cloud Messaging** `24.1.0`, **Google Services Plugin** `4.4.2`, **MediaSession / PiP**, **WebRTC**, **Canvas 3D**, **R8 / ProGuard** | 60–120 Hz native Android UI, foldable/tablet adaptive panes, multi-account push & inline reply actions, PiP video, Space replays, and release APK/AAB optimization |
| **iOS Stack** | **SwiftUI**, **Swift Concurrency** (`async/await`), **ActivityKit**, **WidgetKit** (Dynamic Island & Live Activities), **AVFoundation**, **MediaPlayer** (`MPNowPlayingInfoCenter`), **UserNotifications (APNs)**, **CryptoKit**, **Security (Keychain)**, **ImageIO**, **Swift Package Manager** | 1:1 native iOS & iPadOS client, lock-screen & Dynamic Island live call/Space capsules, downsampled 2 GB RAM image caching, and multi-account APNs switching |
| **Web & Admin Stack** | **React** `19.1` (`web/`) & `18.3` (`admin/`), **Vite** `6.3` / `6.0`, **TypeScript Compiler (`tsc`)**, **`@supabase/supabase-js`** `2.121.0`, **`@phosphor-icons/react`** `2.1.10`, **WebAssembly Runtime**, **MediaSession API**, **WebRTC** | Responsive mobile + full desktop web client, internal moderation/payout operations console, and bot-aware OpenGraph share-card routing |
| **Backend & Services** | **Node.js `>= 22`** (`node:22-slim` Docker), Native HTTP/Fetch server, **Google OAuth2 RS256 JWT** (FCM HTTP v1), **`@resvg/resvg-js`** `2.6.2` (SVG→PNG receipt & OG card renderer), **Paystack API** (NGN charges, P2P, transfers, DVA, webhooks) | Zero-delay push outbox worker, multi-account FCM/APNs delivery, NGN payment processing, dynamic OG preview cards, and auth fallback endpoints |
| **Core Engine & Proofs** | **Rust `kruz_core`** (`cdylib`, `rlib`, `staticlib`; `opt-level = 3`, `lto = "fat"`, `panic = "abort"`), **WASM / JNI / C-FFI**, **Lean 4** (`formal/KruzEconomy.lean`) | NaN-safe Newton-Raphson Post Market bonding curve, 1024-slot batch ranking for Pulse/Reels/Stories/Squads, Wilson score sorting, and formal conservation proofs |
| **Database & Infrastructure** | **Supabase** (PostgreSQL `17`, Row-Level Security, Auth + PKCE OAuth2, Realtime WebSockets, Storage buckets, RPCs & triggers), **Railway**, **Vercel**, **Docker**, **Firebase**, **Gradle `8.14.3` / AGP `8.7.2`**, **Cargo**, **GitHub Actions** | Primary transactional database, real-time messaging/presence/calls, media CDN, cloud hosting, and automated Android Debug APK + signed Play Store AAB builds |
| **Testing & Verification** | **JUnit 4** `4.13.2`, **Robolectric** `4.14.1`, **Jetpack Compose UI Test**, **Node.js `node:test`**, **Swift XCTest**, custom iOS/Web parity & memory budget scripts (`scripts/verify_ios_parity.mjs`) | Automated Android unit/Compose/memory/notification tests, backend FCM & route regression tests, 64-file iOS syntax/parity verification, and Web parity tests |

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
