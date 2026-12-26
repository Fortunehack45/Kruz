-- Kruz v27 Production Schema (Consolidated mirror of live Supabase project zdtajtdueppkadhjqvgb)
-- Migrations applied live:
--   1. kruz_v27_core_schema
--   2. kruz_v27_markets_chat_vibe_spaces
--   3. kruz_v27_rpcs_triggers_storage_realtime
--   4. kruz_v27_revoke_trigger_exec_and_reload_pgrst
--   5. kruz_v27_consolidate_stories_select_policy
--
-- Security posture:
--   - Legacy boo schema (123 tables) & public.post_views completely removed
--   - 32 public tables, ALL with RLS enabled (zero anon/unscoped write leaks)
--   - Policies use TO anon / TO authenticated + (select auth.uid()) initPlan caching
--   - UPDATE policies declare BOTH USING and WITH CHECK
--   - Consolidated single SELECT policy on public.stories (0 multiple_permissive_policies warnings)
--   - Trigger helper functions have EXECUTE revoked from public, anon, authenticated
--   - Atomic RPCs strictly grant EXECUTE to authenticated only with search_path = ''
--   - Storage bucket kruz-media enforces folder-scoped INSERT / UPDATE / DELETE + public SELECT
--   - Realtime enabled on messages, message_reactions, conversations, notifications, vibe_sessions, audio_spaces, posts, market_trades
--   - Profile display_name capped at 16 characters (check char_length(display_name) between 1 and 16)

create extension if not exists pgcrypto;

-- Core Tables:
--   public.profiles (display_name <= 16, kz_balance >= 0, dob, interests[], home_hub, campus)
--   public.follows, public.user_blocks, public.user_reports
--   public.communities (k/ slug), public.community_members
--   public.posts (pulse | squad | reel unified), public.post_engagements, public.squad_votes, public.poll_votes
--   public.post_comments, public.comment_likes
--   public.stories (24h TTL + stickers), public.story_views
--   public.post_markets, public.market_positions, public.market_trades, public.market_chat_messages, public.wallet_transactions
--   public.hubs, public.hub_channels, public.conversations, public.conversation_members
--   public.messages (sent | delivered | seen, edited_at, unsent_at), public.message_reactions
--   public.audio_spaces, public.space_participants, public.vibe_queue, public.vibe_sessions
--   public.notifications, public.subscriptions, public.organization_affiliations
-- Views (security_invoker = true):
--   public.v_active_stories
--   public.v_trending_markets
-- Atomic RPCs (EXECUTE granted to authenticated only):
--   public.execute_kz_trade(p_post_id, p_ticker, p_side, p_shares, p_kz_amount, p_fee_kz, p_spot_after_kz)
--   public.claim_daily_kz_reward()
--   public.start_or_get_dm(p_other_user_id)
--   public.mark_conversation_status(p_conversation_id, p_status)
--   public.toggle_poll_vote(p_post_id, p_option_id)
--   public.join_vibe_queue(p_mode, p_campus, p_topic)
--
-- Consolidated stories SELECT policy:
drop policy if exists "stories_read_public" on public.stories;
drop policy if exists "stories_read_own" on public.stories;
create policy "stories_read" on public.stories
  for select to anon, authenticated
  using ((expires_at > now() and is_close_friends = false) or (select auth.uid()) = author_id);
