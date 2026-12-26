# Kruz — Student & Gen Z Social Super-App (Multi-Platform Monorepo)

> Working codename: **Kruz** (easily renamed via [`design-system/tokens.json`](./design-system/tokens.json) and platform brand configs).

A Nigerian-first student & Gen Z social super-app combining:
- **Pulse** *(Twitter/X + Exes Audio Spaces)* — For You / Campus / Following feeds, polls, `$NGN`/`$EX` cashtags, quote posts, multi-collab stacks, threaded replies.
- **Squads** *(Reddit)* — Campus & interest boards (`c/unilag`, `c/tech-ng`, `c/jamb-utme`, `c/hostel-gist`, `c/confessions`, `c/side-hustle`), upvote/downvote karma, **Mask Mode** anonymous posting, nested collapsible comment threads.
- **VibeMatch** *(Omegle-style Random Student Video Call, rebuilt safely)* — Pre-call camera check, Privacy Shield (blur/mask), **Voice Roulette** low-data audio mode, campus & vibe filters, mutual interest icebreaker pill, **1-tap Red Flag Panic Shield**, live text overlay + AI icebreakers, and smooth **Next** matching.
- **Reels & Live PK** *(TikTok + Exes Live)* — Vertical snap-scroll 9:16 Reels, Live PK split-screen battles with gift combos, rotating sound disc, Data Saver badge.
- **Chat Hub** *(Exes Messaging)* — AES-256-GCM encrypted DMs, Group Chats, World Chat, voice note player, emoji reactions, 1-on-1 call modal.
- **Exes Platform Features** — **NDPA 2023 Personal Safety Suite** (1.5s Hold-to-SOS, Meetup Check-In `/track/...`, NIN & `.edu.ng` KYC status, Silent Duress PIN, Quick Hide **CGPA Calculator** Discreet Cover), **NGN Anti-Scam Escrow & Ex Coin Market**, **Default-OFF AI Agent Data Gates**, Dark / **True OLED Black** / Light themes, and **Data Saver Mode**.

### Surface Policy: True Native Black + Unified Phosphor Icons (No Liquid Glass)
Per design directive, **zero Liquid Glass, zero `backdrop-filter` blur, and zero glass refraction** are used anywhere. The v5 design system uses a **true black `#000000` canvas** (plus **Dim `#15202B`** and **Light `#FFFFFF`** themes), **`Inter` / system UI typography**, a single unified **`@phosphor-icons/react`** icon family (`fill` for active tabs & Reels overlay icons, `regular` for chrome), and crisp high-contrast solid/hairline buttons with zero translucent glow pills.

### Web = 100% Mobile UI/UX Parity
The Vite + React web app renders the exact same mobile layout (`max-width: 460px` centered on wide desktop monitors, edge-to-edge on phones) with the exact same `50px` TopBar, icon-only `52px` 5-tab BottomTabBar, full-screen multi-mode Add Post studio, native Profile page, clean slide-out drawer, and bottom sheets as iOS and Android.

## Workspace Layout
```text
new social/
├── design-system/
│   └── tokens.json                          # Single source of truth for colors, radii, typography & tabs
├── docs/
│   └── REA_RESEARCH_AND_UX_BLUEPRINT.md     # REA MCP Exes findings, Naija UX research, Name shortlist & Parity matrix
├── web/                                     # Vite + React 19 + TypeScript (100% mobile parity UI)
├── ios/                                     # Native Apple iOS app (Swift 5.9+ / SwiftUI)
└── android/                                 # Native Android app (Kotlin / Jetpack Compose + Material 3)
```

## Quick Start (Web App Locally)
```powershell
cd web
npm.cmd install
npm.cmd run dev -- --host 127.0.0.1 --port 5173
```
Open **http://localhost:5173** in your browser.

## Build Check (Web)
```powershell
cd web
npm.cmd run build
```

## How to Change the App Name
1. Edit `brand.name` in [`design-system/tokens.json`](./design-system/tokens.json)
2. Edit `BRAND.name` in [`web/src/config/brand.ts`](./web/src/config/brand.ts)
3. Edit `DesignTokens.brandName` in [`ios/Sources/KruzApp/DesignTokens.swift`](./ios/Sources/KruzApp/DesignTokens.swift)
4. Edit `DesignTokens.BRAND_NAME` in [`android/app/src/main/java/com/kruz/app/ui/theme/DesignTokens.kt`](./android/app/src/main/java/com/kruz/app/ui/theme/DesignTokens.kt)

See [`docs/REA_RESEARCH_AND_UX_BLUEPRINT.md`](./docs/REA_RESEARCH_AND_UX_BLUEPRINT.md) for the full brand name shortlist and REA research notes.
