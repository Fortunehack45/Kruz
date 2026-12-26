# Kruz Railway Backend (Node 22 + Rust WASM v1.4 + Supabase)

Zero external runtime dependencies. Embeds `wasm/kruz_core.wasm` (ABI `140`) and connects to Supabase project `zdtajtdueppkadhjqvgb`.

## Deploy on Railway
1. Connect GitHub repository `https://github.com/Fortunehack45/Kruz`.
2. In Railway **Service Settings**, set **Root Directory** to `backend`.
   - Railway automatically detects `backend/railway.json` and builds with `backend/Dockerfile` (`node:22-alpine`, non-root `node` user).
3. Add these environment variables under **Variables**:
   - `PORT=8080`
   - `CORS_ORIGIN=*` (lock to your Web domain in production)
   - `SUPABASE_URL=https://zdtajtdueppkadhjqvgb.supabase.co`
   - `SUPABASE_PUBLISHABLE_KEY=sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy`
   - `SUPABASE_SERVICE_ROLE_KEY` *(optional, server-only secret — never expose to Web/Android/iOS clients)*
4. In **Networking**, click **Generate Domain**, then verify:
   - `GET https://<your-railway-domain>/health` → returns `{ "ok": true, "wasmLoaded": true, ... }`

## Environment Variables
- `PORT` (default `8080`)
- `CORS_ORIGIN` (default `*`)
- `SUPABASE_URL=https://zdtajtdueppkadhjqvgb.supabase.co`
- `SUPABASE_PUBLISHABLE_KEY=sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy`
- `SUPABASE_SERVICE_ROLE_KEY` (optional, server-only)

## Endpoints
- `GET /health`
- `GET /v1/link-preview?url=...` (SSRF-safe OpenGraph metadata for In-App Browser)
- `POST /v1/feed/for-you`, `/v1/feed/reels`, `/v1/feed/stories`, `/v1/feed/squads`
- `POST /v1/market/quote` & `POST /v1/market/trade` (Bearer JWT)
- `POST /v1/wallet/claim-daily` (Bearer JWT)
- `POST /v1/polls/vote` (Bearer JWT)
- `POST /v1/vibe/join` (Bearer JWT)
- `POST /v1/chat/dm` & `POST /v1/chat/status` (Bearer JWT)
- `GET /v1/communities`
- `POST /v1/communities` (Bearer JWT)
- `PATCH /v1/communities` (Bearer JWT)
- `POST /v1/communities/join` & `POST /v1/communities/leave` (Bearer JWT)
- `GET /v1/groups/discover`
- `POST /v1/groups` (Bearer JWT)
- `PATCH /v1/groups` (Bearer JWT)
- `POST /v1/groups/join` & `POST /v1/groups/leave` (Bearer JWT)
- `PATCH /v1/profile` (Bearer JWT)
- `POST /v1/auth/sync-profile` (Bearer JWT, `display_name` capped at 16 chars)
