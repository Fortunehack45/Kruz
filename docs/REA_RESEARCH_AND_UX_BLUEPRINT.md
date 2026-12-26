# REA Deep Research & Cross-Platform UI/UX Blueprint

Working Codename: **Kruz** *(swappable globally via [`design-system/tokens.json`](../design-system/tokens.json) and [`web/src/config/brand.ts`](../web/src/config/brand.ts))*  
Target Market: **Nigerian University Students & Gen Z** (initial launch campuses: UNILAG, UI, OAU, UNN, ABU, FUTA, Covenant, LASU, UNIBEN, Babcock)  
Platforms: **Web (Vite + React + TypeScript)** · **Apple iOS (Swift / SwiftUI)** · **Android (Kotlin / Jetpack Compose)**

---

## 1. REA MCP Inspection Record (Exes Reference Artifact)

We used the `rea` MCP server (`inspect_artifact` and `inspect_analysis_view`) to inventory and audit the supplied `Exes-main` archive without executing any target code:

| Field | Value |
|---|---|
| Target File | `Exes-main (3)-aqimyd.zip` |
| SHA-256 | `5bf84c282a21308b4c4e04f1110878595dc7de823478216204ddc5c26fbaf817` |
| Root Evidence ID | `ev_0f21893419337721c4d9e68ba862d8cd7642e190d8b1bbec093ed81dbcf9f34f` |
| Summary View ID | `ev_e4ca7bc53911add5f28a36d219ef15d697e78c9510eb5b62c90e281fb3f051ad` |
| Inventory Counts | **596 files**, **186 directories**, **782 occurrences**, **707 nodes**, **0 integrity contradictions** |
| Authority / Method | Static shipped-artifact inspection (`complete-within-view`) |

### Observed Exes Architecture (Facts from Archive)
- **Workspace Surfaces**: `client/` (React 19 + TypeScript + Vite 8 + Capacitor 9), `server/` (Express 5 API + Supabase PostgreSQL `exes.*` schema with 123 tables), `admin/`, `developer-portal/`, and `boo-engine/` (Rust core compiled to WASM and Android JNI `.so`).
- **Design System & Rules (`client/src/index.css`, `DEVELOPMENT_RULES.md`)**:
  - Custom CSS variables (`--bg-canvas`, `--bg-subtle`, `--bg-hover`, `--border-hairline`, `--ink-primary`, `--ink-secondary`, `--ink-muted`, `--safe-emerald`, `--warn-amber`, `--sos-crimson`).
  - Safe-area enforcement (`--safe-top`, `--safe-bottom`) on every header, overlay, and bottom bar.
  - Tonal surface separation preferred over heavy borders or neon glows.
  - Affiliate badges (`<AffiliateBadge />`) rendered independently of KYC verification across all surfaces.
  - `avatar_shape` (`circle` vs `square`) respected on every avatar render.
- **Core Feature Modules Observed**:
  - **Social & Media**: `HomeFeed`, `PostCard`, `PollCard`, `CashtagInlineCard`, `QuotedPostEmbed`, `CollabAvatarStack`, `ReelsView`, `VideoStudioModal`, `SchedulePostSheet`, `DraftsPanel`, `BookmarksPanel`, `NewsSection`.
  - **Realtime Audio/Video**: `SpacesStrip`, `SpaceRoomView`, `SpaceMiniPlayer`, `CallOverlay`, `GroupCallRoom`, `LiveStreamView`, `LiveHubSheet`, `LiveLeaderboardSheet`, `GiftTraySheet`, `CoinStoreSheet`.
  - **Messaging**: `MessagesPanel`, `GroupChatView`, `WorldChatView`, `MessageRequestsPage`, `MessageSettingsPage`, `VoiceNotePlayer`, AES-256-GCM encryption at rest.
  - **Personal Safety (NDPA 2023)**: `HoldSosButton` (1.5s hold), `LiveTrackView` (`/track/:shareToken`), `KycPanel` (salted HMAC-SHA256 for NIN/Passport/Driver's License/Voter's Card), Silent Duress PIN, `DiscreetCover` (Quick Hide mode).
  - **Creator Economy & Escrow**: `WalletPanel`, `ExWalletTab`, `ExPostMarketSheet`, `CashtagMarketModal`, `CreatorStudioPanel`, `AnalyticsPage`, two-sided NGN atomic escrow.
  - **AI & Developer Platform**: `OAuthAuthorizeView` + default-**OFF** granular AI data gates (`allow_post_media`, `allow_account_profiles`, `allow_bio_websites`, `allow_account_mentions`, `allow_boo_context`, `allow_user_location`).
- **Unknowns / Not Observed at Runtime**: Live production Supabase queries, LiveKit media relay latency, and third-party payment webhooks (Paystack/Termii) were not executed during static inspection.

### Explicit Product Design Decision: Zero Liquid Glass
Although Exes includes an experimental `liquid-glass/` layer (`materials.css`, `LiquidGlassNavigation.tsx`, SVG refraction defs), **per explicit user decision we omit all Liquid Glass effects for now**:
- **Zero** `backdrop-filter: blur(...)`
- **Zero** SVG lens refraction shaders
- **Zero** `.ultraThinMaterial` / translucent frosted pills
- **Instead**: crisp **solid flat tonal surfaces** (`bgCanvas`, `bgSubtle`, `bgHover`, `bgCard`) separated by subtle `1px`/`1dp` hairline dividers (`borderHairline`). This delivers:
  1. **100% predictable pixel parity** across Web, iOS SwiftUI, and Android Jetpack Compose.
  2. **Significantly faster frame rates & lower battery drain** on mid-range Tecno/Infinix/Samsung A-series Android devices popular across Nigerian campuses.
  3. **Maximum readability** outdoors in bright Lagos/Abuja sunlight and at night in low-light hostel rooms.

---

## 2. Nigerian Gen Z & Student UX Research Synthesis

1. **Multi-Platform Convergence**: Nigerian undergrads bounce between WhatsApp (class groups & commerce), TikTok (discovery & skits), X/Twitter ("cruise", politics, tech, venting), and Reddit-style forums (anonymous confessions, JAMB/ASUU help). Unifying them under 5 thumb-reachable tabs eliminates app-switching fatigue.
2. **Dark Mode & True OLED Black First**: With erratic hostel power supply and heavy reliance on power banks, **Dark Mode is the default** and **True OLED Black (`#000000`)** is a first-class selectable theme to conserve OLED battery life and prevent glare during late-night scrolling.
3. **Data Economy First**: Mobile data (MTN/Airtel/Glo) is a real budget constraint. We include a global **Data Saver Mode** toggle and a **Voice Roulette (Low Data)** audio-only option inside VibeMatch random calls.
4. **Trust Layer Over Pure Anonymity (Fixing Omegle's Fatal Flaw)**:
   - Legacy Omegle failed because of zero accountability and unsafe exposure.
   - **Kruz VibeMatch** pairs spontaneity with student trust: `.edu.ng` / Matric + Exes NDPA-compliant salted-HMAC **NIN KYC** verification tags, **Pre-Call Camera Check**, **Background Blur / Privacy Mask** toggle, **Mutual Campus / Shared Interest** icebreaker pills, and a **1-Tap Red Flag Panic Shield** that instantly freezes the feed and opens report/block controls.
5. **100% Web-to-Mobile Parity**: Even on desktop monitors, the Vite+React web app renders inside a crisp centered mobile shell (`max-width: 430px`, `100dvh`) with the exact same solid `52px` TopBar, docked solid `60px` 5-tab BottomTabBar, and solid bottom sheets as SwiftUI (iOS) and Jetpack Compose (Android). Zero divergent desktop sidebars.

---

## 3. Brand Name Shortlist (Pick Your Final Name Anytime)

| Name | Vibe / Meaning | Why It Works for Naija Gen Z |
|---|---|---|
| **Kruz** *(active codename)* | From Nigerian slang *"cruise"* (vibes, gist, fun) | Punchy 4-letter name, clean app icon, instantly recognizable across campuses |
| **Zynk** | Sync / link up with peers | Energetic, global Gen Z feel for VibeMatch + squads |
| **Oya** | Nigerian pidgin *"let's go / right now"* | Iconic local energy, especially great for instant random video calls |
| **Gistly** | Clean spin on *"gist"* (trending talk/stories) | Clear editorial/social positioning for Pulse + Squads |
| **Kora** | Warm, rhythmic Afro-modern word | Strong brandability for creator economy + wallet |
| **Vybz** | Music, energy, late-night campus social | Speaks directly to Reels, Spaces & VibeMatch |
| **Sabi** | Pidgin *"to know / be smart"* | Strong tie to student learning, tech squads & verified creators |
| **Zed** | Ultra-minimal Gen Z identity | Global expansion potential beyond Nigeria |

To rename the entire app later, update `brand.name` in [`design-system/tokens.json`](../design-system/tokens.json) and `BRAND.name` in [`web/src/config/brand.ts`](../web/src/config/brand.ts) (plus the single `BRAND_NAME` constant in iOS `DesignTokens.swift` and Android `DesignTokens.kt`).

---

## 4. 100% Cross-Platform UI/UX Parity Matrix

Every measurement, color hex, surface rule, and interaction maps 1:1 across all three codebases:

| Element | Web (Vite + React) | iOS (SwiftUI) | Android (Jetpack Compose) |
|---|---|---|---|
| Design Tokens | `web/src/styles/app.css` | `ios/Sources/KruzApp/DesignTokens.swift` | `android/.../ui/theme/DesignTokens.kt` |
| Root Shell | Centered `430px` max-width (`100vw` on mobile) | Full-screen `NavigationStack` / `ZStack` | Full-screen `Scaffold` |
| Top Header | Solid `52px` + `env(safe-area-inset-top)` | Solid `52pt` + safe-area top | Solid `52.dp` + `statusBarsPadding()` |
| Bottom Tab Bar | Docked solid `60px` + `1px` top hairline | Docked solid `60pt` + `1pt` top hairline | Docked solid `60.dp` + `1.dp` top hairline |
| Tab 1: **Pulse** | `PulseFeedView.tsx` (For You/Campus/Following, Spaces, Polls, Cashtags, Replies) | `PulseFeedView.swift` | `PulseFeedScreen.kt` |
| Tab 2: **Squads** | `SquadsView.tsx` (Campus boards, Hot/New/Top, Vote, Mask Mode, Nested threads) | `SquadsView.swift` | `SquadsScreen.kt` |
| Tab 3: **Vibe** | `VibeMatchView.tsx` (Lobby, Privacy Shield, Voice Roulette, Call Stage, Panic, Next) | `VibeMatchView.swift` | `VibeMatchScreen.kt` |
| Tab 4: **Reels** | `ReelsView.tsx` (Snap 9:16 Reels, Live PK Battle, Gift rail, Data Saver badge) | `ReelsView.swift` | `ReelsScreen.kt` |
| Tab 5: **Chat** | `ChatHubView.tsx` (DMs, Groups, World Chat, AES badge, Voice Notes, Call modal) | `ChatHubView.swift` | `ChatHubScreen.kt` |
| Safety Suite | `SafetySuiteSheet.tsx` + `DiscreetCover.tsx` | `SafetySuiteView.swift` (incl. Discreet Cover) | `SafetySuiteSheet.kt` (incl. Discreet Cover) |
| Wallet & Escrow | `WalletEscrowSheet.tsx` (₦ Wallet, Escrow, Ex Coin sparkline, Coin Store) | `WalletEscrowView.swift` | `WalletEscrowSheet.kt` |
| Profile / AI Hub | `ProfileAndHubSheet.tsx` (Dark/OLED/Light, Data Saver, Avatar shape, Default-OFF AI gates) | Sheet inside `KruzApp.swift` | Modal sheet inside `MainActivity.kt` |
| Liquid Glass | **OFF (0 blur, 0 refraction)** | **OFF (0 `.ultraThinMaterial`)** | **OFF (0 blur/renderEffect)** |

---

## 5. REA Live UI Audit & Flagship Redesign Findings (Iteration 2)

We used `rea` MCP `capture_browser_scenario` at mobile viewport (`390x844`, dark mode) to audit both live reference sites and our initial Kruz prototype:

- **Reference Observations**:
  - `https://www.reddit.com/r/Nigeria/` (`ev_fe94f775895312c5fd4a7a0545c7cd41240454dc8e4526fa77204be56975cef8`): Returned an anti-bot `js_challenge=1` gate (stopped cleanly without bypassing).
  - **Exes Archive CSS Audit (`client/src/index.css`)**: Observed 3-column centered `.top-bar` (`grid-template-columns: 1fr auto 1fr`), tight `-8px` left-aligned horizontal `.post-actions` under tweet content, and clean `content-visibility: auto` `.post-card` styling.
- **Initial Kruz Prototype Audit (`ev_9da66fefebca17985d77ed4ae95addf0f87dd506f045b8c6208f803b33b84abf`)**:
  - **Issue Found**: Top banner crammed 6 controls (`avatar + Kruz + UNILAG + wallet + safety + notifications + compose`) into one row; bottom bar used bulky colored pills; VibeMatch and Reels used flat placeholder boxes instead of real photography/full-bleed video frames; header remained visible on immersive video tabs.
- **Flagship Fixes Applied (Zero Liquid Glass)**:
  1. **True OLED Black Default (`#000000`)** matching X & TikTok mobile, with `#16181C` tonal cards and `#2F3336` hairlines (plus Dark Slate & Crisp Light modes).
  2. **Minimal 3-Column `50px` Header** (`Avatar` left → `Kruz` monogram / title center → single action right), **hidden completely** on full-bleed `Vibe` and `Reels`.
  3. **X-Style Slide-Out Left Drawer (`SideDrawer.tsx`)** housing Wallet/Escrow, Safety Suite, Quick Hide GPA Cover, Creator Markets, Campus switcher, Bookmarks, AI Privacy (`0/5 ON`), Theme & Data Saver.
  4. **X-Style `Pulse`**: Compact live Spaces avatar rings, real 16:9 student photography, single-row header, polls, `$KRUZ` ticker, 5-column action row (`Comment`, `Repost`, `Like`, `Views`, `Bookmark/Share`), vertical thread connector sheet, floating emerald `+` FAB.
  5. **Reddit-Style `Squads`**: Colored `c/` community badges, `Join`/`Joined` pills, bold `16.5px` titles, `[↑ score ↓]` upvote/downvote pills, collapsible vertical thread lines with `OP` tags & Mask Mode.
  6. **Omegle / OmeTV / Azar-Style `VibeMatch`**: Full-bleed edge-to-edge realistic student video stage, swipe-left gesture to skip, tappable self-cam PiP for **50/50 Split-Screen**, lower-left floating chat bubbles + icebreaker chips, and 1-tap Red Flag panic freeze.
  7. **TikTok-Style `Reels` & `Live PK`**: Full-bleed vertical snap scroll, top floating tabs (`Live PK | Following | For You`), **bare crisp right-side action rail** (avatar `+` follow, heart, comment, bookmark, gift, share, spinning vinyl disc), double-tap heart burst, razor-thin progress bar, and Live PK 50/50 split screen.
  8. **9 Custom Photorealistic Nigerian Student & Campus Images** generated via `image-generator` and served from `web/public/media/*.jpg`.

---

## 6. Cross-Platform REA Research (Threads, Bluesky, Mastodon, Lemmy) & Original Brand System

Live `rea` MCP `capture_browser_scenario` captures at `390x844` dark mode:
- **Threads (`threads.com`)** — `ev_cd57a56750cfa47fc81a324a9d0a6a843f879e7037ceea1ed221a873435c81a4`:
  - Confirmed **icon-only 5-tab bottom navigation** (no cramped labels), inline **topic breadcrumb** (`author › Topic · 18h`), left-aligned 4-button action bar (`Like`, `Comment`, `Repost`, `Share`), continuous vertical thread lines, and crisp `15px / 21px` typography.
- **Bluesky (`bsky.app`)** — `ev_4faf5d04c7b524f9e8cba08672d15ab1875ba6fcb9d2572325c9d25933326523`:
  - Confirmed minimal drawer trigger + centered mark + clean underline feeds (`Discover | Feeds`).
- **Mastodon (`mastodon.social/explore`)** — `ev_35263df1c9d16db429f110f40c273d3b85c165a8b6b3166d7e888ca85fecac8a`:
  - Confirmed horizontal `Posts | Hashtags | News` tabs and clean `Reply / Boost / Like / Share / Save` row.
- **Lemmy (`lemmy.world`)** — `ev_a4a9643957500cbee1473ca5a6b4535aae875d34b9ec99738a6da66c7354fe1f`:
  - Hit Cloudflare anti-bot challenge (stopped cleanly without bypassing).

### Original Kruz Identity & Upgrades Applied
- **Own Palette**: **Midnight Obsidian (`#0A0A0B`)** + **Electric Ultramarine (`#2F6BFF`)** + **Plus Jakarta Sans** display font — completely distinct from Exes' emerald green and free of AI neon-purple clichés.
- **Custom SVG Icon Library** (`web/src/components/Icons.tsx`): Hand-crafted filled active / refined outline inactive glyphs across bottom bar and post engagement + custom `kruz.` wordmark + 8-point ultramarine verified seal.
- **Full-Screen Multi-Mode Add Post Studio** (`ComposeModal.tsx` / `ComposeView.swift` / `ComposeScreen.kt`): Fuses **X/Threads** (multi-post thread drafts, audience pill, inline gallery tray, poll builder, circular SVG char ring), **TikTok** (full-bleed 9:16 viewfinder, sound picker, speed/timer/filter rail, concentric record shutter with progress bar), **Reddit** (community selector, flairs, bold title, Mask Mode anonymous toggle), and **Exes Escrow**.
- **Redesigned SideDrawer & Full Profile Page**: Clean X-style slide-out drawer (clickable profile header, grouped native rows, single-row footer) and full mobile `ProfilePage` (cover banner, overlapping `76px` avatar, `Edit profile` sheet, `Follow`/`Message` for peers, `Posts | Replies | Media | Saved`).
- **Self-Preview VibeMatch Lobby**: Displays your own camera/avatar preview with subtle radar pulse ring before matching (never a stranger's face pre-match), plus real drag-to-skip physics and live speaking waveform bars.

---

## 7. v6 Thread Expansion, Action Bar & TikTok Comment Sheet Research

Additional live `rea` MCP `capture_browser_scenario` captures at `390x844` dark mode:
- **Bluesky Post Detail (`bsky.app/profile/bsky.app/post/3l6oveex3ii2l`)** — `ev_c349bd5b9a0903ecd81fc659379b9c184c2a9f4c0cce7721edb3eb4a38d8188e`:
  - Confirmed minimal full-screen `Go back` + `Post` + `Thread options` header chrome.
- **Bluesky Profile (`bsky.app/profile/bsky.app`)** — `ev_6eca64f3788f8a9f80f30ab584e85e585adf72d3e0b7428f8040bc3d630d58ab`:
  - Confirmed clean banner, `Follow` / overflow header actions, bold counts, and flat underline tabs (`Posts | Media | Videos | Feeds | Starter Packs`).
- **Mastodon Thread (`mastodon.social/@Mastodon/113300605717397735`)** — `ev_486f6ab576a20e482fc90eb03901358828216f50219ec3f2677a977d7d2152e5`:
  - Returned 404 (post URL not present).
- **Old Reddit (`old.reddit.com/r/Nigeria/`)** — `ev_1e0f2fbbad58a9dc6618acd4015fb443f0581d0d11a4e99e7400231a57745e77`:
  - Redirected to login and returned Reddit's network security block (stopped cleanly without bypassing).

### v6 Mobile Design Updates Applied
1. **Wordmark Font**: Restored exact lowercase **`kruz`** (`Inter`, `font-weight: 800`, `20px`, `letter-spacing: -0.055em`, `line-height: 1`).
2. **X Feed Action Bar**: Evenly-spaced 5-slot layout (`Reply · Repost · Like · Views · Bookmark + ShareUp`) with no paper-plane send icon on posts, clean `@handle · time` header, and subtle borderless filled poll bars.
3. **Full-Screen X Thread Expansion (`PulseFeedView.tsx`)**: Dedicated `← Post` detail view with focus post, inline `Follow`, timestamp + Views, `Reposts · Quotes · Likes · Bookmarks` stats bar, 5-icon evenly-spaced action bar, vertical connector trunk for nested replies, and sticky `Post your reply` bar.
4. **Full-Screen Reddit Post & Collapsible Tree (`SquadsView.tsx`)**: Dedicated `← c/community` detail view with live `Best / Top / New / Controversial` sort sheet, tap-to-collapse color-coded vertical rails capped at depth 4, `[+N]` collapsed stubs, per-comment voting/reply targeting, and sticky `Add a comment` bar with anonymous toggle.
5. **TikTok 68% Comment Bottom Sheet (`ReelsView.tsx`)**: 3-column comment rows (right-side vertical `Heart` + count), `Creator` and `Liked by creator` markers, expandable `— View N replies ▾` nested threads, 7-emoji quick reaction bar, `@` mention button, and coral circular `ArrowUp` send button.

---

## 8. Production Backend Roadmap (Next Phase)
- Reuse Exes' Express 5 + Supabase PostgreSQL (`exes.*` 123-table schema) pattern or build dedicated Supabase schema with RLS enabled by default.
- Wire **LiveKit** SFU/WebRTC signaling for VibeMatch random matching (ephemeral matchmaking queue in Redis with campus/interest buckets + server-side strike/cooldown enforcement), Audio Spaces, and Live PK battles.
- Integrate **Paystack** for NGN wallet funding and idempotent two-sided escrow.
- Complete **NDPA 2023 DPIA** with NDPC prior to live NIN/biometric KYC verification.


---

## 9. v7 Authentic X, Reddit & TikTok Mobile Parity (REA Evidence + Exact Tokens)

Additional live `rea` MCP `capture_browser_scenario` probes executed at mobile viewport (`390×844`, dark mode):
- **`https://x.com/X`**: Navigation failed before initial state captured (`rea-playwright-browser-scenario`, `execution_failure`).
- **`https://www.reddit.com/r/popular/`** — `ev_7c844d79af85f15afd177ae8a6dc5a4e6d04ba28cff45c266f0d6def69e08607` (parent `ev_9ef0f088...`): Returned anti-bot `js_challenge=1` + Reddit network security block (stopped cleanly without bypassing).
- **`https://www.tiktok.com/@tiktok`** — `ev_73ebe82dbd927d75b65329dc998b52bfdc1af4deb0f82ba8c7303eb78574f789` (parent `ev_6de4e095...`): Returned TikTok slider puzzle CAPTCHA dialog (stopped cleanly without bypassing).

### Exact Official X / Reddit / TikTok Mobile Specs Applied (Web + Native Android)
1. **X (Twitter) (`PulseFeed`, `Profile`, `TopBar`)**:
   - Tokens: `#000000` canvas, `#16181C` surface, `#2F3336` hairlines, `#E7E9EA` primary text, `#71767B` secondary, `#1D9BF0` brand blue, `#F91880` heart pink, `#7856FF` Spaces purple.
   - `3px` rounded `#1D9BF0` active tab underline, single right `Bell` header icon, floating `#1D9BF0` `+` Compose FAB, purple `#7856FF` Live Spaces pill strip, `40px` avatars, top-right `MoreHoriz` on posts.
   - Authentic X polls: blue-outlined centered transparent pills before voting, horizontal percentage fill bars after voting.
   - X Thread stats bar uses bold primary numbers + muted labels (`buildAnnotatedString` on Android) and solid `#1D9BF0` `Reply` button.
   - Profile cover photo bleeds full-height (`136px`) to the top with floating circular dark Back & Share overlay buttons and full 5-slot action row on posts.
2. **Reddit (`Squads`)**:
   - Authentic cool dark slate palette: **`#0B1416`** canvas, **`#1A282D`** solid pills, **`#223237`** borders, **`#0045AC`** solid `Join` pill.
   - `Popular ▾` centered header + Search icon, single horizontal filter pill strip (`Hot ▾` sort toggle + `All`, `c/confessions`, `c/tech-ng`, `c/side-hustle`, `c/unilag`), flair badge pill under title, solid vote/comment/`Share` capsules (filled `#FF4500` / `#7193FF` with white ink on vote), floating `#FF4500` `+` FAB, and neutral subtle `1.5px` comment rails with rounded pill collapse stubs.
3. **TikTok (`Reels`)**:
   - Authentic top bar (`LIVE` outlined badge left, `Following | For You` center with `28×3px` white underline, `Search` icon right).
   - Exact 6-slot right action rail: `46px` avatar + `#FE2C55` `+` follow circle, Heart (`#FE2C55`), Comment, **Bookmark (`Save` / `#FACE15` gold when saved)**, Share, spinning `44px` concentric vinyl disc (plus compact Live PK `Gift` pill next to the score bar on Live PK battles).
   - Opaque `#161823` 68% comment sheet with tinted `Liked by creator` pill and `#FE2C55` send circle & active hearts.
4. **Shared Bottom Bar**: `56px` labeled tabs (`Home`, `Squads`, `Vibe`, `Reels`, `Chat`) with `#FE2C55` unread pill badge and Reddit `#0B1416` tint on `Squads`.

---

## 10. v10 REA Research & Full-Screen Polish (Composer, Notifications, Settings, Spaces, Vibe, Reels & Chat)

Additional live `rea` MCP `capture_browser_scenario` captures at mobile viewport (`390×844`, dark mode, Chromium `159.0.8154.113`):
- **`https://bsky.app/`** — `ev_74b6b3eaa991344c885855efc45fa0328506dba370e94d9e326903d1ab435c2b` (summary `ev_01e2fb6be4be7e38118113dc35fb24b5bb7955d2109fbbd53051d50479b7bb8b`):
  - Controlled replay completed (`12,432ms`); confirms minimal single-row header chrome and distraction-free dark surface rhythm.
- **`https://www.threads.com/`** — `ev_c4e03be9beadc85f596a12f0fcdd4ace4e0babb854c93032617e2b3daddcc0ab` (summary `ev_176d4eca9e010a1ac18d1b5c2e7d862c0bee5f3bc53636d744aac782a148366c`):
  - Controlled replay completed (`8,190ms`); confirms connected vertical thread composer lines, airy dark layering, and clean inline controls.

### Key v10 Upgrades Applied (Web + Native Android, Zero Liquid Glass)
1. **Non-AI-ish Post Composer**: Single `54px` top bar with centered compact `Post | Reel | Squad` segmented track pill, Threads/Bluesky vertical rail from active `40px` avatar down to `"Add to thread"`, inline `Everyone ▾` pill, working Poll/Location/Schedule/Tag toolbar, and crisp Recent Photos strip.
2. **Full-Screen Notifications Page**: Sticky `56px` header (`←`, `Notifications`, `Mark all read`), `All | Mentions | Replies | Campus` pill filter strip, grouped `New` / `Earlier` sections with real avatars + corner type-icon badges, unread coral dots, and direct tap-to-navigate.
3. **Full-Screen X-Style Settings & Privacy**: Full-screen hierarchical settings hub with sticky `Settings / @tobi_codes` header, live `Search settings` pill, clean hairline-separated category rows (`Your account`, `Privacy & AI permissions`, `Notifications`, `Display & data saver`, `Additional resources`), and drill-down sub-pages with human-readable labels and custom coral switches.
4. **Full Working Reddit-Like Squads Thread**: Immediate 1-tap `Best | Top | New` sort pills, recursive nested replies with `Replying to u/handle` target banner, curved-tip vote arrows, continuous vertical rails, OP badge, and anonymous Mask Mode.
5. **Full-Screen Live Audio Space Room**: Expandable/minimizable room with `LIVE · N listening` pill, 3-column stage speaker grid with coral speaking ring + `Waveform` indicator, listeners stack, live room chat, quick reactions, and `Raise Hand` bottom dock.
6. **Upgraded VibeMatch, Reels & Comments, and Messages**: Lobby studio polish + live Omegle-style in-call text chat + filter sheet + `+ Add` friend; verified creator badge + campus pill on Reels + live nested comment replies; tailored grouped chat bubbles (`18px` radius / `5px` tail corner), `✓✓` read receipts, interactive 12-bar Voice Note waveform player, and tap-to-react `❤️` pills.


---

## 11. v11 Deep Research: Post Market (Giggles/Zora/Polymarket), Creator Studio, Verification Tiers, Discord Chat & Rust Core

### Live REA MCP Browser Scenario Captures (`390×844` Dark Mode, Chromium `159.0.8154.113`)
| Target | Evidence ID | Summary View ID | Elapsed | Focus |
|---|---|---|---|---|
| `https://zora.co/` | `ev_edaba6441afb9caa9b9202af0907266a6ffa3898293ebab3bfbae48657b23986` | `ev_4d7f56d42fd7b4422733841459fbb648c12d3f0fafc0670c47f8a134b906bd20` | `8,419ms` | Content Coins / post-as-asset discovery & creator fee split UX |
| `https://polymarket.com/` | `ev_7f875a6826451468f0ff1cb9a402ac57bdf814c117d55dd81378f829ab7668b5` | `ev_9601eedba0665300d90e24b21287b9f155984b0c438a96271f2a45e7c58bda65` | `6,175ms` | High-clarity probability/price pills, clean dark market rows & instant trade sheets |
| `https://help.x.com/en/using-x/x-premium` | `ev_314d7b8a78085b3d17de73a1aaf8ef4bf4167f6ba4c9fc754d9cabc6fb07769d` | `ev_b96e8bd39ac3762573c95891a102e7f8a49e547a7f5e3347b48aec7c799919c2` | `5,970ms` | Individual Premium / Premium Pro & Verified Organizations (Gold badge + square avatar + affiliates) |
| `https://www.tiktok.com/tiktokstudio` | `ev_585cb70548ca95efa601a929a1f59baf219dfd8a8a90702fc35038f4f069dc3e` | `ev_418aacbf388d690107dff2c1e833e7e545e8f1d18689921ccdf3ff05316a865e` | `19,413ms` | Redirected to login gate; combined with TikTok Studio docs for Analytics/Inspiration/Monetization IA |
| `https://discord.com/` | `ev_e809ae1a57c388238f1204cf67585980f30bad99619e09a861dde37eb29b4203` | `ev_e3ff137dc0cc4e4422751ee56d1fcd17dbafc33c09e6ec05ba10243273a5c017` | `8,216ms` | Server squircle rail vs. circular DMs ("people are circles, things are squircles"), `#channel` lists, left-aligned chat rows, reply spines & reaction pills |

### Giggles ("Google Giggles") Post Market Deep Synthesis
- **Origin & Product Model:** Giggles (founded by Justin Jin & Edwin Wang; spun out of the viral "Google Giggles" meme) turns passive "I was early" social engagement into active post backing using **Aura** social points and bonding-curve trend coins.
- **Pricing Formula Implemented in Rust (`rust/kruz-core`):**
  - Discrete quadratic curve (Friend.tech / Giggles style): `spot(S) = base_ngn + (S² * k_bps) / 10_000`.
  - Buy quote integrates `Σ spot(supply + i)` with saturating integer arithmetic (zero floating-point drift).
  - Sell quote deducts a **5% creator + protocol royalty spread** (`gross * 95 / 100`), matching sustainable creator fee models like Zora Content Coins.
  - Early-backer multiplier reports `(current_price * 100) / max(entry_price, 1)` (e.g. `2.45x`).
- **Backend & Native Architecture:** Pure zero-dependency Rust crate (`rust/kruz-core`) compiled to:
  - **WebAssembly** (`web/public/wasm/kruz_core.wasm`) loaded via `WebAssembly.instantiateStreaming` in `web/src/engine/rustCore.ts`.
  - **Native JNI cdylib** (`jni_bridge.rs` exported for Android `.so` & Windows JVM DLL).
  - **iOS C-FFI staticlib header** (`rust/kruz-core/include/kruz_core.h` + `ios/Kruz/Core/KruzRustEngine.swift`).

### Cross-Platform UI/UX Decisions Applied in v11
1. **Composer De-Oranged:** Removed the loud coral `Everyone ▾` pill fill flagged in user review; replaced with a crisp monochrome hairline pill (`1px solid var(--border-strong)`), solid white `Post` CTA, calm monochrome toolbar icons, `"Everyone can reply"` permission row, and optional `"List on Post Market"` chip.
2. **Verification Gating & Tiers:** Verification badge strictly requires paid **Premium**, **Premium Pro**, or a **Verified Organization** plan (**Starter Org**, **Growth Business**, **Scale Enterprise**, or **Custom Enterprise**). Verified Orgs display a **Gold `#F5B82E` scalloped seal** + square avatar and include every Premium Pro feature plus affiliate badges and team seats.
3. **Creator Studio (TikTok Studio × X Creator Hub):** Consolidated **Analytics** (7D/28D/90D reach chart, Rust engagement rate & projected payout, campus audience breakdown), **Inspiration** (hooks/sounds wired into Composer), **Monetization** (eligibility gates, ad share, 5% Post Market royalties, Super Tips), and **Post Market** (bonding-curve live trade sheet + sparklines).
4. **Wallet Page:** Hero NGN + Aura balance, pending payouts, `Add Funds` / `Withdraw` / `Convert Aura`, payout threshold progress bar, linked bank account row, and filterable ledger (`All | Earnings | Market | Payouts`).
5. **Discord-Style Mobile Chat:** Left `60px` server rail (circular DMs icon with white active indicator + squircle campus servers + `+` join), collapsible `# TEXT CHANNELS` & `🔊 VOICE CHANNELS`, left-aligned message rows with colored usernames, verified/org seals, curved reply spines, voice note waveform cards, compact reaction pills, and rounded-rectangle composer.


---

## 12. v12 Deep Research: Exes Non-Cash Post Market (`ExesExMarket.lean`), X Creator Studio, Campus Picker & Full Discord Shell

### Additional Live REA MCP Captures (`390×844` Dark Mode, Chromium `159.0.8154.113`)
| Target | Evidence ID | Summary View ID | Elapsed | Focus |
|---|---|---|---|---|
| `https://help.x.com/en/using-x/creator-monetization-standards` | `ev_6c87bd4d80d64ab22f8440e2a7693f26759f0ad4faf816f02ed6d3471aa5bdae` | `ev_831483c3ab51a2aba7ecea9ec28826a4021d996bfbeb1027b4eae908c4b5c491` | `6,980ms` | X Creator monetization standards, eligibility gates & calm menu IA |
| `https://discord.com/servers` | `ev_b4557f523660de68eb8fad51d52323fd8d5c44a720d94d19230f708594fd28a2` | `ev_ac0c9d46e3a51e82c9d1a937444478da69443a86a05ffceaa38170eea54d3b92` | `7,757ms` | Discord server discovery, rounded-top dark directory container & squircle iconography |

### Exes Source Audit (`Exes-main (3)-aqimyd.zip`)
- **Non-Cash Formal Proof (`formal/ExesExMarket.lean`):**
  1. Price floor invariant: `spotPrice >= 0.10` (`10` cents) > `0`.
  2. Fee conservation: `netSpend + fee = amount` with integer arithmetic.
  3. Balance & share solvency: atomic buy/sell never underflows.
  4. Supply monotonicity: higher supply never lowers the base curve price.
- **Bonding Curve + Heat Multiplier (`server/services/exMarketService.js`):**
  - `curvePrice(s) = 1.0 + 0.045 * s^1.10`, exact integral `F(S) = S + (0.045 / 2.10) * S^2.10`.
  - `heatMult = clamp(1.0 + ln(1 + heat) * 0.2 * 0.5^(hours / 24), 0.25, 4.0)`.
  - 40-step binary search solves buy shares accurately for spending `KZ` (`10 | 25 | 50 | 100 KZ` presets).
  - Sell presets (`25% | 50% | 100%`) integrate down the curve cleanly.
- **Per-Post UX (`ExPostMarketSheet.tsx` & `ExWalletTab.tsx`):**
  - `Overview | Trader Chat` underline tabs with live pinned post header.
  - Non-cash **Kruz Points (`KZ`)** wallet with daily **7-day claim streak** (`[25, 30, 35, 40, 45, 50, 75] KZ`), active positions, filterable KZ ledger, and `"Cash Payouts & Conversion — Coming Soon"`.
- **Rust Implementation:** Ported directly to `rust/kruz-core` v1.2.0 (WASM + JNI + C-FFI) for sub-microsecond deterministic curve pricing across Web & native clients.


---

## 13. v16 Deep Research: Discord Light/Dark Parity, Post Market Activity/Holders Sheet, System Bars & IME Architecture

### REA MCP Shipped APK Audit
- **`inspect_artifact` (`detail: "summary"`) on `Kruz-debug.apk` (v15):**
  - Evidence ID: `ev_d4915c8951c38a3aef782dedc1e9fca65c4d659588e95fe611e8c28b2d1b147a` (parent `ev_1a672da4e61966db685511b5de0f1c55013297a3f14b0c3c516f1ba13a78f0ea`)
  - SHA-256: `da90434304f409ee778c8d8939ebf52efbc3e64ab63d29a7717a2d9e8b294606`
  - Manifest summary: `93` nodes, `128` occurrences, `127` edges, `0` integrity contradictions.
  - Note: `inspect_android_package` reported `REA_JADX_MCP_JAR` not configured on this host, so Android Kotlin source + resource inspection directly confirmed the manifest (`windowSoftInputMode="adjustResize"`), `enableEdgeToEdge()`, and `BasicTextField` cursor/insets behavior.

### Cross-Platform Research & Design Decisions Applied in v16
1. **Discord Mobile Light & Dark Theme Harmonization:**
   - Replaced hardcoded dark colors (`#09090B`, `#121216`, `#18181E`, `#1A1A20`) with theme tokens across both platforms (`railBg`, `chatSheetBg`, `chatInputBg`, `chatCardBg` on Android; `--dc-rail-bg`, `--dc-sheet-bg`, `--dc-input-bg`, `--dc-card-bg` on Web).
   - Preserved Discord's "people are circles, active servers are squircles" rail grammar, added `New DM` action, `All | Unread | Groups` DM filter chips, room welcome intro headers (`Encrypted · Kruz`), theme-aware role colors, `+` quick reaction toggle, attach/emoji strips, and smart Mic → Send composer button.
   - Fixed right-edge timestamp & badge clipping on DM rows via `weight(1f)` + `softWrap = false`.
2. **Robinhood / Coinbase / pump.fun Bottom Sheet Post Market (Zero Dead Space):**
   - Sized the modal sheet to natural content height (`BoxWithConstraints` + `wrapContentHeight().heightIn(max = maxHeight * 0.88f)` instead of fixed `fillMaxHeight(0.88f)`), eliminating the empty black gap beneath the CTA.
   - Upgraded to **3 flat underline tabs**: `Overview | Activity | Chat (N)`.
   - Added Watchlist bookmark toggle in a non-clipping header, Heat score badge, `L / H` timeframe range, flat 4-column metric strip (`Volume | Mkt Cap | Holders | Floor`), `MAX` preset + custom KZ amount input, live Rust **price impact %**, **Top 5 Holders** supply concentration bar, and live **Recent Trades Tape** appending user buys/sells immediately.
   - Upgraded the Post Market directory with a compact **Portfolio Summary Strip**, live ticker/post **Search bar**, and **`Owned`** filter tab.
3. **Android Edge-to-Edge Status Bar, IME Keyboard Insets & Typing Cursor Visibility:**
   - Updated `MainActivity.kt` to `SystemBarStyle.auto(TRANSPARENT, TRANSPARENT)` + a `SideEffect` driving `WindowCompat.getInsetsController(...).isAppearanceLightStatusBars` and `isAppearanceLightNavigationBars` dynamically from theme mode and active full-bleed dark overlays (Reels, Vibe, Space, Reel camera).
   - Added `Modifier.kruzImeNavPadding()` (`WindowInsets.navigationBars.union(WindowInsets.ime)`) across Chat Room, Compose, Quote, Thread replies, Squad comments, Reels comments, Space chat, Vibe chat, Edit Profile, Campus Picker, and Post Market Sheet so composers sit flush right above the soft keyboard.
   - Added `cursorBrush = SolidColor(p.brand)` to every `BasicTextField` across all 12 Android files and global `caret-color: var(--brand)` in `web/src/styles/app.css`.

---

## 14. v18 Deep Research: X-Style Verified Badge Sheet, Collapsing Profile Scroll & Auto-Hide Feed Chrome

### REA MCP Shipped APK Audit
- **`inspect_artifact` (`detail: "summary"`) on `Kruz-debug.apk` (v17):**
  - Evidence ID: `ev_9d7a7cab1e90754752b2715275ad2916763d6f527f720da75bafdd6085002bed`
  - Integrity contradictions: `0`.

### Cross-Platform Research & Design Decisions Applied in v18
1. **X-Style Verified Badge Bottom Sheet (`VerifiedAccountSheet`):**
   - Tapping the coral (individual `Kruz Premium` / `Kruz Premium Pro`) or gold (organization `Starter Org`–`Custom Enterprise`) verified seal on Profile (both bio & sticky collapsed header) and Pulse Thread focal post headers opens a crisp, draggable bottom sheet built on `KruzDraggableSheet` (Android) and `useDraggableSheet` (Web).
   - Displays verification reason, `"Verified since March 2026"` identity line, optional official campus affiliation (`GDG UNILAG`), solid primary pill CTA (`"Manage Kruz Premium"` / `"Subscribe to get verified"` wired directly to Premium), and `"Got it"` secondary dismiss button.
2. **Profile Action Button Spacing Fix (`Edit profile` Gap):**
   - Decoupled the overlapping `80dp`/`80px` avatar (`offset(y = -40)` inside `Box`) from the right-aligned `Edit profile` / `Message`+`Follow` action buttons, pinning action buttons cleanly **`12dp` / `12px` below the banner bottom edge** with a hairline border (`borderStrong`).
3. **X-Style Collapsing Profile Scroll & Sticky Kruz Pill Tabs:**
   - Parallax cover banner (`156dp`/`156px`, `translationY = scrollPx * 0.42f`) darkens smoothly behind a sticky `56dp + statusBarsPadding()` top header bar revealing `userName + VerifiedBadge + N posts`.
   - Avatar smoothly scales down (`1.0f → 0.58f`) and fades before tucking beneath the collapsed header.
   - Preserves Kruz's rounded pill tabs (`Posts | Replies | Media | Saved`) while pinning them cleanly beneath the collapsed `56dp` header on scroll with a hairline divider when pinned.
4. **X-Style Auto-Hide Top Header & Bottom Nav Bar on Main Feed Scroll:**
   - On `Pulse` & `Squads` feeds (Android: `NestedScrollConnection` + `Animatable(0f)` with magnetic fling snap at `0.45f`; Web: scroll-delta listener on `.shell-main` with `cubic-bezier(0.22, 1, 0.36, 1)` `translateY` transitions), scrolling down glides the top header upward and the bottom tab bar downward out of view; scrolling up, reaching top, switching tabs, opening drawer, or opening a thread immediately reveals both bars.
5. **Bottom-Anchored Snackbar Toast Above Nav Bar:**
   - Replaced the top-anchored toast (which overlapped feed filter pills) with a sleek dark snackbar anchored `12dp`/`12px` above the bottom navigation bar (and clearing `SpaceMiniPlayer` / IME / safe-area insets), with smooth slide/fade animation, coral indicator icon/dot, and tap-to-dismiss on Android, Web, and iOS (`KruzApp.swift`).
6. **v18.1 Borderless Soft Edge Fades, Profile Bottom-Nav Auto-Hide & iOS SwiftUI Sync:**
   - **REA MCP Audit (v18 APK):** `inspect_artifact` (`detail: "summary"`) evidence `ev_6a8a390788fa01e0334d6b2e842f3de38c48d63d35b6e15828f475e8e15617ea` (`93` nodes, `128` occurrences, `0` integrity contradictions).
   - Removed harsh `1dp`/`1px` hairline borders under Profile's collapsing header/pinned pill tabs, on `Edit profile` / `Message` pills, and above `BottomTabBar`.
   - Replaced the Profile top border with a soft editorial vertical gradient fade (`26dp`/`26px`/`26pt` beneath Profile's pinned pill tabs, zero `backdrop-filter`), and kept `BottomTabBar` cleanly borderless (no top fade gradient and no hairline on light/dark surfaces).
   - Added **bottom-nav-bar-only auto-hide** on Profile scroll across Android (`NestedScrollConnection`), Web (`onNavScroll` callback), and iOS (`ProfileScrollOffsetKey` + `onNavScroll`), keeping the collapsing header and pill tabs cleanly pinned.
   - Fixed Android Profile avatar oval squishing via `wrapContentSize(align = Alignment.TopStart, unbounded = true)` + `88dp` (`80dp` photo + `4dp` ring) and synced `ios/Sources/KruzApp/` (`DesignTokens.swift`, `TopHeaderBar.swift`, `BottomTabBar.swift`, `ProfileView.swift`, `KruzApp.swift`) to v18.1.
7. **v18.2 Kruz-First Chat & Messaging UI (Subtle Discord Touch):**
   - Replaced the heavy Discord-clone left vertical server rail with a full-width **Kruz Breathe Messages Hub** across Android (`ChatHubScreen.kt`), Web (`ChatHubView.tsx` + `.kchat-*`), and iOS (`ChatHubView.swift`): borderless `Messages` + `+ New` header, horizontal hub switcher pills (`Direct`, Campus Hubs with tiny avatars, `+ Join`), rounded search capsule, compact circular `Active Now` strip, `All | Unread | Groups` pills, and `18dp` rounded tonal conversation cards.
   - Kept subtle Discord touches where they shine: collapsible `#channels` & `VOICE LOUNGES` inside rounded Kruz cards, reply quotes, and compact reaction pills. Upgraded DM rooms to asymmetric Kruz bubbles (right-aligned coral `#FF5A36` outgoing, left-aligned tonal incoming with avatar) and a floating capsule composer.

### REA MCP Deep Audit (v18.2)
- **APK Inventory (`inspect_artifact` + `inspect_analysis_view`):** `ev_6a8a390788fa01e0334d6b2e842f3de38c48d63d35b6e15828f475e8e15617ea` (`93` nodes, `128` occurrences, `0` integrity contradictions). Largest uncompressed entries: debug `classes.dex` (`44.7 MB`), `classes8.dex` (`10.7 MB`), `classes5.dex` (`2.0 MB`), and 8 sample `res/drawable-nodpi-v4/*.jpg` assets (`~6.2 MB` combined — recommend R8 minification & WebP conversion for production release).
- **APK Signature (`inspect_apk_signature`):** `ev_2568afc68de8bc388dd9d46f620d499d6abad981ada7eb732e052770557dedf1` (`v2` scheme, `1` signer, `self_consistent: true`, `v1_only: false`).
- **Web Release Exposure (`audit_release_exposure` on `web/dist`):** `ev_309b96583878232f5a8a79303c87d00dfc89e820145b9359147342f1d8fc18f4` (`exposed: 0`, `high/medium/low: 0`, `native.debug_companions: not_observed`, `packaging.extractable_payload: not_observed`).
- **Web Application Graph (`analyze_javascript_application`, `structure-only` on `web/dist`):** `ev_e3f7725d774c31ceb2296250116db2a98fd1c5abd9416a9a54a738e6bd7cda64` (parent `ev_179d44b8cc31e41f3d21e28fcd1ea3bf8274e65b9307f5948671dbf28a556a62`).
- **Hybrid Messaging UX Rationale:** Combines asymmetric Kruz coral/tonal micro-clustered DM bubbles (`18dp` outer / `6dp` inner tail corner, avatar & timestamp only at cluster end, `0–2dp` intra-cluster vs `6–12dp` inter-speaker spacing) with subtle Discord grouped `#channels`, horizontal hub switcher pills, reply quotes, and compact reaction pills.

---

## 15. v19 Deep Research: TikTok Repost/Share UX, X/Reddit Reshare Flows, Global No-Ripple Indication & Account Transparency

### Research Findings & Cross-Platform Decisions Applied in v19
1. **Bottom Sheet Inset Gap & Drag Flicker Elimination (`KruzSheet.kt`):**
   - Root cause of the gap beneath `PostMarketSheet`: `.kruzImeNavPadding()` sat on the outer `BoxWithConstraints` rather than inside the `sheetBg` `Column`, so the sheet surface stopped above the gesture bar.
   - Fix: moved `.kruzImeNavPadding()` inside the `sheetBg` `Column` so the opaque sheet surface extends seamlessly behind the system navigation bar; added `compositingStrategy = CompositingStrategy.Offscreen` on `graphicsLayer` and applied raw `targetHeight` during active drag so `animateDpAsState` never fights pointer deltas.
2. **Global Square Press Ripple Removal (`MainActivity.kt`):**
   - Default Material Compose `Indication` renders a grey rectangular box on tap across `BottomTabBar` and clickable rows.
   - Fix: installed `KruzNoIndication : IndicationNodeFactory` (returning an empty `Modifier.Node()`) via `LocalIndication provides KruzNoIndication` at `KruzAppRoot`.
3. **Light Mode Contrast Fixes (`ComposeScreen.kt`, `ReelsScreen.kt`, `ComposeView.swift`, `ReelsView.swift`):**
   - Replaced hardcoded white-on-white disabled `Post`/`Quote` colors (`Color(0x61FFFFFF)` / `Color(0x24FFFFFF)`) with semantic `p.inkMuted` on `p.bgCard`.
   - Replaced Reels Comment empty Send button (`p.bgSubtle` + `Color.White`) with `p.borderStrong` + `p.inkMuted` when blank, transitioning to `p.brand` + `Color.White` when active.
4. **Far-Right Share Alignment on Squads (`SquadsScreen.kt`, `SquadsView.tsx`, `SquadsView.swift`):**
   - Pushed the Share pill to the trailing edge (`Spacer(Modifier.weight(1f))` / `marginLeft: 'auto'` / `Spacer()`) on both Squad feed cards and thread detail OP bars, cleanly separating it from the `KZ` pill.
5. **Mode-Native Share & Reshare Sheets (`KruzShareSheet`, `ShareSheet.tsx`):**
   - **TikTok mode (Reels):** Horizontal `Send to` contacts row (`Adaeze`, `Chidi`, `Zainab`, `Daramola`) + prominent gold `#F5B82E` circular **Repost** action toggling `"You reposted"` pill, gold share icon, and count + `Copy link`, `Add to Story`, `Save`, `Duet`, and `Report`.
   - **Reddit mode (Squads):** `Send to` contacts row + `Crosspost`, `Copy link`, `Save post`, `Hide`, and `More`.
   - **X mode (Pulse Feed & Thread Detail):** `Send to` contacts row + `Quote` (opens Quote Composer directly), `Repost`, `Copy link`, `Bookmark`, and `Share via…`.
   - Added crisp toast confirmation on Reels `+` creator follow badge tap.
6. **X-Style Profile Connections & `"About this account"` Transparency Pages (`ProfileScreen.kt`, `ProfilePage.tsx`, `ProfileView.swift`):**
   - Made `Following`, `Followers`, and `Karma` stats clickable, opening a full-screen Connections view with `Followers | Following | Verified | Karma` pill tabs, working `Follow`/`Following` toggles, and a Karma breakdown card.
   - Made `Joined 2026` clickable, opening a full-screen `"About this account"` transparency panel showing Date joined (`March 2026`), Account based in (state/country), Connected via (`Kruz for Android` / `Kruz for Web` / `Kruz for iOS`), Username changes (`0 changes`), Campus verification, clickable Subscription tier, and transparency disclaimer.
   - Removed legacy `"Escrow"` mode from `ComposeView.swift` to match Android and Web.

---

## 16. v20 Deep Research: X "Who Can Reply?", Real Poll Length & Post Schedule, DM Reply Fixes, De-`$` Post Market & Orange Rich Text

### Research & UX Decisions Applied in v20
1. **Single X-Style `"Who can reply?"` Control (`ComposeScreen.kt`, `ComposeModal.tsx`, `ComposeView.swift`):**
   - Removed the duplicate bordered `"Followers v"` pill next to `@tobi_codes`.
   - Replaced the toolbar pill box with one borderless X-style coral control (`Globe` / `Users` / `SealCheckFill` / `At` + label) opening a draggable `"Who can reply?"` sheet with all 4 X-exact options: `Everyone`, `Accounts you follow`, `Verified accounts`, `Only accounts you mention`.
2. **Real X-Style Poll Builder & Post Scheduler (`ComposeScreen.kt`, `ComposeModal.tsx`):**
   - Poll builder supports 2–4 choices with `25`-char limit counters, `+ Add choice`, **Poll length** steppers (`Days 0–7`, `Hours 0–23`, `Min 0–59`, minimum `5m`), media mutual-exclusivity feedback, and `Remove poll`.
   - Calendar icon opens a draggable **Schedule post** sheet with next 7 day chips, Hour/Minute/AM-PM steppers, live preview, `Clear`, and `Confirm` (switches CTA to `Schedule` and queues into a dedicated **`Scheduled`** tab beside `Drafts`).
3. **Orange `#hashtag` & `@mention` Rich Text + Live Autocomplete (`KruzRichText.kt`, `RichText.tsx`):**
   - Every `#hashtag` and `@mention` renders in Kruz orange (`#FF5A36` / `p.brand` / `var(--brand)`), including clickable `@handle` → Profile and `#tag` tap feedback, applied across Pulse cards/threads, Squads posts/comments, Reels captions/comments, Profile posts, and live while typing inside Compose.
   - Added `@` toolbar button and floating `KruzMentionSuggestions` / `MentionSuggestions` autocomplete card across Compose, Pulse Thread replies, Squads comments, and Reels comments.
4. **Chat Header & Working Message Reply Bubble (`ChatHubScreen.kt`, `ChatHubView.tsx`, `MainActivity.kt`, `App.tsx`):**
   - Replaced noisy green `"Active now · Encrypted"` header text with calm muted `"Active now"` (keeping the lock badge strictly inside the room intro card).
   - Fixed the bug where DM sends dropped `replyTarget` (`onSendMessage` now accepts `replyTo`). Upgraded the replying-to banner to display both author name and message snippet preview, and polished the quoted reply card inside both outgoing coral and incoming tonal DM bubbles.
5. **Post Market De-`$` Clarity (`CreatorStudioScreen.kt`, `PostMarketSheet.kt`, `CreatorStudioPage.tsx`, `PostMarketSheet.tsx`):**
   - Clarified short post market codes (auto-generated from post text to identify non-cash Kruz Points markets, not real currency/crypto). Switched directory rows to show the **post headline first** with a compact subtle badge (`MORE`, `NEPA`, `RUST`, `NACO`) — removing confusing `$` dollar signs.
6. **Borderless Bottom Navigation Icons (`BottomTabBar.kt`, `app.css`, `BottomTabBar.swift`):**
   - Removed the rounded pill/oval capsule behind the active bottom tab icon across Android, Web, and iOS; active state is signaled cleanly by filled icon + bold primary ink.
7. **Unified X-Style Thread Reply Composer (`PulseFeedScreen.kt`, `PulseFeedView.tsx`):**
   - Tucked inline `@` mention and gallery attach icons neatly inside the rounded reply pill beside a circular Send arrow button, fixing cramped spacing and Light Mode contrast.


---

## 17. v21 Polish & Redesign: X × Exes Creator Studio / Analytics / Post Market / Wallet, Search Crash Fix, Root Slide-Up Share Sheets, `k/` Communities, Squads Repost & `Hot ▾` Menu, Bell Dot & TikTok Repost Notes

### Research & Engineering Decisions Applied in v21
1. **Airy Editorial Redesign — Creator Studio, Account Analytics, Post Market & KZ Wallet (`CreatorStudioScreen.kt`, `WalletScreen.kt`, `CreatorStudioPage.tsx`, `WalletPage.tsx`):**
   - **Creator Studio Home:** Replaced cramped 3-column mini-stat strip and verbose two-line list with a tappable **28-day Reach Hero Card** (`184.2K`, inline `+24.8%` pill, smooth curve, 2-column footer), a spacious **2×2 Hub Tile Grid** (`Analytics`, `Post Market · Live`, `KZ Wallet`, `Inspiration`), and one grouped **`Tools & Programs`** matte card (`Creator Academy`, `Content Rewards · Soon`, `Subscriptions`, `Creator Support`).
   - **Account Analytics:** Modeled on X × Exes `AnalyticsPage.tsx` — segmented pill range selector (`7D | 28D | 90D | 1Y`), interactive metric selector (`Impressions`, `Engagements`, `Visits`, `Followers`) with **`Line | Bar` chart mode toggle**, airy 2×2 **Bento Metric Cards** (`10dp` gap, zero Excel cross-borders!), compact secondary strip (`Bookmarks`, `Replies`), and readable Top Performing Posts cards linking straight to Post Market.
   - **Post Market:** Single unified **`Your portfolio`** card (`34.77 KZ`, inline emerald PnL pill, `3 held / 4 listed / Non-cash KZ`), clean search pill with clear `×`, pill filter strip (`All`, `Trending`, `Early`, `Campus`, `Owned`), and spacious `18dp` matte Post Market cards (2-line headline, creator handle + campus, sparkline, muted code tag `MORE`/`NEPA`/`RUST`/`NACO` with **zero `$` prefixes**).
   - **KZ Wallet:** Fixed hardcoded dark `0xFF141418` hero background bug (now `p.bgSubtle` / `var(--bg-subtle)` for clean Light & Dark mode!), slim 1-line `Cash payouts & conversion · Coming soon` row, clean Active Positions card with live KZ valuation, and ledger titles scrubbed of all `$` symbols.
2. **Search Keyboard Crash & Header Overlap Root-Cause Fix (`MainActivity.kt`):**
   - Previously `autoHideChrome` contained `&& !imeOpen`, switching `Box` vs `Column` parent layouts the instant the keyboard opened and destroying `SquadsScreen` + `BasicTextField` focus in an IME collapse loop.
   - Separated `useFloatingChrome` (layout container — stable across IME/search/sheets!) from `autoHideChrome` (scroll translation only), snapping `chromeHideFraction` back to `0f` whenever `showSquadSearch` or `imeOpen` becomes `true`.
3. **Root-Hoisted Slide-Up Share & Repost Note Sheets (`MainActivity.kt`, `App.tsx`, `KruzSheet.kt`, `ShareSheet.tsx`):**
   - Moved `KruzShareSheet` / `ShareSheet` out of `PulseFeedScreen`, `SquadsScreen`, and `ReelsScreen` (and Web equivalents) into the **root overlay above `BottomTabBar`** (`z-index: 98` on Web), wrapped with `AnimatedVisibility(fadeIn() + slideInVertically { it })` matching `RepostActionSheet` so the bottom nav bar is never visible behind Share sheets.
   - Harmonized tonal circle fills, widened contact (`68dp`) and action (`70dp`) slots, removed hard horizontal clipping, and shortened action labels cleanly.
4. **`k/` Community Taxonomy & Squads Upgrades (`SquadsScreen.kt`, `SquadsView.tsx`, `SquadsView.swift`, `Models.kt`, `mockData.ts`, `ComposeModal.tsx`):**
   - Renamed every `c/` community reference to `k/` across Android, Web, and iOS (`k/tech-ng`, `k/confessions`, `k/side-hustle`, `k/unilag`, `k/jamb-utme`).
   - Replaced blind tap-to-cycle `Hot ▾` chip with a genuine built-in popover dropdown menu (`Hot`, `New`, `Top`, `Rising` with Phosphor icons + active checkmark + caret rotation).
   - Added a **Repost & Quote pill** on Squad feed cards and thread OP bar opening the generalized bottom-sliding `RepostActionSheet` (quoting embeds the Squad post directly into Pulse Compose).
   - Added clear `×` button and spacing polish on the Squads search bar.
5. **Crisp Bell Notification Dot Anchoring (`TopHeaderBar.kt`, `TopBar.tsx`, `app.css`, `TopHeaderBar.swift`):**
   - Anchored the `8dp` coral dot directly to the top-right shoulder of the `18dp` Bell icon inside a tight `20dp` wrapper with a `1.5dp` cutout ring instead of drifting near the `34dp` circle rim.
6. **TikTok-Style Reels Repost Notes ("Add a thought") & FYP Friend Reposts (`ReelsScreen.kt`, `ReelsView.tsx`, `ReelsView.swift`, `KruzSheet.kt`, `ShareSheet.tsx`):**
   - Added clickable TikTok-authentic FYP repost pill (`[avatar + gold micro-badge] You reposted · Add a thought`) and attached rounded thought bubble (`80`-char limit, quick emoji chips, `@mention` autocomplete, `Remove repost` + `Post note`).
   - Seeded FYP Reel #2 (`rl2`/`rl-2`) with friend repost social proof (`Adaeze reposted` + thought bubble `"UI vs OAU banter never misses 😭"`).

---

## 18. Kruz v22 — Exes Rosette Badges (Kruz Theme Colors), Chat Scroll-to-Latest FAB, Profile KZ Tab, Compose Media Order, Single-Pill Reels Repost Note, HWUI Cursor Fix & TikTok Follow Animation

1. **Verification Seals (`Exes VerifiedBadge` geometry in Kruz Theme Colors):**
   - Adopted Exes's smooth 8-lobe scalloped rosette path (`viewBox 0 0 22 22`) and crisp white filled checkmark across Android (`KruzIcons.kt`), Web (`Icons.tsx`), and iOS (`ProfileView.swift`).
   - Kept **Kruz theme colors** (zero Exes blue, zero sage-green shield):
     - **Individual (Premium / Premium Pro):** Kruz Coral (`#FF5A36` / `var(--brand)`) + white filled checkmark.
     - **Organization:** Warm crystalline Gold gradient (`#FDE68A` → `#F59E0B` → `#D97706` → `#B45309`) with clipped diagonal sheen polygon and upper-left specular glint.
     - **Campus & SUG Official (`GOV_SCHOOL` / `gov_school`):** Warm Graphite-Silver metallic gradient (`#A1A7B5` → `#646A78`), free (`₦0`) for verified Nigerian universities, faculties, and SUG accounts inside the `Organizations` tab of `PremiumScreen` / `PremiumPage`.
   - Replaced the green shield icon in `VerifiedAccountSheet` affiliation rows with Exes-style rounded-square `KruzAffiliateBadge` / `AffiliateBadge` in Kruz Coral monogram style.
   - Added `UNILAG SUG` (`@unilag_sug`, `isGov = true`) to Connections directory on Android and Web.

2. **Chat Scroll-to-Latest Chevron FAB (`⌄`) & Auto-Scroll:**
   - Researched WhatsApp / Telegram / Discord mobile message-room patterns: rooms open pinned to the newest message, animate to the newest message on send or keyboard expand when near the bottom, and expose a floating circular downward chevron button (`38dp`/`38px`, `CaretDownBold`, matte `sheetBg` + `borderStrong`) whenever scrolled away from the latest bubble.
   - Increased chat room `LazyColumn` / `.kchat-room-scroll` bottom padding to `22dp`/`22px` so outgoing bubbles are never half-cut behind the composer.

3. **Profile `"KZ"` Invested Posts Tab (Replacing `"Media"`):**
   - Modeled after Exes `ProfileExTab.tsx` in Kruz Breathe style on Android, Web, and iOS.
   - Renders a 3-column summary card (`Balance | Invested | Profit / Loss`) followed by clickable backed post cards (`author + badge + @handle`, code pill with zero `$` prefix, 2-line snippet, optional thumbnail, shares/avg entry, live Rust-priced KZ value, and emerald/crimson PnL pill).

4. **Compose Post Photo Preview Order & `"Recent photos"` Label Fix:**
   - Moved `selectedMedia`, `addPoll`, and `locationTag` **above** `"Add to thread"` on Android and Web so attachments bind visually to the post above.
   - Auto-collapses the `"Recent photos"` tray on photo selection and adds clean top padding (`12dp`/`12px`) with `lineHeight = 16sp/16px` so the label never clips vertically.

5. **Reels Single-Pill Repost Note & HWUI Typing / Cursor Fix:**
   - When a user (or friend) adds a note to a reposted reel, the note **replaces** `"You reposted"` / `"<Friend> reposted"` inside **one single dark-translucent pill** rather than stacking a second bubble beneath it.
   - Fixed `ReelRepostNoteSheet` typing/cursor glitch by restricting `CompositingStrategy.Offscreen` inside `KruzDraggableSheet` to `isDragging == true` (`Auto` when idle), migrating `draft` to `TextFieldValue` with cursor-preserving composition handling, wrapping `decorationBox` in `Box(Alignment.TopStart)`, and adding `FocusRequester` + tap-to-focus + `ImeAction.Done`.

6. **TikTok-Style Reels Follow `+` Animation (Zero Green):**
   - Clicking the Kruz Coral `+` badge on a creator's Reels avatar rotates it `360°`, transitions it to a **Kruz Coral checkmark inside a pure white circle** (zero green!), holds briefly (`~620ms`) for confirmation, and smoothly scales/fades out until the avatar is completely clean — matching TikTok's native micro-interaction on Android (`ReelsScreen.kt`), Web (`ReelsView.tsx` + `app.css`), and iOS (`ReelsView.swift`).

7. **Crisp Solid Header + Non-Linear Cubic-Eased Scrim Fades (`v22.3`, Zero Liquid Glass, Zero Mach Banding):**
   - Header stays 100% solid `bgCanvas` at rest (`scroll = 0`, zero blur/fade). Once scrolling starts, a scroll-only `18dp`/`18px` 10-stop non-linear eased scrim (`0.86 → 0.00` asymptotic tail) anchors the header bottom edge. When the header slides off-screen, a solid `statusTop` band plus a `26dp`/`26px` 12-stop cubic-eased scrim (`1.000 → 0.738 → 0.541 → 0.382 → 0.278 → 0.194 → 0.126 → 0.075 → 0.042 → 0.021 → 0.008 → 0.002 → 0.000`) fades out invisibly with zero visible end edge — zero `backdrop-filter`, `RenderEffect`, or `.ultraThinMaterial`.

---

## 19. Kruz v23 — Per-Thread Compose Media & Kruz Breathe Thread Architecture

1. **Per-Thread-Item Compose Media Model:**
   - Root cause of media jumping to the bottom of multi-part threads was a single shared `selectedMedia` / `selectedMediaUrl` rendered outside the `threadItems` loop.
   - Migrated Android (`ComposeScreen.kt`), Web (`ComposeModal.tsx`), and iOS (`ComposeView.swift`) to per-item `ComposeThreadDraft` arrays so images render inside their owning post's column, Quote/Poll/Location stay anchored to item `0`, inactive posts dim to `58%` with `1/N` counter pills, every avatar + `2dp`/`2px` rail shares a strict `40dp`/`40px` (`x = 20`) centerline, and publishing propagates per-reply `imageRes`/`imageUrl` into `PulseReplyItem`/`PostReply`.

2. **Kruz Breathe Main Page (Pulse) Thread Redesign:**
   - Replaced harsh stacked horizontal rules with a `20dp`/`20px` matte Focal Card (`Thread [campus]`), scroll-only header hairline, single calm timestamp/views row, Kruz-order action bar (`Reply → Like → Repost | KZ · Bookmark · Share`), `Replies [N]` + segmented pill sort (`Top | Recent | Likes`), coral-tinted `Author` pill badge, de-cluttered reply actions without Views bar-chart noise, `"Show this thread · N posts"` feed indicator, `"View N more replies"` deep-thread link, and crisp circular Send buttons.

3. **Kruz Breathe Squads Thread Redesign:**
   - Replaced unframed OP text, zigzag right-aligned comment actions, and dangling leaf rails with a `20dp`/`20px` matte OP card (with coral-tinted `Anonymous` flair), `Comments [N]` + segmented pill sort (`Best | Top | New`), real photo avatars for known Kruz handles (`tobi_codes`, `ada_creates`, `chidi_yaba`, `zee_abj`), crisp `OP` pill + warm coral-tinted parent rail, left-aligned `↑ score ↓ · Reply · Hide` actions, zero rails on leaf comments, full-width collapsed branch cards with `+` and count badge, `"Commenting anonymously"` bar, inline `@` mention autocomplete, and matching `36dp`/`36px` circular Send buttons.


---

## 20. Kruz v24 — Rust v1.3, Performance, Stories, Multi-Media, Unified Search & Mascot Motion Studio

1. **Rust Core v1.3 & Cross-Platform Speed Overhaul:**
   - Upgraded `rust/kruz-core` to v1.3 (`opt-level = 3`, `lto = "fat"`, `codegen-units = 1`, `panic = "abort"`, `strip = true`), replacing iterative loops with a floor-guarded Newton-Raphson solver, single-`exp` heat decay, zero-BigInt `f64` WASM exports, 256-slot scratch buffer, `kruz_kz_quote_bundle`, and `kruz_rank_pulse_batch` (`15,483` bytes WASM, `1,752` quotes/ms, `MAX_ERR=2.01e-9`).
   - Downscaled all 27 JPEGs across Android/Web/iOS (`20.71 MB -> 2.13 MB`, `89.7%` saved), removed dead `material-icons-extended`, enabled `android:hardwareAccelerated="true"`, cached `VerifiedSeal` paths, memoized `KruzRichText`/feeds/`PostMarketSheet`, and eliminated per-pixel root scroll recomposition in `MainActivity.kt`.
   - Verified **Kruz-debug.apk** dropped from `25,622,518` bytes to **`24,566,976` bytes** (`-1.01 MB`), SHA-256 `2AB28AD795CAB6297F25444DF1760522549684BB513DD5D722E2055440A1B420`, REA audit `ev_97065bbd4921b7b66de273b67bf8bb5b9460b118663c32e39fa80fd40b06f1cb` (`93` nodes, `127` occurrences, `126` edges, `0` contradictions).

2. **Bottom-Sheet Stall Fix, Affiliate Badges, Obsidian VibeMatch, Stories, Multi-Media & Search:**
   - Fixed bottom-sheet slide-down stall glitch by replacing hardcoded `420.dp`/`420px` dismiss targets with measured sheet heights + `VelocityTracker` fling dismiss + `fadeOut(tween(80))` exits.
   - Shipped X-style rounded-square affiliate badges beside verification seals across Android, Web, and iOS.
   - Redesigned VibeMatch on a clean `#0A0B0E` obsidian stage (`256×304` Video/Voice preview, solid Privacy Veil, `550ms` matching state, connected call with live timer + PiP/Split Screen + icebreakers).
   - Added adaptive 1-video / 1–4 photo `KruzMediaGrid` / `MediaGrid`, Compose Photos (`n/4`) & Videos trays, empty-gap fix, Stories rail/viewer/composer, and full-screen unified multi-vertical Search (`Top | Posts | Reels | Squads | People`).
   - Note: `ios/` SwiftUI files updated in source for parity (uncompiled on Windows).

3. **Kruz `#FF4F04` Mascot Logo Motion & Reddit Floating-Puck Pull-to-Refresh (`kruz_logo_inline_preview.html`):**
   - Exact uploaded `#FF4F04` rounded equilateral triangle (`1080×1080`, bbox `(216,274)–(862,850)`, chunky white pill eyes tilted `+23°` / `-23°`) mapped to a **6-segment smooth cubic Bézier contour** for twist-free dot-to-triangle morphing.
   - Uses **high-contrast ink stick limbs** (`#F4F5F7` dark / `#18191E` light, far limbs at `0.56` opacity) with round hand dots & pill feet driven by an explicit **8-keyframe run cycle** (`CONTACT → DOWN → PASS → UP`), avoiding orange-on-orange muddy limbs or naive sine-wave wiggles.
   - **Reddit-Style Floating-Puck Pull-to-Refresh:** Header (`kruz.`) stays **100% pinned** at top with zero gutter above it; dragging down the main Pulse feed drops a floating `56px` circular puck over the top center of the main screen, draws a `#FF4F04` clockwise rim ring `0→360°`, and switches into the 8-keyframe running Kruz mascot loop on release before retracting cleanly behind the pinned header.

## 21. v25 — Brand Mascot Logo, Background-Less Tapered Ring PTR, Pinterest Welcome, Auth & 6-Step Onboarding

### Pinterest `2Dv0awXh4` Video & Mascot Choreography Findings
- Inspected `https://pin.it/2Dv0awXh4` (`https://www.pinterest.com/pin/1127588825511130353/` — *"Notes App with a cute Mascot"* by Movin Design, recording `recording.mp4` + `media_0.png`):
  - Pure `#000000` upper half with minimal top-left wordmark (no region badge), tilted two-strip headline, short human subtitle (zero em-dash), and an edge-to-edge solid `#FF4F04` mascot rising from the bottom with playful glancing eyes and periodic double-blinks.
  - **Bottom-Bleed Pure Triangle Geometry:** Replaced the earlier safety rectangle (which caused visible horizontal step-outs) and `y = 87.3` logo path (which left a black strip behind the home indicator) with one pure wide rounded-apex triangle (`M 44.5 14 Q 50 5 55.5 14 L 132 146 L -32 146 Z`) whose diagonal edges cross both viewport sides before reaching the bottom edge under bob (`±2.5dp`/`±3px`) and micro-tilt (`±0.9°`/`±0.75°`).

### Background-Less Tapered Comet Ring PTR
- Replaced the earlier opaque circular puck with a 100% transparent, background-less 14-segment tapered comet ring orbiting around the calm `#FF4F04` Kruz logo mark, overlaid directly in the open header band of the first feed card (`topContentPadding + 148.dp` on Android, `top: 162px` on Web) — zero avatar overlap, feed stays locked in place.

### Broad X/Reddit-Style Login & 6-Step Sign-Up Onboarding
- **Login:** Centered blinking logo, focus-bordered inputs, Phosphor-matched eye/eye-slash toggle, inline `"Forgot password?"`, real custom 4-color **Google G** + **Apple silhouette** vectors side-by-side.
- **Step 1 (Account & Age):** Full name (`/50` counter), Email/Phone toggle, interactive Month/Day/Year DOB with live calculated age badge, quiet Terms line.
- **Step 2 (Password):** 3-segment strength bar + vertical 3-item security checklist.
- **Step 3 (`@Username` & Photo):** Live Kruz mini profile preview card, avatar choices, emerald availability row, suggested handles.
- **Step 4 (Home Hub — Not University-Only):** Searchable editorial hairline list with `All` / `Cities` / `Campuses` filters (`Lagos`, `Abuja`, `Port Harcourt`, `Ibadan`, `Diaspora`, `Tech NG`, plus campuses) and optional `Skip`.
- **Step 5 (Interests):** Replaced sparse wrapped pills with a **Kruz 2-column categorized editorial bento grid** (`Trending & Local`, `Culture & Vibes`, `Tech & Money`, `Lifestyle & Sports`), distinct Phosphor icons, `#FF4F04` selection border + top-right check circle, and compact counter pill — filling the viewport cleanly.
- **Step 6 (Starter Pack):** Clean hairline Squads & Creators rows with ellipsis-safe single-line descriptions and `Enter Kruz`.

### REA MCP Artifact Audit (v25)
- `inspect_artifact` (`detail: "summary"`) on `Kruz-debug.apk` (`24,566,976` bytes, SHA-256 `41739B573B67358F60042259875D2ED53BA8321AEF97A1E3637B84C8C388861B`):
  - Evidence ID: `ev_b66acc0a0ef2f901b37c4183045e2332257b566b6587f41ea59d26143878ac11` (parent `ev_7aae75c2c00b72ed42f2b91f4b6ae69c88bbe2df2025bafef17881abdff8d0c3`)
  - Manifest: `93` nodes, `127` occurrences, `126` edges, **`0` integrity contradictions**.
- Verified local preview servers: `http://127.0.0.1:5174/` (`HTTP 200`, Android Studio Preview Studio with all new v25 onboarding/auth/PTR screens pinned first) and `http://127.0.0.1:5173/` (`HTTP 200`, Vite HMR).

---

## 22. v26 Architecture, Complete 285-University Directory, Pro Chat Messaging, Leap-Year DOB & Rust v1.4

### Key Upgrades
- **Username Pill Wrapping Fix (`OnboardingAuthScreen.kt`, `OnboardingAuth.tsx`, `KruzBrandMotion.swift`):** Kept `@handle` suggestion pills strictly single-line (`maxLines = 1, softWrap = false`, `whiteSpace: 'nowrap'`).
- **Exact Gregorian Leap-Year Date of Birth Picker:** Added `isGregorianLeapYear`, `daysInGregorianMonth`, and exact age calculation across Android, Web, and iOS (Feb 2000 = 29, Feb 1900 = 28, Feb 2004 = 29, Feb 2005 = 28, auto-clamping Day on Month/Year change), and resolved vertical clipping between Day chips and `"This won't be shown publicly."` (`android_64_signup_account.png`).
- **Complete NUC Nigerian Universities Directory (`285` Institutions):** Generated via `scripts/build-nigerian-universities.mjs` combining Wikipedia's `List_of_universities_in_Nigeria` table with curated NUC 2019-2026 approvals (`66` Federal, `67` State, `152` Private). Synced across Android (`NigerianUniversities.kt`), Web (`nigerianUniversities.ts`), and iOS (`NigerianUniversities.swift`). Upgraded `CampusPickerSheet.*` and iOS campus sheet with exact `285` header count, unclipped `All (285) | Federal (66) | State (67) | Private (152)` filter pills, category badges, and zero bottom dead void (`android_72_campus_picker.png`).
- **Sidebar Gesture Scope & Pro Chat Messaging (`MainActivity.kt`, `ChatHubScreen.kt`, `App.tsx`, `ChatHubView.tsx`, `KruzApp.swift`, `ChatHubView.swift`):**
  - Restricted left-edge slide-to-open drawer strictly to Home (`PULSE`), Squads (`SQUADS`), and Messages Hub (`CHAT && !chatRoomOpen`); disabled and auto-closed on Reels, Vibe, and open Chat rooms / Conversation Info.
  - Added swipe-left-to-reply with animated arrow reveal, spring snap-back, long-press/context-menu floating emoji reaction tray (`❤️ 😂 🔥 😮 😢 👍`) + `Reply / Copy text / Edit message / Unsend`, inline `"Editing message"` banner, `"Edited"` tags, `"You unsent a message"` hairline pills, and live `Sent` (offline single check) → `Delivered` (`850ms` double muted check) → `Seen` (`2600ms` double `#FF4F04` check + mini avatar) status progression (`android_17_chat_room.png`, `android_73_chat_message_actions.png`).
- **X-Style Conversation Info, Anti-AI VibeMatch, Stories, Post Market Media, Hairline-Free Notifications & 3-Way Changeable Polls:**
  - Full-screen borderless Conversation Info page with Visit Profile, inline search, mute/snooze/pin, shared media, encryption notice, and safety actions (`android_71_chat_dm_info.png`).
  - Full-bleed VibeMatch redesign eliminating tiny floating card, orange veil, radar rings, and AI sparkle icon (`android_05_vibe.png`, `android_54_vibe_connected.png`, `android_55_vibe_voice.png`).
  - Instagram-style Story composer with gallery picker, `Aa` text overlay, searchable/draggable/style-cycling/removable location sticker + trash dropzone, and music picker (`android_56_story_viewer.png`, `android_57_story_composer.png`).
  - Post Market preview thumbnails (`58×58` rounded-`10` + tap-to-expand inline view) across Dark and Light modes (`android_24_post_market_sheet.png`, `android_28_post_market_light.png`).
  - Removed Notifications hairlines above/below filter pills (`android_15_notifications.png`), smoothed Repost/Share sheet scrims (zero flicker), and added 3-way changeable polls (vote, switch without inflating total, retract).
- **Rust Core v1.4 (ABI `140`) + Standalone Supabase Schema + Railway Node Backend:** See [KRUZ_ALGORITHM_AND_BACKEND_ARCHITECTURE.md](file:///c:/Users/USER/Downloads/new%20social/docs/KRUZ_ALGORITHM_AND_BACKEND_ARCHITECTURE.md).

### REA MCP Artifact Audit (v26)
- `inspect_artifact` (`detail: "summary"`) on `Kruz-debug.apk` (`24,566,976` bytes, SHA-256 `A166E6B09194095DA7E327DFDADA9F9314CAD3141576C1DC1B4AE6DBDF725F28`):
  - Evidence ID: `ev_80b8cd3664c0b9df9c30f97c2447fcfe321722b40ea110473636b08371e52d6a` (parent `ev_361ab5adcc10cbcff71796c1ccd2c7d2a177b35c09211d842f80130c4d03ebd2`)
  - Manifest: `93` nodes, `127` occurrences, `126` edges, **`0` integrity contradictions**.

---

## 23. v27 Production Cutover — Flush-Edge PTR Badge, Zero-Mock Clients, Fullscreen Lightbox, In-App Browser & Live Supabase Schema

### Key Upgrades
- **Flush-Edge Pull-to-Refresh Badge Matching Exact Post Card Color (`KruzBrandMotion.kt`, `KruzBrandMotion.tsx`, `KruzBrandMotion.swift`):**
  - Updated `KruzTaperedRingLoader` fill from `bgCanvas` to `bgSubtle` so the reload circle matches the exact post card surface in all 3 modes: Dark (`#151518`), Dim (`#1A1E28`), and Light (`#FFFFFF`).
  - Removed the outer dark padding/border rim and inset the stroke radius by `maxStroke * 0.5f` (`r = 30.1` in `64x64` SVG on Web) so the `#FF4F04` tapered comet arc forms the flush outer perimeter (`android_70_pulse_ptr.png`, `android_70_pulse_ptr_dim.png`, `android_70_pulse_ptr_light.png`).
- **16-Character Display Name Limit & Zero Pre-Picked Onboarding:**
  - Lowered display/full name limit from `50` to `16` across Sign-Up Step 1, Edit Profile, Supabase DB `check (char_length(display_name) between 1 and 16)`, and Railway backend (`android_64_signup_account.png`).
  - Sign-Up Step 5 (`What do you want to see?`) starts at `0 picked` with disabled `Continue` until the user selects at least 3 topics (`android_68_signup_interests.png`).
- **Chat Swipe-Right-to-Reply:** Reversed swipe-to-reply gesture direction from left to right across Android, Web, and iOS with the reply icon anchored cleanly behind the left edge of bubbles (`android_17_chat_room.png`).
- **X/Reddit Full-Screen Media Lightbox (`KruzMediaViewer.kt`, `MediaLightbox.tsx`, `KruzMediaViewer.swift`):** Edge-to-edge `#000000` pager (`1 / N`), pinch/double-tap zoom, vertical drag-to-dismiss, tap-to-toggle chrome, Save/Share & engagement bar (`android_74_media_lightbox.png`).
- **X-Style In-App Browser (`KruzInAppBrowser.kt`, `InAppBrowserSheet.tsx`, `KruzInAppBrowser.swift`):** Sandboxed HTTPS viewer wired to auto-detected orange URLs in `KruzRichText`/`RichText`, Profile website links, and Terms/Privacy links (`android_75_in_app_browser.png`). `android.webkit.WebView` is strictly isolated inside `KruzInAppBrowser.kt` for external `http://`/`https://` URLs with a Robolectric preview guard.
- **Live Supabase Production Database (`zdtajtdueppkadhjqvgb`) & Zero-Mock Scrub:**
  - Wiped legacy `boo` schema (123 tables) and deployed **32 launch-ready Kruz tables** with RLS enabled, 6 atomic authenticated RPCs, `security_invoker` views, `kruz-media` Storage bucket, and `supabase_realtime` publication (`0` advisor `ERROR`s, `0` performance `WARN`s, `0` `anon` security warnings).
  - Updated Railway backend (`backend/`) with `/v1/wallet/claim-daily`, `/v1/polls/vote`, `/v1/vibe/join`, `/v1/chat/dm`, `/v1/chat/status`, `/v1/auth/sync-profile` (16-char cap), and SSRF-safe `GET /v1/link-preview`.
  - Scrubbed **all** demo personas and `SampleData` / `mockData` from `web/src/`, `android/app/src/main/java/`, and `ios/Sources/KruzApp/` (**0 grep hits** across all three platforms). Deterministic test fixtures live strictly under `android/app/src/test/java/com/kruz/app/TestFixtures.kt` (`android_76_empty_pulse_launch.png`).
  - Wired real Supabase Auth, live session restore, remote media loader (`KruzRemoteImageCache`), and optimistic write persistence across Web, Android (`KruzSupabaseClient.kt`), and iOS (`KruzBackendClient.swift`).

### REA MCP Artifact Audit (v27)
- `inspect_artifact` (`detail: "summary"`) on `Kruz-debug.apk` (`24,566,976` bytes, SHA-256 `43AAF302EFD01A5A3F6D989148F1D78321594A67B3377346CD7CA31115D7D9B3`):
  - Evidence ID: `ev_3d72b841bb411d553fd1e05d1fe0948ed760ccbcdd507c9fa54df803255b0389` (parent `ev_96c662282798b46622388b528ec9c29e16558bde11746612d2c378c29fe4ad89`)
  - Manifest: `93` nodes, `127` occurrences, `126` edges, **`0` integrity contradictions**.

---

## 24. v28 Production Hardening — Strict Auth, Real MediaStore Gallery, 264 Nigerian Universities, Groups/Communities Lifecycle, X-Style Cropper & Full Profile Editing

### Key Upgrades
- **Strict Real Supabase Auth & Non-Scrollable Chrome Lock:** Enforced live Supabase Auth with zero local bypasses. Fixed scroll-hide chrome so top header and bottom nav remain pinned when content cannot scroll (`onPostScroll` driven by `consumed.y` on Android; `scrollHeight <= clientHeight + 8` guard on Web), verified via `android_77_empty_pulse_swipe_locked.png`. Zeroed initial stats (`android_78_empty_profile_zero_stats.png`, `android_79_empty_creator_studio.png`).
- **Zero Demo Communities, Servers, or Fake Media:** Removed all hardcoded `k/confessions`, `k/tech-ng`, `k/side-hustle`, `k/unilag`, `k/lagos`, `k/hustle`, `k/jamb-utme`, demo hubs/servers, `BANNER_OPTIONS`, and `AVATAR_OPTIONS` (`ZERO_DEMO_MATCHES` verified across `android/app/src/main`, `web/src`, and `ios/Sources`). Replaced duplicate `Ibadan` Home Hub entry with `Enugu` (`Enugu State`). Replaced placeholder gallery strips with real device `MediaStore` (`KruzDeviceGallery.kt`), Web `<input type="file">`, and iOS `PhotosPicker` (`android_80_compose_real_gallery.png`, `android_81_story_composer_clean.png`).
- **Corrected 264 Nigerian Universities Directory:** Rebuilt directory with `62` Federal, `59` State, and `143` Private institutions — corrected University of Ilesa short form to `UNILESA` and removed `*2` duplicates, `UIL-OS`, and fake student counts (`android_72_campus_picker.png`).
- **Full Group Chat & Community (Squad) Lifecycles + Live Supabase RPCs:**
  - Applied [20261226000002_kruz_groups_communities.sql](file:///c:/Users/USER/Downloads/new%20social/supabase/migrations/20261226000002_kruz_groups_communities.sql) live on `zdtajtdueppkadhjqvgb`: upgraded `public.communities`, `public.conversations`, and `public.conversation_members`; added non-recursive `private.is_conversation_member` / `private.is_conversation_admin` RLS helpers, `private.handle_profile_update()` trigger (regex-validated handles + `username_changes_count`), and `8` atomic `SECURITY DEFINER` RPCs (`create_community`, `update_community`, `join_community`, `leave_community`, `create_group_chat`, `join_group_chat`, `leave_group_chat`, `update_group_chat`); dropped duplicate `idx_communities_creator_id` (`0` advisor `ERROR`s).
  - Extended Railway backend (`backend/src/server.mjs`, `backend/src/supabaseClient.mjs`) with `PATCH`/`DELETE` CORS, `/v1/communities*`, `/v1/groups*`, and `PATCH /v1/profile` (`node --check` passed).
  - Built full-screen Group Chat and Community create/edit/join/leave flows (`KruzCommunityAndGroupSheets.kt`, `EntityEditorPage.tsx`, `SquadsScreen.kt`, `ChatHubScreen.kt`, `SquadsView.tsx`, `ChatHubView.tsx`, `SquadsView.swift`, `ChatHubView.swift`) with `KRZ-XXXX` invite codes, live `k/` slug availability check, and real DM peer search (`android_82_create_community.png`, `android_83_create_group.png`, `android_84_join_group.png`, `android_86_squads_empty_clean.png`).
- **Reusable X-Style Interactive Image Cropper & Full Profile Editing:** Added `KruzImageCropper.kt`, `ImageCropModal.tsx`, and `KruzImageCropView.swift` (pinch/drag/zoom-track/reset, `1:1` circle/square avatar and `3:1` banner cutouts, JPEG export) across User Profile, Communities, and Group Chats (`android_85_image_cropper.png`). Wired full Profile editing (Display Name `<=16`, live-checked editable `@username`, Bio, 264-university Campus picker, Dept, Level, Location, Website, Avatar/Banner cropper, Circle/Square shape) to live Supabase persistence (`android_14_edit_profile.png`).

### Verification & REA MCP Artifact Audit (v28)
- **Web Production Build:** `tsc -b && vite build` passed (`exit 0`, `dist/assets/index-DtN-Uoau.js` `1,206.79 kB`, `dist/assets/index-CKSH4mWm.css` `79.67 kB`).
- **Android Tests:** **`92/92` passed** (`KruzRustEngineTest` `3/3`, `KruzScreenshotPreviewTest` `88/88`, `KruzCrosspostTest` `1/1` — fixed step 5 to crosspost top Hot card `k/confessions` → `k/tech-ng` after `Uncrosspost`).
- **REA MCP Audit (`inspect_artifact`, `detail: "summary"`):** on `Kruz-debug.apk` (`24,566,976` bytes, SHA-256 `80E838A632F78DF2509A7ED225B53B9BCF59887715E772A8709023B09A8BA39B`):
  - Evidence ID: `ev_45889121de25199a7e733b5b44657e46b80b02aff192cd9cf85ee895d0ebc4bb` (parent `ev_8eae28acc82683d0ad9d82e231a5646d85c81c7cd9efcca1acb29c22df3ea725`)
  - Manifest: `93` nodes, `127` occurrences, `126` edges, **`0` integrity contradictions**.
- **Preview Servers:** `http://127.0.0.1:5173/` (`HTTP 200`) and `http://127.0.0.1:5174/` (`HTTP 200`, deduplicated `scripts/android-preview-studio.mjs` with `android_77`..`android_86` pinned at top).

