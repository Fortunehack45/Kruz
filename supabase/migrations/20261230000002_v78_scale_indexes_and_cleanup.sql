-- v78: Scale indexes (trgm search, unindexed FKs), atomic push_outbox claiming,
-- duplicate index cleanup, and permissive RLS policy consolidation.

-- 1. pg_trgm extension in extensions schema
CREATE EXTENSION IF NOT EXISTS pg_trgm WITH SCHEMA extensions;

-- 2. Functional & trigram search indexes
CREATE INDEX IF NOT EXISTS idx_profiles_handle_lower
  ON public.profiles (lower(handle));

CREATE INDEX IF NOT EXISTS idx_profiles_handle_trgm
  ON public.profiles USING gin (lower(handle) extensions.gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_profiles_display_name_trgm
  ON public.profiles USING gin (lower(display_name) extensions.gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_communities_slug_lower
  ON public.communities (lower(slug));

-- 3. Unindexed high-traffic foreign key indexes
CREATE INDEX IF NOT EXISTS idx_post_qualified_views_viewer_id
  ON public.post_qualified_views (viewer_id);

CREATE INDEX IF NOT EXISTS idx_user_author_affinity_author_id
  ON public.user_author_affinity (author_id);

CREATE INDEX IF NOT EXISTS idx_message_reads_user_id
  ON public.message_reads (user_id);

CREATE INDEX IF NOT EXISTS idx_space_messages_user_id
  ON public.space_messages (user_id);

CREATE INDEX IF NOT EXISTS idx_space_reactions_user_id
  ON public.space_reactions (user_id);

CREATE INDEX IF NOT EXISTS idx_vibe_messages_sender_id
  ON public.vibe_messages (sender_id);

CREATE INDEX IF NOT EXISTS idx_profile_visits_visitor_id
  ON public.profile_visits (visitor_id);

CREATE INDEX IF NOT EXISTS idx_audio_spaces_post_id
  ON public.audio_spaces (post_id)
  WHERE post_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_pinned_messages_message_id
  ON public.pinned_messages (message_id);

CREATE INDEX IF NOT EXISTS idx_pinned_messages_pinned_by
  ON public.pinned_messages (pinned_by);

CREATE INDEX IF NOT EXISTS idx_creator_earnings_ledger_cycle_id
  ON public.creator_earnings_ledger (cycle_id)
  WHERE cycle_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_creator_payout_requests_payout_account_id
  ON public.creator_payout_requests (payout_account_id);

CREATE INDEX IF NOT EXISTS idx_creator_payout_requests_reviewed_by
  ON public.creator_payout_requests (reviewed_by)
  WHERE reviewed_by IS NOT NULL;

-- 4. Push outbox processing status, claimed_at, and partial index
ALTER TABLE public.push_outbox DROP CONSTRAINT IF EXISTS push_outbox_status_check;
ALTER TABLE public.push_outbox ADD CONSTRAINT push_outbox_status_check
  CHECK (status IN ('pending', 'processing', 'sent', 'failed'));

ALTER TABLE public.push_outbox ADD COLUMN IF NOT EXISTS claimed_at timestamptz NULL;

CREATE INDEX IF NOT EXISTS idx_push_outbox_processing
  ON public.push_outbox (status, created_at)
  WHERE status IN ('pending', 'processing');

-- 5. Atomic push outbox claim RPC (FOR UPDATE SKIP LOCKED + stale lock recovery)
CREATE OR REPLACE FUNCTION private.claim_push_outbox(p_limit integer DEFAULT 25)
RETURNS SETOF public.push_outbox
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
DECLARE
  v_limit integer := LEAST(GREATEST(COALESCE(p_limit, 25), 1), 100);
BEGIN
  UPDATE public.push_outbox
     SET status = 'pending',
         claimed_at = NULL
   WHERE status = 'processing'
     AND claimed_at < now() - interval '2 minutes';

  RETURN QUERY
  WITH picked AS (
    SELECT id
      FROM public.push_outbox
     WHERE status = 'pending'
     ORDER BY created_at ASC
     LIMIT v_limit
     FOR UPDATE SKIP LOCKED
  )
  UPDATE public.push_outbox po
     SET status = 'processing',
         claimed_at = now()
    FROM picked
   WHERE po.id = picked.id
  RETURNING po.*;
END;
$function$;

CREATE OR REPLACE FUNCTION public.claim_push_outbox(p_limit integer DEFAULT 25)
RETURNS SETOF public.push_outbox
LANGUAGE plpgsql
SECURITY DEFINER
SET search_path TO 'public', 'private'
AS $function$
BEGIN
  IF NOT private.is_service_role() THEN
    RAISE EXCEPTION 'service_role required';
  END IF;
  RETURN QUERY SELECT * FROM private.claim_push_outbox(p_limit);
END;
$function$;

REVOKE ALL ON FUNCTION private.claim_push_outbox(integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION private.claim_push_outbox(integer) TO service_role;

REVOKE ALL ON FUNCTION public.claim_push_outbox(integer) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.claim_push_outbox(integer) TO service_role;

-- 6. Drop duplicate indexes
DROP INDEX IF EXISTS public.idx_audio_spaces_host;
DROP INDEX IF EXISTS public.idx_audio_spaces_live;
DROP INDEX IF EXISTS public.idx_messages_reply;
DROP INDEX IF EXISTS public.idx_posts_kind_created_desc;
DROP INDEX IF EXISTS public.idx_vibe_queue_user_unique;

-- 7. Consolidate duplicate permissive SELECT policies
DROP POLICY IF EXISTS "Public can view unlocked achievements on active profiles" ON public.user_achievements;
DROP POLICY IF EXISTS "Users can view own achievements progress" ON public.user_achievements;

CREATE POLICY "Public can view unlocked achievements on active profiles"
  ON public.user_achievements
  FOR SELECT
  TO anon
  USING (
    tier_level > 0
    AND EXISTS (
      SELECT 1
      FROM public.profiles p
      WHERE p.id = user_achievements.user_id
        AND COALESCE(p.account_status, 'active'::text) <> 'suspended'::text
        AND COALESCE(p.is_banned, false) = false
    )
  );

CREATE POLICY "Users can view own or unlocked achievements"
  ON public.user_achievements
  FOR SELECT
  TO authenticated
  USING (
    ((SELECT auth.uid()) = user_id)
    OR (
      tier_level > 0
      AND EXISTS (
        SELECT 1
        FROM public.profiles p
        WHERE p.id = user_achievements.user_id
          AND COALESCE(p.account_status, 'active'::text) <> 'suspended'::text
          AND COALESCE(p.is_banned, false) = false
      )
    )
  );

DROP POLICY IF EXISTS vibe_queue_read_own ON public.vibe_queue;
DROP POLICY IF EXISTS vibe_queue_select_own ON public.vibe_queue;
CREATE POLICY vibe_queue_select_own
  ON public.vibe_queue
  FOR SELECT
  TO authenticated
  USING (user_id = (SELECT auth.uid()));

DROP POLICY IF EXISTS vibe_sessions_read_member ON public.vibe_sessions;
DROP POLICY IF EXISTS vibe_sessions_select_participant ON public.vibe_sessions;
CREATE POLICY vibe_sessions_select_participant
  ON public.vibe_sessions
  FOR SELECT
  TO authenticated
  USING (user_a = (SELECT auth.uid()) OR user_b = (SELECT auth.uid()));
