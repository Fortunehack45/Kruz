# Kruz v27 Algorithm & Backend Architecture

## 1. Rust Core Rank Engine v1.4 (ABI `140`)

Compiled from [lib.rs](file:///c:/Users/USER/Downloads/new%20social/rust/kruz-core/src/lib.rs) (`wasm32-unknown-unknown`, `opt-level = 3`, `lto = "fat"`, `19,336` bytes) and mirrored 1:1 in:
- **WASM Runtime (Web & Node):** `web/public/wasm/kruz_core.wasm`, `backend/wasm/kruz_core.wasm`
- **Web Wrapper:** `web/src/engine/rustCore.ts`
- **Android Wrapper:** `android/app/src/main/java/com/kruz/app/core/KruzRustEngine.kt`
- **iOS Wrapper:** `ios/Sources/KruzApp/Core/KruzRustEngine.swift`

### 1.1 Four Multi-Platform Ranking Engines

| Surface | Export | Reference Inspiration | Key Signals & Weights |
| :--- | :--- | :--- | :--- |
| **Pulse For You** | `kruz_rank_for_you_v14`, `kruz_rank_for_you_batch` | X Heavy Ranker | `author_replies * 15.0`, `replies * 6.5`, `quotes * 6.0`, `bookmarks * 5.0`, `reposts * 4.5`, `ln(1 + kz_volume) * 3.8`, capped `dwell_secs * 2.2`, `likes * 1.0`, `ln(1 + views) * 0.9`; multiplied by `affinity` (`0.65..1.95`) and `exp(-neg_signals * 0.45)` (min `0.05`); divided by `(age_hours + 1.8)^1.32`. Paired with `applyAuthorDiversity` so one creator cannot flood consecutive feed slots. |
| **Reels** | `kruz_rank_reel_v14` | TikTok Monolith | Retention-first: `watch_ratio * 42.0 + rewatches * 18.0 + shares * 7.5 + saves * 5.8 + comments * 4.5 + likes * 1.1 - skips * 9.0` (floor `0.05`), divided by `(age_hours + 2.0)^1.18`. |
| **Stories Rail** | `kruz_rank_story_closeness_v14` | Instagram Stories | `+100.0` unseen boost, `+18.0` close friends boost, `32.0 * exp(-dm_recency_hours / 36.0)`, `ln(1 + mutual_interactions) * 9.0`, `14.0 * exp(-age_hours / 12.0)`. |
| **Squads Hot** | `kruz_rank_squad_hot_v14` | Reddit Hot + Wilson | `sign * log10(|net|) * 3.0 + wilson_95_lower_bound * 4.5 + ln(1 + comments) * 0.85 - (age_hours / 12.5) * 2.2`. |

> Note: `kruz_kz_quote_bundle` and `kruz_rank_for_you_batch` share the static 256-slot `SCRATCH_F64` WASM buffer (`21 items × 12 floats = 252 <= 256`). Callers read results immediately before invoking the next batch export.

### 1.2 Post Market Bonding Curve (KZ Points)
- Strict floor `0.10 KZ`, base `1.00 KZ`, curve constant `k = 0.045`, exponent `1.10` (`integral(s) = s + (k / 2.10) * s^2.10`).
- Floor-guarded Newton-Raphson solver converges in 4 to 5 iterations (`< 1e-7` parity vs 64-step reference bisection verified in `KruzRustEngineTest`).
- Default trading fee `3%` (`300 bps`), single-`exp(-age_hours * ln(2) / 24)` heat decay.

---

## 2. Live Supabase Production Database (`zdtajtdueppkadhjqvgb`, PostgreSQL 17.12)

Schema mirror: [20261226000001_kruz_schema.sql](file:///c:/Users/USER/Downloads/new%20social/supabase/migrations/20261226000001_kruz_schema.sql)

Legacy `boo` schema (123 tables) was wiped and replaced live with **32 launch-ready Kruz public tables**, all with RLS enabled (`0` fake rows, `0` advisor `ERROR`s, `0` performance `WARN`s, `0` `anon` security warnings):
- **Core Identity & Social Graph:** `profiles` (`display_name` strictly `1..16` chars, `kz_balance >= 0`), `follows`, `user_blocks`, `user_reports`, `subscriptions`, `organization_affiliations`
- **Content & Stories:** `communities`, `community_members`, `posts` (`pulse` / `squad` / `reel`), `post_engagements`, `squad_votes`, `poll_votes`, `post_comments`, `comment_likes`, `stories` (consolidated `stories_read` policy), `story_views`
- **Post Market & Wallet:** `post_markets`, `market_positions`, `market_trades`, `market_chat_messages`, `wallet_transactions`
- **Chat, VibeMatch, Spaces & Activity:** `hubs`, `hub_channels`, `conversations`, `conversation_members`, `messages`, `message_reactions`, `audio_spaces`, `space_participants`, `vibe_queue`, `vibe_sessions`, `notifications`

### RPCs, Views, Storage & Realtime
- **6 Atomic Authenticated RPCs:** `execute_kz_trade`, `claim_daily_kz_reward`, `start_or_get_dm`, `mark_conversation_status`, `toggle_poll_vote`, `join_vibe_queue` (all 7 trigger functions have `EXECUTE` revoked from `public`, `anon`, `authenticated`).
- **`security_invoker` Views:** `v_active_stories`, `v_trending_markets`.
- **Storage Bucket:** `kruz-media` (public `SELECT`, folder-scoped `INSERT`/`UPDATE`/`DELETE` keyed to `(select auth.uid())::text`).
- **Realtime:** `supabase_realtime` enabled on 8 live tables.
- **Zero-Mock Clients:** Web (`@supabase/supabase-js` + `src/services/kruzApi.ts`), Android (`KruzSupabaseClient.kt` + `KruzRemoteImageCache`), and iOS (`KruzBackendClient.swift`) ship with `0` demo personas and use the public publishable key only (`sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy`; never `service_role`).

---

## 3. Railway Backend API (`backend/`)

Zero-dependency Node.js 22 HTTP server ([server.mjs](file:///c:/Users/USER/Downloads/new%20social/backend/src/server.mjs)) embedding `backend/wasm/kruz_core.wasm`:

| Method | Path | Auth | Description |
| :--- | :--- | :--- | :--- |
| `GET` | `/health` | Public | Returns `{ ok, service, engineVersion, wasmLoaded, supabaseConfigured }`. |
| `POST` | `/v1/feed/for-you` | Public | Runs Rust WASM v1.4 X Heavy Ranker + author diversity pass. |
| `POST` | `/v1/feed/reels` | Public | Runs Rust WASM v1.4 TikTok Monolith scorer. |
| `POST` | `/v1/feed/stories` | Public | Runs Rust WASM v1.4 Instagram Stories closeness scorer. |
| `POST` | `/v1/feed/squads` | Public | Runs Rust WASM v1.4 Reddit Hot + Wilson scorer. |
| `POST` | `/v1/market/quote` | Public | Returns deterministic Rust WASM Post Market quote bundle. |
| `POST` | `/v1/market/trade` | Bearer JWT | Computes WASM curve quote and executes atomic `execute_kz_trade` RPC on Supabase. |
| `POST` | `/v1/wallet/claim-daily` | Bearer JWT | Claims daily KZ streak bonus via `claim_daily_kz_reward` RPC. |
| `POST` | `/v1/polls/vote` | Bearer JWT | Switches or retracts poll choice atomically via `toggle_poll_vote` RPC. |
| `POST` | `/v1/vibe/join` | Bearer JWT | Enqueues caller for live Video/Voice matching via `join_vibe_queue` RPC. |
| `POST` | `/v1/chat/dm` | Bearer JWT | Starts or fetches existing 1:1 DM via `start_or_get_dm` RPC. |
| `POST` | `/v1/chat/status` | Bearer JWT | Marks DM conversation delivered/seen via `mark_conversation_status` RPC. |
| `POST` | `/v1/auth/sync-profile` | Bearer JWT | Verifies bearer user and upserts `public.profiles` (`display_name` capped at `16` chars). |
| `GET` | `/v1/link-preview?url=...` | Public | SSRF-safe metadata preview for the X-style in-app browser (blocks private/loopback IP ranges). |

Client SDK wrappers live at:
- Web: `web/src/services/kruzBackend.ts` (`web/.env.example`)
- Android: `android/app/src/main/java/com/kruz/app/data/KruzBackendClient.kt`
- iOS: `ios/Sources/KruzApp/Services/KruzBackendClient.swift`

---

## 4. Nigerian Universities Directory (v26)

Generated deterministically by `scripts/build-nigerian-universities.mjs` across Wikipedia's `List_of_universities_in_Nigeria` table plus curated NUC 2019-2026 approvals:
- **Total unique institutions:** `285` (`66` Federal, `67` State, `152` Private).
- **Synced sources:**
  - Android: `android/app/src/main/java/com/kruz/app/model/NigerianUniversities.kt`
  - Web: `web/src/data/nigerianUniversities.ts`
  - iOS: `ios/Sources/KruzApp/NigerianUniversities.swift`
